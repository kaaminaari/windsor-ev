package com.anandu.windsor.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a toast is saying: still working, it worked, it failed, or just information. */
enum class ToastKind { LOADING, SUCCESS, ERROR, INFO }

data class Toast(val id: Long, val kind: ToastKind, val title: String, val sub: String? = null)

/**
 * The app's toasts, after Sonner: call [show] from anywhere, [update] the same toast when a long
 * command finishes (so "Locking…" turns into "Locked" in place instead of stacking a second toast).
 */
object Toasts {
    val list = mutableStateListOf<Toast>()
    private var next = 1L

    fun show(kind: ToastKind, title: String, sub: String? = null): Long {
        val id = next++
        list.add(Toast(id, kind, title, sub))
        // Keep at most three; the oldest leaves first.
        while (list.size > 3) list.removeAt(0)
        return id
    }

    fun update(id: Long, kind: ToastKind, title: String, sub: String? = null) {
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) list[i] = Toast(id, kind, title, sub) else show(kind, title, sub)
    }

    fun dismiss(id: Long) { list.removeAll { it.id == id } }
}

private val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Toasts stacked at the top of the screen: the newest in front, older ones tucked behind it a
 * little smaller. Each enters and leaves the same way (from the top), so swiping it away feels
 * natural; a flick in any direction dismisses it. Timers pause while the app is in the background.
 */
@Composable
fun Toaster(modifier: Modifier = Modifier) {
    val toasts = Toasts.list
    Box(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.TopCenter) {
        toasts.forEachIndexed { index, t ->
            key(t.id) {
                val depth = toasts.size - 1 - index // 0 = newest
                ToastCard(t, depth)
            }
        }
    }
}

@Composable
private fun ToastCard(t: Toast, depth: Int) {
    val reduced = reducedMotion()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Enter: slide down 24 dp and fade in. Exit is handled by removal, kept short.
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) enter.animateTo(1f, tween(320, easing = EaseOut)) }

    // Stack: older toasts sit 10 dp lower and 5 % smaller each, and fade out beyond the third.
    val stackScale by animateFloatAsState(1f - depth * 0.05f, spring(stiffness = 500f), label = "toastScale")
    val stackOffset by animateDpAsState((depth * 10).dp, spring(stiffness = 500f), label = "toastOffset")

    // Drag to dismiss, with momentum.
    val dx = remember { Animatable(0f) }
    val dy = remember { Animatable(0f) }

    // Auto-dismiss: loading toasts stay until updated; the rest leave on their own, paused while the app is hidden.
    LaunchedEffect(t.kind, t.title) {
        if (t.kind == ToastKind.LOADING) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(if (t.kind == ToastKind.ERROR) 6_000 else 3_500)
            Toasts.dismiss(t.id)
        }
    }

    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .offset { IntOffset(dx.value.roundToInt(), (dy.value + with(density) { stackOffset.toPx() }).roundToInt()) }
            .graphicsLayer {
                scaleX = stackScale * (0.96f + 0.04f * enter.value)
                scaleY = stackScale * (0.96f + 0.04f * enter.value)
                translationY = (1f - enter.value) * -24.dp.toPx()
                val dragFade = 1f - (abs(dx.value) / 600f).coerceIn(0f, 0.6f) - (abs(dy.value.coerceAtMost(0f)) / 300f).coerceIn(0f, 0.6f)
                alpha = enter.value * dragFade * if (depth > 2) 0f else 1f
            }
            .clip(shape).background(Palette.night)
            .pointerInput(t.id) {
                val tracker = VelocityTracker()
                detectDragGestures(
                    onDragEnd = {
                        val v = tracker.calculateVelocity()
                        val gone = abs(dx.value) > 140 || dy.value < -60 || abs(v.x) > 1200 || v.y < -900
                        scope.launch {
                            if (gone) Toasts.dismiss(t.id)
                            else {
                                launch { dx.animateTo(0f, spring(dampingRatio = 0.7f)) }
                                dy.animateTo(0f, spring(dampingRatio = 0.7f))
                            }
                        }
                    },
                ) { change, drag ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    scope.launch {
                        dx.snapTo(dx.value + drag.x)
                        // Upward follows the finger; downward is damped, so it resists being pulled the wrong way.
                        dy.snapTo(if (drag.y < 0 || dy.value < 0) dy.value + drag.y else dy.value + drag.y * 0.2f)
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The icon morphs in place: spinner → tick (or cross) when a command finishes.
        AnimatedContent(
            t.kind, label = "toastIcon",
            transitionSpec = { (fadeIn(tween(180)) + scaleIn(tween(220, easing = EaseOut), initialScale = 0.6f)) togetherWith fadeOut(tween(90)) },
        ) { kind ->
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                when (kind) {
                    ToastKind.LOADING -> CircularProgressIndicator(Modifier.size(18.dp), color = Palette.lime, strokeWidth = 1.5.dp)
                    ToastKind.SUCCESS -> Icon(Icons.Outlined.CheckCircle, null, tint = androidx.compose.ui.graphics.Color(0xFF6FD39B), modifier = Modifier.size(22.dp))
                    ToastKind.ERROR -> Icon(Icons.Outlined.Error, null, tint = androidx.compose.ui.graphics.Color(0xFFFF7B66), modifier = Modifier.size(22.dp))
                    ToastKind.INFO -> Icon(Icons.Outlined.Info, null, tint = Palette.onNightMuted, modifier = Modifier.size(22.dp))
                }
            }
        }
        HGap(12.dp)
        Column(Modifier.weight(1f)) {
            Text(t.title, color = Palette.onNight, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            t.sub?.let { Text(it, color = Palette.onNightMuted, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
    }
}

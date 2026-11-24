package com.anandu.windsor.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** True when the user turned animations off (Developer options or Accessibility → Remove animations). */
@Composable
fun reducedMotion(): Boolean {
    val context = LocalContext.current
    return remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** Shrinks to 97 % while held, so every press answers the finger at once. Pass the same source to clickable. */
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(110, easing = EaseOut), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Fades in with a 12 dp rise, [index] × 55 ms after the screen first shows. Plays once; off under reduced motion. */
fun Modifier.appear(index: Int): Modifier = composed {
    val reduced = reducedMotion()
    val alpha = remember { Animatable(if (reduced) 1f else 0f) }
    val rise = remember { Animatable(if (reduced) 0f else 1f) }
    val px = with(LocalDensity.current) { 12.dp.toPx() }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        delay(index * 55L)
        launch { alpha.animateTo(1f, tween(380, easing = EaseOut)) }
        rise.animateTo(0f, tween(520, easing = EaseOut))
    }
    graphicsLayer { this.alpha = alpha.value; translationY = rise.value * px }
}

/** Fixed-width digits, so numbers that update in place don't shuffle sideways. */
@Composable
fun tabular(): TextStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

/**
 * Lock/unlock as a slide: drag the thumb past 80 % to act, or it springs back. A slide can't
 * happen by accident in a pocket the way a tap can, so it replaces the "are you sure" step.
 */
@Composable
fun SlideToLock(locked: Boolean?, busy: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onSlide: () -> Unit) {
    val unlocking = locked == true
    val tint = if (!enabled) Palette.faint else if (unlocking) Palette.cyan else Palette.amber
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val offset = remember { Animatable(0f) }
    var trackPx by remember { mutableFloatStateOf(1f) }
    var armed by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val thumb = 52.dp
    val pad = 6.dp
    val maxPx = (trackPx - with(density) { (thumb + pad * 2).toPx() }).coerceAtLeast(1f)
    val progress = (offset.value / maxPx).coerceIn(0f, 1f)
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.fillMaxWidth().height(64.dp).clip(shape).background(Palette.surfaceHigh)
            .onSizeChanged { trackPx = it.width.toFloat() }
            .pointerInput(locked, busy, enabled, maxPx) {
                if (busy || !enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (offset.value > maxPx * 0.8f) {
                                offset.animateTo(maxPx, tween(120))
                                onSlide()
                            }
                            armed = 0f
                            offset.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 400f))
                        }
                    },
                    onDragCancel = { scope.launch { armed = 0f; offset.animateTo(0f) } },
                ) { change, drag ->
                    change.consume()
                    scope.launch {
                        offset.snapTo((offset.value + drag).coerceIn(0f, maxPx))
                        // One tick when the slide passes the point of no return.
                        val past = if (offset.value > maxPx * 0.8f) 1f else 0f
                        if (past != armed) {
                            armed = past
                            if (past == 1f) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
            }
            .semantics {
                contentDescription = when {
                    !enabled -> "Lock controls need your MG PIN"
                    unlocking -> "Locked. Slide right to unlock"
                    else -> "Unlocked. Slide right to lock"
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // The trail behind the thumb fills with the accent as it travels.
        Box(
            Modifier.fillMaxHeight().width(with(density) { offset.value.toDp() } + thumb + pad * 2)
                .clip(shape).background(tint.copy(alpha = 0.14f + 0.22f * progress)),
        )
        Column(Modifier.padding(start = thumb + pad * 2 + 10.dp, end = 12.dp).graphicsLayer { alpha = 1f - progress }) {
            Text(
                when {
                    busy -> if (unlocking) "UNLOCKING…" else "LOCKING…"
                    unlocking -> "SLIDE TO UNLOCK"
                    else -> "SLIDE TO LOCK"
                },
                color = Palette.text, fontFamily = Fonts.display, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp, maxLines = 1,
            )
            Text(
                when (locked) { true -> "Currently locked"; false -> "Currently unlocked"; null -> "Lock state unknown" },
                color = Palette.muted, fontSize = 13.sp, maxLines = 1,
            )
        }
        Box(
            Modifier.padding(start = pad).offset { IntOffset(offset.value.roundToInt(), 0) }.size(thumb).clip(RoundedCornerShape(12.dp)).background(tint),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Palette.ink, strokeWidth = 2.dp)
            else Icon(if (unlocking) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null, tint = Palette.ink, modifier = Modifier.size(22.dp))
        }
    }
}

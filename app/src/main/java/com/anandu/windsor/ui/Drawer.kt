package com.anandu.windsor.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** How many drawers are open, so the screen behind can step back while one is. */
object DrawerDepth {
    var open by mutableIntStateOf(0)
}

/**
 * A drawer, after Vaul: it rises from the bottom with a grab handle, follows the finger, and a
 * flick down dismisses it with momentum. While it is open the screen behind shrinks back a little
 * and its corners round, so the drawer reads as a layer on top rather than a new page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WDrawer(onDismiss: () -> Unit, tall: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    DisposableEffect(Unit) {
        DrawerDepth.open++
        onDispose { DrawerDepth.open-- }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
        contentColor = Palette.text,
        scrimColor = Color.Black.copy(alpha = 0.45f),
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        dragHandle = {
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Palette.outline))
            }
        },
    ) {
        Column(
            Modifier.fillMaxWidth().then(if (tall) Modifier.fillMaxHeight(0.88f) else Modifier).navigationBarsPadding(),
            content = content,
        )
    }
}

/** Wraps the whole app so it scales back and rounds while a drawer is open. */
@Composable
fun DepthHost(content: @Composable () -> Unit) {
    val open = DrawerDepth.open > 0 && !reducedMotion()
    val scale by animateFloatAsState(if (open) 0.93f else 1f, tween(if (open) 380 else 260), label = "depthScale")
    val corner by animateDpAsState(if (open) 24.dp else 0.dp, tween(if (open) 380 else 260), label = "depthCorner")
    Box(
        Modifier.graphicsLayer {
            scaleX = scale; scaleY = scale
            translationY = (1f - scale) * size.height * 0.25f
        }.clip(RoundedCornerShape(corner)),
    ) { content() }
}

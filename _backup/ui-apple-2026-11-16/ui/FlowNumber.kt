package com.anandu.windsor.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle

private val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * A number that changes one digit at a time, after NumberFlow: each digit that changes rolls up
 * when the number grows and down when it shrinks, while unchanged digits stay still. Digits are
 * matched from the right, so 99 → 100 rolls the units and tens and adds the hundreds.
 */
@Composable
fun FlowNumber(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val reduced = reducedMotion()
    var previous by remember { mutableStateOf(text) }
    val up = remember(text) {
        val a = previous.filter { it.isDigit() || it == '.' }.toDoubleOrNull()
        val b = text.filter { it.isDigit() || it == '.' }.toDoubleOrNull()
        val r = if (a != null && b != null) b >= a else true
        previous = text
        r
    }
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = text }, verticalAlignment = Alignment.Bottom) {
        // Index each character from the right, so the units digit is always slot 0.
        text.forEachIndexed { i, ch ->
            val slot = text.length - 1 - i
            if (!ch.isDigit() || reduced) {
                Text(ch.toString(), style = style, color = color)
            } else {
                androidx.compose.runtime.key(slot) {
                    AnimatedContent(
                        targetState = ch, label = "digit",
                        transitionSpec = { roll(up) using SizeTransform(clip = true) },
                    ) { d -> Text(d.toString(), style = style, color = color) }
                }
            }
        }
    }
}

private fun roll(up: Boolean): ContentTransform {
    val dir = if (up) 1 else -1
    return (slideInVertically(tween(420, easing = EaseOut)) { h -> h * dir } + fadeIn(tween(260)))
        .togetherWith(slideOutVertically(tween(300, easing = EaseOut)) { h -> -h * dir } + fadeOut(tween(160)))
}

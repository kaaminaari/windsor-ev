package com.anandu.windsor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.R
import com.anandu.windsor.domain.Tyres
import com.anandu.windsor.store.Reading
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

// The top-view pictures (cartop_*.webp, from Volta) are 896 × 1200; the wheels sit at these fractions.
private const val TOP_ASPECT = 896f / 1200f
private const val WHEEL_L = 0.21f
private const val WHEEL_R = 0.79f
private const val WHEEL_FRONT = 0.22f
private const val WHEEL_REAR = 0.78f

/**
 * The pictures show a black Windsor. This recolours them by brightness: black paint becomes Celadon
 * Blue, glass a lighter blue-grey, chrome stays white. The blue is added in proportion to each
 * pixel's opacity, so the soft see-through shadow round the car stays a dark shadow on paper
 * instead of turning into a blue haze. Nearly invisible pixels (the haze in the frame) are
 * dropped altogether, so no faint box shows round the car.
 */
private val celadonTint: ColorFilter = run {
    val base = floatArrayOf(58f, 86f, 112f) // Celadon Blue paint
    val lum = floatArrayOf(0.30f, 0.59f, 0.11f)
    fun row(c: Float) = lum.map { it * (255f - c) / 255f }.toFloatArray() + floatArrayOf(c / 255f, 0f)
    ColorFilter.colorMatrix(ColorMatrix(row(base[0]) + row(base[1]) + row(base[2]) + floatArrayOf(0f, 0f, 0f, 1.12f, -28f)))
}

/** Tyre pressures beside the wheels of a top-down picture of the car, with open doors, boot and bonnet drawn open. */
@Composable
internal fun TyreCard(r: Reading, open: List<String>, lowPsi: Double, gapPsi: Double, readings: List<Reading>) {
    val psi = Tyres.values(r)
    val low = psi.map { it != null && it < lowPsi }
    val lagging = Tyres.lagging(r, gapPsi)
    val gaps = Tyres.gaps(r)
    val slow = remember(readings.size, readings.lastOrNull()?.timeMs) { Tyres.slowLoss(readings) }
    SectionCard(
        "Tyre pressure", icon = WIcons.Tyre,
        right = {
            when {
                low.any { it } -> StatusChip("Check tyres", Tone.ROSE, Icons.Outlined.Warning)
                lagging.isNotEmpty() -> StatusChip("One tyre lower", Tone.AMBER, Icons.Outlined.Warning)
                slow != null -> StatusChip("One to watch", Tone.AMBER, Icons.Outlined.Warning)
                else -> StatusChip("All normal", Tone.GREEN, Icons.Outlined.Check)
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp)) {
            val h = maxHeight
            val iw = h * TOP_ASPECT
            val left = (maxWidth - iw) / 2
            val layers = buildList {
                add(if (r.lightsOn == true) R.drawable.cartop_lights else R.drawable.cartop_base)
                if ("Driver door" in open) add(R.drawable.cartop_door_fr) // right-hand drive: driver on the right
                if ("Passenger door" in open) add(R.drawable.cartop_door_fl)
                if ("Rear left door" in open) add(R.drawable.cartop_door_rl)
                if ("Rear right door" in open) add(R.drawable.cartop_door_rr)
                if ("Boot" in open) add(R.drawable.cartop_boot)
                if ("Bonnet" in open) add(R.drawable.cartop_bonnet)
            }
            layers.forEach { res ->
                Image(
                    painterResource(res), if (res == layers.first()) "Your Windsor from above" else null,
                    Modifier.offset(x = left).width(iw).height(h), contentScale = ContentScale.Fit, colorFilter = celadonTint,
                )
            }
            val chipW = 66.dp
            @Composable
            fun chip(i: Int, fx: Float, fy: Float, onLeft: Boolean) {
                val wheelX = left + iw * fx
                val x = if (onLeft) (wheelX - 16.dp - chipW).coerceAtLeast(0.dp) else (wheelX + 16.dp).coerceAtMost(maxWidth - chipW)
                val tone = when {
                    low[i] -> Tone.ROSE
                    i in lagging -> Tone.AMBER
                    else -> Tone.SLATE
                }
                Column(
                    Modifier.offset(x, h * fy - 21.dp).width(chipW).clip(RoundedCornerShape(4.dp)).background(Palette.surface).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        Fmt.psi(psi[i]), fontFamily = Fonts.display, fontSize = 22.sp, lineHeight = 24.sp,
                        color = if (tone == Tone.SLATE) Palette.text else tone.fg, style = tabular(),
                    )
                    Text(
                        Tyres.NAMES[i].lowercase() + when {
                            low[i] -> " · low"
                            i in lagging && gaps != null -> " · −%.0f".format(gaps[i])
                            else -> ""
                        },
                        color = if (tone == Tone.SLATE) Palette.muted else tone.fg, fontFamily = Fonts.mono, fontSize = 8.sp, letterSpacing = 0.4.sp, maxLines = 1,
                    )
                }
            }
            chip(0, WHEEL_L, WHEEL_FRONT, onLeft = true)
            chip(1, WHEEL_R, WHEEL_FRONT, onLeft = false)
            chip(2, WHEEL_L, WHEEL_REAR, onLeft = true)
            chip(3, WHEEL_R, WHEEL_REAR, onLeft = false)
        }

        Gap(12.dp)
        val trends = remember(readings.size, readings.lastOrNull()?.timeMs) { Tyres.trends(readings) }
        val worst = trends.maxByOrNull { it.drop }
        Row(
            Modifier.fillMaxWidth().clip(TileShape).background(Palette.surface).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (worst != null) Sparkline(worst.series, falling = worst.drop >= 1, modifier = Modifier.width(84.dp).height(30.dp))
            Column(Modifier.weight(1f)) {
                val since = worst?.let { Instant.ofEpochMilli(it.sinceMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE")) }
                Text(
                    when {
                        worst == null -> "No week of readings yet"
                        worst.drop >= 1 -> "${Tyres.NAMES[worst.index]} down %.0f psi since $since".format(worst.drop)
                        worst.drop <= -1 -> "${Tyres.NAMES[worst.index]} up %.0f psi since $since".format(abs(worst.drop))
                        else -> "All four steady since $since"
                    },
                    color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    when {
                        worst == null -> "Uses the first reading of each day, when the tyres are cold."
                        worst.drop >= 3 -> "Fast for a week. Check it for a puncture."
                        worst.drop >= 1 -> "A slow loss. Top it up and keep an eye on it."
                        else -> "Normal drift with the weather."
                    },
                    color = Palette.muted, fontSize = 12.sp,
                )
            }
        }
        Gap(10.dp)
        Text(
            "Recommended 35–36 psi cold · alert below ${"%.0f".format(lowPsi)} psi, or ${"%.0f".format(gapPsi)} psi under the others",
            color = Palette.faint, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Sparkline(series: List<Double>, falling: Boolean, modifier: Modifier) {
    val color = if (falling) Palette.amber else Palette.green
    Canvas(modifier) {
        if (series.size < 2) return@Canvas
        val lo = series.min() - 0.5
        val hi = series.max() + 0.5
        fun pt(i: Int) = Offset(size.width * i / (series.size - 1), size.height - ((series[i] - lo) / (hi - lo) * size.height).toFloat())
        val path = Path().apply {
            moveTo(pt(0).x, pt(0).y)
            for (i in 1 until series.size) lineTo(pt(i).x, pt(i).y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, 3.dp.toPx(), pt(series.size - 1))
    }
}

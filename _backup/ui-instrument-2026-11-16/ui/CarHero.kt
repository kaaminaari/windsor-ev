package com.anandu.windsor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.anandu.windsor.R
import com.anandu.windsor.domain.ChargeEta
import com.anandu.windsor.store.Reading
import kotlin.math.roundToInt

private fun socColor(soc: Double?, charging: Boolean): List<Color> = when {
    charging -> listOf(Palette.lime, Palette.lime)
    soc == null -> listOf(Palette.faint, Palette.faint)
    soc < 20 -> listOf(Palette.red, Palette.red)
    soc < 40 -> listOf(Palette.amber, Palette.amber)
    else -> listOf(Palette.cyan, Palette.cyan)
}

/**
 * The car on its stage: it glides in once when the screen opens, stands on a pool of aqua light,
 * and the light turns lime and breathes while it charges.
 */
@Composable
fun CarStage(imageUrl: String?, charging: Boolean, modifier: Modifier = Modifier) {
    val reduced = reducedMotion()
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) enter.animateTo(1f, tween(750, easing = FastOutSlowInEasing)) }
    Box(modifier.fillMaxWidth().height(230.dp)) {
        if (charging && !reduced) BreathingFloor() else Floor(if (charging) Palette.lime else Palette.glow, if (charging) 0.30f else 0.16f, Modifier.fillMaxSize())
        // Bigger than its box and nudged right, so the car runs off the edge like a hero shot.
        CarPicture(
            imageUrl,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = 1.22f; scaleY = 1.22f
                translationX = size.width * 0.09f + (1f - enter.value) * size.width * 0.18f
                translationY = -size.height * 0.02f
                alpha = enter.value
            },
        )
    }
}

@Composable
private fun Floor(color: Color, strength: Float, modifier: Modifier) {
    Canvas(modifier) {
        val cy = size.height * 0.9f
        drawOval(
            Brush.radialGradient(listOf(color.copy(alpha = strength), Color.Transparent), center = Offset(size.width * 0.56f, cy), radius = size.width * 0.5f),
            topLeft = Offset(size.width * 0.04f, cy - size.height * 0.1f),
            size = Size(size.width, size.height * 0.2f),
        )
    }
}

/** The charging floor light, fading in and out. Only composed while charging, so nothing animates otherwise. */
@Composable
private fun BreathingFloor() {
    val glow = rememberInfiniteTransition(label = "floor")
        .animateFloat(0.5f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "floorA")
    Floor(Palette.lime, 0.36f, Modifier.fillMaxSize().graphicsLayer { alpha = glow.value })
}

/** Battery %, range, the bar, and what the battery is doing, in one card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryCard(r: Reading, eta: ChargeEta.Eta?, addedKwh: Double?) {
    val charging = r.charging == true
    val plugged = r.pluggedIn == true
    val soc = r.socPct
    GlassCard(padding = 20.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (charging) {
                        Icon(Icons.Rounded.Bolt, null, tint = Palette.lime, modifier = Modifier.size(16.dp))
                        HGap(4.dp)
                    }
                    Text(
                        when { charging -> "CHARGING"; plugged -> "PLUGGED IN"; else -> "BATTERY" },
                        color = if (charging) Palette.lime else Palette.muted, fontFamily = Fonts.display, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp,
                    )
                }
                BigNumber(soc?.let { it.roundToInt().toString() } ?: "—", "%", size = 64.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("RANGE", color = Palette.muted, fontFamily = Fonts.display, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
                BigNumber(r.rangeKm?.let { it.roundToInt().toString() } ?: "—", " km", size = 36.sp)
            }
        }
        Gap(12.dp)
        SocBar(soc, charging)
        Gap(12.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                charging -> {
                    r.chargePowerKw?.let { kw ->
                        StatusChip("%.1f kW %s".format(kw, if (kw > 8 || r.pileSupplier != null) "DC" else "AC"), Tone.CYAN, Icons.Rounded.Bolt)
                    }
                    if (eta != null) {
                        eta.toLimitMin?.let { StatusChip("${eta.limitPct}% by ${clockAt(r.timeMs, it)}", Tone.SLATE, Icons.Rounded.Schedule) }
                        eta.toFullMin?.takeIf { eta.limitPct < 100 || eta.toLimitMin == null }?.let { StatusChip("100% by ${clockAt(r.timeMs, it)}", Tone.SLATE, Icons.Rounded.Schedule) }
                    } else {
                        r.chargeRemainingMin?.let { StatusChip("Done in ${Fmt.duration(it.toLong())}", Tone.SLATE, Icons.Rounded.Schedule) }
                    }
                }
                plugged -> StatusChip(if ((soc ?: 0.0) >= 99.5) "Charge complete" else "Plugged in, not charging", Tone.SLATE, Icons.Rounded.Power)
                r.carOn -> StatusChip("Car is on", Tone.CYAN, Icons.Rounded.DirectionsCar)
                soc != null && soc < 20 -> StatusChip("Charge soon", Tone.ROSE, Icons.Rounded.Warning)
                else -> {}
            }
        }
        // Plain readouts under the gauge, the way a cluster prints its trip lines: no boxes.
        Gap(10.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Readout("${Fmt.kwh(r.energyKwh)} in the battery")
            addedKwh?.takeIf { it >= 0.05 && (plugged || charging) }?.let { Readout("+${Fmt.kwh(it)} added this charge") }
        }
        if (charging && eta != null) {
            Gap(12.dp)
            Text(
                "Times use %.1f kW, the average of the last 30 minutes.".format(eta.kw),
                color = Palette.faint, fontSize = 11.sp,
            )
        }
        if (charging) {
            Gap(14.dp)
            ChargeSweep()
        }
    }
}

@Composable
private fun SocBar(soc: Double?, charging: Boolean) {
    val f by animateFloatAsState(((soc ?: 0.0) / 100).toFloat().coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing), label = "socBar")
    val colors = socColor(soc, charging)
    // A segmented gauge, like the battery bar in the car's own cluster: 20 cells of 5 % each, the
    // last lit cell lit only as far as the charge goes.
    val cells = 20
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val h = size.height
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (cells - 1)) / cells
        val r = CornerRadius(1.5.dp.toPx())
        for (i in 0 until cells) {
            val x = i * (w + gap)
            drawRoundRect(Color(0x17D8F0EC), Offset(x, 0f), Size(w, h), r)
            val lit = (f * cells - i).coerceIn(0f, 1f)
            if (lit > 0f) drawRoundRect(colors.first(), Offset(x, 0f), Size(w * lit, h), r)
        }
    }
}

/** A lime-to-green segment sliding along a track while the car charges. */
@Composable
internal fun ChargeSweep() {
    if (reducedMotion()) return
    val t by rememberInfiniteTransition(label = "sweep")
        .animateFloat(-0.35f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "sweepT")
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        val h = size.height
        drawRoundRect(Color(0x1FFFFFFF), cornerRadius = CornerRadius(h / 2))
        val w = size.width * 0.35f
        val x = size.width * t
        val left = x.coerceAtLeast(0f)
        val right = (x + w).coerceAtMost(size.width)
        if (right > left) {
            drawRoundRect(Palette.lime, Offset(left, 0f), Size(right - left, h), CornerRadius(1.dp.toPx()))
        }
    }
}

/** The picture of the car from MG when we have its address, else the bundled Celadon Blue Windsor. */
@Composable
internal fun CarPicture(url: String?, modifier: Modifier) {
    if (url == null) {
        Image(painterResource(R.drawable.windsor_celadon), "Your Windsor", modifier, contentScale = ContentScale.Fit)
        return
    }
    SubcomposeAsyncImage(
        model = url, contentDescription = "Your car", contentScale = ContentScale.Fit, modifier = modifier,
        loading = { Image(painterResource(R.drawable.windsor_celadon), null, Modifier.fillMaxSize().alpha(0.5f)) },
        error = { Image(painterResource(R.drawable.windsor_celadon), null, Modifier.fillMaxSize()) },
    )
}

/** Clock time [minutes] after [fromMs], e.g. "4:15 pm"; adds the day when it is not today. */
internal fun clockAt(fromMs: Long, minutes: Int): String {
    val zone = java.time.ZoneId.systemDefault()
    val at = java.time.Instant.ofEpochMilli(fromMs + minutes * 60_000L).atZone(zone)
    val today = java.time.LocalDate.now(zone)
    val time = at.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
    return when (at.toLocalDate()) {
        today -> time
        today.plusDays(1) -> "$time tomorrow"
        else -> at.format(java.time.format.DateTimeFormatter.ofPattern("EEE h:mm a"))
    }
}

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
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Warning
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
import com.anandu.windsor.domain.Durations

private fun socColor(soc: Double?, charging: Boolean): List<Color> = when {
    charging -> listOf(Palette.lime, Palette.lime)
    soc == null -> listOf(Palette.faint, Palette.faint)
    soc < 20 -> listOf(Palette.red, Palette.red)
    soc < 40 -> listOf(Palette.amber, Palette.amber)
    else -> listOf(Palette.text, Palette.text)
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
        if (charging && !reduced) BreathingFloor() else Floor(if (charging) Palette.lime else Palette.glow, if (charging) 0.26f else 0.22f, Modifier.fillMaxSize())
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
            topLeft = Offset(size.width * 0.08f, cy - size.height * 0.06f),
            size = Size(size.width * 0.92f, size.height * 0.12f),
        )
    }
}

/** The charging floor light, fading in and out. Only composed while charging, so nothing animates otherwise. */
@Composable
private fun BreathingFloor() {
    val glow = rememberInfiniteTransition(label = "floor")
        .animateFloat(0.5f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "floorA")
    Floor(Palette.lime, 0.30f, Modifier.fillMaxSize().graphicsLayer { alpha = glow.value })
}

/** Battery %, range, the bar, and what the battery is doing, in one card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryCard(r: Reading, eta: ChargeEta.Eta?, addedKwh: Double?, live: com.anandu.windsor.domain.LiveRange? = null) {
    val charging = r.charging == true
    val plugged = r.pluggedIn == true
    val soc = r.socPct
    GlassCard(padding = 20.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (charging) {
                        Icon(Icons.Outlined.Bolt, null, tint = Palette.lime, modifier = Modifier.size(14.dp))
                        HGap(4.dp)
                    }
                    Caption(
                        when { charging -> "Charging"; plugged -> "Plugged in"; else -> "Battery" },
                        color = if (charging) Palette.lime else Palette.text,
                    )
                }
                BigNumber(soc?.let { it.roundToInt().toString() } ?: "—", "%", size = 76.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Caption("Range")
                BigNumber(r.rangeKm?.let { it.roundToInt().toString() } ?: "—", " km", size = 36.sp)
                // The same battery at the rate you actually drive: this (or the last) trip's km/kWh.
                live?.rangeKm?.let { km ->
                    Gap(6.dp)
                    Caption("At ${live.sourceLabel} rate")
                    BigNumber(km.roundToInt().toString(), " km", size = 26.sp)
                }
            }
        }
        Gap(12.dp)
        SocBar(soc, charging)
        Gap(12.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                charging -> {
                    r.chargePowerKw?.let { kw ->
                        StatusChip("%.1f kW %s".format(kw, if (kw > 8 || r.pileSupplier != null) "DC" else "AC"), Tone.CYAN, Icons.Outlined.Bolt)
                    }
                    // Time left in words ("3 hrs and 20 mins to 80%"), counted down from the reading, then the clock time.
                    fun left(min: Int, pct: Int) =
                        "${Durations.words(Durations.remaining(min, r.timeMs))} to $pct% · ${clockAt(r.timeMs, min)}"
                    if (eta != null) {
                        eta.toLimitMin?.let { StatusChip(left(it, eta.limitPct), Tone.SLATE, Icons.Outlined.Schedule) }
                        eta.toFullMin?.takeIf { eta.limitPct < 100 || eta.toLimitMin == null }?.let { StatusChip(left(it, 100), Tone.SLATE, Icons.Outlined.Schedule) }
                    } else {
                        r.chargeRemainingMin?.let { StatusChip("${Durations.words(Durations.remaining(it, r.timeMs))} left", Tone.SLATE, Icons.Outlined.Schedule) }
                    }
                }
                plugged -> StatusChip(if ((soc ?: 0.0) >= 99.5) "Charge complete" else "Plugged in, not charging", Tone.SLATE, Icons.Outlined.Power)
                r.carOn -> StatusChip("Car is on", Tone.CYAN, Icons.Outlined.DirectionsCar)
                soc != null && soc < 20 -> StatusChip("Charge soon", Tone.ROSE, Icons.Outlined.Warning)
                else -> {}
            }
        }
        // Plain readouts under the gauge, the way a cluster prints its trip lines: no boxes.
        Gap(10.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Readout("${Fmt.kwh(r.energyKwh)} in the battery")
            live?.let {
                Readout(
                    "%.1f km/kWh %s".format(it.kmPerKwh, when {
                        it.tripKm != null -> "over ${it.sourceLabel}'s ${Fmt.km(it.tripKm)}"
                        else -> "average, last 7 days"
                    }),
                )
            }
            addedKwh?.takeIf { it >= 0.05 && (plugged || charging) }?.let { Readout("+${Fmt.kwh(it)} added this charge") }
        }
        if (charging && eta != null) {
            Gap(12.dp)
            Text(
                "Times use %.1f kW, the average of the last 30 minutes.".format(eta.kw),
                color = Palette.muted, fontFamily = Fonts.mono, fontSize = 10.sp,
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
    // A printed scale: fifty fine ticks, every tenth one taller, inked up to the charge level, with
    // the quarter marks numbered underneath.
    val ticks = 50
    Column {
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val step = size.width / (ticks - 1)
            val w = 2.dp.toPx()
            for (i in 0 until ticks) {
                val major = i % 5 == 0 || i == ticks - 1
                val th = if (major) size.height else size.height * 0.62f
                val x = (i * step - w / 2).coerceIn(0f, size.width - w)
                val lit = i.toFloat() / (ticks - 1) <= f && f > 0f
                drawRect(if (lit) colors.first() else Palette.text.copy(alpha = 0.14f), Offset(x, size.height - th), Size(w, th))
            }
        }
        Gap(4.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0", "25", "50", "75", "100").forEach { Text(it, color = Palette.faint, fontFamily = Fonts.mono, fontSize = 9.sp) }
        }
    }
}

/** A lime-to-green segment sliding along a track while the car charges. */
@Composable
internal fun ChargeSweep() {
    if (reducedMotion()) return
    val t by rememberInfiniteTransition(label = "sweep")
        .animateFloat(-0.35f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "sweepT")
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        val h = size.height
        drawRect(Palette.hairline)
        val w = size.width * 0.35f
        val x = size.width * t
        val left = x.coerceAtLeast(0f)
        val right = (x + w).coerceAtMost(size.width)
        if (right > left) {
            drawRect(Palette.lime, Offset(left, 0f), Size(right - left, h))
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

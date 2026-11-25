package com.anandu.windsor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.anandu.windsor.R
import com.anandu.windsor.domain.ChargeEta
import com.anandu.windsor.store.Reading
import kotlin.math.roundToInt
import com.anandu.windsor.domain.Durations

private fun socColor(soc: Double?, charging: Boolean): Color = when {
    charging -> Palette.lime
    soc == null -> Palette.faint
    soc < 20 -> Palette.red
    soc < 40 -> Palette.amber
    else -> Palette.cyan
}

@Composable
fun CarStage(
    imageUrl: String?,
    charging: Boolean,
    modifier: Modifier = Modifier,
    status: (@Composable () -> Unit)? = null,
) {
    val reduced = reducedMotion()
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) enter.snapTo(1f) else enter.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
    val accent = if (charging) Palette.lime else Palette.cyan
    Box(modifier.fillMaxWidth().clip(CardShape).border(1.dp, Palette.hairline, CardShape)) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(Brush.verticalGradient(listOf(Palette.surfaceHigh, Palette.night)))
            val centre = Offset(size.width / 2f, size.height * 0.77f)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.20f), Color.Transparent), centre, size.width * 0.58f), center = centre, radius = size.width * 0.58f)
            repeat(3) { index ->
                val width = size.width * (0.55f + index * 0.22f)
                val height = size.height * (0.17f + index * 0.055f)
                drawOval(
                    color = accent.copy(alpha = 0.20f - index * 0.048f),
                    topLeft = Offset((size.width - width) / 2f, centre.y - height / 2f),
                    size = Size(width, height),
                    style = Stroke(1.dp.toPx()),
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            if (status != null) {
                status()
                Gap(6.dp)
            }
            CarPicture(
                imageUrl,
                Modifier.fillMaxWidth().height(if (status == null) 172.dp else 145.dp)
                    .padding(horizontal = 6.dp)
                    .graphicsLayer {
                        translationY = (1f - enter.value) * 12.dp.toPx()
                        alpha = enter.value
                    },
            )
        }
    }
}

/** Battery %, range, the bar, and what the battery is doing, in one card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatteryCard(r: Reading, eta: ChargeEta.Eta?, addedKwh: Double?, live: com.anandu.windsor.domain.LiveRange? = null, showMeter: Boolean = true) {
    val charging = r.charging == true
    val plugged = r.pluggedIn == true
    val soc = r.socPct
    GlassCard(padding = 16.dp) {
        if (showMeter) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stack = maxWidth < 254.dp || LocalDensity.current.fontScale > 1.3f
                FlowRow(
                    Modifier.fillMaxWidth(), maxItemsInEachRow = if (stack) 1 else 2,
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Caption("Battery level")
                        BigNumber(soc?.let { it.roundToInt().toString() } ?: "—", "%", size = 56.sp, color = socColor(soc, charging))
                    }
                    Column(Modifier.weight(1f)) {
                        Caption("Estimated range")
                        BigNumber(r.rangeKm?.let { it.roundToInt().toString() } ?: "—", "km", size = 50.sp)
                    }
                }
            }
            Gap(12.dp)
            SocBar(soc, charging)
            Gap(12.dp)
        }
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
        Gap(10.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Readout("${Fmt.kwh(r.energyKwh)} in the battery")
            live?.let {
                it.rangeKm?.let { km -> Readout("${km.roundToInt()} km at ${it.sourceLabel} rate") }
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
    val f by animateFloatAsState(
        ((soc ?: 0.0) / 100).toFloat().coerceIn(0f, 1f),
        if (reducedMotion()) snap() else tween(600, easing = FastOutSlowInEasing), label = "socBar",
    )
    val color = socColor(soc, charging)
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val segments = 12
        val gap = minOf(3.dp.toPx(), size.width / (segments * 2))
        val width = (size.width - gap * (segments - 1)) / segments
        val corner = CornerRadius(3.dp.toPx())
        repeat(segments) { index ->
            val left = Offset(index * (width + gap), 0f)
            val fill = (f * segments - index).coerceIn(0f, 1f)
            drawRoundRect(Palette.surfaceHigh, left, Size(width, size.height), corner)
            if (fill > 0f) drawRoundRect(color, left, Size(width * fill, size.height), corner)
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

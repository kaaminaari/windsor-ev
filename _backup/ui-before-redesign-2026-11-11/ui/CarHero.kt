package com.anandu.windsor.ui

import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AirlineSeatReclineNormal
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.anandu.windsor.R
import com.anandu.windsor.mg.Capabilities
import com.anandu.windsor.store.Reading
import com.anandu.windsor.work.Command

private fun socColor(soc: Double?, charging: Boolean): List<Color> = when {
    charging -> listOf(Palette.lime, Palette.green)
    soc == null -> listOf(Palette.faint, Palette.faint)
    soc < 20 -> listOf(Color(0xFFF43F5E), Color(0xFFFB923C))
    soc < 40 -> listOf(Color(0xFFF59E0B), Color(0xFFFACC15))
    else -> listOf(Palette.cyanDeep, Palette.cyan)
}

/**
 * The top of the Car screen in the light "showroom" style: the car large and bleeding past the
 * right edge over a soft floor shadow, a frosted status pill overlapping its wheels (battery,
 * range, connection, and a round refresh button), then an Overview card with the big numbers and
 * outlined chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CarHero(
    r: Reading,
    imageUrl: String?,
    connection: Connection,
    todayKm: Double?,
    addedKwh: Double?,
    busy: Boolean = false,
    updated: String = "",
    onRefresh: () -> Unit = {},
    eta: com.anandu.windsor.domain.ChargeEta.Eta? = null,
) {
    val charging = r.charging == true
    val plugged = r.pluggedIn == true
    val soc = r.socPct
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(220.dp)) {
            // On black a shadow can't show, so the car stands on a faint pool of accent light instead.
            Canvas(Modifier.fillMaxSize()) {
                val cy = size.height * 0.9f
                drawOval(
                    Brush.radialGradient(listOf(Palette.glow.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.56f, cy), radius = size.width * 0.5f),
                    topLeft = Offset(size.width * 0.06f, cy - size.height * 0.08f),
                    size = Size(size.width * 1.0f, size.height * 0.16f),
                )
                if (charging) {
                    drawOval(
                        Brush.radialGradient(listOf(Palette.lime.copy(alpha = 0.30f), Color.Transparent), center = Offset(size.width * 0.56f, cy), radius = size.width * 0.45f),
                        topLeft = Offset(size.width * 0.1f, cy - size.height * 0.1f),
                        size = Size(size.width * 0.92f, size.height * 0.2f),
                    )
                }
            }
            // Bigger than the column and nudged right, so the car runs off the edge like a hero shot.
            CarPicture(
                imageUrl,
                Modifier.fillMaxSize().graphicsLayer { scaleX = 1.22f; scaleY = 1.22f; translationX = size.width * 0.09f; translationY = -size.height * 0.02f },
            )
        }

        // Frosted status pill, overlapping the bottom of the car.
        Row(
            Modifier.fillMaxWidth().offset(y = (-14).dp)
                .clip(RoundedCornerShape(50)).background(Palette.surface.copy(alpha = 0.92f))
                .border(1.dp, Palette.hairline, RoundedCornerShape(50))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (charging) Icons.Filled.Bolt else Icons.Filled.DirectionsCar, null, tint = if (charging) Palette.lime else Palette.cyan, modifier = Modifier.size(18.dp))
            HGap(10.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull(soc?.let { "${it.toInt()}%" }, r.rangeKm?.let { "%.0f km".format(it) }).joinToString("  ·  "),
                    color = Palette.text, fontFamily = Fonts.display, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(connection.color))
                    HGap(6.dp)
                    Text("${connection.label} · $updated", color = Palette.muted, fontSize = 11.sp, maxLines = 1)
                }
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Palette.cyan)
                    .clickable(enabled = !busy, role = Role.Button, onClickLabel = "Refresh from car", onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Palette.ink, strokeWidth = 2.dp)
                else Icon(Icons.Filled.Refresh, "Refresh from car", tint = Palette.ink, modifier = Modifier.size(20.dp))
            }
        }

        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Overview", color = Palette.text, fontFamily = Fonts.display, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("Battery, range and cabin", color = Palette.muted, fontSize = 12.sp)
            }
            when (r.locked) {
                true -> StatusChip("Locked", Tone.GREEN, Icons.Filled.Lock)
                false -> StatusChip("Unlocked", Tone.AMBER, Icons.Filled.LockOpen)
                null -> {}
            }
        }
        Gap(12.dp)
        GlassCard(padding = 20.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(if (charging) "Charging" else "Battery", color = if (charging) Palette.green else Palette.muted, fontSize = 13.sp)
                    BigNumber(soc?.let { "${it.toInt()}" } ?: "—", "%", size = 52.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Range", color = Palette.muted, fontSize = 13.sp)
                    BigNumber(r.rangeKm?.let { "%.0f".format(it) } ?: "—", " km", size = 34.sp)
                }
            }
            Gap(10.dp)
            SocBar(soc, charging)
            Gap(16.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    charging -> {
                        r.chargePowerKw?.let { kw ->
                            StatusChip("%.1f kW %s".format(kw, if (kw > 8 || r.pileSupplier != null) "DC" else "AC"), Tone.CYAN, Icons.Filled.Bolt)
                        }
                        if (eta != null) {
                            eta.toLimitMin?.let { StatusChip("${eta.limitPct}% by ${clockAt(r.timeMs, it)}", Tone.SLATE, Icons.Filled.Schedule) }
                            eta.toFullMin?.takeIf { eta.limitPct < 100 || eta.toLimitMin == null }?.let { StatusChip("100% by ${clockAt(r.timeMs, it)}", Tone.SLATE, Icons.Filled.Schedule) }
                        } else {
                            r.chargeRemainingMin?.let { StatusChip("Done in ${Fmt.duration(it.toLong())}", Tone.SLATE, Icons.Filled.Schedule) }
                        }
                    }
                    plugged -> StatusChip(if ((soc ?: 0.0) >= 99.5) "Charge complete" else "Plugged in", Tone.SLATE, Icons.Filled.ElectricalServices)
                    r.carOn -> StatusChip("Car on", Tone.CYAN, Icons.Filled.DirectionsCar)
                    soc != null && soc < 20 -> StatusChip("Charge soon", Tone.ROSE, Icons.Filled.Warning)
                    else -> StatusChip("Ready to drive", Tone.GREEN, Icons.Outlined.VerifiedUser)
                }
                if (r.climateOn == true) StatusChip("AC on", Tone.CYAN, Icons.Filled.AcUnit)
                StatusChip(Fmt.kwh(r.energyKwh), Tone.SLATE, Icons.Filled.Bolt)
                if (plugged || charging) StatusChip("+${Fmt.kwh(addedKwh ?: 0.0)}", Tone.SLATE, Icons.Filled.ElectricalServices)
                else StatusChip("${Fmt.km(todayKm ?: 0.0)} today", Tone.SLATE, Icons.Filled.DirectionsCar)
                StatusChip("${r.interiorTemp?.let { "$it°" } ?: "—"} in · ${r.exteriorTemp?.let { "$it°" } ?: "—"} out", Tone.SLATE, Icons.Outlined.Air)
            }
            if (charging && eta != null) {
                Gap(10.dp)
                Text(
                    "At %.1f kW (last 30 min average)".format(eta.kw) +
                        (r.chargeRemainingMin?.let { " · the car's own estimate says ${Fmt.duration(it.toLong())}, which usually runs fast" } ?: ""),
                    color = Palette.faint, fontSize = 11.sp,
                )
            }
            if (charging) {
                Gap(14.dp)
                ChargeSweep()
            }
        }
    }
}

@Composable
private fun SocBar(soc: Double?, charging: Boolean) {
    val f by animateFloatAsState(((soc ?: 0.0) / 100).toFloat().coerceIn(0f, 1f), tween(900), label = "socBar")
    val colors = socColor(soc, charging)
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val h = size.height
        drawRoundRect(Color(0x1FFFFFFF), cornerRadius = CornerRadius(h / 2))
        if (f > 0f) {
            drawRoundRect(
                Brush.horizontalGradient(colors, endX = size.width), size = Size(size.width * f, h), cornerRadius = CornerRadius(h / 2),
            )
        }
        // Quarter ticks.
        listOf(0.25f, 0.5f, 0.75f).forEach { t ->
            drawLine(Palette.background.copy(alpha = 0.6f), Offset(size.width * t, 0f), Offset(size.width * t, h), 2.dp.toPx())
        }
    }
}

/** MG's picture of the car when we have its address, else the drawn Windsor. */
@Composable
private fun CarPicture(url: String?, modifier: Modifier) {
    if (url == null) {
        // MG India's own Celadon Blue Windsor cut-out (mgmotor.co.in), bundled so it shows offline.
        Image(painterResource(R.drawable.windsor_celadon), "Your Windsor", modifier, contentScale = ContentScale.Fit)
        return
    }
    SubcomposeAsyncImage(
        model = url,
        contentDescription = "Your car",
        contentScale = ContentScale.Fit,
        modifier = modifier,
        loading = { Image(painterResource(R.drawable.windsor_celadon), null, Modifier.fillMaxSize().alpha(0.5f)) },
        error = { Image(painterResource(R.drawable.windsor_celadon), null, Modifier.fillMaxSize()) },
    )
}

/**
 * A side view of a Windsor-shaped crossover in Caledon Blue: short bonnet, long flat roof,
 * big wheels, full-width light bars. Design units are 400 × 170.
 */
@Composable
fun CarSilhouette(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = minOf(size.width / 400f, size.height / 170f)
        val ox = (size.width - 400f * s) / 2
        val oy = (size.height - 170f * s) / 2
        fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
        fun Path.m(x: Float, y: Float) = moveTo(p(x, y).x, p(x, y).y)
        fun Path.l(x: Float, y: Float) = lineTo(p(x, y).x, p(x, y).y)
        fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticTo(p(cx, cy).x, p(cx, cy).y, p(x, y).x, p(x, y).y)

        // Ground shadow.
        drawOval(Color.Black.copy(alpha = 0.55f), p(40f, 148f), Size(330f * s, 16f * s))

        val body = Path().apply {
            m(30f, 128f)
            q(18f, 126f, 18f, 110f)
            q(18f, 92f, 30f, 86f)
            q(52f, 74f, 104f, 68f)
            q(130f, 40f, 168f, 26f)
            q(178f, 22f, 196f, 21f)
            l(330f, 20f)
            q(356f, 21f, 366f, 34f)
            q(380f, 56f, 384f, 80f)
            q(388f, 104f, 382f, 122f)
            q(380f, 128f, 370f, 128f)
            l(340f, 128f)
            q(338f, 90f, 308f, 90f)
            q(278f, 90f, 276f, 128f)
            l(128f, 128f)
            q(126f, 90f, 96f, 90f)
            q(66f, 90f, 64f, 128f)
            close()
        }
        drawPath(body, Brush.verticalGradient(listOf(Color(0xFF3B7DB0), Color(0xFF214E78), Color(0xFF13304D)), startY = p(0f, 20f).y, endY = p(0f, 130f).y))
        // Lower cladding.
        val cladding = Path().apply {
            m(22f, 112f); q(20f, 128f, 30f, 128f); l(64f, 128f); q(64f, 112f, 70f, 106f); l(20f, 108f); close()
        }
        drawPath(cladding, Color(0xFF0F1A28))
        drawLine(Color(0xFF0F1A28), p(128f, 124f), p(276f, 124f), 8f * s)
        // Shoulder highlight.
        drawLine(Color.White.copy(alpha = 0.18f), p(108f, 74f), p(370f, 70f), 1.6f * s, cap = StrokeCap.Round)

        // Glasshouse.
        val glass = Path().apply {
            m(116f, 66f); q(140f, 40f, 172f, 30f); l(328f, 28f); q(350f, 30f, 358f, 42f); q(364f, 54f, 366f, 64f); close()
        }
        drawPath(glass, Brush.verticalGradient(listOf(Color(0xFF1C2A3C), Color(0xFF070B12)), startY = p(0f, 28f).y, endY = p(0f, 66f).y))
        drawPath(glass, Color.White.copy(alpha = 0.10f), style = Stroke(1f * s))
        // Pillars.
        listOf(196f, 268f).forEach { x -> drawLine(Color(0xFF16324F), p(x, 29f), p(x + 2f, 66f), 6f * s) }
        // Reflection streak.
        drawLine(Color.White.copy(alpha = 0.12f), p(150f, 58f), p(186f, 34f), 3f * s, cap = StrokeCap.Round)

        // Light bars.
        drawLine(Color(0xFFE0F7FF), p(24f, 88f), p(78f, 80f), 2.4f * s, cap = StrokeCap.Round)
        drawLine(Palette.cyan.copy(alpha = 0.5f), p(24f, 90f), p(78f, 82f), 5f * s, cap = StrokeCap.Round)
        drawLine(Color(0xFFFF3B4E), p(370f, 74f), p(386f, 76f), 3f * s, cap = StrokeCap.Round)
        // Door handles.
        listOf(214f, 288f).forEach { x -> drawLine(Color.White.copy(alpha = 0.35f), p(x, 82f), p(x + 16f, 82f), 2.2f * s, cap = StrokeCap.Round) }

        wheel(p(96f, 128f), 27f * s)
        wheel(p(308f, 128f), 27f * s)
    }
}

private fun DrawScope.wheel(c: Offset, r: Float) {
    drawCircle(Color(0xFF05080D), r, c)
    drawCircle(Brush.radialGradient(listOf(Color(0xFF3F3F46), Color(0xFF475569)), c, r * 0.72f), r * 0.68f, c)
    // Aero spokes.
    repeat(5) { i ->
        val a = Math.toRadians(i * 72.0 - 90)
        drawLine(Color(0xFF1E293B), c, Offset(c.x + (r * 0.62f * Math.cos(a)).toFloat(), c.y + (r * 0.62f * Math.sin(a)).toFloat()), r * 0.16f, cap = StrokeCap.Round)
    }
    drawCircle(Color(0xFF0F172A), r * 0.16f, c)
    drawCircle(Color.White.copy(alpha = 0.10f), r, c, style = Stroke(r * 0.06f))
}


/** Clock time [minutes] after [fromMs], e.g. "4:15 pm"; adds the day when it isn't today. */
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

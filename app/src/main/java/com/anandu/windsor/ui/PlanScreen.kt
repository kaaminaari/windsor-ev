package com.anandu.windsor.ui

import androidx.compose.material.icons.outlined.EvStation
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anandu.windsor.plan.PlanState
import com.anandu.windsor.plan.PlanViewModel
import com.anandu.windsor.plan.RouteOption
import com.anandu.windsor.plan.Stop

/**
 * Trip planner: pick a destination, compare Google's routes (time with traffic, climbing, the
 * longest stretch with no fast charger, battery on arrival), then see the battery along the road
 * with the hills, each charging stop with a backup and somewhere to eat, and hand it to Google Maps.
 */
@Composable
fun PlanBody(onOpenSettings: () -> Unit, pvm: PlanViewModel = viewModel()) {
    val key by pvm.mapsKey.collectAsState()
    val st by pvm.state.collectAsState()
    val context = LocalContext.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val ocm by pvm.ocmKey.collectAsState()
        val mapInk = Color(0xFF163668)
        Column(Modifier.fillMaxWidth().clip(CardShape).background(Color(0xFFE0ECFA)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Navigation, null, tint = mapInk, modifier = Modifier.size(18.dp))
                Text("From your car", color = mapInk, fontWeight = FontWeight.SemiBold)
            }
            Gap(12.dp)
            OutlinedTextField(
                value = st.query,
                onValueChange = pvm::type,
                label = { Text("Destination") },
                placeholder = { Text("Search for a place") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = mapInk) },
                trailingIcon = { if (st.query.isNotEmpty()) IconButton(onClick = pvm::clear) { Icon(Icons.Outlined.Close, "Clear", tint = mapInk) } },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    focusedTextColor = mapInk, unfocusedTextColor = mapInk,
                    focusedLabelColor = mapInk, unfocusedLabelColor = mapInk,
                    focusedPlaceholderColor = mapInk, unfocusedPlaceholderColor = mapInk,
                    focusedBorderColor = Color(0xFF2454CB), unfocusedBorderColor = Color(0xFF809ABA),
                    cursorColor = mapInk,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (st.suggestions.isNotEmpty()) {
            GlassCard(padding = 6.dp) {
                st.suggestions.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { pvm.choose(s) }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Place, null, tint = Palette.cyan, modifier = Modifier.size(18.dp))
                        HGap(10.dp)
                        Column {
                            Text(s.title, color = Palette.text, fontWeight = FontWeight.Medium)
                            s.subtitle?.let { Text(it, color = Palette.muted, fontSize = 12.sp, maxLines = 1) }
                        }
                    }
                }
            }
        }

        st.working?.let { w ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Palette.cyan, strokeWidth = 2.dp)
                    HGap(12.dp)
                    Text(w, color = Palette.text)
                }
            }
        }
        st.error?.let { WarningRow(it, Icons.Outlined.Warning, Tone.ROSE) }

        if (key == null && ocm == null) {
            androidx.compose.material3.TextButton(onClick = onOpenSettings) {
                Text("Improve charger coverage in Settings", color = Palette.blue)
            }
        }
        if (st.options.isEmpty()) {
            if (st.working == null && st.destination == null) {
                Muted("Plans start from where the car is now, with its current battery %. Efficiency comes from your own driving over the last 30 days.")
            }
            return@Column
        }

        // ---------------------------------------------------------- routes
        val option = st.options.getOrNull(st.selected) ?: return@Column
        AtlasTrace(option, st.destination?.name ?: "Selected route")
        SectionHeader("Routes", "Starting at ${Fmt.pct(st.startPct)} · tap one to see it")
        st.options.forEachIndexed { i, o -> RouteCard(o, selected = i == st.selected, fastest = i == 0) { pvm.select(i) } }

        SectionCard("Battery along the way", icon = Icons.Outlined.Terrain) {
            SocChart(option, st.vehicle.usableKwh)
            Gap(8.dp)
            Muted(
                "The line is your battery %; the shading is the road's height. " +
                    "Climbs ${"%.0f".format(option.plan.climbM)} m in all" +
                    (if (option.plan.terrainPct >= 1) ", costing about ${"%.0f".format(option.plan.terrainPct)}% of battery." else ", which barely costs anything."),
            )
        }

        SectionCard("Your stops", icon = Icons.Outlined.EvStation) {
            Timeline(st, option)
        }

        Button(shape = ButtonShape, 
            onClick = { pvm.navigationUri()?.let { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, it)) } },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2454CB), contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Icon(Icons.Outlined.Navigation, null)
            HGap(8.dp)
            Text(if (option.plan.stops.isEmpty()) "Start in Google Maps" else "Start in Google Maps with ${option.plan.stops.size} stop${if (option.plan.stops.size == 1) "" else "s"}", fontWeight = FontWeight.SemiBold)
        }
        Muted(
            if (key != null) "Estimates use your car's measured efficiency and today's traffic. Charger status comes from Google and can be out of date, so each stop has a backup."
            else "Map data © OpenStreetMap contributors" + (if (ocm != null) " and Open Charge Map" else "") + ". There's no live traffic, so drive times are padded by about a third for Indian roads. Charger lists are community-made and can be out of date, so each stop has a backup.",
        )
        Gap(8.dp)
    }
}

@Composable
private fun RouteCard(o: RouteOption, selected: Boolean, fastest: Boolean, onClick: () -> Unit) {
    val p = o.plan
    val r = o.route
    val interaction = remember { MutableInteractionSource() }
    val delayMin = r.normalS?.let { ((r.durationS - it) / 60).toLong() }?.takeIf { it >= 5 }
    Column(
        Modifier.fillMaxWidth().pressScale(interaction).clip(CardShape)
            .background(if (selected) Palette.blue.copy(alpha = 0.10f) else Palette.surface)
            .border(1.dp, if (selected) Palette.blue.copy(alpha = 0.6f) else Palette.hairline, CardShape)
            .clickable(interaction, androidx.compose.material3.ripple(), onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.name?.let { "via $it" } ?: "Route", color = Palette.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1)
                Text(
                    listOfNotNull(Fmt.km(r.distanceM / 1000), "drive ${Fmt.duration((r.durationS / 60).toLong())}", if (r.tolls) "tolls" else "no tolls").joinToString(" · "),
                    color = Palette.muted, fontSize = 12.sp,
                )
            }
            when {
                !p.ok -> StatusChip("Not enough chargers", Tone.ROSE, Icons.Outlined.Warning)
                fastest -> StatusChip("Fastest", Tone.CYAN)
                else -> {}
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Arrive", if (p.ok) Fmt.pct(p.arrivePct) else "—", Modifier.weight(1f), if (p.arrivePct >= 20) Palette.green else Palette.amber)
            Stat("Charging", if (p.stops.isEmpty()) "None" else "${p.stops.size} · ${Fmt.duration(p.chargeMin.toLong())}", Modifier.weight(1.3f))
            Stat("Climb", "${"%.0f".format(p.climbM)} m", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            o.chargerError?.let { Text(it, color = Palette.amber, fontSize = 12.sp) }
            Text(
                "Longest stretch with no fast charger: ${Fmt.km(p.longestGapM / 1000)}" + (delayMin?.let { " · traffic +${Fmt.duration(it)}" } ?: ""),
                color = if (p.longestGapM > 150_000) Palette.amber else Palette.faint, fontSize = 12.sp,
            )
        }
    }
}

/** Battery % (line) over the road's height (shading), with dots where you charge. */
@Composable
private fun SocChart(o: RouteOption, usableKwh: Double) {
    val trace = o.plan.trace
    val profile = o.profile
    val total = o.plan.distanceM
    val lo = profile.minOf { it.elevationM }
    val hi = profile.maxOf { it.elevationM }.coerceAtLeast(lo + 50)
    Column {
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            fun x(d: Double) = (d / total * size.width).toFloat()
            fun yPct(p: Double) = (size.height * (1 - p.coerceIn(0.0, 100.0) / 100)).toFloat()
            fun yEl(e: Double) = (size.height * (1 - (e - lo) / (hi - lo) * 0.55)).toFloat()
            // Height of the road.
            val hill = Path().apply {
                moveTo(0f, size.height)
                profile.forEach { lineTo(x(it.distanceM), yEl(it.elevationM)) }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(hill, Brush.verticalGradient(listOf(Palette.faint.copy(alpha = 0.35f), Palette.faint.copy(alpha = 0.05f))))
            // Guide lines at 20 / 50 / 80 %.
            listOf(20.0, 50.0, 80.0).forEach { g ->
                drawLine(Palette.text.copy(alpha = 0.12f), Offset(0f, yPct(g)), Offset(size.width, yPct(g)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            }
            // Battery.
            if (trace.size >= 2) {
                val line = Path().apply {
                    moveTo(x(trace[0].distanceM), yPct(trace[0].pct))
                    trace.drop(1).forEach { lineTo(x(it.distanceM), yPct(it.pct)) }
                }
                drawPath(line, Palette.cyan, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
            o.plan.stops.forEach { s ->
                drawCircle(Palette.lime, 6.dp.toPx(), Offset(x(s.charger.alongM), yPct(s.arrivePct)))
                drawCircle(Palette.ink, 2.5.dp.toPx(), Offset(x(s.charger.alongM), yPct(s.arrivePct)))
            }
            o.plan.strandedAtM?.let { drawCircle(Palette.red, 6.dp.toPx(), Offset(x(it), yPct(10.0))) }
        }
        Row(Modifier.fillMaxWidth()) {
            Text("0 km", color = Palette.faint, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("${"%.0f".format(hi)} m high", color = Palette.faint, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(Fmt.km(total / 1000), color = Palette.faint, fontSize = 11.sp)
        }
    }
}

@Composable
private fun Timeline(st: PlanState, o: RouteOption) {
    val p = o.plan
    var chargedMin = 0.0
    fun at(alongM: Double): Long = st.departMs + ((o.route.durationS * alongM / o.route.distanceM) + chargedMin * 60).toLong() * 1000
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TimelineRow(Palette.cyan, "Leave now", "${Fmt.pct(st.startPct)} battery", clock(st.departMs))
        p.stops.forEachIndexed { i, s ->
            val arrive = at(s.charger.alongM)
            StopRow(i + 1, s, arrive, st.food[s.charger.id]?.places)
            chargedMin += s.chargeMin
        }
        if (p.ok) {
            TimelineRow(Palette.green, st.destination?.name ?: "Destination", "Arrive with ${Fmt.pct(p.arrivePct)}", clock(at(p.distanceM)), icon = Icons.Outlined.Flag)
        } else {
            TimelineRow(
                Palette.red, "Can't make it on these chargers",
                "The battery would drop below 10% around ${Fmt.km((p.strandedAtM ?: 0.0) / 1000)} with no fast charger in reach. Try another route or charge more before leaving.",
                null, icon = Icons.Outlined.Warning,
            )
        }
    }
}

@Composable
private fun StopRow(n: Int, s: Stop, arriveMs: Long, food: List<com.anandu.windsor.plan.FoodPlace>?) {
    val c = s.charger
    Row {
        Box(Modifier.size(26.dp).clip(CircleShape).background(Palette.lime), contentAlignment = Alignment.Center) {
            Text("$n", color = Palette.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        HGap(12.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row {
                Text(c.name, color = Palette.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2)
                Text(clock(arriveMs), color = Palette.muted, fontSize = 12.sp)
            }
            Text(
                listOfNotNull(
                    "${Fmt.km(c.alongM / 1000)} in",
                    if (c.maxKw > 0) "${"%.0f".format(c.maxKw)} kW" else "power not listed",
                    c.plugs?.let { plugs -> c.free?.let { "$it of $plugs free" } ?: "$plugs plugs" },
                    if (c.open24h == true) "24 h" else null,
                    c.offRouteM.takeIf { it > 300 }?.let { "${Fmt.km(it / 1000)} off route" },
                ).joinToString(" · "),
                color = Palette.muted, fontSize = 12.sp,
            )
            Text(
                "Arrive ${Fmt.pct(s.arrivePct)} → charge to ${Fmt.pct(s.departPct)} · about ${Fmt.duration(s.chargeMin.toLong().coerceAtLeast(1))}",
                color = Palette.lime, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            )
            s.backup?.let { b ->
                Text("Backup: ${b.name} (${Fmt.km(kotlin.math.abs(b.alongM - c.alongM) / 1000)} ${if (b.alongM < c.alongM) "before" else "after"})", color = Palette.faint, fontSize = 12.sp)
            }
            val open = food?.filter { it.openAtArrival != false }.orEmpty()
            if (open.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Restaurant, null, tint = Palette.amber, modifier = Modifier.size(14.dp))
                    HGap(6.dp)
                    Text(
                        open.take(2).joinToString(" · ") { f -> f.name + (f.rating?.let { " ★%.1f".format(it) } ?: "") } + " (open then)",
                        color = Palette.amber, fontSize = 12.sp, maxLines = 2,
                    )
                }
            } else if (food != null) {
                Text("Nothing to eat open nearby when you arrive", color = Palette.faint, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TimelineRow(color: Color, title: String, sub: String, time: String?, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Row {
        Box(Modifier.size(26.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(15.dp))
            else Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        }
        HGap(12.dp)
        Column(Modifier.weight(1f)) {
            Row {
                Text(title, color = Palette.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                time?.let { Text(it, color = Palette.muted, fontSize = 12.sp) }
            }
            Text(sub, color = Palette.muted, fontSize = 12.sp)
        }
    }
}

private fun clock(ms: Long): String = clockAt(ms, 0)

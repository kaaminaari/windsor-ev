package com.anandu.windsor.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.store.Reading
import com.anandu.windsor.domain.Geo
import com.anandu.windsor.domain.Stats
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Shield
import com.anandu.windsor.work.Command
import kotlinx.coroutines.delay
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(vm: AppViewModel, onOpenSettings: () -> Unit) {
    val account by vm.account.collectAsState()
    val latest by vm.latest.collectAsState()
    val busy by vm.busy.collectAsState()
    val days by vm.days.collectAsState()
    val caps by vm.capabilities.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val carImage by vm.carImage.collectAsState()
    val readings by vm.readings.collectAsState()
    val busyNow = busy
    val activity = LocalContext.current as androidx.fragment.app.FragmentActivity
    fun fix(cmd: Command) = com.anandu.windsor.security.Biometric.authenticate(
        activity, "Confirm it's you", cmd.label, onFail = { if (it != "Cancelled") vm.say(it) },
    ) { vm.run(cmd) }
    // Re-read the clock every 30 s so "updated 5 min ago" stays true.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }

    val r = latest
    val today = days.firstOrNull { it.date == LocalDate.now() }
    val lastError = vm.lastError
    val connection = when {
        busy != null -> Connection.SYNCING
        lastError != null -> Connection.OFFLINE
        r == null -> Connection.SYNCING
        else -> Connection.CONNECTED
    }
    val stamp = tick.let { Fmt.ago(r?.timeMs) }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ------------------------------------------------------------ header
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Monogram mark.
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(Palette.cyan), contentAlignment = Alignment.Center) {
                    Text("W", color = Palette.ink, fontFamily = Fonts.display, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                IconBox(Icons.Filled.AccountCircle, "Profile and settings", onOpenSettings)
            }
            Column {
                Text(
                    listOfNotNull("MG WINDSOR", account?.colorName?.replace("Caledon", "Celadon")?.uppercase()).joinToString("  ·  "),
                    color = Palette.muted, fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Medium,
                )
                Text(
                    headline(r),
                    color = Palette.text, fontFamily = Fonts.display, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp,
                )
            }
            if (r == null) {
                ConnectionPill(connection)
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.anandu.windsor.R.drawable.windsor_celadon), null, Modifier.fillMaxWidth().height(220.dp))
                GlassCard {
                    Muted(
                        if (busy != null) "Asking your car for its first reading. This can take up to 30 seconds…"
                        else "No reading yet. Tap refresh. If it keeps failing, the car may be out of mobile network." +
                            (lastError?.let { "\n\nLast error: $it" } ?: ""),
                    )
                }
                return@Column
            }

            val open = r.openItems.split(',').map { it.trim() }.filter { it.isNotBlank() }
            val openSession = sessions.firstOrNull { it.endMs == null }

            AttentionBanner(r, open, enabled = busyNow == null && account?.pinHash != null, windows = caps.windowParamIds.isNotEmpty(), onFix = ::fix)

            CarHero(
                r, carImage, connection, today?.km, openSession?.energyAddedKwh,
                busy = busy != null, updated = busy ?: stamp, onRefresh = { vm.refresh(force = true) },
                eta = remember(r, readings.size, prefs.targetSocPct) {
                    com.anandu.windsor.domain.ChargeEta.estimate(r, readings.takeLast(40), Stats.latestCapacity(readings), prefs.targetSocPct)
                },
            )

            Box(Modifier.appear(1)) { LiveCard(r) }

            Box(Modifier.appear(2)) { TyreCard(r, open, prefs.tyreLowPsi, prefs.tyreGapPsi, readings) }

            Box(Modifier.appear(3)) { DiagnosticsCard(r, open, prefs.tyreLowPsi, prefs.auxLowVolts) }

            Box(Modifier.appear(4)) { AuxCard(r.auxVoltage) }

            Box(Modifier.appear(5)) { LocationCard(r) }

            if (lastError != null && busy == null) Muted("Last refresh problem: $lastError")
            Gap(8.dp)
        }
    }
}

// ---------------------------------------------------------------------------- efficiency

/**
 * km per kWh for today, the last 7 and 30 days, and all history, from odometer and pack-energy
 * deltas between readings (domain/Stats.kt). The big number is the 7-day figure, falling back to
 * the longest window that has enough driving to be meaningful.
 */
@Composable
internal fun EfficiencyCard(days: List<com.anandu.windsor.domain.DayStats>, prefs: com.anandu.windsor.store.Prefs, r: Reading) {
    val now = LocalDate.now()
    fun window(n: Long?) = if (n == null) days else days.filter { !it.date.isBefore(now.minusDays(n - 1)) }
    val today = Stats.totals(window(1), prefs)
    val week = Stats.totals(window(7), prefs)
    val month = Stats.totals(window(30), prefs)
    val all = Stats.totals(window(null), prefs)
    val headline = listOf(week, month, all).firstOrNull { it.kmPerKwh != null }
    val kmPerKwh = headline?.kmPerKwh
    val usable = r.energyKwh?.let { e -> r.socPct?.takeIf { it >= 30 && r.energyMeasured }?.let { e / it * 100 } } ?: 51.8
    fun f(t: com.anandu.windsor.domain.Totals) = t.kmPerKwh?.let { "%.1f".format(it) } ?: "—"

    SectionCard("Efficiency", icon = Icons.Outlined.Speed, right = {
        Text(
            when (headline) { week -> "Last 7 days"; month -> "Last 30 days"; all -> "All time"; else -> "Not enough driving" },
            color = Palette.faint, fontSize = 12.sp,
        )
    }) {
        Row(verticalAlignment = Alignment.Bottom) {
            BigNumber(kmPerKwh?.let { "%.1f".format(it) } ?: "—", " km/kWh", size = 40.sp)
            HGap(12.dp)
            kmPerKwh?.let { Text("%.0f Wh/km".format(1000 / it), color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp)) }
        }
        Gap(14.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Today", f(today), Modifier.weight(1f))
            StatTile("7 days", f(week), Modifier.weight(1f))
            StatTile("30 days", f(month), Modifier.weight(1f))
        }
        Gap(14.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Cost / km", headline?.costPerKm?.let { Fmt.rsFine(it) } ?: "—", Modifier.weight(1f), Palette.green)
            Stat("Full charge ≈", kmPerKwh?.let { "%.0f km".format(it * usable) } ?: "—", Modifier.weight(1f))
            Stat("All time", f(all), Modifier.weight(1f))
        }
        if (kmPerKwh == null) {
            Gap(10.dp)
            Muted("Shows up after a few km of driving between two readings.")
        }
    }
}

/** A cyan→green segment sliding along a track while the car charges. */
@Composable
internal fun ChargeSweep() {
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
            drawRoundRect(
                Brush.horizontalGradient(listOf(Palette.cyan, Palette.green), startX = x, endX = x + w),
                Offset(left, 0f), Size(right - left, h), CornerRadius(h / 2),
            )
        }
    }
}

// --------------------------------------------------------------------------------- live

/** What the car is doing right now: on/off, speed, heading, current journey, handbrake, lights. */
@Composable
private fun LiveCard(r: Reading) {
    val on = r.carOn
    SectionCard(
        "Right now", icon = Icons.Outlined.Navigation,
        right = { if (on) StatusChip("Car on", Tone.CYAN, Icons.Filled.Bolt) else StatusChip("Car off", Tone.SLATE) },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(
                "Speed",
                r.speedKmh?.let { "%.0f km/h".format(it) } ?: if (on) "—" else "0 km/h",
                Modifier.weight(1f),
                sub = r.headingDeg?.takeIf { (r.speedKmh ?: 0.0) > 3 }?.let { "heading ${Geo.compass(it)}" },
            )
            Stat("This journey", r.journeyKm?.let { Fmt.km(it) } ?: "—", Modifier.weight(1f))
            Stat(
                "Handbrake", when (r.handbrake) { true -> "On"; false -> "Off"; null -> "—" }, Modifier.weight(1f),
                valueColor = Palette.text,
            )
        }
        Gap(12.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(
                "Lights", when (r.lightsOn) { true -> "On"; false -> "Off"; null -> "—" }, Modifier.weight(1f),
                valueColor = if (r.lightsOn == true && !on) Palette.amber else Palette.text,
            )
            Stat("Alarm", when (r.alarmStatus) { null -> "—"; 0 -> "Off"; 2 -> "Armed"; else -> "Code ${r.alarmStatus}" }, Modifier.weight(1f),
                valueColor = if (r.alarmStatus != null && r.alarmStatus !in com.anandu.windsor.domain.Alerts.NORMAL_ALARM_CODES) Palette.red else Palette.text)
            Stat("Car reported", r.statusTime?.let { java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a")) } ?: "—", Modifier.weight(1f))
        }
        Gap(10.dp)
        Text(
            "Raw codes: engine ${r.engineStatus ?: "—"} · power ${r.powerMode ?: "—"} · key ${r.lastKeySeen ?: "—"} · seats ${r.seatLevelDriver ?: "—"}/${r.seatLevelPassenger ?: "—"}",
            color = Palette.faint, fontSize = 11.sp,
        )
    }
}

// --------------------------------------------------------------------------- diagnostics

@Composable
private fun DiagnosticsCard(r: Reading, open: List<String>, lowPsi: Double, auxLow: Double) {
    val warnings = buildList {
        open.forEach { add(Triple("$it open", Icons.Outlined.MeetingRoom, Tone.AMBER)) }
        if (r.locked == false && open.isEmpty()) add(Triple("Car is unlocked", Icons.Filled.LockOpen, Tone.AMBER))
        if (r.lightsOn == true && !r.carOn) add(Triple("Lights left on", Icons.Outlined.Lightbulb, Tone.AMBER))
        r.alarmStatus?.takeIf { it !in com.anandu.windsor.domain.Alerts.NORMAL_ALARM_CODES }?.let { add(Triple("Alarm status $it", Icons.Filled.Warning, Tone.ROSE)) }
        listOf("Front left" to r.tyreFl, "Front right" to r.tyreFr, "Rear left" to r.tyreRl, "Rear right" to r.tyreRr)
            .filter { (_, p) -> p != null && p < lowPsi }
            .forEach { (name, p) -> add(Triple("$name tyre at ${Fmt.psi(p)} psi", Icons.Outlined.Speed, Tone.ROSE)) }
        r.auxVoltage?.takeIf { it < auxLow }?.let { add(Triple("12V battery weak (%.1f V)".format(it), Icons.Outlined.BatteryChargingFull, Tone.ROSE)) }
        r.socPct?.takeIf { it < 20 && r.charging != true }?.let { add(Triple("Battery low: ${Fmt.km(r.rangeKm)} left", Icons.Filled.Warning, Tone.ROSE)) }
    }
    SectionCard("Diagnostics", icon = Icons.Outlined.VerifiedUser) {
        if (warnings.isEmpty()) {
            WarningRow(
                if (r.locked == true) "Locked, all doors, windows and boot closed" else "All doors, windows and boot closed",
                Icons.Outlined.VerifiedUser, Tone.GREEN,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { warnings.forEach { (t, i, tone) -> WarningRow(t, i, tone) } }
        }
        Gap(14.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Odometer", Fmt.km(r.odometerKm), Modifier.weight(1f))
            StatTile("Battery pack", r.energyKwh?.let { e -> r.socPct?.takeIf { it >= 30 && r.energyMeasured }?.let { "%.1f kWh".format(e / it * 100) } } ?: "52.9 kWh", Modifier.weight(1f))
        }
    }
}

@Composable
private fun AuxCard(volts: Double?) {
    SectionCard("12V battery", icon = Icons.Outlined.BatteryChargingFull) {
        if (volts == null) {
            Muted("No 12V reading yet.")
            return@SectionCard
        }
        val (label, color) = when {
            volts < 11.8 -> "Weak" to Palette.red
            volts < 12.2 -> "Low" to Palette.amber
            else -> "Healthy" to Palette.green
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("%.1f V".format(volts), fontFamily = Fonts.display, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Palette.text, modifier = Modifier.weight(1f))
            Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        Gap(10.dp)
        Meter(((volts - 11.5) / 1.5).toFloat(), color)
        Gap(6.dp)
        Row(Modifier.fillMaxWidth()) {
            Text("11.5", color = Palette.faint, fontSize = 11.sp)
            Text("12.2", color = Palette.faint, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text("13.0", color = Palette.faint, fontSize = 11.sp)
        }
    }
}

@Composable
private fun LocationCard(r: Reading) {
    val context = LocalContext.current
    val lat = r.latitude
    val lon = r.longitude
    Row(
        Modifier.fillMaxWidth().glass().clickable(enabled = lat != null && lon != null) {
            val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(My Windsor)")
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(Palette.glassStrong), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.LocationOn, null, tint = Palette.cyan, modifier = Modifier.size(22.dp))
        }
        HGap(12.dp)
        Column(Modifier.weight(1f)) {
            Text("Last parked spot", color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (lat == null || lon == null) "No GPS position yet" else "%.5f, %.5f · open in Maps".format(lat, lon),
                color = Palette.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.faint)
    }
}

/** One short sentence for the big heading: the most useful thing to know right now. */
private fun headline(r: Reading?): String = when {
    r == null -> "Connecting…"
    r.charging == true -> "Charging up"
    r.openItems.isNotBlank() -> "Something's open"
    r.locked == false -> "Unlocked"
    (r.socPct ?: 100.0) < 20 -> "Charge soon"
    r.carOn -> "On the move"
    else -> "Ready to drive"
}

// ------------------------------------------------------------------------- attention

/**
 * Act-now problems on a parked car, as one red banner at the top of the Car tab with its fix a tap
 * away (after the fingerprint check). Only the most serious shows; the rest read "+N more".
 */
@Composable
private fun AttentionBanner(r: Reading, open: List<String>, enabled: Boolean, windows: Boolean, onFix: (Command) -> Unit) {
    val items = buildList<Pair<String, Command?>> {
        if (r.carOn) return@buildList
        val openWindows = open.filter { it.endsWith("window") || it == "Sunroof" }
        val openBody = open - openWindows.toSet()
        if (r.locked == false) add("Car is unlocked" to Command.LOCK.takeIf { openBody.isEmpty() })
        if (openWindows.isNotEmpty()) {
            add((if (openWindows.size == 1) "${openWindows[0]} open" else "${openWindows.size} windows open") to Command.WINDOWS_CLOSE.takeIf { windows })
        }
        openBody.forEach { add("$it open" to null) }
        if (r.lightsOn == true) add("Lights left on" to null)
    }
    androidx.compose.animation.AnimatedVisibility(
        items.isNotEmpty(),
        enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
    ) {
        val (text, fix) = items.firstOrNull() ?: return@AnimatedVisibility
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.red.copy(alpha = 0.12f))
                .border(1.dp, Palette.red.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Warning, null, tint = Palette.red, modifier = Modifier.size(18.dp))
            HGap(10.dp)
            Text(
                text + if (items.size > 1) "  ·  +${items.size - 1} more" else "",
                color = Palette.red, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            if (fix != null && enabled) {
                Text(
                    fix.label, color = Palette.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.red).clickable { onFix(fix) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

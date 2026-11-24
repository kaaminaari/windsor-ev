package com.anandu.windsor.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.domain.Alerts
import com.anandu.windsor.domain.ChargeEta
import com.anandu.windsor.domain.Geo
import com.anandu.windsor.domain.LiveRanges
import com.anandu.windsor.domain.Stats
import com.anandu.windsor.domain.Tyres
import com.anandu.windsor.store.Reading
import com.anandu.windsor.work.Command
import kotlinx.coroutines.delay
import java.time.LocalDate

/**
 * Home answers one question: is my car OK right now? The car, its battery, then six tiles that
 * each state one fact and open the screen that owns it. Pull down to ask the car for fresh data.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel, onOpen: (Dest) -> Unit) {
    val account by vm.account.collectAsState()
    val latest by vm.latest.collectAsState()
    val busy by vm.busy.collectAsState()
    val days by vm.days.collectAsState()
    val caps by vm.capabilities.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val carImage by vm.carImage.collectAsState()
    val readings by vm.readings.collectAsState()
    val context = LocalContext.current
    val activity = context as androidx.fragment.app.FragmentActivity
    fun fix(cmd: Command) = com.anandu.windsor.security.Biometric.authenticate(
        activity, "Confirm it's you", cmd.label, onFail = { if (it != "Cancelled") vm.say(it) },
    ) { vm.run(cmd) }
    // Re-read the clock every 30 s so "1 min ago" stays true.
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
    val pull = rememberPullToRefreshState()
    // The pull spinner is for pulls only; refreshes the app starts by itself show in the status pill instead.
    var pulled by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(busy) { if (busy == null) pulled = false }

    PullToRefreshBox(
        isRefreshing = pulled && busy != null, onRefresh = { pulled = true; vm.refresh(force = true) }, state = pull, modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = pulled && busy != null, modifier = Modifier.align(Alignment.TopCenter),
                containerColor = Palette.surface, color = Palette.text,
            )
        },
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ------------------------------------------------------------ header
            // Masthead: the car's name in small caps with the buttons, then the headline at full width.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption(
                    listOfNotNull("MG Windsor", account?.colorName?.replace("Caledon", "Celadon")).joinToString("  ·  "),
                    Modifier.weight(1f),
                )
                RoundIconButton(Icons.Outlined.Search, "Search commands", { CommandMenu.open = true })
                HGap(8.dp)
                RoundIconButton(Icons.Outlined.Settings, "Settings", { onOpen(Dest.SETTINGS) })
            }
            Column {
                    // The headline swaps with a small rise when the car's state changes.
                    AnimatedContent(
                        headline(r), label = "headline",
                        transitionSpec = { (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 3 }) togetherWith fadeOut(tween(140)) },
                    ) { text ->
                        Text(text, color = Palette.text, fontFamily = Fonts.display, fontSize = 54.sp, lineHeight = 56.sp, letterSpacing = (-0.8).sp)
                    }
            }
            // Status on the left; money saved over the car's life on the right, visible without scrolling.
            val lifetime = remember(readings, prefs) { com.anandu.windsor.domain.Lifetimes.compute(readings, prefs) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ConnectionPill(connection, busy ?: stamp) }
                lifetime?.let { l ->
                    Column(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClickLabel = "Open history") { NavState.tripsMode = 1; onOpen(Dest.TRIPS) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        Text(Fmt.rs(l.saved), color = Palette.green, fontFamily = Fonts.display, fontSize = 28.sp, lineHeight = 30.sp)
                        Caption("saved vs petrol", color = Palette.green, size = 10.sp)
                    }
                }
            }

            if (r == null) {
                CarStage(carImage, charging = false)
                GlassCard {
                    Muted(
                        if (busy != null) "Asking your car for its first reading. This can take up to 30 seconds…"
                        else "No reading yet. Pull down to refresh. If it keeps failing, the car may be out of mobile network." +
                            (lastError?.let { "\n\nLast error: $it" } ?: ""),
                    )
                }
                return@Column
            }

            val open = r.openItems.split(',').map { it.trim() }.filter { it.isNotBlank() }
            val openSession = sessions.firstOrNull { it.endMs == null }
            val eta = remember(r, readings.size, prefs.targetSocPct) {
                ChargeEta.estimate(r, readings.takeLast(40), Stats.latestCapacity(readings), prefs.targetSocPct)
            }

            AttentionBanner(r, open, enabled = busy == null && account?.pinHash != null, windows = caps.windowParamIds.isNotEmpty(), onFix = ::fix)

            CarStage(carImage, charging = r.charging == true)

            val live = remember(readings) {
                val from = System.currentTimeMillis() - 8 * 24 * 3_600_000L
                LiveRanges.compute(readings.takeLastWhile { it.timeMs >= from })
            }
            Box(Modifier.appear(0)) { BatteryCard(r, eta, openSession?.energyAddedKwh, live) }

            // ------------------------------------------------------------ glance tiles
            val climate = r.climateOn == true
            val psi = Tyres.values(r)
            val knownPsi = psi.filterNotNull()
            val lowTyres = psi.count { it != null && it < prefs.tyreLowPsi }
            val lagging = Tyres.lagging(r, prefs.tyreGapPsi)
            val slowTyre = remember(readings.size, readings.lastOrNull()?.timeMs) { Tyres.slowLoss(readings) }
            val volts = r.auxVoltage?.takeIf { it > 0 }
            Column(Modifier.appear(1), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlanceTile(
                        if (r.locked == false) Icons.Outlined.LockOpen else Icons.Outlined.Lock, "Security",
                        when (r.locked) { true -> "Locked"; false -> "Unlocked"; null -> "—" },
                        when (open.size) { 0 -> "Everything closed"; 1 -> "${open[0]} open"; else -> "${open.size} things open" },
                        Modifier.weight(1f), tint = if (r.locked == false || open.isNotEmpty()) Palette.amber else Palette.cyan,
                    ) { onOpen(Dest.CONTROLS) }
                    GlanceTile(
                        if (climate) Icons.Outlined.AcUnit else Icons.Outlined.Thermostat, "Cabin",
                        r.interiorTemp?.let { "$it°C inside" } ?: "—",
                        listOfNotNull(r.exteriorTemp?.let { "$it° outside" }, if (climate) "AC running" else "AC off").joinToString(" · "),
                        Modifier.weight(1f), tint = if (climate) Palette.lime else Palette.cyan,
                    ) { onOpen(Dest.CONTROLS) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlanceTile(
                        WIcons.Tyre, "Tyres",
                        when {
                            knownPsi.isEmpty() -> "—"
                            lowTyres > 0 -> "Low pressure"
                            lagging.isNotEmpty() -> "One tyre lower"
                            slowTyre != null -> "One to watch"
                            else -> "All normal"
                        },
                        when {
                            knownPsi.isEmpty() -> "No reading yet"
                            slowTyre != null && lowTyres == 0 && lagging.isEmpty() ->
                                "%s −%.0f psi".format(com.anandu.windsor.domain.Tyres.NAMES[slowTyre.index], slowTyre.drop)
                            else -> "%.0f–%.0f psi".format(knownPsi.min(), knownPsi.max())
                        },
                        Modifier.weight(1f), tint = when { lowTyres > 0 -> Palette.red; lagging.isNotEmpty() || slowTyre != null -> Palette.amber; else -> Palette.cyan },
                    ) { onOpen(Dest.HEALTH) }
                    GlanceTile(
                        WIcons.CarBattery, "12V battery",
                        volts?.let { "%.1f V".format(it) } ?: "—",
                        when { volts == null -> "No reading yet"; volts < prefs.auxLowVolts -> "Weak"; volts < 12.2 -> "A little low"; else -> "Healthy" },
                        Modifier.weight(1f), tint = when { volts == null -> Palette.cyan; volts < prefs.auxLowVolts -> Palette.red; volts < 12.2 -> Palette.amber; else -> Palette.cyan },
                    ) { onOpen(Dest.HEALTH) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlanceTile(
                        Icons.Outlined.Route, "Today",
                        Fmt.km(today?.km ?: 0.0),
                        today?.kmPerKwh?.let { "%.1f km per kWh".format(it) } ?: if ((today?.km ?: 0.0) > 0.05) "Efficiency not measured" else "No driving yet",
                        Modifier.weight(1f),
                    ) { NavState.tripsMode = 1; onOpen(Dest.TRIPS) }
                    GlanceTile(
                        Icons.Outlined.LocationOn, "Location",
                        if (r.carOn) "On the move" else "Parked",
                        if (r.latitude == null) "No GPS position yet" else "Open in Maps",
                        Modifier.weight(1f),
                    ) {
                        val lat = r.latitude
                        val lon = r.longitude
                        if (lat == null || lon == null) vm.say("The car hasn't reported its position yet.")
                        else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon(My Windsor)"))) }
                    }
                }
            }

            Box(Modifier.appear(2)) { RightNowCard(r) }

            if (lastError != null && busy == null) Muted("Last refresh problem: $lastError")
            Gap(8.dp)
        }
    }
}

/** What the car is doing this minute: moving or not, handbrake, lights, alarm, and the odometer. */
@Composable
private fun RightNowCard(r: Reading) {
    val on = r.carOn
    SectionCard(
        "Right now", icon = Icons.Outlined.Speed,
        right = { if (on) StatusChip("Car on", Tone.CYAN, Icons.Outlined.Bolt) else StatusChip("Car off", Tone.SLATE) },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(
                "Speed", r.speedKmh?.let { "%.0f km/h".format(it) } ?: if (on) "—" else "0 km/h", Modifier.weight(1f),
                sub = r.headingDeg?.takeIf { (r.speedKmh ?: 0.0) > 3 }?.let { "heading ${Geo.compass(it)}" },
            )
            Stat("This journey", r.journeyKm?.let { Fmt.km(it) } ?: "—", Modifier.weight(1f))
            Stat("Odometer (km)", r.odometerKm?.let { "%,.0f".format(it) } ?: "—", Modifier.weight(1f))
        }
        Gap(12.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Handbrake", when (r.handbrake) { true -> "On"; false -> "Off"; null -> "—" }, Modifier.weight(1f))
            Stat(
                "Lights", when (r.lightsOn) { true -> "On"; false -> "Off"; null -> "—" }, Modifier.weight(1f),
                valueColor = if (r.lightsOn == true && !on) Palette.amber else Palette.text,
            )
            Stat(
                "Alarm", when (r.alarmStatus) { null -> "—"; 0 -> "Off"; 2 -> "Armed"; else -> "Code ${r.alarmStatus}" }, Modifier.weight(1f),
                valueColor = if (r.alarmStatus != null && r.alarmStatus !in Alerts.NORMAL_ALARM_CODES) Palette.red else Palette.text,
            )
        }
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

/**
 * Act-now problems on a parked car, as one red banner at the top of Home with its fix a tap away
 * (after the fingerprint check). Only the most serious shows; the rest read "+N more".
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
    AnimatedVisibility(items.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val (text, fix) = items.firstOrNull() ?: return@AnimatedVisibility
        Row(
            Modifier.fillMaxWidth().clip(TileShape).background(Palette.red.copy(alpha = 0.08f))
                .border(1.dp, Palette.red.copy(alpha = 0.5f), TileShape)
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Warning, null, tint = Palette.red, modifier = Modifier.size(18.dp))
            HGap(10.dp)
            Text(
                text + if (items.size > 1) "  ·  +${items.size - 1} more" else "",
                color = Palette.red, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            if (fix != null && enabled) {
                Box(
                    Modifier.height(40.dp).clip(RoundedCornerShape(5.dp)).background(Palette.red).clickable(role = Role.Button) { onFix(fix) }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(fix.label, color = Palette.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

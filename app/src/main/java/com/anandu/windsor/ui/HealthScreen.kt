package com.anandu.windsor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.domain.Alerts
import com.anandu.windsor.domain.Stats
import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Health answers "is anything wearing out or wrong?": warnings first, then the tyres, the drive
 * battery and the 12V battery, each with its trend.
 */
@Composable
fun HealthScreen(vm: AppViewModel, onOpen: (Dest) -> Unit) {
    val readings by vm.readings.collectAsState()
    val days by vm.days.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val latest by vm.latest.collectAsState()
    val r = latest

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar("Health") {
            RoundIconButton(Icons.Outlined.Settings, "Settings", { onOpen(Dest.SETTINGS) })
        }

        if (r == null) {
            GlassCard { Muted("No reading from the car yet. Open Home and pull down to refresh.") }
            return@Column
        }
        val open = r.openItems.split(',').map { it.trim() }.filter { it.isNotBlank() }

        SectionCard("Vehicle checks", modifier = Modifier.appear(0)) { WarningsCard(r, open, prefs, readings) }
        Box(Modifier.appear(1)) { TyreCard(r, open, prefs.tyreLowPsi, prefs.tyreGapPsi, readings) }
        Box(Modifier.appear(2)) { DriveBatteryCard(readings, days) }
        Box(Modifier.appear(3)) { AuxCard(r.auxVoltage, readings, prefs) }
        Box(Modifier.appear(4)) { CarDataCard(r, readings) }
        Gap(8.dp)
    }
}

/** Everything that needs attention, most serious first; one green line when there is nothing. */
@Composable
private fun WarningsCard(r: Reading, open: List<String>, prefs: Prefs, readings: List<Reading>) {
    val slow = remember(readings.size, readings.lastOrNull()?.timeMs) { com.anandu.windsor.domain.Tyres.slowLoss(readings) }
    val warnings = buildList<Triple<String, ImageVector, Tone>> {
        r.socPct?.takeIf { it < 20 && r.charging != true }?.let { add(Triple("Battery low: ${Fmt.km(r.rangeKm)} left", Icons.Outlined.Warning, Tone.ROSE)) }
        r.alarmStatus?.takeIf { it !in Alerts.NORMAL_ALARM_CODES }?.let { add(Triple("Alarm status $it", Icons.Outlined.Warning, Tone.ROSE)) }
        val psi = com.anandu.windsor.domain.Tyres.values(r)
        listOf("Front left" to r.tyreFl, "Front right" to r.tyreFr, "Rear left" to r.tyreRl, "Rear right" to r.tyreRr)
            .filter { (_, p) -> p != null && p < prefs.tyreLowPsi }
            .forEach { (name, p) -> add(Triple("$name tyre at ${Fmt.psi(p)} psi", WIcons.Tyre, Tone.ROSE)) }
        // A slow leak the tyre card shows lower down, unless that tyre is already flagged as low above.
        slow?.takeIf { (psi[it.index] ?: 99.0) >= prefs.tyreLowPsi }?.let { t ->
            val name = com.anandu.windsor.domain.Tyres.NAMES[t.index]
            add(
                if (t.drop >= 3) Triple("$name tyre down %.0f psi this week: check for a puncture".format(t.drop), WIcons.Tyre, Tone.ROSE)
                else Triple("$name tyre losing air slowly (%.0f psi this week)".format(t.drop), WIcons.Tyre, Tone.AMBER),
            )
        }
        r.auxVoltage?.takeIf { it > 0 && it < prefs.auxLowVolts }?.let { add(Triple("12V battery weak (%.1f V)".format(it), WIcons.CarBattery, Tone.ROSE)) }
        if (r.locked == false && open.isEmpty()) add(Triple("Car is unlocked", Icons.Outlined.LockOpen, Tone.AMBER))
        open.forEach { add(Triple("$it open", Icons.Outlined.MeetingRoom, Tone.AMBER)) }
        if (r.lightsOn == true && !r.carOn) add(Triple("Lights left on", Icons.Outlined.Lightbulb, Tone.AMBER))
    }
    if (warnings.isEmpty()) {
        WarningRow("Nothing needs your attention", Icons.Outlined.CheckCircle, Tone.GREEN)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { warnings.forEach { (t, i, tone) -> WarningRow(t, i, tone) } }
    }
}

/** The drive battery: usable capacity now, how it compares with new, its monthly trend and the parked drain. */
@Composable
private fun DriveBatteryCard(readings: List<Reading>, days: List<com.anandu.windsor.domain.DayStats>) {
    SectionCard("Drive battery", icon = Icons.Outlined.BatteryFull) {
        val latest = Stats.latestCapacity(readings)
        val byMonth = Stats.capacityByMonth(readings)
        Text("Usable capacity", color = Palette.faint, fontSize = 12.sp)
        BigNumber(latest?.let { "%.1f".format(it) } ?: "—", " kWh", size = 40.sp)
        val firstMeasured = readings.firstOrNull { it.energyMeasured && it.energyKwh != null && (it.socPct ?: 0.0) >= 30 }
        val drain = Stats.parkedDrainPerDay(days.filter { it.date >= LocalDate.now().minusDays(30) })
        Gap(12.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (latest != null && firstMeasured != null) {
                val base = firstMeasured.energyKwh!! / (firstMeasured.socPct!! / 100)
                Stat(
                    "vs " + Instant.ofEpochMilli(firstMeasured.timeMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM")),
                    "%.1f%%".format(latest / base * 100), Modifier.weight(1f), Palette.green,
                )
                Stat("vs 52.9 kWh", "%.0f%%".format(latest / 52.9 * 100), Modifier.weight(1f))
            }
            Stat(
                "Parked loss/day", drain?.let { "%.1f%%".format(it) } ?: "—", Modifier.weight(1f),
                valueColor = when { drain == null -> Palette.text; drain > 3 -> Palette.amber; else -> Palette.green },
            )
        }
        if (byMonth.size >= 2) {
            Gap(14.dp)
            BarChart(
                values = byMonth.map { it.second },
                labels = byMonth.map { it.first.format(DateTimeFormatter.ofPattern("MMM")) },
                height = 100.dp,
            )
            val first = byMonth.first().second
            Gap(6.dp)
            Muted("%+.1f%% since %s".format((byMonth.last().second - first) / first * 100, byMonth.first().first.format(DateTimeFormatter.ofPattern("MMM yyyy"))))
        }
        Gap(8.dp)
        Muted(
            "Worked out from the kWh the car reports divided by its battery %. About 97% of the pack is usable when new, and losing 1–3% a year is normal. " +
                "A parked car normally loses under 1–2% a day; much more means something is keeping it awake.",
        )
    }
}

/** The 12V battery on a gauge, with the week's lowest and average. */
@Composable
private fun AuxCard(volts: Double?, readings: List<Reading>, prefs: Prefs) {
    SectionCard("12V battery", icon = WIcons.CarBattery) {
        val v = volts?.takeIf { it > 0 }
        if (v == null) {
            Muted("No 12V reading yet.")
            return@SectionCard
        }
        val (label, color) = when {
            v < prefs.auxLowVolts -> "Weak" to Palette.red
            v < 12.2 -> "A little low" to Palette.amber
            else -> "Healthy" to Palette.green
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) { BigNumber("%.1f".format(v), " V", size = 40.sp) }
            Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
        }
        Gap(10.dp)
        Meter(((v - 11.5) / 3.0).toFloat(), color)
        Gap(6.dp)
        Row(Modifier.fillMaxWidth()) {
            Text("11.5", color = Palette.faint, fontSize = 11.sp)
            Text("13.0", color = Palette.faint, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text("14.5", color = Palette.faint, fontSize = 11.sp)
        }
        val weekAgo = System.currentTimeMillis() - 7 * 24 * 3_600_000L
        val week = readings.filter { it.timeMs >= weekAgo }.mapNotNull { it.auxVoltage }.filter { it > 0 }
        if (week.isNotEmpty()) {
            Gap(12.dp)
            StatRow(
                Triple("Lowest this week", "%.1f V".format(week.min()), if (week.min() < prefs.auxLowVolts) Palette.red else Palette.text),
                Triple("Average this week", "%.1f V".format(week.average()), Palette.text),
            )
        }
        Gap(8.dp)
        Muted("12.2–12.8 V is healthy at rest, and 13–14.5 V while the car is topping it up. A weak 12V battery can stop the car from starting, so you get an alert below %.1f V.".format(prefs.auxLowVolts))
    }
}

/** Odometer, how much history the app holds, and the raw codes MG sends but does not document. */
@Composable
private fun CarDataCard(r: Reading, readings: List<Reading>) {
    SectionCard("Car data", icon = Icons.Outlined.DataUsage) {
        StatRow(
            Triple("Odometer", Fmt.km(r.odometerKm), Palette.text),
            Triple("Readings stored", "%,d".format(readings.size), Palette.text),
            Triple(
                "History since",
                readings.firstOrNull()?.let { Instant.ofEpochMilli(it.timeMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM")) } ?: "—",
                Palette.text,
            ),
        )
    }
}

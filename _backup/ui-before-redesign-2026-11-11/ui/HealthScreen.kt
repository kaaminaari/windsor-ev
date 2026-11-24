package com.anandu.windsor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.domain.Stats
import java.time.format.DateTimeFormatter

@Composable
fun HealthScreen(vm: AppViewModel) {
    val readings by vm.readings.collectAsState()
    val days by vm.days.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val weekAgo = System.currentTimeMillis() - 7 * 24 * 3_600_000L
    val lastWeek = readings.filter { it.timeMs >= weekAgo }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Health")

        SectionCard("Battery capacity") {
            val latest = Stats.latestCapacity(readings)
            val byMonth = Stats.capacityByMonth(readings)
            Stat(
                "Usable capacity now",
                latest?.let { "%.1f kWh".format(it) } ?: "—",
                sub = "Worked out from the kWh the car reports in the pack divided by its battery %",
            )
            val firstMeasured = readings.firstOrNull { it.energyMeasured && it.energyKwh != null && (it.socPct ?: 0.0) >= 30 }
            if (latest != null && firstMeasured != null) {
                val base = firstMeasured.energyKwh!! / (firstMeasured.socPct!! / 100)
                Gap(10.dp)
                StatRow(
                    Triple("vs first reading", "%.1f%%".format(latest / base * 100), Palette.green),
                    Triple("vs 52.9 kWh label", "%.0f%%".format(latest / 52.9 * 100), Palette.text),
                    Triple("Since", java.time.Instant.ofEpochMilli(firstMeasured.timeMs).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM")), Palette.muted),
                )
                Gap(4.dp)
                Muted("52.9 kWh is the pack's gross size; usable is always a little less, so ~97% is normal when new.")
            }
            if (byMonth.size >= 2) {
                Gap(12.dp)
                BarChart(
                    values = byMonth.map { it.second },
                    labels = byMonth.map { it.first.format(DateTimeFormatter.ofPattern("MMM")) },
                    color = Palette.blue,
                    height = 100.dp,
                )
                val first = byMonth.first().second
                val change = (byMonth.last().second - first) / first * 100
                Gap(6.dp)
                Muted("%+.1f%% since %s".format(change, byMonth.first().first.format(DateTimeFormatter.ofPattern("MMM yyyy"))))
            } else {
                Gap(6.dp)
                Muted("A month-by-month trend appears after a couple of months. A slow drop of 1–3% a year is normal.")
            }
        }

        SectionCard("Parked drain") {
            val drain = Stats.parkedDrainPerDay(days.filter { it.date >= java.time.LocalDate.now().minusDays(30) })
            Stat(
                "Battery lost per day while parked",
                drain?.let { "%.1f%%".format(it) } ?: "—",
                valueColor = when {
                    drain == null -> Palette.text
                    drain > 3 -> Palette.amber
                    else -> Palette.green
                },
                sub = "Last 30 days. Under 1–2% a day is typical; much more usually means something is keeping the car awake.",
            )
        }

        SectionCard("12V battery") {
            val volts = lastWeek.mapNotNull { it.auxVoltage }.filter { it > 0 }
            StatRow(
                Triple("Now", readings.lastOrNull()?.auxVoltage?.let { "%.1f V".format(it) } ?: "—", Palette.text),
                Triple("Lowest (7 days)", volts.minOrNull()?.let { "%.1f V".format(it) } ?: "—",
                    if ((volts.minOrNull() ?: 99.0) < prefs.auxLowVolts) Palette.red else Palette.text),
                Triple("Average", if (volts.isEmpty()) "—" else "%.1f V".format(volts.average()), Palette.text),
            )
            Gap(6.dp)
            Muted("12.2–12.8 V is healthy. You get an alert below %.1f V.".format(prefs.auxLowVolts))
        }

        SectionCard("Tyre pressure (7 days)") {
            val rows = listOf(
                "Front left" to lastWeek.mapNotNull { it.tyreFl },
                "Front right" to lastWeek.mapNotNull { it.tyreFr },
                "Rear left" to lastWeek.mapNotNull { it.tyreRl },
                "Rear right" to lastWeek.mapNotNull { it.tyreRr },
            )
            rows.forEach { (name, values) ->
                val min = values.minOrNull()
                val max = values.maxOrNull()
                androidx.compose.foundation.layout.Row(Modifier.padding(vertical = 4.dp)) {
                    Text(name, Modifier.weight(1f))
                    Text(
                        if (min == null) "—" else "%.1f – %.1f psi".format(min, max),
                        color = if ((min ?: 99.0) < prefs.tyreLowPsi) Palette.red else Palette.text,
                    )
                }
            }
            Gap(6.dp)
            Muted("A tyre that keeps dropping a little each day has a slow puncture. Alerts fire below %.0f psi.".format(prefs.tyreLowPsi))
        }

        SectionCard("Readings") {
            Muted("${readings.size} readings stored, first on " +
                (readings.firstOrNull()?.let { java.time.Instant.ofEpochMilli(it.timeMs).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy")) } ?: "—"))
        }
    }
}

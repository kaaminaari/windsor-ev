package com.anandu.windsor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.domain.DayStats
import com.anandu.windsor.domain.Stats
import com.anandu.windsor.domain.Totals
import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import java.time.LocalDate

/**
 * km per kWh for today, the last 7 and 30 days, and all history, from odometer and pack-energy
 * changes between readings (domain/Stats.kt). The big number is the 7-day figure, falling back to
 * the longest window that has enough driving to mean something.
 */
@Composable
internal fun EfficiencyCard(days: List<DayStats>, prefs: Prefs, r: Reading) {
    val now = LocalDate.now()
    fun window(n: Long?) = if (n == null) days else days.filter { !it.date.isBefore(now.minusDays(n - 1)) }
    val today = Stats.totals(window(1), prefs)
    val week = Stats.totals(window(7), prefs)
    val month = Stats.totals(window(30), prefs)
    val all = Stats.totals(window(null), prefs)
    val headline = listOf(week, month, all).firstOrNull { it.kmPerKwh != null }
    val kmPerKwh = headline?.kmPerKwh
    val usable = r.energyKwh?.let { e -> r.socPct?.takeIf { it >= 30 && r.energyMeasured }?.let { e / it * 100 } } ?: 51.8
    fun f(t: Totals) = t.kmPerKwh?.let { "%.1f".format(it) } ?: "—"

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

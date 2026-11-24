package com.anandu.windsor.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.domain.MonthReport
import com.anandu.windsor.domain.TempBand
import com.anandu.windsor.domain.Trip
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val tripTime = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")
private val clock = DateTimeFormatter.ofPattern("h:mm a")
private fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())

/** Drives cut from the readings; tapping one opens the route in Maps. */
@Composable
fun TripLogCard(trips: List<Trip>) {
    val context = LocalContext.current
    var showAll by remember { mutableStateOf(false) }
    SectionCard("Trip log", icon = Icons.Outlined.Route, right = { Text("${trips.size} trips", color = Palette.faint, fontSize = 12.sp) }) {
        if (trips.isEmpty()) {
            Muted("No drives recorded yet. A trip appears once the odometer rises between two readings.")
            return@SectionCard
        }
        val shown = if (showAll) trips.take(100) else trips.take(8)
        shown.forEachIndexed { i, t ->
            if (i > 0) HorizontalDivider(color = Palette.hairline)
            Row(
                Modifier.fillMaxWidth().clickable(enabled = t.startLat != null && t.endLat != null) { openRoute(context, t) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${local(t.startMs).format(tripTime)} – ${local(t.endMs).format(clock)}",
                        color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    )
                    Muted(
                        listOfNotNull(
                            t.kmPerKwh?.let { "%.1f km/kWh".format(it) },
                            t.kwh?.takeIf { it >= 0.3 }?.let { "%.1f kWh".format(it) },
                            if (t.startSoc != null && t.endSoc != null) "${t.startSoc.toInt()}% → ${t.endSoc.toInt()}%" else null,
                            t.avgOutsideC?.let { "%.0f°C".format(it) },
                        ).joinToString(" · ").ifEmpty { "Energy not measured" },
                    )
                }
                Text(Fmt.km(t.km), fontFamily = Fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Palette.text)
                if (t.startLat != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open route in Maps", tint = Palette.faint)
            }
        }
        if (trips.size > 8) {
            Gap(4.dp)
            Text(
                if (showAll) "Show fewer" else "Show all ${trips.size.coerceAtMost(100)}",
                color = Palette.cyan, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable { showAll = !showAll }.padding(vertical = 6.dp),
            )
        }
        Gap(4.dp)
        Muted("Times are the readings either side of the drive, so they can be off by one poll interval. Tap a trip for its route.")
    }
}

private fun openRoute(context: Context, t: Trip) {
    val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&origin=${t.startLat},${t.startLon}&destination=${t.endLat},${t.endLon}&travelmode=driving")
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
}

@Composable
fun TempEfficiencyCard(bands: List<TempBand>) {
    SectionCard("Efficiency vs temperature", icon = Icons.Outlined.Thermostat) {
        val best = bands.mapNotNull { it.kmPerKwh }.maxOrNull()
        if (best == null) {
            Muted("Needs some driving with measured energy. Hot days usually cost range because of the AC.")
            return@SectionCard
        }
        bands.forEach { b ->
            val e = b.kmPerKwh
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(b.label, color = Palette.muted, fontSize = 13.sp, modifier = Modifier.width(92.dp))
                Meter(((e ?: 0.0) / best).toFloat(), if (e == best) Palette.green else Palette.cyan, Modifier.weight(1f))
                Text(
                    e?.let { "%.1f".format(it) } ?: "—", color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(48.dp).padding(start = 10.dp),
                )
            }
        }
        Gap(4.dp)
        Muted("km per kWh, grouped by the outside temperature the car reported while driving.")
    }
}

@Composable
fun MonthlyReportCard(reports: List<MonthReport>) {
    val context = LocalContext.current
    SectionCard("Monthly report", icon = Icons.Outlined.CalendarMonth) {
        if (reports.isEmpty()) {
            Muted("Your first report appears after some driving or charging.")
            return@SectionCard
        }
        reports.take(12).forEachIndexed { i, m ->
            if (i > 0) { Gap(12.dp); HorizontalDivider(color = Palette.hairline); Gap(12.dp) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    m.month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), color = Palette.text, fontFamily = Fonts.display,
                    fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { share(context, m) }) { Icon(Icons.Outlined.Share, "Share this report", tint = Palette.muted) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("Driven", Fmt.km(m.totals.km), Modifier.weight(1f), sub = "${m.trips} trips")
                Stat("Efficiency", m.totals.kmPerKwh?.let { "%.1f".format(it) } ?: "—", Modifier.weight(1f), sub = "km/kWh")
                Stat("Saved", Fmt.rs(m.totals.saved), Modifier.weight(1f), valueColor = Palette.green, sub = "vs petrol")
            }
            Gap(10.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("Charged", Fmt.kwh(m.chargedKwh), Modifier.weight(1f), sub = "${m.sessions} sessions")
                Stat("Charge cost", Fmt.rs(m.chargeCost), Modifier.weight(1f), sub = "${m.publicSessions} public")
                Stat("Drive cost", Fmt.rs(m.totals.evCost), Modifier.weight(1f), sub = m.totals.costPerKm?.let { "${Fmt.rsFine(it)}/km" })
            }
        }
    }
}

private fun share(context: Context, m: MonthReport) {
    val text = buildString {
        appendLine("My MG Windsor, ${m.month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))}")
        appendLine("Driven: ${Fmt.km(m.totals.km)} in ${m.trips} trips")
        m.totals.kmPerKwh?.let { appendLine("Efficiency: %.1f km/kWh".format(it)) }
        appendLine("Charged: ${Fmt.kwh(m.chargedKwh)} in ${m.sessions} sessions, ${Fmt.rs(m.chargeCost)}")
        appendLine("Driving cost: ${Fmt.rs(m.totals.evCost)}; petrol would be ${Fmt.rs(m.totals.petrolCost)}")
        append("Saved: ${Fmt.rs(m.totals.saved)}")
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Share report"))
}

/**
 * Money saved over the car's whole life: the driving the app has recorded, plus the km on the
 * odometer from before the app (part on free public charging, the rest at home rates).
 */
@Composable
fun LifetimeSavingsCard(l: com.anandu.windsor.domain.Lifetime?, prefs: com.anandu.windsor.store.Prefs) {
    SectionCard("Money saved, all time", icon = Icons.Outlined.CalendarMonth) {
        if (l == null) {
            Muted("Appears once the app has read the odometer and measured some driving.")
            return@SectionCard
        }
        BigNumber(Fmt.rs(l.saved), "saved vs petrol", size = 40.sp, color = Palette.green)
        Gap(4.dp)
        Muted("Over ${Fmt.km(l.totalKm)} since the car was new.")
    }
}

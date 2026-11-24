package com.anandu.windsor.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.domain.History
import com.anandu.windsor.domain.Stats
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ShowChart
import com.anandu.windsor.store.ChargeSession
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun ChargingScreen(vm: AppViewModel) {
    val sessions by vm.sessions.collectAsState()
    val prefs by vm.prefs.collectAsState()
    var editing by remember { mutableStateOf<ChargeSession?>(null) }
    val zone = ZoneId.systemDefault()
    val thisMonth = sessions.filter { YearMonth.from(Instant.ofEpochMilli(it.startMs).atZone(zone)) == YearMonth.now() }
    val costs = remember(sessions, prefs) { Stats.sessionCosts(sessions, prefs, zone) }
    val slabOn = com.anandu.windsor.domain.Tariff.slabs(prefs).isNotEmpty()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Charging")

        SectionCard("This month") {
            val kwh = thisMonth.sumOf { it.energyAddedKwh ?: 0.0 }
            val cost = thisMonth.sumOf { costs[it.id] ?: 0.0 }
            val homeShare = thisMonth.filter { !it.isPublic }.sumOf { it.energyAddedKwh ?: 0.0 }
            StatRow(
                Triple("Sessions", thisMonth.size.toString(), Palette.text),
                Triple("Energy added", Fmt.kwh(kwh), Palette.text),
                Triple("Cost", Fmt.rs(cost), Palette.green),
            )
            if (kwh > 0) {
                Gap(8.dp)
                Muted("%.0f%% charged at home".format(homeShare / kwh * 100))
            }
        }

        val readings by vm.readings.collectAsState()
        var curveFor by remember { mutableStateOf<Long?>(null) }
        val withCurve = sessions.map { it to History.sessionReadings(it, readings) }.filter { it.second.isNotEmpty() }
        val picked = withCurve.firstOrNull { it.first.id == curveFor } ?: withCurve.firstOrNull()
        SectionCard("Charge curve", icon = Icons.Outlined.ShowChart) {
            if (picked == null) {
                Muted("Appears after the app sees the car charging. While charging it checks every 10 minutes, so each bar is one reading.")
            } else {
                val (s, points) = picked
                val start = Instant.ofEpochMilli(s.startMs).atZone(zone)
                Text(start.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")), color = Palette.text, fontWeight = FontWeight.Medium)
                Gap(10.dp)
                BarChart(
                    values = points.map { it.chargePowerKw ?: 0.0 },
                    labels = points.map { it.socPct?.let { soc -> "${soc.toInt()}%" } ?: "" },
                    labelEvery = ((points.size + 5) / 6).coerceAtLeast(1),
                    height = 120.dp,
                )
                Gap(10.dp)
                val last = points.last()
                StatRow(
                    Triple("Peak", "%.1f kW".format(points.maxOf { it.chargePowerKw ?: 0.0 }), Palette.text),
                    Triple("Voltage", last.chargeVoltage?.let { "%.0f V".format(it) } ?: "—", Palette.text),
                    Triple("Current", last.chargeCurrent?.let { "%.1f A".format(it) } ?: "—", Palette.text),
                )
                Gap(6.dp)
                Muted("kW at each reading, labelled with the battery % at that moment. Voltage and current are from the latest point.")
                if (withCurve.size > 1) {
                    Gap(8.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        withCurve.take(4).forEach { (cs, _) ->
                            FilterChip(
                                selected = cs.id == s.id, onClick = { curveFor = cs.id },
                                label = { Text(Instant.ofEpochMilli(cs.startMs).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM"))) },
                            )
                        }
                    }
                }
            }
        }

        SectionCard("Sessions") {
            if (sessions.isEmpty()) {
                Muted("No charging seen yet. Sessions are recorded automatically when the app sees the car charging.")
            }
            sessions.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = Palette.outline)
                SessionRow(s, costs[s.id]) { editing = s }
            }
        }
        Muted(
            "Energy added is what reached the battery. Cost adds %d%% for charging losses, %s at home and ₹%.1f/unit public. Tap a session to mark it home or public, or to enter what that charger actually cost."
                .format(
                    prefs.chargingLossPct.toInt(),
                    if (slabOn) "your slab tariff on top of the house's %.0f units a month".format(prefs.householdUnits) else "₹%.1f/unit".format(prefs.homeTariff),
                    prefs.publicTariff,
                ),
        )
    }

    editing?.let { picked ->
        // Read the live row so the Home/Public chips reflect changes while the dialog is open.
        val s = sessions.firstOrNull { it.id == picked.id } ?: picked
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Charging session") },
            text = {
                // Each charger company prices differently, so a session can carry its own rate or total.
                var rate by remember(s.id) { mutableStateOf(s.pricePerUnit?.let { trim(it) } ?: "") }
                var total by remember(s.id) { mutableStateOf(s.totalPaid?.let { trim(it) } ?: "") }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !s.isPublic, onClick = { vm.setSessionPublic(s.id, false) }, label = { Text("Home") })
                        FilterChip(selected = s.isPublic, onClick = { vm.setSessionPublic(s.id, true) }, label = { Text("Public") })
                    }
                    s.supplier?.let { Muted("Charger: $it") }
                    OutlinedTextField(
                        value = rate, onValueChange = { t -> rate = t.filter { it.isDigit() || it == '.' }.also { if (it.isNotEmpty()) total = "" } },
                        label = { Text("Price per unit (₹/kWh)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = total, onValueChange = { t -> total = t.filter { it.isDigit() || it == '.' }.also { if (it.isNotEmpty()) rate = "" } },
                        label = { Text("Or total paid (₹)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Muted(
                        if (s.isPublic) "Leave both empty to use your default public rate (₹${trim(prefs.publicTariff)}/unit)."
                        else if (slabOn) "Leave both empty to price it on your slab tariff."
                        else "Leave both empty to use your home rate (₹${trim(prefs.homeTariff)}/unit).",
                    )
                    // Saved as typed; the Done button just closes.
                    LaunchedEffect(rate, total) { vm.setSessionPrice(s.id, rate.toDoubleOrNull(), total.toDoubleOrNull()) }
                }
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text("Done") } },
            dismissButton = { TextButton(onClick = { vm.deleteSession(s.id); editing = null }) { Text("Delete", color = Palette.red) } },
        )
    }
}

@Composable
private fun SessionRow(s: ChargeSession, cost: Double?, onClick: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(s.startMs).atZone(zone)
    val minutes = ((s.endMs ?: System.currentTimeMillis()) - s.startMs) / 60_000
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(start.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")), fontWeight = FontWeight.Medium)
                HGap(8.dp)
                if (s.endMs == null) Pill("Now", Palette.green) else Pill(if (s.isPublic) "Public" else "Home", if (s.isPublic) Palette.blue else Palette.muted)
            }
            Muted(
                listOfNotNull(
                    "${Fmt.pct(s.startSoc)} → ${Fmt.pct(s.endSoc)}",
                    Fmt.duration(minutes),
                    s.maxPowerKw?.takeIf { it > 0 }?.let { "up to %.1f kW".format(it) },
                    s.supplier,
                    s.totalPaid?.let { "paid ₹${trim(it)}" } ?: s.pricePerUnit?.let { "₹${trim(it)}/unit" },
                ).joinToString(" · "),
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.kwh(s.energyAddedKwh), fontWeight = FontWeight.SemiBold)
            Muted(Fmt.rs(cost))
        }
    }
}

private fun trim(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')

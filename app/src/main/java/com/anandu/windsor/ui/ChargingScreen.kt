package com.anandu.windsor.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.outlined.Settings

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
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EvStation
import androidx.compose.material.icons.outlined.ShowChart
import com.anandu.windsor.store.ChargeSession
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun ChargingScreen(vm: AppViewModel, onOpen: (Dest) -> Unit) {
    val sessions by vm.sessions.collectAsState()
    val prefs by vm.prefs.collectAsState()
    var editing by remember { mutableStateOf<ChargeSession?>(null) }
    val zone = ZoneId.systemDefault()
    val thisMonth = sessions.filter { YearMonth.from(Instant.ofEpochMilli(it.startMs).atZone(zone)) == YearMonth.now() }
    val costs = remember(sessions, prefs) { Stats.sessionCosts(sessions, prefs, zone) }
    val slabOn = com.anandu.windsor.domain.Tariff.slabs(prefs).isNotEmpty()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TopBar("Charging") {
            RoundIconButton(Icons.Outlined.Settings, "Settings", { onOpen(Dest.SETTINGS) })
        }

        // While the car charges, the live battery card leads the screen.
        val liveReading by vm.latest.collectAsState()
        val allReadings by vm.readings.collectAsState()
        liveReading?.takeIf { it.charging == true }?.let { lr ->
            val eta = remember(lr, allReadings.size, prefs.targetSocPct) {
                com.anandu.windsor.domain.ChargeEta.estimate(lr, allReadings.takeLast(40), Stats.latestCapacity(allReadings), prefs.targetSocPct)
            }
            Column {
                SectionTitle("Charging now", icon = Icons.Outlined.Bolt)
                BatteryCard(lr, eta, sessions.firstOrNull { it.endMs == null }?.energyAddedKwh)
            }
        }

        SectionCard("This month", icon = Icons.Outlined.EvStation) {
            val kwh = thisMonth.sumOf { it.energyAddedKwh ?: 0.0 }
            val cost = thisMonth.sumOf { costs[it.id] ?: 0.0 }
            val homeShare = thisMonth.filter { !it.isPublic }.sumOf { it.energyAddedKwh ?: 0.0 }
            Caption("Charging cost")
            Text(Fmt.rs(cost), color = Palette.cyan, fontSize = 38.sp, fontWeight = FontWeight.SemiBold, style = tabular())
            Gap(12.dp)
            Rule()
            Gap(12.dp)
            StatRow(
                Triple("Sessions", thisMonth.size.toString(), Palette.text),
                Triple("Energy added", Fmt.kwh(kwh), Palette.text),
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
                Muted("Appears after the app sees the car charging. While charging it checks every 2 minutes.")
            } else {
                val (s, points) = picked
                val start = Instant.ofEpochMilli(s.startMs).atZone(zone)
                Text(start.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")), color = Palette.text, fontWeight = FontWeight.Medium)
                Gap(10.dp)
                AreaChart(
                    values = points.map { it.chargePowerKw ?: 0.0 },
                    startLabel = points.first().socPct?.let { "${it.toInt()}% at the start" } ?: "start",
                    endLabel = points.last().socPct?.let { "${it.toInt()}% at the end" } ?: "end",
                    unit = "kW",
                )
                Gap(10.dp)
                val last = points.last()
                StatRow(
                    Triple("Peak", "%.1f kW".format(points.maxOf { it.chargePowerKw ?: 0.0 }), Palette.text),
                    Triple("Voltage", last.chargeVoltage?.let { "%.0f V".format(it) } ?: "—", Palette.text),
                    Triple("Current", last.chargeCurrent?.let { "%.1f A".format(it) } ?: "—", Palette.text),
                )
                Gap(6.dp)
                Muted("Charging power through the session. Voltage and current are from the latest reading.")
                if (withCurve.size > 1) {
                    Gap(8.dp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        withCurve.take(8).forEach { (cs, _) ->
                            WChip(
                                selected = cs.id == s.id, onClick = { curveFor = cs.id },
                                label = { Text(Instant.ofEpochMilli(cs.startMs).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM, h a")), maxLines = 1, softWrap = false) },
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
                if (i > 0) HorizontalDivider(color = Palette.hairline)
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
        WDrawer(onDismiss = { editing = null }) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 20.dp)) {
            Text("Charging session", color = Palette.text, fontFamily = Fonts.display, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Gap(12.dp)
            run {
                // Each charger company prices differently, so a session can carry its own rate or total.
                var rate by remember(s.id) { mutableStateOf(s.rate?.let { trim(it) } ?: "") }
                var total by remember(s.id) { mutableStateOf(s.paid?.let { trim(it) } ?: "") }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WChip(selected = !s.isPublic, onClick = { vm.setSessionPublic(s.id, false) }, label = { Text("Home") })
                        WChip(selected = s.isPublic, onClick = { vm.setSessionPublic(s.id, true) }, label = { Text("Public") })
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
            }
            Gap(16.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = { vm.deleteSession(s.id); editing = null }, modifier = Modifier.weight(1f)) { Text("Delete session", color = Palette.red) }
                androidx.compose.material3.Button(shape = ButtonShape, 
                    onClick = { editing = null }, modifier = Modifier.weight(1f),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Palette.cyan, contentColor = Palette.ink),
                ) { Text("Done", fontWeight = FontWeight.SemiBold) }
            }
            }
        }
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
                    s.paid?.let { "paid ₹${trim(it)}" } ?: s.rate?.let { "₹${trim(it)}/unit" },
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

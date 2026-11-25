package com.anandu.windsor.ui

import androidx.compose.material.icons.outlined.Settings
import androidx.compose.animation.togetherWith

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.domain.DayStats
import com.anandu.windsor.domain.History
import com.anandu.windsor.domain.Stats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun TripHistory(vm: AppViewModel) {
    val days by vm.days.collectAsState()
    val prefs by vm.prefs.collectAsState()
    var month by remember { mutableStateOf(YearMonth.now()) }
    val byDate = days.associateBy { it.date }
    val today = LocalDate.now()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val latestReading by vm.latest.collectAsState()
        latestReading?.let { EfficiencyCard(days, prefs, it) }

        val weekStart = today.with(DayOfWeek.MONDAY)
        val todayKm = byDate[today]?.km ?: 0.0
        val weekKm = days.filter { !it.date.isBefore(weekStart) }.sumOf { it.km }
        val monthKm = days.filter { YearMonth.from(it.date) == YearMonth.now() }.sumOf { it.km }
        SectionCard {
            StatRow(
                Triple("Today", Fmt.km(todayKm), Palette.green),
                Triple("This week", Fmt.km(weekKm), Palette.text),
                Triple("This month", Fmt.km(monthKm), Palette.text),
            )
        }

        SectionCard("Last 14 days") {
            val last14 = (13 downTo 0).map { today.minusDays(it.toLong()) }
            BarChart(
                values = last14.map { byDate[it]?.km ?: 0.0 },
                labels = last14.map { it.dayOfMonth.toString() },
                labelEvery = 2,
            )
            Gap(6.dp)
            val avg = last14.map { byDate[it]?.km ?: 0.0 }.average()
            Muted("Average %.1f km a day".format(avg))
        }

        val readings by vm.readings.collectAsState()
        val sessions by vm.sessions.collectAsState()
        val trips = remember(readings) { History.trips(readings) }
        val bands = remember(readings) { History.tempBands(readings) }
        val reports = remember(readings, sessions, prefs) { History.months(readings, sessions, prefs) }

        val lifetime = remember(readings, prefs) { com.anandu.windsor.domain.Lifetimes.compute(readings, prefs) }
        LifetimeSavingsCard(lifetime, prefs)

        TripLogCard(trips)

        TempEfficiencyCard(bands)

        MonthlyReportCard(reports)

        // Month calendar with the km driven on each day.
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                    Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.now()) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                }
            }
            Gap(6.dp)
            MonthCalendar(month, byDate, today)
            Gap(12.dp)
            val monthDays = days.filter { YearMonth.from(it.date) == month }
            val totals = Stats.totals(monthDays, prefs)
            StatRow(
                Triple("Driven", Fmt.km(totals.km), Palette.text),
                Triple("Efficiency", totals.kmPerKwh?.let { "%.1f km/kWh".format(it) } ?: "—", Palette.text),
                Triple("Cost / km", totals.costPerKm?.let { Fmt.rsFine(it) } ?: "—", Palette.text),
            )
            Gap(10.dp)
            StatRow(
                Triple("Electricity", Fmt.rs(totals.evCost), Palette.text),
                Triple("Petrol would be", Fmt.rs(totals.petrolCost), Palette.muted),
                Triple("You saved", Fmt.rs(totals.saved), Palette.green),
            )
            Gap(6.dp)
            Muted(
                "Electricity at ₹%.1f/unit with %d%% charging loss; petrol at ₹%.0f/L and %.0f km/L. Change these in Settings."
                    .format(com.anandu.windsor.domain.Tariff.homeRate(prefs), prefs.chargingLossPct.toInt(), prefs.petrolPrice, prefs.petrolKmpl),
            )
        }

        SectionCard("Day by day") {
            val list = days.filter { it.km > 0.05 }.sortedByDescending { it.date }.take(60)
            if (list.isEmpty()) {
                Muted("No driving recorded yet. Daily km appears once the app has seen the odometer change between two readings.")
            }
            list.forEachIndexed { i, d ->
                if (i > 0) HorizontalDivider(color = Palette.outline)
                DayRow(d, prefs)
            }
        }
        Muted("History starts from the day this app was installed. MG doesn't keep a trip log the app can read.")
    }
}

@Composable
private fun DayRow(d: DayStats, prefs: com.anandu.windsor.store.Prefs) {
    val totals = Stats.totals(listOf(d), prefs)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(d.date.format(DateTimeFormatter.ofPattern("EEE, d MMM")), fontWeight = FontWeight.Medium)
            Muted(
                listOfNotNull(
                    d.kmPerKwh?.let { "%.1f km/kWh".format(it) },
                    d.drivingKwh.takeIf { it >= 0.3 }?.let { "%.1f kWh used".format(it) },
                    totals.evCost.takeIf { it > 0 }?.let { "≈ ${Fmt.rs(it)}" },
                ).joinToString(" · ").ifEmpty { "Energy not measured" },
            )
        }
        Text(Fmt.km(d.km), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
    }
}

@Composable
private fun MonthCalendar(month: YearMonth, byDate: Map<LocalDate, DayStats>, today: LocalDate) {
    val first = month.atDay(1)
    val lead = first.dayOfWeek.value - 1 // Monday first
    val cells = lead + month.lengthOfMonth()
    val rows = (cells + 6) / 7
    val maxKm = (1..month.lengthOfMonth()).maxOfOrNull { byDate[month.atDay(it)]?.km ?: 0.0 }?.coerceAtLeast(1.0) ?: 1.0
    Row(Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach {
            Text(
                it.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                Modifier.weight(1f), textAlign = TextAlign.Center, color = Palette.muted, fontSize = 11.sp,
            )
        }
    }
    for (row in 0 until rows) {
        Row(Modifier.fillMaxWidth()) {
            for (col in 0 until 7) {
                val dayNum = row * 7 + col - lead + 1
                Box(Modifier.weight(1f).aspectRatio(0.9f).padding(2.dp)) {
                    if (dayNum in 1..month.lengthOfMonth()) {
                        val date = month.atDay(dayNum)
                        val km = byDate[date]?.km ?: 0.0
                        val intensity = (km / maxKm).toFloat()
                        Column(
                            Modifier.fillMaxSize()
                                .background(
                                    if (km > 0.05) Palette.cyan.copy(alpha = 0.10f + 0.20f * intensity) else Palette.surfaceHigh,
                                    RoundedCornerShape(8.dp),
                                )
                                .then(if (date == today) Modifier.border(1.dp, Palette.cyan, RoundedCornerShape(8.dp)) else Modifier),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "$dayNum", fontSize = 11.sp,
                                color = if (date == today) Palette.cyan else Palette.muted,
                                fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                            )
                            if (km > 0.05) Text("%.0f".format(km), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Trips answers "where am I going, and where have I been?". The switch at the top stays put while
 * the two halves slide: Plan a trip (routes, hills, charging stops) and History (what was driven).
 */
@Composable
fun TripsScreen(vm: AppViewModel, onOpen: (Dest) -> Unit) {
    val mode = NavState.tripsMode
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TopBar("Trips") {
                RoundIconButton(androidx.compose.material.icons.Icons.Outlined.Settings, "Settings", { onOpen(Dest.SETTINGS) })
            }
            Segmented(listOf("Plan a trip", "History"), mode, { NavState.tripsMode = it })
        }
        androidx.compose.animation.AnimatedContent(
            mode, Modifier.weight(1f), label = "tripsMode",
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280)) { it / 5 * dir } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(280)))
                    .togetherWith(androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(200)) { -it / 5 * dir } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)))
            },
        ) { m ->
            if (m == 0) PlanBody(onOpenSettings = { onOpen(Dest.SETTINGS) }) else TripHistory(vm)
        }
    }
}

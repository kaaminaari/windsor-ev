package com.anandu.windsor.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.anandu.windsor.MainActivity
import com.anandu.windsor.R
import com.anandu.windsor.domain.ChargeEta
import com.anandu.windsor.domain.Durations
import com.anandu.windsor.domain.LiveRange
import com.anandu.windsor.domain.LiveRanges
import com.anandu.windsor.domain.Stats
import com.anandu.windsor.security.AuthActivity
import com.anandu.windsor.store.Reading
import com.anandu.windsor.store.Settings
import com.anandu.windsor.store.WindsorDatabase
import com.anandu.windsor.work.CarRepository
import com.anandu.windsor.work.Command

// The app's "paper and ink" palette (ui/Theme.kt), repeated here because Glance takes plain colours.
private val Ink = Color(0xFF161513)
private val Muted = Color(0xFF6B675F)
private val Faint = Color(0xFF9C978C)
private val Paper = Color(0xFFF7F5F0)
private val Track = Color(0xFFE2DED5)
private val Orange = Color(0xFFE2531A)
private val Green = Color(0xFF1F7A47)
private val Amber = Color(0xFFA86400)
private val Red = Color(0xFFC2321D)

/** Eight days of readings: the newest is the car now, the rest give this trip's (or the week's) km/kWh. */
private const val HISTORY_MS = 8 * 24 * 3_600_000L

/**
 * Home-screen card in the app's paper-and-ink look: the battery as a big serif number, the car's
 * own range next to the range at the rate you're actually driving (this trip's km/kWh), a thin
 * charge bar, and Lock/Unlock, AC and Refresh. Lock, Unlock and AC go through the fingerprint
 * check (AuthActivity), so a stray touch on the home screen can't open the car.
 *
 * Readings are collected from Room *inside* provideContent: while a Glance session is alive,
 * update() only recomposes, so a one-shot load would go stale.
 */
class CarWidget : GlanceAppWidget() {
    /** Laid out for the widget's real size, so any resize on the home screen fills properly. */
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val history = WindsorDatabase.get(context).readings().since(System.currentTimeMillis() - HISTORY_MS)
        val busy = CarRepository.get(context).busy
        val account = Settings.get(context).account
        val prefsFlow = Settings.get(context).prefs
        provideContent {
            val readings by history.collectAsState(emptyList())
            val working by busy.collectAsState()
            val acct by account.collectAsState()
            val prefs by prefsFlow.collectAsState()
            val r = readings.lastOrNull()
            Content(
                r, if (r == null) null else LiveRanges.compute(readings),
                r?.let { chargeLeft(it, readings, prefs.targetSocPct) }, working, acct?.pinHash != null,
            )
        }
    }

    /** While charging: how long to the charge limit (and to full), from our estimate or else the car's own. */
    private data class ChargeLeft(val minutes: Long, val pct: Int, val atMs: Long, val fullAtMs: Long?)

    private fun chargeLeft(r: Reading, readings: List<Reading>, target: Int): ChargeLeft? {
        if (r.charging != true) return null
        val eta = ChargeEta.estimate(r, readings.takeLast(40), Stats.latestCapacity(readings), target)
        val min = eta?.toLimitMin ?: eta?.toFullMin ?: r.chargeRemainingMin ?: return null
        val pct = when { eta?.toLimitMin != null -> eta.limitPct; eta != null -> 100; else -> 100 }
        val full = eta?.toFullMin?.takeIf { pct < 100 }?.let { r.timeMs + it * 60_000L }
        return ChargeLeft(Durations.remaining(min, r.timeMs), pct, r.timeMs + min * 60_000L, full)
    }

    private fun clock(ms: Long): String =
        java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))

    /**
     * Layout for every size: a top band (status, battery + both ranges, charge bar, and the car on
     * the right when there's room) over a full-width row of big labelled buttons. The common 4×2
     * home-screen size is about 300 × 133 dp, so the battery and ranges share one row to leave the
     * buttons a full 42 dp.
     */
    @Composable
    private fun Content(r: Reading?, live: LiveRange?, charge: ChargeLeft?, working: String?, hasPin: Boolean) {
        val size = LocalSize.current
        val showCar = size.width >= 240.dp
        val tall = size.height >= 170.dp
        val labels = size.width >= 260.dp
        Box(
            GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp)
                .background(ImageProvider(R.drawable.widget_bg)),
        ) {
            if (r == null) {
                Column(GlanceModifier.fillMaxSize().padding(16.dp).clickable(actionStartActivity<MainActivity>())) {
                    Caption("MG Windsor")
                    Spacer(GlanceModifier.height(6.dp))
                    Text("Open the app to sign in", style = TextStyle(color = ColorProvider(Ink), fontSize = 14.sp))
                }
                return@Box
            }
            val open = actionStartActivity<MainActivity>()
            if (size.height >= 230.dp) {
                // Big (e.g. 4×4): the car across the top, then the numbers large, then big buttons.
                Column(GlanceModifier.fillMaxSize().padding(16.dp)) {
                    Column(GlanceModifier.fillMaxWidth().defaultWeight().clickable(open)) {
                        StatusLine(r, working, charge)
                        Image(
                            ImageProvider(R.drawable.windsor_celadon_small), "Your Windsor",
                            modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(vertical = 4.dp),
                            contentScale = ContentScale.Fit,
                        )
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Battery(r, 60.sp)
                            Spacer(GlanceModifier.width(16.dp))
                            Ranges(r, live, big = true)
                        }
                        if (charge != null) {
                            // The time left, big and in words, with the clock times under the bar.
                            Spacer(GlanceModifier.height(4.dp))
                            Text(
                                "${Durations.words(charge.minutes)} left", maxLines = 1,
                                style = TextStyle(color = ColorProvider(Orange), fontSize = 20.sp, fontWeight = FontWeight.Bold),
                            )
                        }
                        Spacer(GlanceModifier.height(6.dp))
                        ChargeBar(r)
                        Spacer(GlanceModifier.height(6.dp))
                        if (charge != null) ChargeTimes(charge) else TripLine(r, live, TextAlign.Start)
                    }
                    Spacer(GlanceModifier.height(12.dp))
                    Controls(r, working, hasPin, height = 52.dp, labels = labels)
                }
                return@Box
            }
            val v = if (tall) 14.dp else 10.dp
            Column(GlanceModifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = v, bottom = v)) {
                // Status across the full width, so "Charging · 3 hrs and 20 mins to 80%" has room.
                Box(GlanceModifier.fillMaxWidth().clickable(open)) { StatusLine(r, working, charge) }
                Row(GlanceModifier.fillMaxWidth().defaultWeight().clickable(open)) {
                    Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                        Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                            Battery(r, if (tall) 52.sp else 42.sp)
                            Spacer(GlanceModifier.width(12.dp))
                            Ranges(r, live)
                        }
                        ChargeBar(r)
                    }
                    if (showCar) {
                        Column(GlanceModifier.width(if (tall) 140.dp else 104.dp).fillMaxHeight(), horizontalAlignment = Alignment.End) {
                            Image(
                                ImageProvider(R.drawable.windsor_celadon_small), "Your Windsor",
                                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                                contentScale = ContentScale.Fit,
                            )
                            if (tall) { if (charge != null) ChargeTimes(charge, TextAlign.End) else TripLine(r, live) }
                        }
                    }
                }
                Spacer(GlanceModifier.height(if (tall) 12.dp else 8.dp))
                Controls(r, working, hasPin, height = if (tall) 48.dp else 42.dp, labels = labels)
            }
        }
    }

    /** Small mono capitals, like the captions in the app. */
    @Composable
    private fun Caption(text: String, color: Color = Muted, size: TextUnit = 11.sp) =
        Text(
            text.uppercase(), maxLines = 1,
            style = TextStyle(color = ColorProvider(color), fontSize = size, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
        )

    /** "● LOCKED · 2M AGO": the dot carries the state at a glance. */
    @Composable
    private fun StatusLine(r: Reading, working: String?, charge: ChargeLeft?) {
        val (text, color) = when {
            working != null -> working.removeSuffix("…") + "…" to Orange
            charge != null -> "Charging · ${Durations.words(charge.minutes)} to ${charge.pct}%" to Orange
            r.openItems.isNotBlank() -> "${r.openItems.split(',').first().trim()} open" to Amber
            r.locked == false -> "Unlocked · ${ago(r.timeMs)}" to Amber
            r.charging == true -> "Charging · ${ago(r.timeMs)}" to Orange
            r.carOn -> "Driving · ${ago(r.timeMs)}" to Orange
            r.locked == true -> "Locked · ${ago(r.timeMs)}" to Green
            else -> "Updated ${ago(r.timeMs)}" to Faint
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.width(6.dp).height(6.dp).cornerRadius(3.dp).background(color)) {}
            Spacer(GlanceModifier.width(5.dp))
            Caption(text, if (color == Green || color == Faint) Muted else color)
        }
    }

    /** "77%" in big serif; while charging, an orange bolt and the power next to it. */
    @Composable
    private fun Battery(r: Reading, size: TextUnit) {
        val charging = r.charging == true
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                r.socPct?.let { "${it.toInt()}" } ?: "—",
                style = TextStyle(color = ColorProvider(Ink), fontSize = size, fontFamily = FontFamily.Serif),
            )
            Column(GlanceModifier.padding(start = 2.dp, bottom = 8.dp)) {
                if (charging) {
                    Image(
                        ImageProvider(R.drawable.ic_w_bolt), "Charging", GlanceModifier.width(16.dp).height(16.dp),
                        colorFilter = ColorFilter.tint(ColorProvider(Orange)),
                    )
                }
                Text("%", style = TextStyle(color = ColorProvider(Muted), fontSize = 15.sp, fontFamily = FontFamily.Monospace))
            }
        }
    }

    /**
     * Two lines beside the battery: the car's own range, then the range at the trip's km/kWh
     * (or the charging power while charging). Value first in ink, what it is after it, muted.
     */
    @Composable
    private fun Ranges(r: Reading, live: LiveRange?, big: Boolean = false) {
        Column {
            RangeLine(r.rangeKm?.let { "%.0f km".format(it) } ?: "—", "car", big = big)
            val kw = r.chargePowerKw?.takeIf { r.charging == true }
            when {
                kw != null -> RangeLine("%.1f kW".format(kw), "charging", Orange, big)
                live?.rangeKm != null -> RangeLine("%.0f km".format(live.rangeKm), shortSource(live), big = big)
            }
        }
    }

    @Composable
    private fun RangeLine(value: String, what: String, color: Color = Ink, big: Boolean = false) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, maxLines = 1, style = TextStyle(color = ColorProvider(color), fontSize = if (big) 20.sp else 16.sp, fontWeight = FontWeight.Bold))
            Text(
                " $what", maxLines = 1, modifier = GlanceModifier.padding(bottom = if (big) 2.dp else 1.dp),
                style = TextStyle(color = ColorProvider(Muted), fontSize = if (big) 14.sp else 12.sp),
            )
        }
    }

    /** "trip pace" / "7-day pace": says it's a rate-based range, not a trip distance. */
    private fun shortSource(live: LiveRange?) = when (live?.source) {
        com.anandu.windsor.domain.EfficiencySource.WEEK -> "7-day pace"
        else -> "trip pace"
    }

    /** Under the car on a tall widget: the rate the trip range is based on. */
    @Composable
    private fun TripLine(r: Reading, live: LiveRange?, align: TextAlign = TextAlign.End) {
        val text = when {
            live == null -> r.odometerKm?.let { "%,.0f km on the clock".format(it) } ?: return
            live.tripKm != null -> "%.1f km/kWh · %s %.0f km".format(live.kmPerKwh, live.sourceLabel, live.tripKm)
            else -> "%.1f km/kWh · 7-day average".format(live.kmPerKwh)
        }
        Text(
            text, maxLines = 1, modifier = GlanceModifier.fillMaxWidth(),
            style = TextStyle(color = ColorProvider(Muted), fontSize = 11.sp, fontFamily = FontFamily.Monospace, textAlign = align),
        )
    }

    /** "80% by 2:45 PM · full by 4:10 PM". */
    @Composable
    private fun ChargeTimes(c: ChargeLeft, align: TextAlign = TextAlign.Start) {
        Text(
            listOfNotNull("${c.pct}% by ${clock(c.atMs)}", c.fullAtMs?.let { "full by ${clock(it)}" }).joinToString(" · "),
            maxLines = 1, modifier = GlanceModifier.fillMaxWidth(),
            style = TextStyle(color = ColorProvider(Muted), fontSize = 11.sp, fontFamily = FontFamily.Monospace, textAlign = align),
        )
    }

    @Composable
    private fun ChargeBar(r: Reading) {
        val soc = r.socPct
        val color = when {
            r.charging == true -> Orange
            soc != null && soc < 20 -> Red
            soc != null && soc < 40 -> Amber
            else -> Ink
        }
        LinearProgressIndicator(
            progress = ((soc ?: 0.0) / 100).toFloat().coerceIn(0f, 1f),
            modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
            color = ColorProvider(color),
            backgroundColor = ColorProvider(Track),
        )
    }

    /**
     * Three equal pill buttons across the card. Each label says the state, its colour backs it up:
     * filled ink = locked (secure), amber = unlocked, orange = AC running. Tapping does the opposite
     * (after the fingerprint check), as the accessibility description says.
     */
    @Composable
    private fun Controls(r: Reading, working: String?, hasPin: Boolean, height: androidx.compose.ui.unit.Dp, labels: Boolean) {
        val enabled = working == null && hasPin
        val locked = r.locked == true
        val acOn = r.climateOn == true
        val context = LocalContext.current
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PillButton(
                icon = if (locked) R.drawable.ic_w_lock else R.drawable.ic_w_unlock,
                label = when (r.locked) { true -> "Locked"; false -> "Unlocked"; null -> "Lock" }.takeIf { labels },
                description = if (locked) "Unlock (fingerprint)" else "Lock (fingerprint)",
                fill = when { locked -> Ink; r.locked == false -> Amber.copy(alpha = 0.16f); else -> Track },
                tint = when { locked -> Paper; r.locked == false -> Amber; else -> Ink },
                enabled = enabled, height = height,
                action = actionStartActivity(AuthActivity.intent(context, if (locked) Command.UNLOCK else Command.LOCK)),
            )
            Spacer(GlanceModifier.width(8.dp))
            PillButton(
                icon = R.drawable.ic_w_ac, label = (if (acOn) "AC on" else "AC off").takeIf { labels },
                description = if (acOn) "Turn AC off" else "Turn AC on",
                fill = if (acOn) Orange else Track, tint = if (acOn) Paper else Ink,
                enabled = enabled, height = height,
                action = actionStartActivity(AuthActivity.intent(context, if (acOn) Command.AC_OFF else Command.AC_ON)),
            )
            Spacer(GlanceModifier.width(8.dp))
            if (working != null) {
                Box(
                    GlanceModifier.defaultWeight().height(height).cornerRadius(height / 2).background(Track),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(GlanceModifier.width(20.dp).height(20.dp), color = ColorProvider(Orange))
                }
            } else {
                PillButton(
                    icon = R.drawable.ic_w_refresh, label = "Refresh".takeIf { labels }, description = "Refresh",
                    fill = Track, tint = Ink, enabled = true, height = height, action = actionRunCallback<RefreshAction>(),
                )
            }
        }
    }

    @Composable
    private fun androidx.glance.layout.RowScope.PillButton(
        icon: Int, label: String?, description: String, fill: Color, tint: Color,
        enabled: Boolean, height: androidx.compose.ui.unit.Dp, action: Action,
    ) {
        val color = if (enabled) tint else Faint
        Row(
            GlanceModifier.defaultWeight().height(height).cornerRadius(height / 2).background(fill)
                .let { if (enabled) it.clickable(action) else it },
            horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(icon), description, GlanceModifier.width(20.dp).height(20.dp), colorFilter = ColorFilter.tint(ColorProvider(color)))
            if (label != null) {
                Spacer(GlanceModifier.width(6.dp))
                Text(label, maxLines = 1, style = TextStyle(color = ColorProvider(color), fontSize = 13.sp, fontWeight = FontWeight.Medium))
            }
        }
    }

    private fun ago(ms: Long): String {
        val m = (System.currentTimeMillis() - ms) / 60_000
        return when {
            m < 1 -> "now"
            m < 60 -> "${m}m ago"
            m < 48 * 60 -> "${m / 60}h ago"
            else -> "${m / (24 * 60)}d ago"
        }
    }
}

class CarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CarWidget()
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        runCatching { CarRepository.get(context).refresh(force = true) }
        CarWidget().updateAll(context)
    }
}

object WidgetUpdater {
    /** Called after every saved reading so the "x min ago" label and values redraw. */
    suspend fun refresh(context: Context) = runCatching {
        if (GlanceAppWidgetManager(context).getGlanceIds(CarWidget::class.java).isNotEmpty()) CarWidget().updateAll(context)
    }
}

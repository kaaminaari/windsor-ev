package com.anandu.windsor.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.content.ContextCompat
import com.anandu.windsor.MainActivity
import com.anandu.windsor.R
import com.anandu.windsor.domain.Durations
import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import kotlin.math.roundToInt

/**
 * A live, ongoing notification while the car charges. On Android 16+ it is a "Live Update":
 * a ProgressStyle notification that asks to be promoted, which ColorOS shows in Live Alerts
 * (the pill at the top of the screen) and Android shows as a status-bar chip. Older Android
 * gets the same content as a plain ongoing progress notification.
 *
 * It is refreshed after every reading (every 5 minutes while charging) and removed when
 * charging stops; the separate "Charging stopped" alert still fires then.
 */
object LiveCharge {
    const val CHANNEL = "live_charging"
    const val NOTIFICATION_ID = 4242

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Live charging", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Battery %, power and time to full while the car charges"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
    }

    /** Our latest time-to-charge (see domain/ChargeEta) and the reading it was worked out from. */
    @Volatile var lastEta: com.anandu.windsor.domain.ChargeEta.Eta? = null
    @Volatile private var lastEtaAtMs: Long = 0

    fun update(context: Context, r: Reading, prefs: Prefs, addedKwh: Double?, eta: com.anandu.windsor.domain.ChargeEta.Eta? = null) {
        lastEta = eta
        lastEtaAtMs = r.timeMs
        if (r.charging != true) {
            clear(context)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        post(context, r, prefs, addedKwh)
        // Keep checking every 2 minutes for as long as the car charges.
        LiveChargeService.start(context)
    }

    /** Post or replace the charging notification without touching the service. */
    fun post(context: Context, r: Reading, prefs: Prefs, addedKwh: Double?, checkedMs: Long = r.timeMs) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, build(context, r, prefs, addedKwh, checkedMs))
    }

    /**
     * Between real readings, move the battery % on from the last reading at its charging power, so
     * the notification keeps climbing. The next real reading replaces the estimate.
     */
    fun estimate(real: Reading, nowMs: Long = System.currentTimeMillis()): Reading {
        val kw = real.chargePowerKw ?: return real
        val soc = real.socPct ?: return real
        val capacity = real.energyKwh?.takeIf { soc >= 20 }?.let { it / soc * 100 } ?: 51.8
        val hours = ((nowMs - real.timeMs) / 3_600_000.0).coerceIn(0.0, 0.25)
        // The car's power figure is pack voltage × current, i.e. what reaches the cells (it matches the kWh gained).
        val added = kw * hours
        val newSoc = (soc + added / capacity * 100).coerceAtMost(100.0)
        return real.copy(
            socPct = newSoc,
            energyKwh = real.energyKwh?.plus(added),
            rangeKm = real.rangeKm?.let { if (soc > 0) it * newSoc / soc else it },
        )
    }

    /** Whether the system will show our ongoing notifications as Live Updates (null = unknown on this Android). */
    fun canPromote(context: Context): Boolean? = runCatching {
        val nm = context.getSystemService(NotificationManager::class.java)
        NotificationManager::class.java.getMethod("canPostPromotedNotifications").invoke(nm) as Boolean
    }.getOrNull()

    fun clear(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    fun build(context: Context, r: Reading, prefs: Prefs, addedKwh: Double?, checkedMs: Long = r.timeMs): Notification {
        val soc = (r.socPct ?: 0.0).roundToInt().coerceIn(0, 100)
        val target = prefs.targetSocPct.coerceIn(50, 100)
        // Our estimate, timed from the reading it came from; the car's own figure only if we have none.
        val eta = lastEta?.takeIf { it.limitPct == target }
        val etaAt = if (eta != null) lastEtaAtMs else checkedMs
        fun clock(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
        val kw = r.chargePowerKw
        val type = if ((kw ?: 0.0) > 8 || r.pileSupplier != null) "DC" else "AC"
        // What it's counting down to: the charge limit, or 100 % once past the limit, or the car's own figure.
        val (goalPct, goalMin) = when {
            eta?.toLimitMin != null -> target to eta.toLimitMin
            eta?.toFullMin != null -> 100 to eta.toFullMin
            eta == null && r.chargeRemainingMin != null -> 100 to r.chargeRemainingMin
            else -> null to null
        }
        val left = goalMin?.let { Durations.words(Durations.remaining(it, etaAt)) }
        // Title: the time left in words. Text: where it is now and when it gets there.
        val title = when {
            left != null && goalPct == target -> "$left to $target%"
            left != null -> "$left to full"
            else -> "Charging"
        }
        val text = listOfNotNull(
            "$soc% now",
            kw?.let { "%.1f kW %s".format(it, type) },
            goalMin?.let { "$goalPct% by ${clock(etaAt + it * 60_000L)}" },
            eta?.toFullMin?.takeIf { goalPct == target && target < 100 }?.let { "full by ${clock(etaAt + it * 60_000L)}" },
        ).joinToString(" · ")
        val sub = listOfNotNull(
            addedKwh?.takeIf { it >= 0.1 }?.let { "+%.1f kWh".format(it) },
            r.rangeKm?.let { "%.0f km range".format(it) },
        ).joinToString(" · ").ifEmpty { null }
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply { sub?.let { setSubText(it) } }
            .setCategory(Notification.CATEGORY_PROGRESS)
            // The app's signal orange (charging is "live" in its paper-and-ink palette) and the car itself.
            .setColor(ORANGE)
            .setLargeIcon(Icon.createWithResource(context, R.drawable.notif_car))
            // Times are written in words and refreshed with each check, so no ticking number clock.
            .setShowWhen(false)
        if (Build.VERSION.SDK_INT >= 36) {
            val track = Color.parseColor("#B9B3A6")
            val style = Notification.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(soc)
                .setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_w_bolt))
                .setProgressSegments(
                    listOf(
                        Notification.ProgressStyle.Segment(target).setColor(ORANGE),
                        Notification.ProgressStyle.Segment(100 - target).setColor(track),
                    ).filter { it.length > 0 },
                )
                .setProgressPoints(listOf(Notification.ProgressStyle.Point(target).setColor(Color.parseColor("#161513"))))
            b.setStyle(style)
                .setShortCriticalText("$soc%")
                // Notification.EXTRA_REQUEST_PROMOTED_ONGOING; the builder method only arrived in 36.1.
                .addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            // Android 16 QPR1+ has a real builder method; call it when present.
            runCatching { Notification.Builder::class.java.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType).invoke(b, true) }
        } else {
            b.setProgress(100, soc, false)
        }
        return b.build()
    }

    /** #E2531A as a plain int (Color.parseColor isn't available in unit tests). */
    private const val ORANGE = 0xFFE2531A.toInt()
}

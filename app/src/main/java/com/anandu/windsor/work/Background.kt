package com.anandu.windsor.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.anandu.windsor.MainActivity
import com.anandu.windsor.R
import com.anandu.windsor.domain.Alert
import com.anandu.windsor.domain.AlertChannels
import com.anandu.windsor.mg.MgLoginRejected
import com.anandu.windsor.store.Settings
import java.util.concurrent.TimeUnit

class PollWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        CarRepository.get(applicationContext).refresh()
        // New trips can create a departure habit, so the next suggestion is re-booked after each poll.
        runCatching { PrecoolSuggestWorker.plan(applicationContext) }
        Result.success()
    } catch (e: MgLoginRejected) {
        // Wrong password or daily limit: retrying would only burn more of the day's attempts.
        Result.failure()
    } catch (e: Exception) {
        // The car is often asleep or out of network; the next scheduled poll will try again.
        Result.success()
    }
}

object Scheduler {
    private const val PERIODIC = "poll"
    private const val CHARGING_FOLLOW_UP = "poll-charging"
    private const val CHARGING_FOLLOW_UP_MINUTES = 5L

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** (Re)start the regular poll. [replace] applies a changed interval. */
    fun start(context: Context, replace: Boolean = false) {
        val minutes = Settings.get(context).prefs.value.pollMinutes.coerceAtLeast(15).toLong()
        val request = PeriodicWorkRequestBuilder<PollWorker>(minutes, TimeUnit.MINUTES)
            .setConstraints(network)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        WorkManager.getInstance(context).cancelUniqueWork(CHARGING_FOLLOW_UP)
    }

    /** While charging, look again sooner than the regular interval so "charging done" arrives on time. */
    fun afterPoll(context: Context, charging: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (charging) {
            val request = OneTimeWorkRequestBuilder<PollWorker>()
                .setInitialDelay(CHARGING_FOLLOW_UP_MINUTES, TimeUnit.MINUTES)
                .setConstraints(network)
                .build()
            wm.enqueueUniqueWork(CHARGING_FOLLOW_UP, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

object Notifier {
    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        listOf(
            Triple(AlertChannels.CHARGING, "Charging", "Charging finished, target reached, battery low"),
            Triple(AlertChannels.SECURITY, "Security", "Car left unlocked or open, lights on, alarm, Guard mode"),
            Triple(AlertChannels.HEALTH, "Car health", "Low tyre pressure, possible slow puncture and weak 12V battery"),
            Triple(AlertChannels.COMFORT, "Pre-cool suggestions", "Offers to cool the car shortly before you usually leave"),
        ).forEach { (id, name, desc) ->
            nm.createNotificationChannel(
                NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply { description = desc },
            )
        }
    }

    fun show(context: Context, alert: Alert) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, alert.channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(alert.title)
            .setContentText(alert.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(alert.key.hashCode(), notification)
    }

    const val PRECOOL_SUGGEST_ID = 4343

    /** A question with a Start AC button; the button goes through the fingerprint screen before sending. */
    fun showPrecoolSuggestion(context: Context, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val start = PendingIntent.getActivity(
            context, 1,
            com.anandu.windsor.security.AuthActivity.intent(context, Command.AC_ON)
                .putExtra(com.anandu.windsor.security.AuthActivity.EXTRA_DISMISS, PRECOOL_SUGGEST_ID),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, AlertChannels.COMFORT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .addAction(R.drawable.ic_w_ac, "Start AC", start)
            .setAutoCancel(true)
            .setTimeoutAfter(45 * 60_000L)
            .build()
        NotificationManagerCompat.from(context).notify(PRECOOL_SUGGEST_ID, notification)
    }
}

/** Evening check: if the battery is below the reminder level and the car isn't plugged in, say so. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = Settings.get(applicationContext)
        val prefs = settings.prefs.value
        if (prefs.reminderOn && settings.account.value != null) {
            val reading = runCatching { CarRepository.get(applicationContext).refresh() }.getOrNull()
                ?: com.anandu.windsor.store.WindsorDatabase.get(applicationContext).readings().latestNow()
            val soc = reading?.socPct
            if (soc != null && soc < prefs.reminderBelowPct && reading.pluggedIn != true && reading.charging != true) {
                Notifier.show(
                    applicationContext,
                    Alert(
                        "reminder", AlertChannels.CHARGING, "Plug in tonight",
                        "Battery at ${soc.toInt()}%, ${reading.rangeKm?.toInt() ?: "—"} km range.",
                    ),
                )
            }
        }
        DailyJobs.schedule(applicationContext)
        return Result.success()
    }
}

/** Weekday pre-cool: switches the AC on at the chosen time. */
class PrecoolWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = Settings.get(applicationContext)
        val prefs = settings.prefs.value
        val today = java.time.LocalDate.now().dayOfWeek.value - 1 // 0 = Monday
        if (prefs.precoolOn && settings.account.value?.pinHash != null && prefs.precoolDays and (1 shl today) != 0) {
            val text = try {
                CarRepository.get(applicationContext).run(Command.AC_ON)
                "AC is on and cooling the cabin."
            } catch (e: Exception) {
                "Couldn't start the AC: ${e.message ?: "no reply from the car"}"
            }
            Notifier.show(applicationContext, Alert("precool", AlertChannels.CHARGING, "Pre-cool", text))
        }
        DailyJobs.schedule(applicationContext)
        return Result.success()
    }
}

/**
 * Pre-cool suggestion. "plan" works out the next usual departure from the trip log and books a
 * "fire" run 15 minutes before it. "fire" checks the car is parked, hot and not already cooling,
 * then asks; the AC only starts if the user taps Start AC and passes the fingerprint check.
 */
class PrecoolSuggestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val settings = Settings.get(ctx)
        val prefs = settings.prefs.value
        if (!prefs.precoolSuggest || settings.account.value?.pinHash == null) return Result.success()
        if (inputData.getString(KEY_MODE) == MODE_FIRE) {
            runCatching { suggest(inputData.getLong(KEY_DEPARTS, 0)) }
        }
        plan(ctx)
        return Result.success()
    }

    private suspend fun suggest(departsMs: Long) {
        val ctx = applicationContext
        val prefs = Settings.get(ctx).prefs.value
        val departs = java.time.Instant.ofEpochMilli(departsMs).atZone(java.time.ZoneId.systemDefault())
        // Scheduled pre-cool already covers this departure.
        val day = departs.dayOfWeek.value - 1
        val scheduledMin = prefs.precoolMinuteOfDay
        val depMin = departs.hour * 60 + departs.minute
        if (prefs.precoolOn && prefs.precoolDays and (1 shl day) != 0 && kotlin.math.abs(scheduledMin - depMin) <= 60) return
        val r = runCatching { CarRepository.get(ctx).refresh() }.getOrNull()
            ?: com.anandu.windsor.store.WindsorDatabase.get(ctx).readings().latestNow() ?: return
        if (r.carOn || r.climateOn == true) return
        val inside = r.interiorTemp
        val outside = r.exteriorTemp
        val hot = (inside != null && inside >= 30) || (outside != null && outside >= 28) || (inside == null && outside == null)
        if (!hot) return
        val time = departs.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
        val temp = inside?.let { "It's $it°C inside. " } ?: outside?.let { "It's $it°C outside. " } ?: ""
        Notifier.showPrecoolSuggestion(ctx, "Cool the car before you leave?", "You usually leave around $time. ${temp}Tap Start AC to cool the cabin.")
    }

    companion object {
        private const val KEY_MODE = "mode"
        private const val KEY_DEPARTS = "departs"
        private const val MODE_PLAN = "plan"
        private const val MODE_FIRE = "fire"
        private const val PLAN = "precool-suggest-plan"
        private const val FIRE = "precool-suggest-fire"
        const val LEAD_MIN = 15L

        /** Book the next suggestion from the trip log (or cancel when turned off). */
        suspend fun plan(context: Context) {
            val wm = WorkManager.getInstance(context)
            val prefs = Settings.get(context).prefs.value
            if (!prefs.precoolSuggest) { wm.cancelUniqueWork(FIRE); return }
            val now = java.time.ZonedDateTime.now()
            val readings = com.anandu.windsor.store.WindsorDatabase.get(context).readings()
                .between(now.minusDays(29).toInstant().toEpochMilli(), now.toInstant().toEpochMilli())
            val departs = com.anandu.windsor.domain.Departures.nextFromTrips(com.anandu.windsor.domain.History.trips(readings), now, LEAD_MIN)
            if (departs == null) { wm.cancelUniqueWork(FIRE); return }
            val delay = java.time.Duration.between(now, departs.minusMinutes(LEAD_MIN)).toMillis().coerceAtLeast(0)
            val request = OneTimeWorkRequestBuilder<PrecoolSuggestWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(androidx.work.workDataOf(KEY_MODE to MODE_FIRE, KEY_DEPARTS to departs.toInstant().toEpochMilli()))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniqueWork(FIRE, ExistingWorkPolicy.REPLACE, request)
        }

        /** Re-plan soon, off the main thread (after settings change or app start). */
        fun replan(context: Context) {
            val request = OneTimeWorkRequestBuilder<PrecoolSuggestWorker>()
                .setInputData(androidx.work.workDataOf(KEY_MODE to MODE_PLAN))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(PLAN, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

/**
 * The reminder and pre-cool runs are one-off jobs re-armed for their next time after each run
 * (WorkManager can be a few minutes late; exact alarms would need an extra permission).
 */
object DailyJobs {
    private const val REMINDER = "daily-reminder"
    private const val PRECOOL = "daily-precool"

    fun schedule(context: Context) {
        val prefs = Settings.get(context).prefs.value
        val wm = WorkManager.getInstance(context)
        if (prefs.reminderOn) {
            wm.enqueueUniqueWork(REMINDER, ExistingWorkPolicy.REPLACE, request<ReminderWorker>(delayTo(prefs.reminderMinuteOfDay) { true }))
        } else wm.cancelUniqueWork(REMINDER)
        if (prefs.precoolOn && prefs.precoolDays != 0) {
            val delay = delayTo(prefs.precoolMinuteOfDay) { day -> prefs.precoolDays and (1 shl day) != 0 }
            wm.enqueueUniqueWork(PRECOOL, ExistingWorkPolicy.REPLACE, request<PrecoolWorker>(delay))
        } else wm.cancelUniqueWork(PRECOOL)
        PrecoolSuggestWorker.replan(context)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(REMINDER)
        WorkManager.getInstance(context).cancelUniqueWork(PRECOOL)
    }

    private inline fun <reified W : androidx.work.ListenableWorker> request(delayMs: Long) =
        OneTimeWorkRequestBuilder<W>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()

    /** Milliseconds until the next [minuteOfDay] that falls on a day [allowed] accepts (0 = Monday). */
    internal fun delayTo(minuteOfDay: Int, now: java.time.LocalDateTime = java.time.LocalDateTime.now(), allowed: (Int) -> Boolean): Long {
        val time = java.time.LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        var next = now.toLocalDate().atTime(time)
        if (!next.isAfter(now.plusSeconds(30))) next = next.plusDays(1)
        repeat(7) { if (!allowed(next.dayOfWeek.value - 1)) next = next.plusDays(1) }
        return java.time.Duration.between(now, next).toMillis()
    }
}

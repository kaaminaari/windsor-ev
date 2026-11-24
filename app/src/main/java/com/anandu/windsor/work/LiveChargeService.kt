package com.anandu.windsor.work

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.anandu.windsor.store.Reading
import com.anandu.windsor.store.Settings
import com.anandu.windsor.store.WindsorDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs only while the car charges: asks the car for a fresh reading every [POLL_MS] and, in
 * between, re-posts the charging notification every [TICK_MS] with an estimated battery %, so the
 * Live Alert keeps moving. The countdown to full ticks by itself (a system chronometer).
 *
 * It is a foreground service so Android doesn't pause it; it shares the charging notification,
 * so it adds nothing extra to the shade. It stops itself as soon as a reading shows charging has
 * ended, or after [GIVE_UP] failed checks in a row (car out of network).
 */
class LiveChargeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val latest = runCatching { kotlinx.coroutines.runBlocking { WindsorDatabase.get(this@LiveChargeService).readings().latestNow() } }.getOrNull()
        val prefs = Settings.get(this).prefs.value
        // A service started with startForegroundService must go foreground promptly, even to stop at once.
        val notification = latest?.let { LiveCharge.build(this, it, prefs, null) }
            ?: android.app.Notification.Builder(this, LiveCharge.CHANNEL).setSmallIcon(com.anandu.windsor.R.drawable.ic_notification).setContentTitle("Checking charging…").build()
        ServiceCompat.startForeground(this, LiveCharge.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (latest?.charging != true) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (loop?.isActive != true) loop = scope.launch { run(latest) }
        return START_NOT_STICKY
    }

    private suspend fun run(first: Reading) {
        val repo = CarRepository.get(this)
        val db = WindsorDatabase.get(this)
        var real = first
        var failures = 0
        while (true) {
            // Estimated updates until the next real check is due.
            while (System.currentTimeMillis() - real.timeMs < POLL_MS) {
                delay(TICK_MS)
                val added = db.sessions().open()?.energyAddedKwh
                val est = LiveCharge.estimate(real)
                val extra = (est.energyKwh ?: 0.0) - (real.energyKwh ?: 0.0)
                LiveCharge.post(this, est, Settings.get(this).prefs.value, added?.plus(extra), real.timeMs)
            }
            val fresh = runCatching { repo.refresh(force = true) }.getOrNull()
            if (fresh == null) {
                if (++failures >= GIVE_UP) break
                // Try again on the next tick rather than waiting a full interval.
                real = real.copy(timeMs = System.currentTimeMillis() - POLL_MS + TICK_MS)
                continue
            }
            failures = 0
            if (fresh.charging != true) break
            real = fresh
        }
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        // If charging ended, the last reading's update already removed the notification.
        val charging = runCatching { kotlinx.coroutines.runBlocking { WindsorDatabase.get(this@LiveChargeService).readings().latestNow()?.charging } }.getOrNull()
        if (charging != true) LiveCharge.clear(this)
        super.onDestroy()
    }

    companion object {
        const val POLL_MS = 2 * 60_000L
        const val TICK_MS = 30_000L
        private const val GIVE_UP = 5

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, LiveChargeService::class.java)) }
        }
    }
}

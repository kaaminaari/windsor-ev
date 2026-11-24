package com.anandu.windsor.ui

import android.app.Application
import android.net.Uri
import com.anandu.windsor.domain.Export
import com.anandu.windsor.work.DailyJobs
import kotlinx.coroutines.withContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anandu.windsor.domain.DayStats
import com.anandu.windsor.domain.Stats
import com.anandu.windsor.mg.MgCommandIndeterminate
import com.anandu.windsor.mg.MgCrypto
import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import com.anandu.windsor.store.Settings
import com.anandu.windsor.store.WindsorDatabase
import com.anandu.windsor.work.CarRepository
import com.anandu.windsor.work.Command
import com.anandu.windsor.work.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings.get(app)
    private val db = WindsorDatabase.get(app)
    private val repo = CarRepository.get(app)

    val account = settings.account
    val prefs = settings.prefs
    val capabilities = settings.capabilities
    val carImage = settings.carImage
    val busy = repo.busy

    val latest: StateFlow<Reading?> = db.readings().latest()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val readings: StateFlow<List<Reading>> = db.readings().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val days: StateFlow<List<DayStats>> = db.readings().all()
        .map { Stats.days(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val sessions = db.sessions().all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    /** A one-off line for the snackbar. */
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }
    /** A short note to the user, shown as a toast. */
    fun say(text: String) { Toasts.show(ToastKind.INFO, text) }
    private fun fail(title: String, why: String?) { Toasts.show(ToastKind.ERROR, title, why) }

    val lastError: String? get() = settings.lastError

    private val _signingIn = MutableStateFlow(false)
    val signingIn: StateFlow<Boolean> = _signingIn.asStateFlow()

    private val _signInError = MutableStateFlow<String?>(null)
    val signInError: StateFlow<String?> = _signInError.asStateFlow()

    fun signIn(phone: String, password: String, pin: String) {
        if (_signingIn.value) return
        _signingIn.value = true
        _signInError.value = null
        viewModelScope.launch {
            try {
                repo.signIn(phone, password, pin)
                Scheduler.start(getApplication(), replace = true)
                refresh()
            } catch (e: Exception) {
                _signInError.value = e.message ?: "Could not sign in"
            } finally {
                _signingIn.value = false
            }
        }
    }

    /** [force] is for the refresh button; automatic refreshes reuse a reading under 3 minutes old. */
    fun refresh(force: Boolean = false) {
        viewModelScope.launch {
            try {
                repo.refresh(force)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e // the screen closed or the app restarted: not a failure
            } catch (e: Exception) {
                fail("Couldn't reach the car", e.message)
            }
        }
    }

    /** Sends [command], with one toast that says it is on its way and then turns into the result. */
    fun run(command: Command) {
        val (doing, done) = phrases(command)
        val toast = Toasts.show(ToastKind.LOADING, doing, "Sending to your car. This takes 10–30 seconds.")
        viewModelScope.launch {
            try {
                repo.run(command)
                Toasts.update(toast, ToastKind.SUCCESS, done)
            } catch (e: MgCommandIndeterminate) {
                Toasts.update(toast, ToastKind.ERROR, "MG didn't confirm it", "Check the car's status before trying again.")
            } catch (e: Exception) {
                Toasts.update(toast, ToastKind.ERROR, "${command.label} failed", e.message)
            }
        }
    }

    private fun phrases(c: Command): Pair<String, String> = when (c) {
        Command.LOCK -> "Locking…" to "Locked"
        Command.UNLOCK -> "Unlocking…" to "Unlocked"
        Command.AC_ON -> "Starting cooling…" to "Cooling is on"
        Command.AC_OFF -> "Stopping cooling…" to "Cooling is off"
        Command.FIND -> "Finding your car…" to "Your car is honking and flashing"
        Command.TAILGATE -> "Opening the boot…" to "Boot is open"
        Command.WINDOWS_CLOSE -> "Closing the windows…" to "Windows closed"
        Command.WINDOWS_OPEN -> "Opening the windows…" to "Windows open"
        Command.SEATS_ON -> "Turning on seat ventilation…" to "Seat ventilation sent"
        Command.SEATS_OFF -> "Turning off seat ventilation…" to "Seat ventilation off"
    }

    fun savePrefs(p: Prefs) {
        val old = settings.prefs.value
        settings.savePrefs(p)
        if (p.pollMinutes != old.pollMinutes) Scheduler.start(getApplication(), replace = true)
        if (p.reminderOn != old.reminderOn || p.reminderMinuteOfDay != old.reminderMinuteOfDay ||
            p.precoolOn != old.precoolOn || p.precoolMinuteOfDay != old.precoolMinuteOfDay || p.precoolDays != old.precoolDays
        ) DailyJobs.schedule(getApplication())
    }

    /** Guard mode remembers where the car is now and alerts when it leaves. */
    fun setGuard(on: Boolean) {
        val r = latest.value
        val p = settings.prefs.value
        settings.savePrefs(
            if (on) p.copy(guardOn = true, guardLat = r?.latitude, guardLon = r?.longitude, guardOdometerKm = r?.odometerKm)
            else p.copy(guardOn = false, guardLat = null, guardLon = null, guardOdometerKm = null),
        )
        settings.firedAlerts = settings.firedAlerts - "guard"
        say(if (on) "Guard on. You'll be alerted if the car moves." else "Guard off")
    }

    /** Writes every reading and charging session as CSV to the file the user picked. */
    fun exportCsv(uri: Uri) {
        viewModelScope.launch {
            try {
                val n = withContext(Dispatchers.IO) {
                    val readings = db.readings().allNow()
                    val sessions = db.sessions().allNow()
                    getApplication<Application>().contentResolver.openOutputStream(uri)!!.bufferedWriter().use { out ->
                        Export.write(out, readings, sessions)
                    }
                    readings.size
                }
                say("Exported $n readings")
            } catch (e: Exception) {
                fail("Export failed", e.message)
            }
        }
    }

    fun setPin(pin: String) {
        try {
            settings.setPinHash(if (pin.isBlank()) null else MgCrypto.hashControlPin(pin))
            say(if (pin.isBlank()) "PIN removed" else "PIN saved")
        } catch (e: Exception) {
            e.message?.let { fail("Couldn't save the PIN", it) }
        }
    }

    fun signOut() {
        Scheduler.stop(getApplication())
        DailyJobs.cancel(getApplication())
        settings.signOut()
    }

    fun setSessionPublic(id: Long, public: Boolean) {
        viewModelScope.launch { db.sessions().setPublic(id, public) }
    }

    /** A session's own price: [perUnit] in ₹ per unit, or [total] ₹ paid (either may be null). */
    fun setSessionPrice(id: Long, perUnit: Double?, total: Double?) {
        viewModelScope.launch { db.sessions().setPrice(id, perUnit?.takeIf { it > 0 }, total?.takeIf { it > 0 }) }
    }

    fun deleteSession(id: Long) {
        viewModelScope.launch { db.sessions().delete(id) }
    }
}

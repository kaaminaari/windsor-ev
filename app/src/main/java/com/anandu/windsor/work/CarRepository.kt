package com.anandu.windsor.work

import android.content.Context
import com.anandu.windsor.domain.Alerts
import com.anandu.windsor.mg.CarStatus
import com.anandu.windsor.mg.MgClient
import com.anandu.windsor.mg.MgCrypto
import com.anandu.windsor.mg.MgException
import com.anandu.windsor.store.Account
import com.anandu.windsor.store.ChargeSession
import com.anandu.windsor.store.Reading
import com.anandu.windsor.store.Settings
import com.anandu.windsor.store.WindsorDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class Command(val label: String) {
    LOCK("Lock"), UNLOCK("Unlock"), AC_ON("AC on"), AC_OFF("AC off"), FIND("Find my car"),
    TAILGATE("Open tailgate"), WINDOWS_CLOSE("Close windows"), WINDOWS_OPEN("Open windows"), SEATS_ON("Seat ventilation on"), SEATS_OFF("Seat ventilation off"),
}

/**
 * The one place that talks to MG. A single mutex serialises every call, because the
 * MG session serves one outstanding request at a time and the background poll and a
 * button press can otherwise collide.
 */
class CarRepository private constructor(private val context: Context) {
    private val settings = Settings.get(context)
    private val db = WindsorDatabase.get(context)
    private val mutex = Mutex()

    private val _busy = MutableStateFlow<String?>(null)
    /** What we are doing right now ("Refreshing…", "Locking…"), or null when idle. */
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /**
     * Usable pack used to estimate kWh from % until the car has reported a measured value.
     * Windsors come with 38 or 52.9 kWh packs (this user's measures ~51.8 kWh usable);
     * the smaller one is the safer guess.
     */
    private val defaultCapacityKwh = 37.3

    private fun client(account: Account) = MgClient(
        phone = account.phone,
        password = account.password,
        vin = account.vin,
        pinHash = account.pinHash,
        session = settings.session,
        onSession = { settings.session = it },
    )

    /** First-time setup: log in, find the car, learn its controls, and check the PIN if one was given. */
    suspend fun signIn(phone: String, password: String, pin: String?): Account = mutex.withLock {
        val pinHash = pin?.takeIf { it.isNotBlank() }?.let { MgCrypto.hashControlPin(it) }
        val c = MgClient(phone, password, vin = null, pinHash = pinHash, session = null, onSession = { settings.session = it })
        c.login()
        val vehicles = c.vehicles()
        val car = vehicles.firstOrNull { it.model?.contains("windsor", true) == true } ?: vehicles.firstOrNull()
            ?: throw MgException("No car is linked to this MG account")
        c.vin = car.vin
        runCatching { c.capabilities() }.getOrNull()?.let { settings.saveCapabilities(it) }
        val account = Account(
            phone = MgCrypto.normalizePhone(phone),
            password = password,
            pinHash = pinHash,
            vin = car.vin,
            carName = car.model?.let { prettyModel(it) } ?: car.name,
            colorName = car.colorName,
        )
        settings.saveAccount(account)
        account
    }

    private fun prettyModel(model: String): String =
        if (model.contains("windsor", true)) "MG Windsor" else model.lowercase().replaceFirstChar { it.uppercase() }

    /**
     * Poll the car, store the reading, update charging sessions, and fire any alerts.
     * Unless [force]d (the refresh button), a reading under [MIN_GAP_MS] old is reused:
     * sign-in, app resume and the first background run all land within seconds, and
     * each real poll wakes the car's modem.
     */
    suspend fun refresh(force: Boolean = false): Reading? {
        val account = settings.account.value ?: return null
        return mutex.withLock {
            if (!force) {
                db.readings().latestNow()?.takeIf { System.currentTimeMillis() - it.timeMs < MIN_GAP_MS }?.let { return@withLock it }
            }
            _busy.value = "Refreshing…"
            try {
                val c0 = client(account)
                val status = c0.status(includeCharge = true)
                val reading = save(status)
                // Capabilities saved before the vehicle-record fix read as all-off; learn them once more.
                if (!settings.capabilitiesChecked) {
                    runCatching { c0.capabilities() }.getOrNull()?.let { settings.saveCapabilities(it); settings.capabilitiesChecked = true }
                }
                settings.lastError = null
                reading
            } catch (e: Exception) {
                settings.lastError = e.message ?: e.javaClass.simpleName
                throw e
            } finally {
                _busy.value = null
            }
        }
    }

    suspend fun run(command: Command) {
        val account = settings.account.value ?: throw MgException("Not signed in")
        mutex.withLock {
            _busy.value = "${command.label}…"
            try {
                val c = client(account)
                when (command) {
                    Command.LOCK -> c.doorLock(true)
                    Command.UNLOCK -> c.doorLock(false)
                    Command.AC_ON -> c.climate(true, settings.prefs.value.acTempC)
                    Command.AC_OFF -> c.climate(false)
                    Command.FIND -> c.findMyCar()
                    Command.TAILGATE -> c.releaseTailgate()
                    Command.WINDOWS_CLOSE -> c.windows(false, settings.capabilities.value.windowParamIds.ifEmpty { listOf(9, 10, 11, 12) })
                    Command.WINDOWS_OPEN -> c.windows(true, settings.capabilities.value.windowParamIds.ifEmpty { listOf(9, 10, 11, 12) })
                    Command.SEATS_ON -> c.heatedSeats(3, 3)
                    Command.SEATS_OFF -> c.heatedSeats(0, 0)
                }
                // Read back the new state so the screen shows what the car really did.
                runCatching { save(c.status(includeCharge = true)) }
            } finally {
                _busy.value = null
            }
        }
    }

    private suspend fun save(status: CarStatus): Reading {
        val prev = db.readings().latestNow()
        val charge = status.charge
        val soc = status.batterySoc
        val measured = charge?.batteryEnergyKwh
        val capacity = db.readings().latestMeasured()?.let { it.energyKwh!! / (it.socPct!! / 100) } ?: defaultCapacityKwh
        val reading = Reading(
            timeMs = System.currentTimeMillis(),
            statusTime = status.statusTime,
            odometerKm = charge?.odometerKm ?: status.odometerKm,
            socPct = soc,
            rangeKm = charge?.rangeKm ?: status.rangeKm,
            energyKwh = measured ?: soc?.let { it / 100 * capacity },
            energyMeasured = measured != null,
            // Unknown (null) when the charging frame didn't arrive; sessions are left as they are then.
            charging = charge?.isCharging,
            pluggedIn = charge?.isPluggedIn,
            chargePowerKw = charge?.takeIf { it.isCharging }?.chargingPowerKw,
            chargeRemainingMin = charge?.takeIf { it.isCharging }?.chargeTimeRemainingMin,
            chargeStartTime = charge?.startTime,
            pileSupplier = charge?.chargingPileSupplier ?: charge?.chargingPileId,
            locked = status.locked,
            openItems = status.openItems.joinToString(","),
            climateOn = status.climateRunning,
            auxVoltage = status.auxBatteryVoltage,
            tyreFl = status.tyreFrontLeftPsi,
            tyreFr = status.tyreFrontRightPsi,
            tyreRl = status.tyreRearLeftPsi,
            tyreRr = status.tyreRearRightPsi,
            latitude = status.gps?.takeIf { it.hasFix }?.latitude ?: prev?.latitude,
            longitude = status.gps?.takeIf { it.hasFix }?.longitude ?: prev?.longitude,
            interiorTemp = status.interiorTemperature,
            exteriorTemp = status.exteriorTemperature,
            speedKmh = status.gps?.takeIf { it.hasFix }?.speedKmh,
            headingDeg = status.gps?.takeIf { it.hasFix }?.headingDeg,
            handbrake = status.handbrake,
            engineStatus = status.engineStatus,
            powerMode = status.powerMode,
            lightsOn = status.lightsOn,
            alarmStatus = status.alarmStatus,
            lastKeySeen = status.lastKeySeen,
            journeyId = status.journeyId,
            journeyKm = status.journeyKm,
            chargeVoltage = charge?.takeIf { it.isCharging }?.chargingVoltage,
            chargeCurrent = charge?.takeIf { it.isCharging }?.chargingCurrent,
            seatLevelDriver = status.seatLevelDriver,
            seatLevelPassenger = status.seatLevelPassenger,
        )
        val id = db.readings().insert(reading)
        trackSession(prev, reading)
        val outcome = Alerts.evaluate(prev, reading, settings.prefs.value, settings.firedAlerts)
        settings.firedAlerts = outcome.fired
        outcome.toSend.forEach { Notifier.show(context, it) }
        Scheduler.afterPoll(context, reading.charging == true)
        runCatching {
            val eta = if (reading.charging == true) {
                val recent = db.readings().between(reading.timeMs - 40 * 60_000L, reading.timeMs)
                val capacity = db.readings().latestMeasured()?.let { m -> m.energyKwh!! / (m.socPct!! / 100) }
                com.anandu.windsor.domain.ChargeEta.estimate(reading, recent, capacity, settings.prefs.value.targetSocPct)
            } else null
            LiveCharge.update(context, reading, settings.prefs.value, db.sessions().open()?.energyAddedKwh, eta)
        }
        com.anandu.windsor.widget.WidgetUpdater.refresh(context)
        return reading.copy(id = id)
    }

    /** Charging sessions are cut from the readings: one starts at the first charging reading and ends at the first one that isn't. */
    private suspend fun trackSession(prev: Reading?, cur: Reading) {
        val dao = db.sessions()
        val open = dao.open()
        if (cur.charging == true) {
            if (open == null) {
                // If the car was idle and unmoved at the last poll, that reading is a better starting point.
                val before = prev?.takeIf { it.charging != true && it.odometerKm == cur.odometerKm }
                val supplier = cur.pileSupplier
                dao.insert(
                    ChargeSession(
                        startMs = cur.chargeStartTime?.times(1000) ?: cur.timeMs,
                        endMs = null,
                        startSoc = before?.socPct ?: cur.socPct,
                        endSoc = cur.socPct,
                        startEnergyKwh = before?.energyKwh ?: cur.energyKwh,
                        endEnergyKwh = cur.energyKwh,
                        maxPowerKw = cur.chargePowerKw,
                        isPublic = supplier != null || (cur.chargePowerKw ?: 0.0) > 8.0,
                        supplier = supplier,
                        latitude = cur.latitude,
                        longitude = cur.longitude,
                        // Same charger company as before? Start from the rate entered last time.
                        pricePerUnit = supplier?.let { dao.lastRateFor(it) },
                    ),
                )
            } else {
                dao.update(
                    open.copy(
                        endSoc = cur.socPct,
                        endEnergyKwh = cur.energyKwh,
                        maxPowerKw = maxOf(open.maxPowerKw ?: 0.0, cur.chargePowerKw ?: 0.0),
                        supplier = open.supplier ?: cur.pileSupplier,
                        pricePerUnit = open.pricePerUnit ?: (open.supplier ?: cur.pileSupplier)?.let { dao.lastRateFor(it) },
                        isPublic = open.isPublic || cur.pileSupplier != null || (cur.chargePowerKw ?: 0.0) > 8.0,
                    ),
                )
            }
        } else if (open != null && cur.charging == false) {
            dao.update(
                open.copy(
                    endMs = cur.timeMs,
                    // Charging may have ended any time since the last poll; the car's own numbers are what count.
                    endSoc = cur.socPct ?: open.endSoc,
                    endEnergyKwh = cur.energyKwh ?: open.endEnergyKwh,
                ),
            )
        }
    }

    companion object {
        private const val MIN_GAP_MS = 3 * 60_000L

        @Volatile private var instance: CarRepository? = null

        fun get(context: Context): CarRepository = instance ?: synchronized(this) {
            instance ?: CarRepository(context.applicationContext).also { instance = it }
        }
    }
}

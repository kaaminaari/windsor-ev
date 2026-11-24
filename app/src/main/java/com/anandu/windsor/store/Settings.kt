package com.anandu.windsor.store

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.anandu.windsor.mg.Capabilities
import com.anandu.windsor.mg.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The cabin temperatures MG's climate command can be asked for, in °C. */
const val AC_MIN_C = 17
const val AC_MAX_C = 28

data class Account(
    val phone: String,
    val password: String,
    val pinHash: String?,
    val vin: String,
    val carName: String,
    val colorName: String?,
)

/** Everything the user can tune. Prices in rupees. */
data class Prefs(
    val homeTariff: Double = 8.0,
    val publicTariff: Double = 22.0,
    /** Share of grid energy lost before it reaches the battery. */
    val chargingLossPct: Double = 10.0,
    val petrolPrice: Double = 104.0,
    val petrolKmpl: Double = 15.0,
    val targetSocPct: Int = 80,
    val lowSocPct: Int = 20,
    val tyreLowPsi: Double = 30.0,
    val auxLowVolts: Double = 11.8,
    val pollMinutes: Int = 30,
    val alertCharging: Boolean = true,
    val alertSecurity: Boolean = true,
    val alertHealth: Boolean = true,
    /** Guard mode: alert if the car moves or switches on. The armed spot is stored with it. */
    val guardOn: Boolean = false,
    val guardLat: Double? = null,
    val guardLon: Double? = null,
    val guardOdometerKm: Double? = null,
    /** Daily reminder to plug in when the battery is below [reminderBelowPct]. */
    val reminderOn: Boolean = false,
    val reminderMinuteOfDay: Int = 21 * 60,
    val reminderBelowPct: Int = 40,
    /** Weekday pre-cool: AC on at [precoolMinuteOfDay] on the days in [precoolDays] (bit 0 = Monday). */
    val precoolOn: Boolean = false,
    val precoolMinuteOfDay: Int = 8 * 60 + 30,
    val precoolDays: Int = 0b0011111,
    /** Slab (telescopic) home tariff instead of the flat [homeTariff]; see domain/Tariff. */
    val slabOn: Boolean = false,
    val slabs: String = "",
    /** The rest of the house's units in a month, so the car's units are priced at the slabs above them. */
    val householdUnits: Double = 0.0,
    /** Alert when one tyre sits this many psi below the average of the other three. */
    val tyreGapPsi: Double = 2.0,
    /** Suggest pre-cooling shortly before the times the car usually leaves. */
    val precoolSuggest: Boolean = true,
    /** Cabin temperature the AC is started at, in °C (MG takes 17–28; 17 is what the app always sent before). */
    val acTempC: Int = 17,
    /** kWh charged on free public chargers before this app was installed (charger side, losses not yet taken off). */
    val freeKwhBeforeApp: Double = 830.0,
)

/**
 * The MG password, PIN hash and session token live in Keystore-encrypted prefs.
 * Tariffs and alert toggles are not secret and sit in ordinary prefs.
 */
class Settings private constructor(context: Context) {
    private val secure: SharedPreferences = EncryptedSharedPreferences.create(
        "windsor_secure",
        MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    private val plain: SharedPreferences = context.getSharedPreferences("windsor", Context.MODE_PRIVATE)

    private val _account = MutableStateFlow(readAccount())
    val account: StateFlow<Account?> = _account.asStateFlow()

    private val _prefs = MutableStateFlow(readPrefs())
    val prefs: StateFlow<Prefs> = _prefs.asStateFlow()

    private val _capabilities = MutableStateFlow(readCapabilities())
    val capabilities: StateFlow<Capabilities> = _capabilities.asStateFlow()

    private fun readAccount(): Account? {
        val phone = secure.getString("phone", null) ?: return null
        val password = secure.getString("password", null) ?: return null
        val vin = secure.getString("vin", null) ?: return null
        return Account(
            phone = phone,
            password = password,
            pinHash = secure.getString("pinHash", null),
            vin = vin,
            carName = secure.getString("carName", null) ?: "My Windsor",
            colorName = secure.getString("colorName", null),
        )
    }

    fun saveAccount(account: Account) {
        secure.edit {
            putString("phone", account.phone)
            putString("password", account.password)
            putString("pinHash", account.pinHash)
            putString("vin", account.vin)
            putString("carName", account.carName)
            putString("colorName", account.colorName)
        }
        _account.value = account
    }

    fun setPinHash(hash: String?) {
        secure.edit { putString("pinHash", hash) }
        _account.value = _account.value?.copy(pinHash = hash)
    }

    fun signOut() {
        secure.edit { clear() }
        _account.value = null
    }

    var session: Session?
        get() {
            val uid = secure.getString("uid", null) ?: return null
            val token = secure.getString("token", null) ?: return null
            return Session(uid, token)
        }
        set(value) = secure.edit {
            putString("uid", value?.uid)
            putString("token", value?.token)
        }

    private fun readPrefs(): Prefs {
        val d = Prefs()
        return Prefs(
            homeTariff = plain.getFloat("homeTariff", d.homeTariff.toFloat()).toDouble(),
            publicTariff = plain.getFloat("publicTariff", d.publicTariff.toFloat()).toDouble(),
            chargingLossPct = plain.getFloat("chargingLossPct", d.chargingLossPct.toFloat()).toDouble(),
            petrolPrice = plain.getFloat("petrolPrice", d.petrolPrice.toFloat()).toDouble(),
            petrolKmpl = plain.getFloat("petrolKmpl", d.petrolKmpl.toFloat()).toDouble(),
            targetSocPct = plain.getInt("targetSocPct", d.targetSocPct),
            lowSocPct = plain.getInt("lowSocPct", d.lowSocPct),
            tyreLowPsi = plain.getFloat("tyreLowPsi", d.tyreLowPsi.toFloat()).toDouble(),
            auxLowVolts = plain.getFloat("auxLowVolts", d.auxLowVolts.toFloat()).toDouble(),
            pollMinutes = plain.getInt("pollMinutes", d.pollMinutes),
            alertCharging = plain.getBoolean("alertCharging", d.alertCharging),
            alertSecurity = plain.getBoolean("alertSecurity", d.alertSecurity),
            alertHealth = plain.getBoolean("alertHealth", d.alertHealth),
            guardOn = plain.getBoolean("guardOn", d.guardOn),
            guardLat = plain.getString("guardLat", null)?.toDoubleOrNull(),
            guardLon = plain.getString("guardLon", null)?.toDoubleOrNull(),
            guardOdometerKm = plain.getString("guardOdo", null)?.toDoubleOrNull(),
            reminderOn = plain.getBoolean("reminderOn", d.reminderOn),
            reminderMinuteOfDay = plain.getInt("reminderMin", d.reminderMinuteOfDay),
            reminderBelowPct = plain.getInt("reminderBelow", d.reminderBelowPct),
            precoolOn = plain.getBoolean("precoolOn", d.precoolOn),
            precoolMinuteOfDay = plain.getInt("precoolMin", d.precoolMinuteOfDay),
            precoolDays = plain.getInt("precoolDays", d.precoolDays),
            slabOn = plain.getBoolean("slabOn", d.slabOn),
            slabs = plain.getString("slabs", d.slabs) ?: d.slabs,
            householdUnits = plain.getFloat("householdUnits", d.householdUnits.toFloat()).toDouble(),
            freeKwhBeforeApp = plain.getFloat("freeKwhBeforeApp", d.freeKwhBeforeApp.toFloat()).toDouble().coerceAtLeast(0.0),
            tyreGapPsi = plain.getFloat("tyreGapPsi", d.tyreGapPsi.toFloat()).toDouble(),
            precoolSuggest = plain.getBoolean("precoolSuggest", d.precoolSuggest),
            acTempC = plain.getInt("acTempC", d.acTempC).coerceIn(AC_MIN_C, AC_MAX_C),
        )
    }

    fun savePrefs(p: Prefs) {
        plain.edit {
            putFloat("homeTariff", p.homeTariff.toFloat())
            putFloat("publicTariff", p.publicTariff.toFloat())
            putFloat("chargingLossPct", p.chargingLossPct.toFloat())
            putFloat("petrolPrice", p.petrolPrice.toFloat())
            putFloat("petrolKmpl", p.petrolKmpl.toFloat())
            putInt("targetSocPct", p.targetSocPct)
            putInt("lowSocPct", p.lowSocPct)
            putFloat("tyreLowPsi", p.tyreLowPsi.toFloat())
            putFloat("auxLowVolts", p.auxLowVolts.toFloat())
            putInt("pollMinutes", p.pollMinutes)
            putBoolean("alertCharging", p.alertCharging)
            putBoolean("alertSecurity", p.alertSecurity)
            putBoolean("alertHealth", p.alertHealth)
            putBoolean("guardOn", p.guardOn)
            putString("guardLat", p.guardLat?.toString())
            putString("guardLon", p.guardLon?.toString())
            putString("guardOdo", p.guardOdometerKm?.toString())
            putBoolean("reminderOn", p.reminderOn)
            putInt("reminderMin", p.reminderMinuteOfDay)
            putInt("reminderBelow", p.reminderBelowPct)
            putBoolean("precoolOn", p.precoolOn)
            putInt("precoolMin", p.precoolMinuteOfDay)
            putInt("precoolDays", p.precoolDays)
            putBoolean("slabOn", p.slabOn)
            putString("slabs", p.slabs)
            putFloat("householdUnits", p.householdUnits.toFloat())
            putFloat("freeKwhBeforeApp", p.freeKwhBeforeApp.toFloat())
            putFloat("tyreGapPsi", p.tyreGapPsi.toFloat())
            putBoolean("precoolSuggest", p.precoolSuggest)
            putInt("acTempC", p.acTempC)
        }
        _prefs.value = p
    }

    private fun readCapabilities(): Capabilities = Capabilities(
        climate = plain.getBoolean("cap.climate", true),
        doorLock = plain.getBoolean("cap.doorLock", true),
        findMyCar = plain.getBoolean("cap.findMyCar", true),
        tailgate = plain.getBoolean("cap.tailgate", false),
        sunroof = plain.getBoolean("cap.sunroof", false),
        heatedSeats = plain.getBoolean("cap.heatedSeats", false),
        windowParamIds = plain.getString("cap.windows", "")!!.split(',').mapNotNull { it.toIntOrNull() },
    )

    fun saveCapabilities(c: Capabilities) {
        plain.edit {
            putBoolean("cap.climate", c.climate)
            putBoolean("cap.doorLock", c.doorLock)
            putBoolean("cap.findMyCar", c.findMyCar)
            putBoolean("cap.tailgate", c.tailgate)
            putBoolean("cap.sunroof", c.sunroof)
            putBoolean("cap.heatedSeats", c.heatedSeats)
            putString("cap.windows", c.windowParamIds.joinToString(","))
        }
        _capabilities.value = c
    }

    /** Alerts that already fired and must not repeat until their condition clears. */
    var firedAlerts: Set<String>
        get() = plain.getStringSet("firedAlerts", emptySet())!!.toSet()
        set(value) = plain.edit { putStringSet("firedAlerts", value) }

    private val _carImage = MutableStateFlow(plain.getString("carImageUrl", null))
    /** Address of MG's picture of this car, once found in the vehicle record. */
    val carImage: StateFlow<String?> = _carImage.asStateFlow()
    fun saveCarImage(url: String?) {
        plain.edit { putString("carImageUrl", url) }
        _carImage.value = url
    }

    private val _mapsKey = MutableStateFlow(secure.getString("mapsKey", null))
    /** The user's own Google Maps Platform key (encrypted like the MG password). Null until one passes the check. */
    val mapsKey: StateFlow<String?> = _mapsKey.asStateFlow()
    fun saveMapsKey(key: String?) {
        secure.edit { putString("mapsKey", key) }
        _mapsKey.value = key
    }

    private val _ocmKey = MutableStateFlow(secure.getString("ocmKey", null))
    /** Free Open Charge Map key: adds its charger list to OpenStreetMap's in the trip planner. */
    val ocmKey: StateFlow<String?> = _ocmKey.asStateFlow()
    fun saveOcmKey(key: String?) {
        secure.edit { putString("ocmKey", key) }
        _ocmKey.value = key
    }

    var capabilitiesChecked: Boolean
        get() = plain.getBoolean("capsV2", false)
        set(value) = plain.edit { putBoolean("capsV2", value) }

    var lastError: String?
        get() = plain.getString("lastError", null)
        set(value) = plain.edit { putString("lastError", value) }

    companion object {
        @Volatile private var instance: Settings? = null

        fun get(context: Context): Settings = instance ?: synchronized(this) {
            instance ?: Settings(context.applicationContext).also { instance = it }
        }
    }
}

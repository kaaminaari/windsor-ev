package com.anandu.windsor.store

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** One poll of the car. Everything the history screens show is derived from these rows. */
@Entity(tableName = "reading")
data class Reading(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** When we received it, epoch millis. */
    val timeMs: Long,
    /** When the car measured it, epoch seconds. */
    val statusTime: Long?,
    val odometerKm: Double?,
    val socPct: Double?,
    val rangeKm: Double?,
    /** Pack energy, kWh: measured by the car when [energyMeasured], else estimated from SOC. */
    val energyKwh: Double?,
    val energyMeasured: Boolean,
    val charging: Boolean?,
    val pluggedIn: Boolean?,
    val chargePowerKw: Double?,
    val chargeRemainingMin: Int?,
    val chargeStartTime: Long?,
    val pileSupplier: String?,
    val locked: Boolean?,
    /** Comma-separated names of open doors/windows, empty when all closed. */
    val openItems: String,
    val climateOn: Boolean?,
    val auxVoltage: Double?,
    val tyreFl: Double?,
    val tyreFr: Double?,
    val tyreRl: Double?,
    val tyreRr: Double?,
    val latitude: Double?,
    val longitude: Double?,
    val interiorTemp: Int?,
    val exteriorTemp: Int?,
    // Added in schema 2 (all nullable, so older rows simply read as unknown).
    val speedKmh: Double? = null,
    val headingDeg: Int? = null,
    val handbrake: Boolean? = null,
    val engineStatus: Int? = null,
    val powerMode: Int? = null,
    val lightsOn: Boolean? = null,
    val alarmStatus: Int? = null,
    val lastKeySeen: Int? = null,
    val journeyId: Long? = null,
    val journeyKm: Double? = null,
    val chargeVoltage: Double? = null,
    val chargeCurrent: Double? = null,
    // Added in schema 3.
    val seatLevelDriver: Int? = null,
    val seatLevelPassenger: Int? = null,
) {
    /** Best guess that the car is switched on or moving. */
    val carOn: Boolean get() = engineStatus == 1 || (speedKmh ?: 0.0) > 3
}

@Entity(tableName = "charge_session")
data class ChargeSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMs: Long,
    /** Null while the session is still running. */
    val endMs: Long?,
    val startSoc: Double?,
    val endSoc: Double?,
    val startEnergyKwh: Double?,
    val endEnergyKwh: Double?,
    val maxPowerKw: Double?,
    val isPublic: Boolean,
    val supplier: String?,
    val latitude: Double?,
    val longitude: Double?,
    // Added in schema 4: what this charge actually cost, since DC fast-charging prices vary by charger.
    /** The charger's price per unit (kWh drawn from the grid), if the user entered one. */
    val pricePerUnit: Double? = null,
    /** The total the user paid, if entered; wins over [pricePerUnit]. */
    val totalPaid: Double? = null,
) {
    /** The price actually entered: a saved 0 means "not entered", not "free". */
    // Under ₹1 is a typing slip (no charger costs that), so it counts as not entered.
    val paid: Double? get() = totalPaid?.takeIf { it >= 1 }
    val rate: Double? get() = pricePerUnit?.takeIf { it >= 1 }

    val energyAddedKwh: Double?
        get() = if (startEnergyKwh != null && endEnergyKwh != null) (endEnergyKwh - startEnergyKwh).coerceAtLeast(0.0) else null
}

@Dao
interface ReadingDao {
    @Insert
    suspend fun insert(reading: Reading): Long

    @Query("SELECT * FROM reading ORDER BY timeMs DESC LIMIT 1")
    fun latest(): Flow<Reading?>

    @Query("SELECT * FROM reading ORDER BY timeMs DESC LIMIT 1")
    suspend fun latestNow(): Reading?

    /** Newest reading whose pack energy the car measured at a SOC high enough to trust energy/SOC. */
    @Query("SELECT * FROM reading WHERE energyMeasured = 1 AND energyKwh IS NOT NULL AND socPct >= 30 ORDER BY timeMs DESC LIMIT 1")
    suspend fun latestMeasured(): Reading?

    @Query("SELECT * FROM reading WHERE timeMs >= :fromMs ORDER BY timeMs ASC")
    fun since(fromMs: Long): Flow<List<Reading>>

    @Query("SELECT * FROM reading ORDER BY timeMs ASC")
    fun all(): Flow<List<Reading>>

    @Query("SELECT * FROM reading ORDER BY timeMs ASC")
    suspend fun allNow(): List<Reading>

    @Query("SELECT COUNT(*) FROM reading")
    suspend fun count(): Int

    @Query("SELECT * FROM reading WHERE timeMs BETWEEN :fromMs AND :toMs ORDER BY timeMs ASC")
    suspend fun between(fromMs: Long, toMs: Long): List<Reading>
}

@Dao
interface ChargeSessionDao {
    @Insert
    suspend fun insert(session: ChargeSession): Long

    @Update
    suspend fun update(session: ChargeSession)

    @Query("SELECT * FROM charge_session WHERE endMs IS NULL ORDER BY startMs DESC LIMIT 1")
    suspend fun open(): ChargeSession?

    @Query("SELECT * FROM charge_session ORDER BY startMs DESC")
    fun all(): Flow<List<ChargeSession>>

    @Query("SELECT * FROM charge_session ORDER BY startMs ASC")
    suspend fun allNow(): List<ChargeSession>

    @Query("UPDATE charge_session SET isPublic = :isPublic WHERE id = :id")
    suspend fun setPublic(id: Long, isPublic: Boolean)

    @Query("UPDATE charge_session SET pricePerUnit = :perUnit, totalPaid = :total WHERE id = :id")
    suspend fun setPrice(id: Long, perUnit: Double?, total: Double?)

    /** The rate last entered for this charger company, to prefill its next session. */
    @Query("SELECT pricePerUnit FROM charge_session WHERE supplier = :supplier AND pricePerUnit >= 1 ORDER BY startMs DESC LIMIT 1")
    suspend fun lastRateFor(supplier: String): Double?

    @Query("DELETE FROM charge_session WHERE id = :id")
    suspend fun delete(id: Long)
}

/** Schema 4 adds a per-session price (rate or total paid). */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE charge_session ADD COLUMN pricePerUnit REAL")
        db.execSQL("ALTER TABLE charge_session ADD COLUMN totalPaid REAL")
    }
}

/** Schema 3 adds the front seat levels. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reading ADD COLUMN seatLevelDriver INTEGER")
        db.execSQL("ALTER TABLE reading ADD COLUMN seatLevelPassenger INTEGER")
    }
}

/** Schema 2 adds the trip, motion, lights, alarm and charger columns to `reading`. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "speedKmh REAL", "headingDeg INTEGER", "handbrake INTEGER", "engineStatus INTEGER", "powerMode INTEGER",
            "lightsOn INTEGER", "alarmStatus INTEGER", "lastKeySeen INTEGER", "journeyId INTEGER", "journeyKm REAL",
            "chargeVoltage REAL", "chargeCurrent REAL",
        ).forEach { db.execSQL("ALTER TABLE reading ADD COLUMN $it") }
    }
}

@Database(entities = [Reading::class, ChargeSession::class], version = 4, exportSchema = true)
abstract class WindsorDatabase : RoomDatabase() {
    abstract fun readings(): ReadingDao
    abstract fun sessions(): ChargeSessionDao

    companion object {
        @Volatile private var instance: WindsorDatabase? = null

        fun get(context: Context): WindsorDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, WindsorDatabase::class.java, "windsor.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build().also { instance = it }
        }
    }
}

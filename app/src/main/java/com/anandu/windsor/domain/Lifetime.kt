package com.anandu.windsor.domain

import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import java.time.ZoneId

/**
 * Money saved over the car's whole life, not just since the app was installed.
 *
 * The app only sees driving from its first reading on. The km on the odometer at that first reading
 * were driven before, with no record of how. For those:
 *  - the free public charging ([Prefs.freeKwhBeforeApp], charger side) loses [Prefs.chargingLossPct]
 *    on the way into the battery, and the rest drove the car at today's 7-day km/kWh: free km;
 *  - every other km before the app was charged at home, priced like home charging today.
 * Since the app, the usual [Stats.totals] applies.
 */
data class Lifetime(
    val totalKm: Double,
    val beforeKm: Double,
    /** Km before the app covered by the free public charging. */
    val freeKm: Double,
    /** Battery kWh the free charging gave after losses. */
    val freeBatteryKwh: Double,
    val homeKm: Double,
    val homeCost: Double,
    /** km/kWh used for the km before the app (the 7-day average, or the app's whole history if no driving this week). */
    val kmPerKwh: Double,
    val weekRate: Boolean,
    val beforeSaved: Double,
    val sinceSaved: Double,
    val sinceKm: Double,
) {
    val saved: Double get() = beforeSaved + sinceSaved
}

object Lifetimes {
    fun compute(readings: List<Reading>, prefs: Prefs, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Lifetime? {
        val sorted = readings.sortedBy { it.timeMs }
        val firstOdo = sorted.firstOrNull { (it.odometerKm ?: 0.0) > 0 }?.odometerKm ?: return null
        val lastOdo = sorted.lastOrNull { (it.odometerKm ?: 0.0) > 0 }?.odometerKm ?: return null

        val allDays = Stats.days(sorted, zone)
        val since = Stats.totals(allDays, prefs)
        val week = Stats.totals(Stats.days(sorted.filter { it.timeMs >= nowMs - 7 * 24 * 3_600_000L }, zone), prefs)
        val rate = week.kmPerKwh ?: since.kmPerKwh ?: return null

        val beforeKm = firstOdo.coerceAtLeast(0.0)
        val freeBatteryKwh = prefs.freeKwhBeforeApp * (1 - prefs.chargingLossPct / 100).coerceIn(0.5, 1.0)
        val freeKm = (freeBatteryKwh * rate).coerceAtMost(beforeKm)
        val homeKm = beforeKm - freeKm
        val homeCost = homeKm / rate * Stats.costPerBatteryKwh(prefs, public = false)
        val petrol = if (prefs.petrolKmpl > 0) beforeKm / prefs.petrolKmpl * prefs.petrolPrice else 0.0

        return Lifetime(
            totalKm = lastOdo, beforeKm = beforeKm, freeKm = freeKm, freeBatteryKwh = freeBatteryKwh,
            homeKm = homeKm, homeCost = homeCost, kmPerKwh = rate, weekRate = week.kmPerKwh != null,
            beforeSaved = petrol - homeCost, sinceSaved = since.saved, sinceKm = since.km,
        )
    }
}

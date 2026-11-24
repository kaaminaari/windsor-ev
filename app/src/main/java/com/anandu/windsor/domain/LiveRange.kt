package com.anandu.windsor.domain

import com.anandu.windsor.store.Reading
import java.time.ZoneId

/** Where the km/kWh behind a live range came from. */
enum class EfficiencySource { THIS_TRIP, LAST_TRIP, WEEK }

/**
 * Range at the rate you are actually driving: the energy left in the pack times the km/kWh of
 * the current (or last) trip. [rangeKm] is null when the car hasn't reported its pack energy.
 */
data class LiveRange(val kmPerKwh: Double, val rangeKm: Double?, val source: EfficiencySource, val tripKm: Double?) {
    /** Where the rate comes from, short enough for a caption: "this trip", "last trip", "7-day". */
    val sourceLabel: String
        get() = when (source) {
            EfficiencySource.THIS_TRIP -> "this trip"
            EfficiencySource.LAST_TRIP -> "last trip"
            EfficiencySource.WEEK -> "7-day"
        }
}

object LiveRanges {
    /** A trip shorter than this, or using less energy, is too noisy to judge: SOC moves in 1 % (≈0.5 kWh) steps. */
    const val MIN_TRIP_KM = 3.0
    const val MIN_TRIP_KWH = 0.5

    /**
     * Uses the newest trip when it is long enough to measure: "this trip" while the car is on,
     * "last trip" once it is parked. Otherwise falls back to the last seven days of driving.
     * Returns null when there's no efficiency to go on at all.
     */
    fun compute(readings: List<Reading>, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): LiveRange? {
        val sorted = readings.sortedBy { it.timeMs }
        val latest = sorted.lastOrNull() ?: return null
        val energy = latest.energyKwh?.takeIf { it > 0 }

        val trip = History.trips(sorted).firstOrNull()
        val tripKwh = trip?.kwh
        if (trip != null && trip.km >= MIN_TRIP_KM && tripKwh != null && tripKwh >= MIN_TRIP_KWH) {
            val eff = trip.km / tripKwh
            val source = if (latest.carOn) EfficiencySource.THIS_TRIP else EfficiencySource.LAST_TRIP
            return LiveRange(eff, energy?.times(eff), source, trip.km)
        }

        val weekStart = nowMs - 7 * 24 * 3_600_000L
        val days = Stats.days(sorted.filter { it.timeMs >= weekStart }, zone)
        val kwh = days.sumOf { it.drivingKwh }
        val km = days.sumOf { it.drivingKwhKm }
        if (kwh < 0.3 || km <= 0) return null
        val eff = km / kwh
        return LiveRange(eff, energy?.times(eff), EfficiencySource.WEEK, null)
    }
}

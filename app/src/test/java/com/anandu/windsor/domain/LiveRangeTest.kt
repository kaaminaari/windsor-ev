package com.anandu.windsor.domain

import com.anandu.windsor.store.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class LiveRangeTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 11, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    /** Pack energy is given directly in kWh, so the expected km/kWh is easy to read. */
    private fun r(t: Long, odo: Double, kwh: Double, carOn: Boolean = false, charging: Boolean = false) = Reading(
        timeMs = t, statusTime = t / 1000, odometerKm = odo, socPct = kwh / 51.8 * 100, rangeKm = null,
        energyKwh = kwh, energyMeasured = true, charging = charging, pluggedIn = charging, chargePowerKw = null,
        chargeRemainingMin = null, chargeStartTime = null, pileSupplier = null, locked = true, openItems = "",
        climateOn = false, auxVoltage = 12.6, tyreFl = 35.0, tyreFr = 35.0, tyreRl = 35.0, tyreRr = 35.0,
        latitude = 10.0, longitude = 76.0, interiorTemp = null, exteriorTemp = 30, engineStatus = if (carOn) 1 else 0,
    )

    @Test
    fun whileDrivingTheRangeUsesThisTripsRate() {
        val live = LiveRanges.compute(
            listOf(
                r(at(18, 9), 1000.0, 40.0),
                r(at(18, 9, 10), 1010.0, 38.6, carOn = true),
                r(at(18, 9, 20), 1021.0, 37.0, carOn = true), // 21 km on 3.0 kWh = 7.0 km/kWh
            ),
            at(18, 9, 21), zone,
        )!!
        assertEquals(EfficiencySource.THIS_TRIP, live.source)
        assertEquals(7.0, live.kmPerKwh, 1e-9)
        assertEquals(37.0 * 7.0, live.rangeKm!!, 1e-9)
        assertEquals(21.0, live.tripKm!!, 1e-9)
    }

    @Test
    fun onceParkedItIsTheLastTrip() {
        val live = LiveRanges.compute(
            listOf(
                r(at(18, 9), 1000.0, 40.0),
                r(at(18, 9, 30), 1024.0, 37.0, carOn = true),
                r(at(18, 10), 1024.0, 37.0),
            ),
            at(18, 11), zone,
        )!!
        assertEquals(EfficiencySource.LAST_TRIP, live.source)
        assertEquals(8.0, live.kmPerKwh, 1e-9)
    }

    @Test
    fun aShortTripFallsBackToTheWeek() {
        val live = LiveRanges.compute(
            listOf(
                // Two days ago: 60 km on 8 kWh.
                r(at(16, 9), 900.0, 45.0),
                r(at(16, 10), 960.0, 37.0),
                // Today: a 1 km hop, too short to judge.
                r(at(18, 9), 960.0, 37.0),
                r(at(18, 9, 5), 961.0, 36.8, carOn = true),
            ),
            at(18, 9, 6), zone,
        )!!
        assertEquals(EfficiencySource.WEEK, live.source)
        // The week includes the hop too: 61 km on 8.2 kWh.
        assertEquals(61.0 / 8.2, live.kmPerKwh, 1e-9)
        assertEquals(36.8 * 61.0 / 8.2, live.rangeKm!!, 1e-9)
    }

    @Test
    fun noDrivingMeansNoFigure() {
        assertNull(LiveRanges.compute(listOf(r(at(18, 9), 1000.0, 40.0), r(at(18, 10), 1000.0, 39.9)), at(18, 11), zone))
    }
}

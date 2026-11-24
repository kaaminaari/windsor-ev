package com.anandu.windsor.domain

import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import com.anandu.windsor.work.DailyJobs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.ZoneId

class HistoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 11, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun r(
        t: Long, odo: Double?, soc: Double?, outside: Int? = 30, charging: Boolean? = false,
        lat: Double? = 10.0, lon: Double? = 76.0, journey: Long? = null, engine: Int? = 0,
    ) = Reading(
        timeMs = t, statusTime = t / 1000, odometerKm = odo, socPct = soc, rangeKm = soc?.times(4.0),
        energyKwh = soc?.let { it / 100 * 51.8 }, energyMeasured = true, charging = charging, pluggedIn = charging, chargePowerKw = null,
        chargeRemainingMin = null, chargeStartTime = null, pileSupplier = null, locked = true, openItems = "",
        climateOn = false, auxVoltage = 12.6, tyreFl = 35.0, tyreFr = 35.0, tyreRl = 35.0, tyreRr = 35.0,
        latitude = lat, longitude = lon, interiorTemp = null, exteriorTemp = outside, journeyId = journey, engineStatus = engine,
    )

    @Test
    fun consecutiveMovingReadingsMakeOneTrip() {
        val trips = History.trips(
            listOf(
                r(at(1, 8), 1000.0, 90.0),
                r(at(1, 8, 30), 1020.0, 86.0),
                r(at(1, 9), 1035.0, 83.0),
                r(at(1, 9, 30), 1035.0, 83.0), // parked
                r(at(1, 18), 1035.0, 82.5),
                r(at(1, 18, 30), 1050.0, 79.0),
            ),
        )
        assertEquals(2, trips.size)
        // Newest first.
        assertEquals(15.0, trips[0].km, 1e-9)
        assertEquals(35.0, trips[1].km, 1e-9)
        assertEquals(at(1, 8), trips[1].startMs)
        assertEquals(at(1, 9), trips[1].endMs)
        // 7% of 51.8 kWh used over 35 km.
        assertEquals(35.0 / (0.07 * 51.8), trips[1].kmPerKwh!!, 1e-6)
    }

    @Test
    fun aNewJourneyIdSplitsBackToBackDrives() {
        val trips = History.trips(
            listOf(
                r(at(1, 8), 1000.0, 90.0, journey = 1),
                r(at(1, 8, 30), 1010.0, 88.0, journey = 1),
                r(at(1, 9), 1025.0, 85.0, journey = 2),
            ),
        )
        assertEquals(2, trips.size)
    }

    @Test
    fun chargingBetweenReadingsLeavesTripEnergyUnknown() {
        val trips = History.trips(listOf(r(at(1, 8), 1000.0, 50.0), r(at(1, 9), 1010.0, 60.0, charging = true)))
        assertEquals(1, trips.size)
        assertNull(trips[0].kwh)
    }

    @Test
    fun temperatureBandsSplitByOutsideTemp() {
        val bands = History.tempBands(
            listOf(
                r(at(1, 8), 1000.0, 90.0, outside = 22),
                r(at(1, 9), 1020.0, 86.0, outside = 22),
                r(at(1, 14), 1020.0, 86.0, outside = 37),
                r(at(1, 15), 1040.0, 80.0, outside = 37),
            ),
        )
        val cool = bands.first { it.label == "Below 25°C" }
        val hot = bands.first { it.label == "Above 35°C" }
        assertEquals(20.0, cool.km, 1e-9)
        assertTrue(cool.kmPerKwh!! > hot.kmPerKwh!!)
    }

    @Test
    fun monthlyReportCountsTrips() {
        val months = History.months(
            listOf(r(at(1, 8), 1000.0, 90.0), r(at(1, 9), 1030.0, 84.0)), emptyList(), Prefs(), zone,
        )
        assertEquals(1, months.size)
        assertEquals(30.0, months[0].totals.km, 1e-9)
        assertEquals(1, months[0].trips)
    }

    @Test
    fun guardFiresWhenTheCarMovesAway() {
        val prefs = Prefs(guardOn = true, guardLat = 10.0, guardLon = 76.0, guardOdometerKm = 1000.0)
        val parked = r(at(1, 8), 1000.0, 90.0)
        val still = r(at(1, 8, 30), 1000.0, 90.0)
        assertFalse(Alerts.evaluate(parked, still, prefs, emptySet()).toSend.any { it.key == "guard" })
        val driven = r(at(1, 9), 1004.0, 88.0, lat = 10.03)
        val out = Alerts.evaluate(still, driven, prefs, emptySet())
        assertTrue(out.toSend.any { it.key == "guard" })
        // Fires once, then stays quiet while the condition holds.
        assertFalse(Alerts.evaluate(driven, driven, prefs, out.fired).toSend.any { it.key == "guard" })
    }

    @Test
    fun lightsAlertNeedsTwoParkedReadings() {
        val a = r(at(1, 20), 1000.0, 80.0).copy(lightsOn = true)
        val b = r(at(1, 20, 30), 1000.0, 80.0).copy(lightsOn = true)
        assertTrue(Alerts.evaluate(a, b, Prefs(), emptySet()).toSend.any { it.key == "lights" })
        assertFalse(Alerts.evaluate(a.copy(lightsOn = false), b, Prefs(), emptySet()).toSend.any { it.key == "lights" })
    }

    @Test
    fun dailyJobsPickTheNextAllowedDay() {
        // 2026-11-06 is a Friday. Weekdays only (bits 0..4), 08:30.
        val friEvening = LocalDateTime.of(2026, 11, 6, 19, 0)
        val delay = DailyJobs.delayTo(8 * 60 + 30, friEvening) { it in 0..4 }
        assertEquals(java.time.Duration.between(friEvening, LocalDateTime.of(2026, 11, 9, 8, 30)).toMillis(), delay)
        val friMorning = LocalDateTime.of(2026, 11, 6, 7, 0)
        assertEquals(90 * 60_000L, DailyJobs.delayTo(8 * 60 + 30, friMorning) { it in 0..4 })
    }

    @Test
    fun csvEscapesCommasInOpenItems() {
        val out = StringWriter()
        Export.write(out, listOf(r(at(1, 8), 1000.0, 90.0).copy(openItems = "Boot,Driver door")), emptyList())
        val line = out.toString().lines()[1]
        assertTrue(line.contains("\"Boot,Driver door\""))
        assertEquals(32, out.toString().lines()[0].split(',').size)
    }
}

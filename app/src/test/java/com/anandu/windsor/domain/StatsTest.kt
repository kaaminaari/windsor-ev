package com.anandu.windsor.domain

import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class StatsTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 11, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun r(
        t: Long, odo: Double?, soc: Double?, energy: Double? = soc?.let { it / 100 * 37.3 }, charging: Boolean? = false,
        locked: Boolean? = true, open: String = "", tyre: Double? = 35.0, aux: Double? = 12.5,
    ) = Reading(
        timeMs = t, statusTime = t / 1000, odometerKm = odo, socPct = soc, rangeKm = soc?.times(3.2),
        energyKwh = energy, energyMeasured = true, charging = charging, pluggedIn = charging, chargePowerKw = null,
        chargeRemainingMin = null, chargeStartTime = null, pileSupplier = null, locked = locked, openItems = open,
        climateOn = false, auxVoltage = aux, tyreFl = tyre, tyreFr = 35.0, tyreRl = 35.0, tyreRr = 35.0,
        latitude = null, longitude = null, interiorTemp = null, exteriorTemp = null,
    )

    @Test
    fun dailyKmComesFromOdometerAcrossMidnight() {
        val readings = listOf(
            r(at(1, 8), 1000.0, 90.0),
            r(at(1, 9), 1030.0, 82.0),
            r(at(1, 23, 30), 1050.0, 77.0),
            // Overnight drive 23:30 → 00:30: its 10 km are shared half and half across midnight.
            r(at(2, 0, 30), 1060.0, 74.0),
            r(at(2, 18), 1100.0, 63.0),
        )
        val days = Stats.days(readings, zone)
        assertEquals(55.0, days.first { it.date == LocalDate.of(2026, 11, 1) }.km, 1e-9)
        assertEquals(45.0, days.first { it.date == LocalDate.of(2026, 11, 2) }.km, 1e-9)
    }

    @Test
    fun longEveningGapEndsTheDriveWhenChargingStarted() {
        // The real case: last reading 17:13, next 01:07 found the car charging since 00:54.
        val readings = listOf(
            r(at(5, 17, 13), 19464.3, 82.0),
            r(at(6, 1, 7), 19693.2, 27.0, charging = true).copy(chargeStartTime = at(6, 0, 54) / 1000),
        )
        val days = Stats.days(readings, zone)
        val thu = days.first { it.date == LocalDate.of(2026, 11, 5) }.km
        val fri = days.first { it.date == LocalDate.of(2026, 11, 6) }.km
        assertEquals(228.9, thu + fri, 1e-6)
        // 6 h 47 of the 7 h 41 before the charge began fall on Thursday.
        assertEquals(228.9 * 407 / 461, thu, 1e-6)
    }

    @Test
    fun efficiencyIgnoresChargingIntervals() {
        val readings = listOf(
            r(at(3, 8), 2000.0, 80.0, energy = 30.0),
            r(at(3, 9), 2050.0, 70.0, energy = 26.0), // 50 km on 4 kWh
            r(at(3, 10), 2050.0, 75.0, energy = 28.0, charging = true),
            r(at(3, 11), 2050.0, 90.0, energy = 33.5, charging = false),
            r(at(3, 12), 2080.0, 84.0, energy = 31.0), // 30 km on 2.5 kWh
        )
        val day = Stats.days(readings, zone).single()
        assertEquals(80.0, day.km, 1e-9)
        assertEquals(6.5, day.drivingKwh, 1e-9)
        assertEquals(80.0 / 6.5, day.kmPerKwh!!, 1e-9)
    }

    @Test
    fun odometerGlitchesAreIgnored() {
        val readings = listOf(
            r(at(4, 8), 3000.0, 80.0),
            r(at(4, 9), 2990.0, 80.0), // backwards
            r(at(4, 10), 9000.0, 79.0), // impossible jump
            r(at(4, 11), 9010.0, 78.0),
        )
        assertEquals(10.0, Stats.days(readings, zone).single().km, 1e-9)
    }

    @Test
    fun parkedDrainPerDay() {
        val readings = listOf(
            r(at(5, 0), 4000.0, 80.0),
            r(at(5, 12), 4000.0, 79.5),
            r(at(5, 23, 59), 4000.0, 79.0),
        )
        val drain = Stats.parkedDrainPerDay(Stats.days(readings, zone))!!
        assertTrue(drain in 0.9..1.1)
    }

    @Test
    fun totalsComparePetrol() {
        val prefs = Prefs(homeTariff = 9.0, chargingLossPct = 10.0, petrolPrice = 100.0, petrolKmpl = 15.0)
        val day = DayStats(LocalDate.of(2026, 11, 6), km = 75.0, drivingKwh = 10.0, drivingKwhKm = 75.0, parkedDrainPct = 0.0, parkedHours = 0.0)
        val t = Stats.totals(listOf(day), prefs)
        assertEquals(10.0 * 9.0 / 0.9, t.evCost, 1e-9)
        assertEquals(500.0, t.petrolCost, 1e-9)
    }

    @Test
    fun alertsFireOnceUntilCleared() {
        val prefs = Prefs()
        val a = r(at(7, 20), 5000.0, 60.0, locked = false)
        val b = r(at(7, 20, 30), 5000.0, 60.0, locked = false)
        val first = Alerts.evaluate(a, b, prefs, emptySet())
        assertEquals(listOf("unlocked"), first.toSend.map { it.key })
        val second = Alerts.evaluate(b, b.copy(timeMs = at(7, 21)), prefs, first.fired)
        assertTrue(second.toSend.isEmpty())
        val locked = Alerts.evaluate(b, b.copy(locked = true), prefs, second.fired)
        assertTrue("unlocked" !in locked.fired)
    }

    @Test
    fun chargingStoppedAndLowTyre() {
        val prefs = Prefs()
        val charging = r(at(8, 1), 6000.0, 99.0, charging = true)
        val done = r(at(8, 2), 6000.0, 100.0, charging = false, tyre = 27.5)
        val keys = Alerts.evaluate(charging, done, prefs, setOf("target")).toSend.map { it.key }
        assertTrue("chargeDone" in keys)
        assertTrue(keys.any { it.startsWith("tyre:") })
        assertNull(Alerts.evaluate(null, done, prefs, emptySet()).toSend.firstOrNull { it.key == "chargeDone" })
    }
}

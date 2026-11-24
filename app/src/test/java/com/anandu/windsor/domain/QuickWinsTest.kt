package com.anandu.windsor.domain

import com.anandu.windsor.store.ChargeSession
import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class QuickWinsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val slabs = Tariff.parse("100:4,200:6,0:8")

    @Test
    fun slabBillIsTelescopic() {
        assertEquals(3, slabs.size)
        assertEquals(50 * 4.0, Tariff.bill(50.0, slabs), 1e-9)
        assertEquals(100 * 4.0 + 100 * 6.0 + 50 * 8.0, Tariff.bill(250.0, slabs), 1e-9)
        // 80 house units, then 60 car units: 20 at ₹4, 40 at ₹6.
        assertEquals(20 * 4.0 + 40 * 6.0, Tariff.extra(80.0, 60.0, slabs), 1e-9)
    }

    @Test
    fun parseSortsAndKeepsOneOpenSlab() {
        assertEquals(listOf(Slab(50.0, 3.0), Slab(150.0, 5.0), Slab(null, 7.0)), Tariff.parse("150:5, 50:3, 0:7"))
        assertEquals(Tariff.parse("100:4,200:6,0:8"), Tariff.parse(Tariff.format(slabs)))
    }

    @Test
    fun homeSessionsOfAMonthFillTheSlabsInOrder() {
        val prefs = Prefs(slabOn = true, slabs = "100:4,200:6,0:8", householdUnits = 80.0, chargingLossPct = 0.0)
        val day = LocalDate.of(2026, 11, 3).atStartOfDay(zone).toInstant().toEpochMilli()
        fun s(id: Long, start: Long, kwh: Double, public: Boolean = false) = ChargeSession(
            id = id, startMs = start, endMs = start + 1, startSoc = 20.0, endSoc = 60.0, startEnergyKwh = 0.0, endEnergyKwh = kwh,
            maxPowerKw = 7.0, isPublic = public, supplier = null, latitude = null, longitude = null,
        )
        val costs = Stats.sessionCosts(listOf(s(2, day + 86_400_000, 30.0), s(1, day, 30.0), s(3, day, 30.0, public = true)), prefs, zone)
        assertEquals(20 * 4.0 + 10 * 6.0, costs[1]!!, 1e-9) // 80 → 110
        assertEquals(30 * 6.0, costs[2]!!, 1e-9) // 110 → 140
        assertEquals(30 * prefs.publicTariff, costs[3]!!, 1e-9)
    }

    private fun reading(t: Long, fl: Double, fr: Double = 35.0, rl: Double = 35.0, rr: Double = 35.0) = Reading(
        timeMs = t, statusTime = null, odometerKm = 1000.0, socPct = 60.0, rangeKm = 200.0, energyKwh = 30.0, energyMeasured = true,
        charging = false, pluggedIn = false, chargePowerKw = null, chargeRemainingMin = null, chargeStartTime = null, pileSupplier = null,
        locked = true, openItems = "", climateOn = false, auxVoltage = 12.6, tyreFl = fl, tyreFr = fr, tyreRl = rl, tyreRr = rr,
        latitude = null, longitude = null, interiorTemp = null, exteriorTemp = null,
    )

    @Test
    fun aTyreBelowTheOthersOnTwoReadingsRaisesASlowPunctureAlert() {
        val prefs = Prefs()
        assertEquals(setOf(0), Tyres.lagging(reading(0, 32.5), 2.0))
        val once = Alerts.evaluate(reading(0, 35.0), reading(1, 32.5), prefs, emptySet())
        assertTrue(once.toSend.none { it.key.startsWith("tyreGap") })
        val twice = Alerts.evaluate(reading(0, 32.8), reading(1, 32.5), prefs, emptySet())
        assertEquals(listOf("tyreGap:Front left"), twice.toSend.map { it.key }.filter { it.startsWith("tyreGap") })
        // All four low together (a cold morning) is not a puncture.
        assertTrue(Tyres.lagging(reading(0, 32.0, 32.0, 32.0, 32.0), 2.0).isEmpty())
    }

    @Test
    fun weeklyTyreTrendUsesTheFirstReadingOfEachDay() {
        val day0 = LocalDate.of(2026, 11, 2).atTime(7, 0).atZone(zone).toInstant().toEpochMilli()
        val rs = (0..5).flatMap { d ->
            val t = day0 + d * 86_400_000L
            // Morning reading drops 0.5 psi a day on the front left; a hot afternoon reading must be ignored.
            listOf(reading(t, 35.0 - d * 0.5), reading(t + 8 * 3_600_000L, 38.0))
        }
        val trends = Tyres.trends(rs, nowMs = day0 + 5 * 86_400_000L + 3_600_000L, zone = zone)
        assertEquals(4, trends.size)
        assertEquals(2.5, trends[0].drop, 1e-9)
        assertEquals(0.0, trends[1].drop, 1e-9)
        assertEquals(6, trends[0].series.size)
    }

    private fun trip(at: ZonedDateTime) = Trip(
        startMs = at.toInstant().toEpochMilli(), endMs = at.plusMinutes(30).toInstant().toEpochMilli(), km = 10.0, kwh = 1.5,
        startLat = null, startLon = null, endLat = null, endLon = null, startSoc = 60.0, endSoc = 57.0, avgOutsideC = 30.0,
    )

    @Test
    fun learnsAWeekdayDepartureAndSuggestsBeforeTheNextOne() {
        // Mon 2 – Fri 6 Nov 2026, leaving between 8:35 and 8:50.
        val trips = listOf(35, 50, 40, 45, 38).mapIndexed { i, m -> trip(LocalDate.of(2026, 11, 2 + i).atTime(8, m).atZone(zone)) } +
            trip(LocalDate.of(2026, 11, 4).atTime(18, 10).atZone(zone)) // a one-off evening drive
        val now = LocalDate.of(2026, 11, 9).atTime(7, 0).atZone(zone) // Monday morning
        val habits = Departures.habits(trips, now)
        assertEquals(1, habits.size)
        assertEquals(8 * 60 + 40, habits[0].minuteOfDay)
        assertEquals(LocalDate.of(2026, 11, 9).atTime(8, 40).atZone(zone), Departures.next(habits, now))
        // Saturday: no weekend habit, so the next is Monday.
        val sat = LocalDate.of(2026, 11, 7).atTime(9, 0).atZone(zone)
        assertEquals(LocalDate.of(2026, 11, 9).atTime(8, 40).atZone(zone), Departures.next(Departures.habits(trips, sat), sat))
        assertNull(Departures.nextFromTrips(trips.take(2), now))
    }
}

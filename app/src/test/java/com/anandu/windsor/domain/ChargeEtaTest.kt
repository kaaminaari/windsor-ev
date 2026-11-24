package com.anandu.windsor.domain

import com.anandu.windsor.store.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checked against this car's real charges, logged 8–9 Nov 2026. */
class ChargeEtaTest {
    private fun r(t: Long, soc: Double, kwh: Double, kw: Double, carMin: Int? = null) = Reading(
        timeMs = t, statusTime = null, odometerKm = 1000.0, socPct = soc, rangeKm = 100.0, energyKwh = kwh, energyMeasured = true,
        charging = true, pluggedIn = true, chargePowerKw = kw, chargeRemainingMin = carMin, chargeStartTime = null, pileSupplier = null,
        locked = true, openItems = "", climateOn = false, auxVoltage = 12.5, tyreFl = 35.0, tyreFr = 35.0, tyreRl = 35.0, tyreRr = 35.0,
        latitude = null, longitude = null, interiorTemp = null, exteriorTemp = null,
    )

    @Test
    fun overnightHomeChargeWithinFourPercent() {
        // 23:37, 29 %, 15.1 kWh, ~2.27 kW for the first half hour. Reality: 34.5 kWh at 08:00, 503 min later.
        // (The car itself said 427 min to go at the start and still 161 min at the end.)
        val m = 60_000L
        val recent = listOf(2.28, 2.25, 2.25, 2.26, 2.26, 2.29, 2.29, 2.26, 2.26, 2.26, 2.20, 2.26, 2.26, 2.23)
            .mapIndexed { i, kw -> r(i * 2 * m, 29.0, 15.1 + i * 0.07, kw) }
        val now = recent.last()
        val minutes = ChargeEta.minutes(now.energyKwh!!, 34.5, 51.6, ChargeEta.smoothedKw(now, recent)!!, dc = false)
        val real = 503.0 - 26 // the last sample is 26 min into the charge
        assertTrue("estimate $minutes vs real $real", kotlin.math.abs(minutes - real) / real < 0.04)
    }

    @Test
    fun dcFastChargeMidRange() {
        // 11:38 at 30 %, 15.4 kWh, ~24 kW. Reality: 24.9 kWh at 12:04, 26 min later.
        val minutes = ChargeEta.minutes(15.4, 24.9, 51.6, 24.0, dc = true)
        assertTrue("estimate $minutes", minutes in 22.0..27.0)
    }

    @Test
    fun dcSlowsAboveEightyAcBarelyDoes() {
        val dcTop = ChargeEta.minutes(0.8 * 51.6, 51.6, 51.6, 25.0, dc = true)
        val dcFlat = 0.2 * 51.6 / 25.0 * 60
        assertTrue("dc $dcTop vs $dcFlat", dcTop > dcFlat * 1.5)
        val acTop = ChargeEta.minutes(0.8 * 51.6, 51.6, 51.6, 2.3, dc = false)
        val acFlat = 0.2 * 51.6 / 2.3 * 60
        assertTrue(acTop > acFlat && acTop < acFlat * 1.15)
    }

    @Test
    fun limitAlreadyReachedLeavesOnlyFull() {
        val now = r(0, 82.0, 42.3, 2.3)
        val eta = ChargeEta.estimate(now, listOf(now), 51.6, 80)!!
        assertNull(eta.toLimitMin)
        assertEquals(80, eta.limitPct)
        assertTrue(eta.toFullMin!! > 200)
    }
}

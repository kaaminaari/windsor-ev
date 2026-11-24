package com.anandu.windsor.work

import com.anandu.windsor.store.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LiveChargeTest {
    private fun charging(soc: Double, kw: Double?, energy: Double? = soc / 100 * 51.8, t: Long = 0L) = Reading(
        timeMs = t, statusTime = null, odometerKm = 19700.0, socPct = soc, rangeKm = soc * 4.3,
        energyKwh = energy, energyMeasured = true, charging = true, pluggedIn = true, chargePowerKw = kw,
        chargeRemainingMin = 120, chargeStartTime = null, pileSupplier = null, locked = true, openItems = "",
        climateOn = false, auxVoltage = 13.0, tyreFl = 35.0, tyreFr = 35.0, tyreRl = 35.0, tyreRr = 35.0,
        latitude = null, longitude = null, interiorTemp = null, exteriorTemp = null,
    )

    @Test
    fun estimateClimbsAtTheChargingPower() {
        val r = charging(60.0, 7.4)
        // One minute at 7.4 kW, 95% into a 51.8 kWh pack.
        val est = LiveCharge.estimate(r, nowMs = 60_000)
        val added = 7.4 / 60
        assertEquals(60.0 + added / 51.8 * 100, est.socPct!!, 1e-9)
        assertEquals(r.energyKwh!! + added, est.energyKwh!!, 1e-9)
        // Range scales with the estimated %.
        assertEquals(r.rangeKm!! * est.socPct!! / 60.0, est.rangeKm!!, 1e-9)
    }

    @Test
    fun estimateNeverPassesFullOrRunsAway() {
        // Hours without a reading are capped at 15 minutes of extrapolation, and % at 100.
        assertEquals(100.0, LiveCharge.estimate(charging(99.5, 60.0), nowMs = 3_600_000).socPct!!, 1e-9)
        val capped = LiveCharge.estimate(charging(50.0, 7.4), nowMs = 10 * 3_600_000L).socPct!!
        assertEquals(50.0 + 7.4 * 0.25 / 51.8 * 100, capped, 1e-9)
    }

    @Test
    fun noPowerMeansNoEstimate() {
        val r = charging(50.0, null)
        assertSame(r, LiveCharge.estimate(r, nowMs = 60_000))
    }
}

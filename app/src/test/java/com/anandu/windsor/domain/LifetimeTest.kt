package com.anandu.windsor.domain

import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class LifetimeTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 11, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun r(t: Long, odo: Double, kwh: Double) = Reading(
        timeMs = t, statusTime = t / 1000, odometerKm = odo, socPct = kwh / 51.8 * 100, rangeKm = null,
        energyKwh = kwh, energyMeasured = true, charging = false, pluggedIn = false, chargePowerKw = null,
        chargeRemainingMin = null, chargeStartTime = null, pileSupplier = null, locked = true, openItems = "",
        climateOn = false, auxVoltage = 12.6, tyreFl = 35.0, tyreFr = 35.0, tyreRl = 35.0, tyreRr = 35.0,
        latitude = 10.0, longitude = 76.0, interiorTemp = null, exteriorTemp = 30, engineStatus = 0,
    )

    @Test
    fun kmBeforeTheAppSplitIntoFreeAndHome() {
        // First reading at 10,000 km; this week 80 km on 10 kWh = 8 km/kWh.
        val readings = listOf(r(at(20, 9), 10_000.0, 45.0), r(at(20, 12), 10_080.0, 35.0))
        val prefs = Prefs(freeKwhBeforeApp = 830.0, chargingLossPct = 10.0, homeTariff = 8.0, petrolPrice = 100.0, petrolKmpl = 15.0)
        val l = Lifetimes.compute(readings, prefs, at(21, 9), zone)
        assertNotNull(l)
        l!!

        assertEquals(8.0, l.kmPerKwh, 1e-9)
        assertEquals(830 * 0.9, l.freeBatteryKwh, 1e-9)
        assertEquals(830 * 0.9 * 8, l.freeKm, 1e-9) // 5,976 km on free power
        assertEquals(10_000 - 5_976.0, l.homeKm, 1e-9)
        val homeCostPerBatteryKwh = Stats.costPerBatteryKwh(prefs, public = false)
        assertEquals(l.homeKm / 8 * homeCostPerBatteryKwh, l.homeCost, 1e-6)
        assertEquals(10_000 / 15.0 * 100 - l.homeCost, l.beforeSaved, 1e-6)
        assertEquals(10_080.0, l.totalKm, 1e-9)
    }

    @Test
    fun freeKmNeverExceedTheKmDriven() {
        val readings = listOf(r(at(20, 9), 1_000.0, 45.0), r(at(20, 12), 1_080.0, 35.0))
        val l = Lifetimes.compute(readings, Prefs(freeKwhBeforeApp = 830.0), at(21, 9), zone)!!
        assertEquals(1_000.0, l.freeKm, 1e-9)
        assertEquals(0.0, l.homeKm, 1e-9)
    }
}

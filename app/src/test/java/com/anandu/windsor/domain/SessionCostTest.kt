package com.anandu.windsor.domain

import com.anandu.windsor.store.ChargeSession
import com.anandu.windsor.store.Prefs
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionCostTest {
    private val prefs = Prefs(homeTariff = 8.0, publicTariff = 22.0, chargingLossPct = 10.0)

    private fun session(added: Double, public: Boolean, perUnit: Double? = null, total: Double? = null) = ChargeSession(
        startMs = 0, endMs = 1, startSoc = 20.0, endSoc = 80.0, startEnergyKwh = 10.0, endEnergyKwh = 10.0 + added,
        maxPowerKw = 50.0, isPublic = public, supplier = "Tata Power", latitude = null, longitude = null,
        pricePerUnit = perUnit, totalPaid = total,
    )

    @Test
    fun defaultsToTheHomeOrPublicRateWithLosses() {
        assertEquals(30 * 22.0 / 0.9, Stats.sessionCost(session(30.0, public = true), prefs)!!, 1e-9)
        assertEquals(30 * 8.0 / 0.9, Stats.sessionCost(session(30.0, public = false), prefs)!!, 1e-9)
    }

    @Test
    fun aSessionsOwnRateReplacesTheDefault() {
        assertEquals(30 * 18.0 / 0.9, Stats.sessionCost(session(30.0, public = true, perUnit = 18.0), prefs)!!, 1e-9)
    }

    @Test
    fun aRateUnderOneRupeeIsATypingSlip() {
        assertEquals(10.0 * 22.0 / 0.9, Stats.sessionCost(session(10.0, public = true, perUnit = 0.04, total = null), prefs)!!, 1e-9)
    }

    @Test
    fun aSavedZeroMeansNoPriceEntered() {
        assertEquals(30 * 22.0 / 0.9, Stats.sessionCost(session(30.0, public = true, perUnit = 0.0, total = 0.0), prefs)!!, 1e-9)
    }

    @Test
    fun theTotalPaidWinsOverAnyRate() {
        assertEquals(612.0, Stats.sessionCost(session(30.0, public = true, perUnit = 18.0, total = 612.0), prefs)!!, 1e-9)
    }
}

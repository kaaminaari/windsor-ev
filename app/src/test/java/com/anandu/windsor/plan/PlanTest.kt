package com.anandu.windsor.plan

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    @Test
    fun polylineMatchesGooglesExample() {
        val pts = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-6)
        assertEquals(-120.2, pts[0].lng, 1e-6)
        assertEquals(43.252, pts[2].lat, 1e-6)
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", Polyline.encode(pts))
    }

    @Test
    fun resampleEvery500m() {
        // About 11.1 km due north.
        val path = listOf(LatLng(10.0, 76.0), LatLng(10.1, 76.0))
        val s = RouteMath.resample(path, 500.0)
        assertEquals(24, s.size)
        assertEquals(500.0, s[1].first, 1e-9)
        assertEquals(10.1, s.last().second.lat, 1e-9)
    }

    @Test
    fun ascentIgnoresSmallWiggles() {
        assertEquals(0.0, RouteMath.ascentM(listOf(10.0, 15.0, 9.0, 18.0, 12.0)), 1e-9)
        assertEquals(850.0, RouteMath.ascentM(listOf(100.0, 400.0, 900.0, 600.0, 650.0)), 1e-9)
    }

    private fun flat(km: Int, kmh: Double = 70.0, climbAt: Int? = null, climbM: Double = 0.0) = (0..km * 2).map { i ->
        val d = i * 500.0
        val e = if (climbAt != null && i >= climbAt * 2) climbM else 0.0
        ProfilePoint(d, e, kmh, LatLng(10.0 + d / 111_000, 76.0))
    }

    private fun charger(id: String, km: Double, kw: Double = 60.0) = Charger(id, "Charger $id", LatLng(10.0 + km / 111, 76.0), kw, km * 1000, 100.0)

    @Test
    fun shortTripNeedsNoStop() {
        val v = Vehicle()
        val plan = Planner(v).plan(flat(100), 80.0, emptyList())
        assertTrue(plan.ok)
        assertTrue(plan.stops.isEmpty())
        // 100 km at between 6.0 and 7.3 km/kWh uses 14–16 kWh of 51.6 → 27–32 %.
        assertTrue("arrive ${plan.arrivePct}", plan.arrivePct in 48.0..53.0)
    }

    @Test
    fun longTripStopsAtTheFurthestReachableCharger() {
        val v = Vehicle()
        val chargers = listOf(charger("a", 120.0), charger("b", 200.0), charger("c", 320.0))
        val plan = Planner(v).plan(flat(450), 90.0, chargers)
        assertTrue(plan.ok)
        assertTrue(plan.stops.isNotEmpty())
        assertEquals("b", plan.stops.first().charger.id)
        assertNotNull(plan.stops.first().backup)
        assertTrue(plan.stops.all { it.arrivePct >= 10 })
        assertTrue(plan.arrivePct >= 15)
        assertEquals(130_000.0, plan.longestGapM, 1e-6)
    }

    @Test
    fun noChargersMeansStranded() {
        val plan = Planner(Vehicle()).plan(flat(450), 90.0, emptyList())
        assertFalse(plan.ok)
        assertNotNull(plan.strandedAtM)
    }

    @Test
    fun hillsCostBattery() {
        val m = EnergyModel(Vehicle())
        val up = m.simulate(flat(50, climbAt = 10, climbM = 1000.0), 80.0).last().pct
        val level = m.simulate(flat(50), 80.0).last().pct
        // 1750 kg up 1000 m ≈ 4.8 kWh / 0.85 ≈ 5.6 kWh ≈ 11 %.
        assertEquals(11.0, level - up, 1.0)
    }

    @Test
    fun dcChargeTimeFollowsTheCurve() {
        val v = Vehicle()
        // 20 → 80 % on a 60 kW charger: ~31 kWh at 32–50 kW → roughly 40–50 min.
        val m = ChargeTime.minutes(v, 20.0, 80.0, 60.0)
        assertTrue("minutes $m", m in 38.0..55.0)
        // A 30 kW charger caps it lower.
        assertTrue(ChargeTime.minutes(v, 20.0, 80.0, 30.0) > m)
    }

    @Test
    fun parsesGoogleRouteAndCharger() {
        val g = GoogleMaps("k", "com.anandu.windsor", "AA")
        val route = g.parseRoute(
            JSONObject(
                """{"description":"NH 66","distanceMeters":12000,"duration":"900s","staticDuration":"780s",
                "polyline":{"encodedPolyline":"_p~iF~ps|U_ulLnnqC"},
                "legs":[{"steps":[{"distanceMeters":6000,"staticDuration":"300s"},{"distanceMeters":6000,"staticDuration":"480s"}]}],
                "travelAdvisory":{"tollInfo":{}}}""",
            ),
        )
        assertEquals("NH 66", route.name)
        assertEquals(900.0, route.durationS, 1e-9)
        assertEquals(72.0, route.steps[0].second, 1e-9)
        assertTrue(route.tolls)
        val c = g.parseCharger(
            JSONObject(
                """{"id":"x1","displayName":{"text":"Tata Power EZ"},"location":{"latitude":10.1,"longitude":76.3},
                "evChargeOptions":{"connectorAggregation":[{"type":"EV_CONNECTOR_TYPE_CCS_COMBO_2","maxChargeRateKw":60,"count":2,"availableCount":1},
                {"type":"EV_CONNECTOR_TYPE_TYPE_2","maxChargeRateKw":22,"count":1}]},
                "regularOpeningHours":{"periods":[{"open":{"day":0,"hour":0,"minute":0}}]}}""",
            ),
        )!!
        assertEquals(60.0, c.maxKw, 1e-9)
        assertEquals(2, c.plugs)
        assertEquals(1, c.free)
        assertEquals(true, c.open24h)
    }

    @Test
    fun explainsKeyProblems() {
        val e = GoogleMaps.explain(403, """{"error":{"code":403,"message":"Routes API has not been used in project 1 before or it is disabled.","status":"PERMISSION_DENIED"}}""", "Routes API")
        assertTrue(e.keyProblem)
        assertTrue(e.message!!.contains("isn't turned on"))
        val app = GoogleMaps.explain(403, """{"error":{"message":"Requests from this Android client application <empty> are blocked.","details":[{"reason":"API_KEY_ANDROID_APP_BLOCKED"}]}}""", "Places API (New)")
        assertTrue(app.message!!.contains("com.anandu.windsor"))
    }

    @Test
    fun openingHours() {
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        // Monday 9 Nov 2026, 13:00 and 23:00 local.
        val noon = java.time.LocalDateTime.of(2026, 11, 9, 13, 0).atZone(zone).toInstant().toEpochMilli()
        val late = java.time.LocalDateTime.of(2026, 11, 9, 23, 0).atZone(zone).toInstant().toEpochMilli()
        val periods = JSONArray("""[{"open":{"day":1,"hour":11,"minute":0},"close":{"day":1,"hour":22,"minute":0}}]""")
        assertEquals(true, Hours.openAt(periods, noon, zone))
        assertEquals(false, Hours.openAt(periods, late, zone))
        assertNull(Hours.openAt(JSONArray(), noon, zone))
        // Past midnight: open Mon 18:00 → Tue 02:00.
        val night = JSONArray("""[{"open":{"day":1,"hour":18,"minute":0},"close":{"day":2,"hour":2,"minute":0}}]""")
        assertEquals(true, Hours.openAt(night, late, zone))
    }
}

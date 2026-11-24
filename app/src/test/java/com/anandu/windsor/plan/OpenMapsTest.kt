package com.anandu.windsor.plan

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OpenMapsTest {
    private fun osm(tags: String, lat: Double = 10.0, lon: Double = 76.3) =
        JSONObject("""{"type":"node","id":42,"lat":$lat,"lon":$lon,"tags":$tags}""")

    @Test
    fun keepsCarFastChargersAndDropsScooterPoints() {
        val zeon = OpenMaps.parseOsmCharger(osm("""{"amenity":"charging_station","operator":"Zeon","socket:type2_combo":"2","socket:type2_combo:output":"60 kW"}"""))!!
        assertEquals(60.0, zeon.maxKw, 1e-9)
        assertEquals(2, zeon.plugs)
        // A KSEB station with no plug details still counts (KSEB runs CCS2 fast chargers), power unknown.
        val kseb = OpenMaps.parseOsmCharger(osm("""{"amenity":"charging_station","operator":"KSEB"}"""))!!
        assertEquals(0.0, kseb.maxKw, 1e-9)
        assertNull(OpenMaps.parseOsmCharger(osm("""{"amenity":"charging_station","brand":"Ather Grid","name":"Ather Grid Charging station"}""")))
        assertNull(OpenMaps.parseOsmCharger(osm("""{"amenity":"charging_station","name":"Mall parking"}""")))
        // Mapped as an area: the position comes from "center".
        val way = OpenMaps.parseOsmCharger(JSONObject("""{"type":"way","id":7,"center":{"lat":10.5,"lon":76.2},"tags":{"amenity":"charging_station","operator":"Tata Power"}}"""))!!
        assertEquals(10.5, way.at.lat, 1e-9)
    }

    @Test
    fun readsOpenChargeMapCcs2() {
        val p = JSONObject(
            """{"ID":123,"AddressInfo":{"Title":"Statiq Edappally","Latitude":10.02,"Longitude":76.31,"AddressLine1":"NH 66","Town":"Kochi"},
            "Connections":[{"ConnectionTypeID":33,"PowerKW":60,"Quantity":2},{"ConnectionTypeID":25,"PowerKW":7.4,"Quantity":1}]}""",
        )
        val c = OpenMaps.parseOcmCharger(p)!!
        assertEquals("ocm:123", c.id)
        assertEquals(60.0, c.maxKw, 1e-9)
        assertEquals(2, c.plugs)
        assertNull(OpenMaps.parseOcmCharger(JSONObject("""{"ID":1,"AddressInfo":{"Title":"AC only","Latitude":10,"Longitude":76},"Connections":[{"ConnectionTypeID":25,"PowerKW":7}]}""")))
    }

    @Test
    fun osrmRouteGetsIndianRoadTimesAndAName() {
        val res = JSONObject(
            """{"code":"Ok","routes":[{"distance":20000,"duration":1200,"geometry":"_p~iF~ps|U_ulLnnqC",
            "legs":[{"steps":[{"distance":15000,"duration":800,"name":"Edappally bypass","ref":"NH66"},{"distance":5000,"duration":400,"name":"MG Road","ref":""}]}]}]}""",
        )
        val r = OpenMaps.parseOsrm(res, factor = 1.35).single()
        assertEquals(1200 * 1.35, r.durationS, 1e-9)
        assertEquals("NH66, MG Road", r.name)
        assertEquals(15000.0 / (800 * 1.35) * 3.6, r.steps[0].second, 1e-9)
    }

    @Test
    fun simpleOpeningHours() {
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        fun at(day: Int, h: Int) = java.time.LocalDateTime.of(2026, 11, 8 + day, h, 0).atZone(zone).toInstant().toEpochMilli() // day 1 = Mon 9 Nov
        assertEquals(true, OpenMaps.openAt("24/7", at(1, 3), zone))
        assertEquals(true, OpenMaps.openAt("Mo-Sa 08:00-22:00; Su 09:00-21:00", at(1, 13), zone))
        assertEquals(false, OpenMaps.openAt("Mo-Sa 08:00-22:00; Su 09:00-21:00", at(1, 23), zone))
        assertEquals(true, OpenMaps.openAt("Mo-Sa 08:00-22:00; Su 09:00-21:00", at(0, 20), zone)) // Sunday
        assertEquals(true, OpenMaps.openAt("18:00-02:00", at(1, 23), zone))
        assertNull(OpenMaps.openAt("", at(1, 12), zone))
        assertNull(OpenMaps.openAt("sunrise-sunset", at(1, 12), zone))
        assertNotNull(OpenMaps.openAt("Mo-Fr 09:00-13:00,14:00-18:00", at(1, 13), zone))
    }
}

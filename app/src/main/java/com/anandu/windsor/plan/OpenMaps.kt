package com.anandu.windsor.plan

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Where the planner gets its map data. */
interface MapSource {
    suspend fun search(query: String, near: LatLng?): List<Suggestion>
    suspend fun resolve(s: Suggestion): Place
    suspend fun routes(origin: LatLng, dest: LatLng): List<Route>
    suspend fun elevations(points: List<LatLng>): List<Double>
    suspend fun chargersAlong(route: Route): List<Charger>
    /** Fast (CCS2) chargers within [radiusM] of [at], nearest first. Used by the Android Auto screen. */
    suspend fun chargersNear(at: LatLng, radiusM: Int): List<Charger>
    suspend fun foodNear(at: LatLng, arriveMs: Long): List<FoodPlace>
    /** True when drive times include live traffic. */
    val liveTraffic: Boolean
}

/**
 * Free, keyless map data:
 *  - search: Photon (komoot), built on OpenStreetMap
 *  - routes: the public OSRM router, OpenStreetMap roads, no traffic
 *  - heights: Open-Meteo's elevation service
 *  - chargers: OpenStreetMap (Overpass), plus Open Charge Map when the user adds its free key
 *  - food: OpenStreetMap restaurants and cafés
 * These are shared community servers, so calls are few, identified, and never in a loop.
 */
class OpenMaps(private val ocmKey: String? = null, private val log: (String) -> Unit = {}) : MapSource {
    companion object {
        private const val UA = "WindsorEV/1.0 (personal Android app)"
        private const val PHOTON = "https://photon.komoot.io/api/"
        private const val OSRM = "https://router.project-osrm.org/route/v1/driving/"
        private const val ELEVATION = "https://api.open-meteo.com/v1/elevation"
        private val OVERPASS = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")
        private const val OCM = "https://api.openchargemap.io/v3/poi/"

        /**
         * OSRM's times assume empty roads at the speed limit. Indian roads run slower: Kochi → Thrissur is 82 min
         * on OSRM against about 1 h 50 in practice, so times (and the speeds the energy model uses) are scaled.
         */
        const val TRAFFIC_FACTOR = 1.35

        /** Networks that only have scooter or slow AC points; never a car fast charger. */
        private val NOT_FOR_CARS = listOf("ather", "vida", "bounce", "yulu", "ola")

        /** Car DC networks in India, for OpenStreetMap entries that don't list their plugs. */
        private val DC_NETWORKS = listOf("tata", "zeon", "jio", "statiq", "goec", "go ec", "chargezone", "charge zone", "hp ", "bpcl", "iocl", "indian oil", "kseb", "anert", "glida", "fortum", "relux", "mg ", "hyundai", "kia", "shell")

        /** Open Charge Map connection types that fit a Windsor: CCS (Type 2). */
        private const val OCM_CCS2 = 33

        internal fun parseOsmCharger(el: JSONObject): Charger? {
            val tags = el.optJSONObject("tags") ?: JSONObject()
            val lat = if (el.has("lat")) el.getDouble("lat") else el.optJSONObject("center")?.optDouble("lat") ?: return null
            val lon = if (el.has("lon")) el.getDouble("lon") else el.optJSONObject("center")?.optDouble("lon") ?: return null
            val who = listOf("operator", "brand", "name", "network").joinToString(" ") { tags.optString(it) }.lowercase()
            if (NOT_FOR_CARS.any { who.contains(it) }) return null
            val ccs = tags.optString("socket:type2_combo").toIntOrNull() ?: tags.optString("socket:ccs").toIntOrNull()
            val kw = listOf("socket:type2_combo:output", "socket:ccs:output", "charging_station:output")
                .mapNotNull { k -> tags.optString(k).takeIf { it.isNotEmpty() }?.let { Regex("[0-9.]+").find(it)?.value?.toDoubleOrNull() } }
                .maxOrNull()
            val carDc = (ccs != null && ccs > 0) || (kw != null && kw >= 15) || DC_NETWORKS.any { who.contains(it) }
            if (!carDc) return null
            val name = tags.optString("name").ifEmpty { tags.optString("operator").ifEmpty { tags.optString("brand").ifEmpty { "EV charger" } } }
            return Charger(
                id = "osm:${el.optString("type")}${el.optLong("id")}",
                name = name.replaceFirstChar { it.uppercase() },
                at = LatLng(lat, lon),
                // 0 = not listed; the planner then assumes a modest 30 kW.
                maxKw = kw ?: 0.0,
                alongM = 0.0, offRouteM = 0.0,
                address = listOf(tags.optString("addr:street"), tags.optString("addr:city")).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null },
                plugs = ccs,
                open24h = tags.optString("opening_hours").takeIf { it.isNotEmpty() }?.let { it == "24/7" },
            )
        }

        internal fun parseOcmCharger(p: JSONObject): Charger? {
            val a = p.optJSONObject("AddressInfo") ?: return null
            val conns = p.optJSONArray("Connections") ?: JSONArray()
            var kw = 0.0
            var plugs = 0
            for (i in 0 until conns.length()) {
                val c = conns.getJSONObject(i)
                if (c.optInt("ConnectionTypeID") != OCM_CCS2) continue
                kw = maxOf(kw, c.optDouble("PowerKW", 0.0).takeIf { !it.isNaN() } ?: 0.0)
                plugs += c.optInt("Quantity", 1).coerceAtLeast(1)
            }
            if (plugs == 0) return null
            return Charger(
                id = "ocm:${p.optLong("ID")}",
                name = a.optString("Title").ifEmpty { "EV charger" },
                at = LatLng(a.getDouble("Latitude"), a.getDouble("Longitude")),
                maxKw = kw, alongM = 0.0, offRouteM = 0.0,
                address = listOf(a.optString("AddressLine1"), a.optString("Town")).filter { it.isNotEmpty() && it != "null" }.joinToString(", ").ifEmpty { null },
                plugs = plugs,
            )
        }

        internal fun parseOsrm(res: JSONObject, factor: Double = TRAFFIC_FACTOR): List<Route> {
            val arr = res.optJSONArray("routes") ?: return emptyList()
            return (0 until arr.length()).map { i ->
                val r = arr.getJSONObject(i)
                val encoded = r.getString("geometry")
                val steps = ArrayList<Pair<Double, Double>>()
                val roads = LinkedHashMap<String, Double>()
                val legs = r.optJSONArray("legs") ?: JSONArray()
                for (l in 0 until legs.length()) {
                    val st = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                    for (s in 0 until st.length()) {
                        val o = st.getJSONObject(s)
                        val d = o.optDouble("distance", 0.0)
                        val t = o.optDouble("duration", 0.0) * factor
                        if (d <= 0) continue
                        steps += d to if (t > 0) d / t * 3.6 else 40.0
                        // Name the route by its longest roads, preferring numbers like "NH 66".
                        val road = o.optString("ref").ifEmpty { o.optString("name") }.split(";").first().trim().trimEnd('-', ',', ' ').substringBefore(" - ")
                        if (road.isNotEmpty()) roads[road] = (roads[road] ?: 0.0) + d
                    }
                }
                val name = roads.entries.sortedByDescending { it.value }.take(2).joinToString(", ") { it.key }.ifEmpty { null }
                Route(
                    path = Polyline.decode(encoded), encoded = encoded,
                    distanceM = r.optDouble("distance", 0.0),
                    durationS = r.optDouble("duration", 0.0) * factor,
                    normalS = null, steps = steps, name = name, tolls = false,
                )
            }
        }

        /**
         * A simple reading of OpenStreetMap opening_hours: "24/7", and day ranges with times such as
         * "Mo-Sa 08:00-22:00; Su 09:00-21:00". Anything fancier returns null (unknown).
         */
        internal fun openAt(spec: String, ms: Long, zone: java.time.ZoneId = java.time.ZoneId.of("Asia/Kolkata")): Boolean? {
            val s = spec.trim()
            if (s.isEmpty()) return null
            if (s == "24/7") return true
            val t = java.time.Instant.ofEpochMilli(ms).atZone(zone)
            val days = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
            val today = t.dayOfWeek.value - 1
            val now = t.hour * 60 + t.minute
            var matchedDay = false
            for (rule in s.split(";").map { it.trim() }.filter { it.isNotEmpty() }) {
                val m = Regex("^((?:[A-Z][a-z](?:-[A-Z][a-z])?,?)+)?\\s*(.*)$").find(rule) ?: return null
                val dayPart = m.groupValues[1]
                val times = m.groupValues[2].trim()
                val appliesToday = if (dayPart.isEmpty()) true else dayPart.split(",").filter { it.isNotEmpty() }.any { d ->
                    val range = d.split("-")
                    val a = days.indexOf(range[0]).takeIf { it >= 0 } ?: return null
                    val b = if (range.size > 1) days.indexOf(range[1]).takeIf { it >= 0 } ?: return null else a
                    if (a <= b) today in a..b else today >= a || today <= b
                }
                if (!appliesToday) continue
                matchedDay = true
                if (times == "off" || times == "closed") return false
                for (span in times.split(",").map { it.trim() }) {
                    val tm = Regex("^(\\d{1,2}):(\\d{2})-(\\d{1,2}):(\\d{2})$").find(span) ?: return null
                    val (h1, m1, h2, m2) = tm.destructured
                    val start = h1.toInt() * 60 + m1.toInt()
                    val end = h2.toInt() * 60 + m2.toInt()
                    if (if (end > start) now in start until end else now >= start || now < end) return true
                }
            }
            // No rule covers today (or none of today's hours match): closed.
            return false
        }
    }

    override val liveTraffic = false

    /** One request, retried after a pause when a shared server says it is busy (HTTP 429 or 504). */
    private suspend fun get(url: String, post: String? = null, readMs: Int = 30_000, tries: Int = 3): String {
        var wait = 2_000L
        repeat(tries - 1) {
            try {
                return once(url, post, readMs)
            } catch (e: Busy) {
                kotlinx.coroutines.delay(wait)
                wait *= 2
            }
        }
        return runCatching { once(url, post, readMs) }.getOrElse { if (it is Busy) throw MapsException("The free map server is busy. Wait a minute and try again.") else throw it }
    }

    private class Busy : Exception()

    private suspend fun once(url: String, post: String?, readMs: Int): String = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val host = url.substringAfter("//").substringBefore("/")
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = readMs
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "application/json")
            if (post != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { it.write(post.toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code >= 400) conn.errorStream else conn.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
            log("$host HTTP $code in ${System.currentTimeMillis() - started} ms, ${text.length} bytes")
            if (code == 429 || code == 504 || code == 503) throw Busy()
            if (code >= 400) throw MapsException("Map server error ${code}: ${text.take(120)}")
            text
        } catch (e: java.net.SocketTimeoutException) {
            log("$host timed out after ${System.currentTimeMillis() - started} ms")
            throw Busy()
        } catch (e: Busy) {
            throw e
        } catch (e: java.io.IOException) {
            throw MapsException("No connection to the map server: ${e.message ?: "network error"}")
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    override suspend fun search(query: String, near: LatLng?): List<Suggestion> {
        val bias = near?.let { "&lat=${it.lat}&lon=${it.lng}" } ?: ""
        // India's bounding box keeps "Kottayam" from matching somewhere abroad.
        val res = JSONObject(get("$PHOTON?q=${enc(query)}&limit=7&lang=en&bbox=68.1,6.5,97.4,35.7$bias"))
        val f = res.optJSONArray("features") ?: return emptyList()
        return (0 until f.length()).mapNotNull { i ->
            val o = f.getJSONObject(i)
            val p = o.optJSONObject("properties") ?: return@mapNotNull null
            val c = o.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
            val title = p.optString("name").ifEmpty { p.optString("street").ifEmpty { return@mapNotNull null } }
            val sub = listOf("street", "city", "district", "state").map { p.optString(it) }.filter { it.isNotEmpty() && it != title }.distinct().joinToString(", ")
            Suggestion("photon:${p.optString("osm_type")}${p.optLong("osm_id")}", title, sub.ifEmpty { null }, LatLng(c.getDouble(1), c.getDouble(0)))
        }.distinctBy { it.title + it.subtitle }
    }

    override suspend fun resolve(s: Suggestion): Place = Place(s.title, s.at ?: throw MapsException("That place has no location"))

    override suspend fun routes(origin: LatLng, dest: LatLng): List<Route> {
        val url = "$OSRM${origin.lng},${origin.lat};${dest.lng},${dest.lat}?alternatives=3&overview=full&geometries=polyline&steps=true"
        val res = JSONObject(get(url))
        if (res.optString("code") != "Ok") throw MapsException("No drivable route found (${res.optString("message", res.optString("code"))})")
        val routes = parseOsrm(res)
        if (routes.isEmpty()) throw MapsException("No drivable route found")
        return routes.take(3)
    }

    override suspend fun elevations(points: List<LatLng>): List<Double> {
        val out = ArrayList<Double>(points.size)
        for ((n, batch) in points.chunked(100).withIndex()) {
            // Open-Meteo limits bursts; a short gap between batches avoids "too many requests".
            if (n > 0) kotlinx.coroutines.delay(400)
            val lat = batch.joinToString(",") { "%.5f".format(java.util.Locale.ROOT, it.lat) }
            val lon = batch.joinToString(",") { "%.5f".format(java.util.Locale.ROOT, it.lng) }
            val arr = JSONObject(get("$ELEVATION?latitude=$lat&longitude=$lon")).optJSONArray("elevation") ?: throw MapsException("Elevation service gave no heights")
            for (i in 0 until arr.length()) out += arr.optDouble(i, 0.0)
        }
        return out
    }

    /**
     * Fast chargers near the route from both lists at once, each with a time limit, so a slow or busy
     * community server costs at most about half a minute instead of holding up the whole plan.
     */
    override suspend fun chargersAlong(route: Route): List<Charger> = kotlinx.coroutines.coroutineScope {
        val cum = RouteMath.cumulative(route.path)
        val osmJob = async { runCatching { kotlinx.coroutines.withTimeout(40_000) { overpassChargers(route) } } }
        val ocmJob = ocmKey?.let { key -> async { runCatching { kotlinx.coroutines.withTimeout(40_000) { ocmChargers(route, key) } } } }
        val osm = osmJob.await()
        val ocm = ocmJob?.await()
        log("chargers: osm ${osm.getOrNull()?.size ?: osm.exceptionOrNull()?.message}, ocm ${ocm?.getOrNull()?.size ?: ocm?.exceptionOrNull()?.message}")
        val found = osm.getOrDefault(emptyList()) + ocm?.getOrDefault(emptyList()).orEmpty()
        if (found.isEmpty()) (ocm?.exceptionOrNull() ?: osm.exceptionOrNull())?.let { throw it }
        // The same site is often on both lists: keep the one with more detail, dropping a second within 150 m.
        val merged = ArrayList<Charger>()
        found.sortedByDescending { it.maxKw }.forEach { c -> if (merged.none { it.at.metresTo(c.at) < 150 }) merged += c }
        merged.map { c ->
            val (along, off) = RouteMath.locate(route.path, cum, c.at)
            c.copy(alongM = along, offRouteM = off)
        }
    }

    /** OpenStreetMap charging stations within 3 km of the route (a line of points about every 2 km). */
    private suspend fun overpassChargers(route: Route): List<Charger> {
        val line = RouteMath.resample(route.path, 2_000.0).map { it.second }
        val coords = line.joinToString(",") { "%.5f,%.5f".format(java.util.Locale.ROOT, it.lat, it.lng) }
        val query = "[out:json][timeout:25];nwr[\"amenity\"=\"charging_station\"](around:3000,$coords);out center tags;"
        var last: Exception? = null
        for (server in OVERPASS) {
            try {
                val els = JSONObject(get(server, "data=" + enc(query), readMs = 20_000, tries = 1)).optJSONArray("elements") ?: JSONArray()
                return (0 until els.length()).mapNotNull { parseOsmCharger(els.getJSONObject(it)) }
            } catch (e: Exception) { last = e }
        }
        throw last ?: MapsException("OpenStreetMap charger search failed")
    }

    /**
     * Open Charge Map CCS2 sites, asked one stretch at a time: a box around each ~80 km of route (plus 3 km),
     * which is far quicker for its server than one search along a long line.
     */
    private suspend fun ocmChargers(route: Route, key: String): List<Charger> = kotlinx.coroutines.coroutineScope {
        val cum = RouteMath.cumulative(route.path)
        val pieces = ArrayList<List<LatLng>>()
        var start = 0
        for (i in route.path.indices) {
            if (cum[i] - cum[start] >= 80_000 || i == route.path.lastIndex) { pieces += route.path.subList(start, i + 1); start = i }
        }
        pieces.map { piece ->
            async {
                val pad = 0.03 // about 3 km
                val box = "(${"%.4f".format(java.util.Locale.ROOT, piece.minOf { it.lat } - pad)},${"%.4f".format(java.util.Locale.ROOT, piece.minOf { it.lng } - pad)}),(${"%.4f".format(java.util.Locale.ROOT, piece.maxOf { it.lat } + pad)},${"%.4f".format(java.util.Locale.ROOT, piece.maxOf { it.lng } + pad)})"
                val url = "$OCM?key=${enc(key)}&output=json&compact=true&verbose=false&maxresults=300&connectiontypeid=$OCM_CCS2&boundingbox=${enc(box)}"
                val arr = JSONArray(get(url, readMs = 25_000, tries = 2))
                (0 until arr.length()).mapNotNull { parseOcmCharger(arr.getJSONObject(it)) }
            }
        }.flatMap { it.await() }.distinctBy { it.id }
    }

    override suspend fun chargersNear(at: LatLng, radiusM: Int): List<Charger> = kotlinx.coroutines.coroutineScope {
        val osmJob = async {
            runCatching {
                kotlinx.coroutines.withTimeout(30_000) {
                    val query = "[out:json][timeout:20];nwr[\"amenity\"=\"charging_station\"](around:$radiusM,%.5f,%.5f);out center tags;".format(java.util.Locale.ROOT, at.lat, at.lng)
                    var last: Exception? = null
                    var out: List<Charger>? = null
                    for (server in OVERPASS) {
                        try {
                            val els = JSONObject(get(server, "data=" + enc(query), readMs = 20_000, tries = 1)).optJSONArray("elements") ?: JSONArray()
                            out = (0 until els.length()).mapNotNull { parseOsmCharger(els.getJSONObject(it)) }
                            break
                        } catch (e: Exception) { last = e }
                    }
                    out ?: throw (last ?: MapsException("OpenStreetMap charger search failed"))
                }
            }
        }
        val ocmJob = ocmKey?.let { key ->
            async {
                runCatching {
                    kotlinx.coroutines.withTimeout(30_000) {
                        val url = "$OCM?key=${enc(key)}&output=json&compact=true&verbose=false&maxresults=60&connectiontypeid=$OCM_CCS2" +
                            "&latitude=%.5f&longitude=%.5f&distance=%.1f&distanceunit=KM".format(java.util.Locale.ROOT, at.lat, at.lng, radiusM / 1000.0)
                        val arr = JSONArray(get(url, readMs = 20_000, tries = 2))
                        (0 until arr.length()).mapNotNull { parseOcmCharger(arr.getJSONObject(it)) }
                    }
                }
            }
        }
        val osm = osmJob.await()
        val ocm = ocmJob?.await()
        val found = osm.getOrDefault(emptyList()) + ocm?.getOrDefault(emptyList()).orEmpty()
        if (found.isEmpty()) (ocm?.exceptionOrNull() ?: osm.exceptionOrNull())?.let { throw it }
        // The same site is often on both lists: keep the one with more detail.
        val merged = ArrayList<Charger>()
        found.sortedByDescending { it.maxKw }.forEach { c -> if (merged.none { it.at.metresTo(c.at) < 150 }) merged += c }
        merged.filter { it.at.metresTo(at) <= radiusM }.sortedBy { it.at.metresTo(at) }
    }

    override suspend fun foodNear(at: LatLng, arriveMs: Long): List<FoodPlace> {
        val q = "[out:json][timeout:25];nwr[\"amenity\"~\"^(restaurant|cafe|fast_food)$\"](around:500,${at.lat},${at.lng});out center tags 12;"
        val els = runCatching { JSONObject(get(OVERPASS.first(), "data=" + enc(q))).optJSONArray("elements") }.getOrNull() ?: return emptyList()
        return (0 until els.length()).mapNotNull { i ->
            val el = els.getJSONObject(i)
            val tags = el.optJSONObject("tags") ?: return@mapNotNull null
            val name = tags.optString("name").ifEmpty { return@mapNotNull null }
            val lat = if (el.has("lat")) el.getDouble("lat") else el.optJSONObject("center")?.optDouble("lat") ?: return@mapNotNull null
            val lon = if (el.has("lon")) el.getDouble("lon") else el.optJSONObject("center")?.optDouble("lon") ?: return@mapNotNull null
            FoodPlace(name, tags.optString("amenity").replace('_', ' '), null, openAt(tags.optString("opening_hours"), arriveMs)) to LatLng(lat, lon).metresTo(at)
        }.sortedBy { it.second }.map { it.first }
    }
}

/** Google, wrapped as a [MapSource] (used only if the user adds a Google key). */
class GoogleSource(private val g: GoogleMaps) : MapSource {
    private var session = java.util.UUID.randomUUID().toString()
    override val liveTraffic = true
    override suspend fun search(query: String, near: LatLng?) = g.autocomplete(query, session, near)
    override suspend fun resolve(s: Suggestion): Place = g.place(s.placeId, session).also { session = java.util.UUID.randomUUID().toString() }
    override suspend fun routes(origin: LatLng, dest: LatLng) = g.routes(origin, dest)
    override suspend fun elevations(points: List<LatLng>) = g.elevations(points)
    override suspend fun chargersAlong(route: Route) = g.chargersAlong(route)
    override suspend fun chargersNear(at: LatLng, radiusM: Int) = g.chargersNear(at, radiusM)
    override suspend fun foodNear(at: LatLng, arriveMs: Long) = g.foodNear(at, arriveMs)
}

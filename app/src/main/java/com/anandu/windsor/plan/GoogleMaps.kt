package com.anandu.windsor.plan

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** A Google refusal, already turned into something a person can act on. */
class MapsException(message: String, val keyProblem: Boolean = false) : Exception(message)

data class Suggestion(val placeId: String, val title: String, val subtitle: String?, val at: LatLng? = null)
data class Place(val name: String, val at: LatLng)
data class FoodPlace(val name: String, val kind: String?, val rating: Double?, val openAtArrival: Boolean?)

data class Route(
    val path: List<LatLng>,
    val encoded: String,
    val distanceM: Double,
    /** With today's traffic. */
    val durationS: Double,
    /** Without traffic. */
    val normalS: Double?,
    /** (distance m, km/h) per step, for the energy model. */
    val steps: List<Pair<Double, Double>>,
    val name: String?,
    val tolls: Boolean,
)

/**
 * Google Maps Platform over plain HTTPS, with the user's own key: Places (New) for search and
 * chargers, Routes for routes with traffic, Elevation for the hills. Calls carry this app's package
 * and signing certificate so a key restricted to Android apps accepts them.
 */
class GoogleMaps(private val key: String, private val packageName: String, private val certSha1: String) {

    companion object {
        private const val PLACES = "https://places.googleapis.com/v1"
        private const val ROUTES = "https://routes.googleapis.com/directions/v2:computeRoutes"
        private const val ELEVATION = "https://maps.googleapis.com/maps/api/elevation/json"
        private const val CCS2 = "EV_CONNECTOR_TYPE_CCS_COMBO_2"

        fun forApp(context: Context, key: String) = GoogleMaps(key, context.packageName, certSha1(context))

        /** SHA-1 of the certificate this APK is signed with, as Google's key restrictions expect it. */
        fun certSha1(context: Context): String = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val cert = info.signingInfo!!.apkContentsSigners.first().toByteArray()
            MessageDigest.getInstance("SHA-1").digest(cert).joinToString("") { "%02X".format(it) }
        }.getOrDefault("")

        /** "AB:CD:…" for showing to the user, the way Google Cloud displays it. */
        fun pretty(sha1: String) = sha1.chunked(2).joinToString(":")

        /** Turns Google's error body into an instruction. */
        internal fun explain(code: Int, body: String, api: String): MapsException {
            val err = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
            val status = err?.optString("status").orEmpty()
            val message = err?.optString("message").orEmpty()
            val reasons = buildList {
                val details = err?.optJSONArray("details") ?: JSONArray()
                for (i in 0 until details.length()) details.optJSONObject(i)?.optString("reason")?.takeIf { it.isNotEmpty() }?.let { add(it) }
            }
            fun has(s: String) = reasons.any { it.contains(s) } || message.contains(s, ignoreCase = true)
            return when {
                has("API_KEY_INVALID") || message.contains("API key not valid") -> MapsException("Google doesn't recognise this key. Copy it again from Google Cloud → Credentials.", true)
                has("SERVICE_DISABLED") || message.contains("has not been used") || message.contains("is disabled") ->
                    MapsException("$api isn't turned on for this key's project. Enable it in Google Cloud → APIs & Services → Library (it can take a few minutes).", true)
                has("API_KEY_SERVICE_BLOCKED") -> MapsException("The key's API restrictions leave out $api. Edit the key and tick it.", true)
                has("API_KEY_ANDROID_APP_BLOCKED") || message.contains("Android client application") ->
                    MapsException("The key is restricted to other Android apps. Add package com.anandu.windsor with this app's SHA-1 (shown below).", true)
                has("BILLING") || message.contains("billing", ignoreCase = true) -> MapsException("The Google Cloud project has no billing account. Link one under Billing.", true)
                code == 429 || status == "RESOURCE_EXHAUSTED" -> MapsException("This key has used up today's quota for $api. It resets daily, or raise it under Quotas.")
                else -> MapsException("$api said: ${message.ifEmpty { "HTTP $code" }}")
            }
        }
    }

    // ------------------------------------------------------------------- http

    private suspend fun call(method: String, url: String, body: JSONObject?, mask: String?, api: String): JSONObject = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("X-Goog-Api-Key", key)
            conn.setRequestProperty("X-Android-Package", packageName)
            conn.setRequestProperty("X-Android-Cert", certSha1)
            mask?.let { conn.setRequestProperty("X-Goog-FieldMask", it) }
            if (body != null) {
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code >= 400) conn.errorStream else conn.inputStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code >= 400) throw explain(code, text, api)
            JSONObject(text.ifEmpty { "{}" })
        } catch (e: java.io.IOException) {
            throw MapsException("No connection to Google: ${e.message ?: "network error"}")
        } finally {
            conn.disconnect()
        }
    }

    private fun latLng(p: LatLng) = JSONObject().put("latitude", p.lat).put("longitude", p.lng)

    // ----------------------------------------------------------------- places

    suspend fun autocomplete(input: String, session: String, near: LatLng?): List<Suggestion> {
        val body = JSONObject().put("input", input).put("sessionToken", session).put("includedRegionCodes", JSONArray().put("in"))
        near?.let { body.put("locationBias", JSONObject().put("circle", JSONObject().put("center", latLng(it)).put("radius", 50_000.0))) }
        val res = call("POST", "$PLACES/places:autocomplete", body, null, "Places API (New)")
        val arr = res.optJSONArray("suggestions") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val p = arr.getJSONObject(i).optJSONObject("placePrediction") ?: return@mapNotNull null
            val fmt = p.optJSONObject("structuredFormat")
            Suggestion(
                p.getString("placeId"),
                fmt?.optJSONObject("mainText")?.optString("text") ?: p.optJSONObject("text")?.optString("text").orEmpty(),
                fmt?.optJSONObject("secondaryText")?.optString("text"),
            )
        }
    }

    suspend fun place(placeId: String, session: String): Place {
        val res = call("GET", "$PLACES/places/$placeId?sessionToken=${URLEncoder.encode(session, "UTF-8")}", null, "displayName,location", "Places API (New)")
        val loc = res.optJSONObject("location") ?: throw MapsException("Google has no location for that place")
        return Place(res.optJSONObject("displayName")?.optString("text") ?: "Destination", LatLng(loc.getDouble("latitude"), loc.getDouble("longitude")))
    }

    // ----------------------------------------------------------------- routes

    /** Google's best route and alternatives, plus a toll-free one (it often brings in the coastal road), without near-duplicates. */
    suspend fun routes(origin: LatLng, dest: LatLng): List<Route> = coroutineScope {
        val main = async { routes(origin, dest, avoidTolls = false) }
        val noTolls = async { runCatching { routes(origin, dest, avoidTolls = true) }.getOrDefault(emptyList()) }
        val all = main.await() + noTolls.await()
        val best = all.minOf { it.durationS }
        val shortest = all.minOf { it.distanceM }
        val kept = ArrayList<Route>()
        for (r in all.sortedBy { it.durationS }) {
            val detour = r.distanceM > shortest * 1.3 && r.durationS > best + 3_600
            val dup = kept.any { k -> kotlin.math.abs(k.distanceM - r.distanceM) < k.distanceM * 0.02 && kotlin.math.abs(k.durationS - r.durationS) < 600 }
            if (!detour && !dup) kept += r
        }
        kept.take(4)
    }

    private suspend fun routes(origin: LatLng, dest: LatLng, avoidTolls: Boolean): List<Route> {
        fun wp(p: LatLng) = JSONObject().put("location", JSONObject().put("latLng", latLng(p)))
        val body = JSONObject()
            .put("origin", wp(origin)).put("destination", wp(dest))
            .put("travelMode", "DRIVE").put("routingPreference", "TRAFFIC_AWARE")
            .put("computeAlternativeRoutes", !avoidTolls)
            .put("extraComputations", JSONArray().put("TOLLS"))
            .put("polylineQuality", "HIGH_QUALITY")
            .put("regionCode", "IN").put("languageCode", "en-IN")
        if (avoidTolls) body.put("routeModifiers", JSONObject().put("avoidTolls", true))
        val mask = "routes.description,routes.distanceMeters,routes.duration,routes.staticDuration,routes.polyline.encodedPolyline," +
            "routes.legs.steps.distanceMeters,routes.legs.steps.staticDuration,routes.travelAdvisory.tollInfo"
        val res = call("POST", ROUTES, body, mask, "Routes API")
        val arr = res.optJSONArray("routes") ?: JSONArray()
        if (arr.length() == 0) throw MapsException("Google found no drivable route there")
        return (0 until arr.length()).map { i -> parseRoute(arr.getJSONObject(i)) }
    }

    internal fun parseRoute(r: JSONObject): Route {
        fun secs(s: String?) = s?.removeSuffix("s")?.toDoubleOrNull()
        val encoded = r.getJSONObject("polyline").getString("encodedPolyline")
        val steps = ArrayList<Pair<Double, Double>>()
        val legs = r.optJSONArray("legs") ?: JSONArray()
        for (l in 0 until legs.length()) {
            val st = legs.getJSONObject(l).optJSONArray("steps") ?: continue
            for (s in 0 until st.length()) {
                val o = st.getJSONObject(s)
                val d = o.optDouble("distanceMeters", 0.0)
                val t = secs(o.optString("staticDuration")) ?: 0.0
                steps += d to if (t > 0) d / t * 3.6 else 50.0
            }
        }
        return Route(
            path = Polyline.decode(encoded), encoded = encoded,
            distanceM = r.optDouble("distanceMeters", 0.0),
            durationS = secs(r.optString("duration")) ?: 0.0,
            normalS = secs(r.optString("staticDuration")),
            steps = steps,
            name = r.optString("description").takeIf { it.isNotBlank() },
            tolls = r.optJSONObject("travelAdvisory")?.has("tollInfo") == true,
        )
    }

    // -------------------------------------------------------------- elevation

    /** Height of each point, in batches of 256 (the Elevation API's limit is 512 per call). */
    suspend fun elevations(points: List<LatLng>): List<Double> {
        val out = ArrayList<Double>(points.size)
        for (batch in points.chunked(256)) {
            val url = "$ELEVATION?locations=${URLEncoder.encode("enc:" + Polyline.encode(batch), "UTF-8")}&key=${URLEncoder.encode(key, "UTF-8")}"
            val res = call("GET", url, null, null, "Elevation API")
            val status = res.optString("status")
            if (status == "REQUEST_DENIED") throw explain(403, JSONObject().put("error", JSONObject().put("message", res.optString("error_message"))).toString(), "Elevation API")
            if (status != "OK") throw MapsException("Elevation API: $status ${res.optString("error_message")}")
            val results = res.getJSONArray("results")
            for (i in 0 until results.length()) out += results.getJSONObject(i).getDouble("elevation")
        }
        return out
    }

    // --------------------------------------------------------------- chargers

    /**
     * CCS2 fast chargers along the route. Long routes are searched in ~120 km pieces, because one
     * search returns at most 60 places and those bunch up near the start.
     */
    suspend fun chargersAlong(route: Route, minKw: Double = 25.0): List<Charger> = coroutineScope {
        val cum = RouteMath.cumulative(route.path)
        val pieces = ArrayList<List<LatLng>>()
        var start = 0
        for (i in route.path.indices) {
            if (cum[i] - cum[start] >= 120_000 || i == route.path.lastIndex) {
                pieces += route.path.subList(start, i + 1)
                start = i
            }
        }
        pieces.map { piece -> async { searchAlong(Polyline.encode(piece), minKw) } }
            .flatMap { it.await() }
            .distinctBy { it.id }
            .map { c ->
                val (along, off) = RouteMath.locate(route.path, cum, c.at)
                c.copy(alongM = along, offRouteM = off)
            }
    }

    private suspend fun searchAlong(encoded: String, minKw: Double): List<Charger> {
        val out = ArrayList<Charger>()
        var page: String? = null
        repeat(3) {
            val body = JSONObject()
                .put("textQuery", "EV charging station")
                .put("pageSize", 20)
                .put("searchAlongRouteParameters", JSONObject().put("polyline", JSONObject().put("encodedPolyline", encoded)))
                .put("evOptions", JSONObject().put("minimumChargingRateKw", minKw).put("connectorTypes", JSONArray().put(CCS2)))
            page?.let { body.put("pageToken", it) }
            val mask = "places.id,places.displayName,places.location,places.formattedAddress,places.evChargeOptions,places.regularOpeningHours.periods,nextPageToken"
            val res = call("POST", "$PLACES/places:searchText", body, mask, "Places API (New)")
            val arr = res.optJSONArray("places") ?: JSONArray()
            for (i in 0 until arr.length()) parseCharger(arr.getJSONObject(i))?.let { out += it }
            page = res.optString("nextPageToken").takeIf { it.isNotEmpty() } ?: return out
        }
        return out
    }

    /** CCS2 chargers within [radiusM] of [at], nearest first. Places without a CCS2 plug are left out. */
    suspend fun chargersNear(at: LatLng, radiusM: Int): List<Charger> {
        val body = JSONObject()
            .put("includedTypes", JSONArray().put("electric_vehicle_charging_station"))
            .put("maxResultCount", 20).put("rankPreference", "DISTANCE")
            .put("locationRestriction", JSONObject().put("circle", JSONObject().put("center", latLng(at)).put("radius", radiusM.toDouble())))
        val mask = "places.id,places.displayName,places.location,places.formattedAddress,places.evChargeOptions,places.regularOpeningHours.periods"
        val res = call("POST", "$PLACES/places:searchNearby", body, mask, "Places API (New)")
        val arr = res.optJSONArray("places") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { parseCharger(arr.getJSONObject(it)) }
            .filter { it.maxKw > 0 || it.plugs != null }
            .sortedBy { it.at.metresTo(at) }
    }

    internal fun parseCharger(p: JSONObject): Charger? {
        val loc = p.optJSONObject("location") ?: return null
        val agg = p.optJSONObject("evChargeOptions")?.optJSONArray("connectorAggregation") ?: JSONArray()
        var kw = 0.0
        var plugs = 0
        var free: Int? = null
        for (i in 0 until agg.length()) {
            val a = agg.getJSONObject(i)
            if (a.optString("type") != CCS2) continue
            kw = maxOf(kw, a.optDouble("maxChargeRateKw", 0.0))
            plugs += a.optInt("count", 0)
            if (a.has("availableCount")) free = (free ?: 0) + a.optInt("availableCount")
        }
        val periods = p.optJSONObject("regularOpeningHours")?.optJSONArray("periods")
        return Charger(
            id = p.optString("id").ifEmpty { return null },
            name = p.optJSONObject("displayName")?.optString("text") ?: "EV charger",
            at = LatLng(loc.getDouble("latitude"), loc.getDouble("longitude")),
            maxKw = kw, alongM = 0.0, offRouteM = 0.0,
            address = p.optString("formattedAddress").takeIf { it.isNotEmpty() },
            plugs = plugs.takeIf { it > 0 }, free = free,
            // Google writes "open 24 hours" as one period that opens and never closes.
            open24h = periods?.let { it.length() == 1 && !it.getJSONObject(0).has("close") },
        )
    }

    // ------------------------------------------------------------------ food

    /** Places to eat within 500 m of a stop, nearest first, with whether each is open at [arriveMs]. */
    suspend fun foodNear(at: LatLng, arriveMs: Long): List<FoodPlace> {
        val body = JSONObject()
            .put("includedTypes", JSONArray().put("restaurant").put("cafe").put("bakery"))
            .put("maxResultCount", 6).put("rankPreference", "DISTANCE")
            .put("locationRestriction", JSONObject().put("circle", JSONObject().put("center", latLng(at)).put("radius", 500.0)))
        val res = call("POST", "$PLACES/places:searchNearby", body, "places.displayName,places.primaryTypeDisplayName,places.rating,places.regularOpeningHours.periods", "Places API (New)")
        val arr = res.optJSONArray("places") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            FoodPlace(
                p.optJSONObject("displayName")?.optString("text") ?: "Food",
                p.optJSONObject("primaryTypeDisplayName")?.optString("text"),
                p.optDouble("rating").takeIf { !it.isNaN() },
                p.optJSONObject("regularOpeningHours")?.optJSONArray("periods")?.let { Hours.openAt(it, arriveMs) },
            )
        }
    }

    // ------------------------------------------------------------- key check

    /** Tries each API once with tiny requests; throws the first problem found. */
    suspend fun check() {
        autocomplete("Kochi", java.util.UUID.randomUUID().toString(), null)
        routes(LatLng(9.9312, 76.2673), LatLng(9.9816, 76.2999), avoidTolls = false)
        elevations(listOf(LatLng(9.9312, 76.2673)))
    }
}

/** Google opening hours: periods of {open:{day,hour,minute}, close:{…}} with day 0 = Sunday, local time. */
internal object Hours {
    fun openAt(periods: JSONArray, ms: Long, zone: java.time.ZoneId = java.time.ZoneId.of("Asia/Kolkata")): Boolean? {
        if (periods.length() == 0) return null
        if (periods.length() == 1 && !periods.getJSONObject(0).has("close")) return true
        val t = java.time.Instant.ofEpochMilli(ms).atZone(zone)
        val week = 7 * 24 * 60
        val now = (t.dayOfWeek.value % 7) * 24 * 60 + t.hour * 60 + t.minute
        for (i in 0 until periods.length()) {
            val p = periods.getJSONObject(i)
            val o = p.optJSONObject("open") ?: continue
            val c = p.optJSONObject("close") ?: continue
            val start = o.optInt("day") * 1440 + o.optInt("hour") * 60 + o.optInt("minute")
            var end = c.optInt("day") * 1440 + c.optInt("hour") * 60 + c.optInt("minute")
            if (end <= start) end += week
            if (now in start until end || now + week in start until end) return true
        }
        return false
    }
}

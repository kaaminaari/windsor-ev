package com.anandu.windsor.plan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anandu.windsor.domain.Stats
import com.anandu.windsor.store.Settings
import com.anandu.windsor.store.WindsorDatabase
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One route Google offered, with our plan for it. */
data class RouteOption(
    val route: Route, val profile: List<ProfilePoint>, val chargers: List<Charger>, val plan: TripPlan,
    /** Set when the charger search failed for this route, so the plan has no stops to offer. */
    val chargerError: String? = null,
)

data class StopFood(val places: List<FoodPlace>)

data class PlanState(
    val query: String = "",
    val suggestions: List<Suggestion> = emptyList(),
    val destination: Place? = null,
    val startPct: Double? = null,
    val origin: LatLng? = null,
    /** Set while working: what it's doing right now. */
    val working: String? = null,
    val error: String? = null,
    val options: List<RouteOption> = emptyList(),
    val selected: Int = 0,
    val departMs: Long = System.currentTimeMillis(),
    /** Food near each stop of the selected route, by charger id. */
    val food: Map<String, StopFood> = emptyMap(),
    val vehicle: Vehicle = Vehicle(),
)

class PlanViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings.get(app)
    private val db = WindsorDatabase.get(app)
    val mapsKey: StateFlow<String?> = settings.mapsKey

    private val _state = MutableStateFlow(PlanState())
    val state: StateFlow<PlanState> = _state.asStateFlow()

    val ocmKey: StateFlow<String?> = settings.ocmKey
    private var searchJob: Job? = null

    /** Google when the user added a Google key; otherwise the free OpenStreetMap services. */
    private var cached: Pair<String, MapSource>? = null
    private fun source(): MapSource {
        val g = settings.mapsKey.value
        val id = "g:$g|o:${settings.ocmKey.value}"
        cached?.takeIf { it.first == id }?.let { return it.second }
        val s = if (g != null) GoogleSource(GoogleMaps.forApp(getApplication(), g)) else OpenMaps(settings.ocmKey.value) { android.util.Log.d("WindsorPlan", it) }
        cached = id to s
        return s
    }

    fun type(text: String) {
        _state.update { it.copy(query = text, error = null) }
        searchJob?.cancel()
        if (text.trim().length < 3) {
            _state.update { it.copy(suggestions = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(450) // wait for the user to stop typing: one search per pause, not per keystroke
            val maps = source()
            runCatching { maps.search(text.trim(), _state.value.origin) }
                .onSuccess { s -> _state.update { it.copy(suggestions = s) } }
                .onFailure { e -> _state.update { it.copy(error = e.message) } }
        }
    }

    fun clear() {
        searchJob?.cancel()
        _state.update { PlanState(origin = it.origin, startPct = it.startPct, vehicle = it.vehicle) }
    }

    fun select(i: Int) {
        _state.update { it.copy(selected = i) }
        loadFood()
    }

    fun choose(s: Suggestion) {
        val maps = source()
        _state.update { it.copy(suggestions = emptyList(), query = s.title, working = "Finding the place…", error = null, options = emptyList(), food = emptyMap()) }
        viewModelScope.launch {
            try {
                val place = maps.resolve(s)
                val car = db.readings().latestNow()
                val origin = car?.let { r -> r.latitude?.let { lat -> r.longitude?.let { LatLng(lat, it) } } }
                    ?: throw MapsException("The car hasn't reported where it is yet. Refresh on the Car tab first.")
                val startPct = car.socPct ?: throw MapsException("The car hasn't reported its battery % yet.")
                val vehicle = vehicleFromHistory()
                _state.update { it.copy(destination = place, origin = origin, startPct = startPct, vehicle = vehicle, departMs = System.currentTimeMillis(), working = "Finding routes…") }
                val routes = maps.routes(origin, place.at)
                _state.update { it.copy(working = "Checking the hills and fast chargers on ${routes.size} route${if (routes.size == 1) "" else "s"}…") }
                val planner = Planner(vehicle)
                // Google can take the routes in parallel; the free community servers are asked one route at a time.
                val parallel = maps.liveTraffic
                val options = coroutineScope {
                    routes.map { r ->
                        async(start = if (parallel) kotlinx.coroutines.CoroutineStart.DEFAULT else kotlinx.coroutines.CoroutineStart.LAZY) {
                            val samples = RouteMath.resample(r.path, 500.0)
                            val elev = async { maps.elevations(samples.map { it.second }) }
                            val chargers = async { runCatching { maps.chargersAlong(r) } }
                            val profile = Profile.build(r.steps, elev.await(), samples)
                            val found = chargers.await()
                            val list = found.getOrDefault(emptyList())
                            RouteOption(r, profile, list, planner.plan(profile, startPct, list), found.exceptionOrNull()?.let { "Couldn't check chargers on this route (${it.message}). Plan again in a minute." })
                        }
                    }.let { jobs -> if (parallel) jobs.awaitAll() else jobs.map { it.await() } }
                }
                // Routes you can drive come first, fastest overall (driving plus charging) first.
                val sorted = options.sortedWith(compareBy<RouteOption> { !it.plan.ok }.thenBy { it.route.durationS + it.plan.chargeMin * 60 })
                _state.update { it.copy(options = sorted, selected = 0, working = null) }
                loadFood()
            } catch (e: Exception) {
                _state.update { it.copy(working = null, error = e.message ?: "Something went wrong") }
            }
        }
    }

    /** Places to eat at each stop of the selected route, looked up for when you'd get there. */
    private fun loadFood() {
        val st = _state.value
        val option = st.options.getOrNull(st.selected) ?: return
        val maps = source()
        viewModelScope.launch {
            var chargedMin = 0.0
            option.plan.stops.forEach { stop ->
                if (st.food.containsKey(stop.charger.id)) return@forEach
                val arrive = st.departMs + (option.route.durationS * stop.charger.alongM / option.route.distanceM + chargedMin * 60).toLong() * 1000
                chargedMin += stop.chargeMin
                runCatching { maps.foodNear(stop.charger.at, arrive) }.onSuccess { f ->
                    _state.update { it.copy(food = it.food + (stop.charger.id to StopFood(f))) }
                }
            }
        }
    }

    /** This car's own efficiency from the last 30 days of driving, and its measured battery size. */
    private suspend fun vehicleFromHistory(): Vehicle {
        val from = System.currentTimeMillis() - 30 * 86_400_000L
        val readings = db.readings().between(from, System.currentTimeMillis())
        val days = Stats.days(readings)
        val kmPerKwh = Stats.totals(days, settings.prefs.value).kmPerKwh?.takeIf { it in 4.0..10.0 } ?: 7.0
        val capacity = db.readings().latestMeasured()?.let { it.energyKwh!! / (it.socPct!! / 100) }?.takeIf { it in 40.0..60.0 } ?: 51.6
        return Vehicle(usableKwh = capacity, cityKmPerKwh = kmPerKwh, highwayKmPerKwh = kmPerKwh * 0.82)
    }

    /** Google Maps navigation link through the selected route's charging stops. */
    fun navigationUri(): android.net.Uri? {
        val st = _state.value
        val dest = st.destination ?: return null
        val stops = st.options.getOrNull(st.selected)?.plan?.stops.orEmpty()
        val b = android.net.Uri.parse("https://www.google.com/maps/dir/").buildUpon()
            .appendQueryParameter("api", "1")
            .appendQueryParameter("destination", "${dest.at.lat},${dest.at.lng}")
            .appendQueryParameter("travelmode", "driving")
        if (stops.isNotEmpty()) b.appendQueryParameter("waypoints", stops.joinToString("|") { "${it.charger.at.lat},${it.charger.at.lng}" })
        return b.build()
    }

    // ---------------------------------------------------------------- key

    private val _keyCheck = MutableStateFlow<String?>(null)
    /** Result of the last key check, in words. */
    val keyCheck: StateFlow<String?> = _keyCheck.asStateFlow()
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    fun checkAndSaveKey(key: String) {
        val k = key.trim()
        if (k.isEmpty()) return
        _checking.value = true
        _keyCheck.value = null
        viewModelScope.launch {
            val result = runCatching { GoogleMaps.forApp(getApplication(), k).check() }
            _checking.value = false
            result.onSuccess {
                settings.saveMapsKey(k)
                _keyCheck.value = "Key works. Routes, Places and Elevation all answered."
            }.onFailure { e -> _keyCheck.value = e.message ?: "The key check failed." }
        }
    }

    fun removeKey() {
        settings.saveMapsKey(null)
        _keyCheck.value = null
    }

    private val _ocmCheck = MutableStateFlow<String?>(null)
    val ocmCheck: StateFlow<String?> = _ocmCheck.asStateFlow()

    /** Saves an Open Charge Map key after one tiny test request. */
    fun checkAndSaveOcmKey(key: String) {
        val k = key.trim()
        if (k.isEmpty()) return
        _ocmCheck.value = "Checking…"
        viewModelScope.launch {
            val ok = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val c = java.net.URL("https://api.openchargemap.io/v3/poi/?key=${java.net.URLEncoder.encode(k, "UTF-8")}&output=json&compact=true&maxresults=1&countrycode=IN").openConnection() as java.net.HttpURLConnection
                    c.setRequestProperty("User-Agent", "WindsorEV/1.0 (personal Android app)")
                    try { c.responseCode } finally { c.disconnect() }
                }
            }.getOrDefault(0)
            if (ok == 200) {
                settings.saveOcmKey(k)
                _ocmCheck.value = null
            } else {
                _ocmCheck.value = if (ok == 0) "No connection to Open Charge Map. Try again." else "Open Charge Map didn't accept that key (HTTP $ok). Copy it again from My Profile → API Keys."
            }
        }
    }

    fun removeOcmKey() = settings.saveOcmKey(null)
}

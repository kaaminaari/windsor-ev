package com.anandu.windsor.auto

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.anandu.windsor.R
import com.anandu.windsor.domain.EfficiencySource
import com.anandu.windsor.domain.LiveRanges
import com.anandu.windsor.domain.Tyres
import com.anandu.windsor.plan.LatLng
import com.anandu.windsor.store.Reading
import com.anandu.windsor.store.Settings
import com.anandu.windsor.store.WindsorDatabase
import com.anandu.windsor.ui.Fmt
import com.anandu.windsor.work.CarRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The car screen's home: seven tiles you can read at a glance (battery, live range at this
 * trip's km/kWh, chargers, tyres, lock, cabin, 12V). A tile's icon turns yellow or red when that thing needs a look, and the chargers
 * tile opens the map of chargers near the car. Read-only: no commands are sent from the car.
 */
class StatusScreen(carContext: CarContext) : Screen(carContext) {
    private val repo = CarRepository.get(carContext)
    private val settings = Settings.get(carContext)
    /** The last eight days of readings: the newest is the car now, the rest give trip and week efficiency. */
    private var readings: List<Reading> = emptyList()
    private val reading: Reading? get() = readings.lastOrNull()
    private var loaded = false
    private var refreshing = false
    private var problem: String? = null

    init {
        // The screen follows the app's own database, so a refresh from the phone shows here too.
        lifecycleScope.launch {
            WindsorDatabase.get(carContext).readings().since(System.currentTimeMillis() - 8 * 24 * 3_600_000L).collect {
                readings = it
                loaded = true
                invalidate()
            }
        }
        // While the car screen is showing, check the car every few minutes so the trip's km/kWh
        // and the range keep up with the drive. Stops as soon as the screen is closed.
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(LIVE_EVERY_MS)
                    refresh(force = false)
                }
            }
        }
        // Each time the screen opens, fetch a reading unless one is under 3 minutes old.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = refresh(force = false)
        })
    }

    private fun refresh(force: Boolean) {
        if (refreshing || settings.account.value == null) return
        refreshing = true
        invalidate()
        lifecycleScope.launch {
            problem = try {
                repo.refresh(force)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Couldn't reach the car just now"
            }
            refreshing = false
            invalidate()
        }
    }

    private fun icon(res: Int, tint: CarColor = CarColor.DEFAULT): CarIcon =
        CarIcon.Builder(IconCompat.createWithResource(carContext, res)).setTint(tint).build()

    private fun tile(title: String, text: String, icon: CarIcon, onClick: (() -> Unit)? = null): GridItem =
        GridItem.Builder()
            .setTitle(title)
            .setText(text)
            .setImage(icon, GridItem.IMAGE_TYPE_ICON)
            .apply { onClick?.let { click -> setOnClickListener { click() } } }
            .build()

    override fun onGetTemplate(): Template {
        if (settings.account.value == null) {
            return MessageTemplate.Builder("Open the Windsor app on your phone and sign in first.")
                .setTitle("Windsor").setHeaderAction(Action.APP_ICON).build()
        }
        val r = reading
        if (!loaded || (r == null && refreshing)) {
            return GridTemplate.Builder().setTitle("Windsor").setHeaderAction(Action.APP_ICON).setLoading(true).build()
        }
        if (r == null) {
            return MessageTemplate.Builder(problem ?: "No reading from the car yet.")
                .setTitle("Windsor").setHeaderAction(Action.APP_ICON)
                .addAction(Action.Builder().setTitle("Try again").setOnClickListener { refresh(force = true) }.build())
                .build()
        }

        val prefs = settings.prefs.value
        val items = ItemList.Builder()

        // Battery and range; while charging, the time left.
        val soc = r.socPct
        val socText = soc?.roundToInt()?.let { "$it%" } ?: "—"
        val range = r.rangeKm?.roundToInt()?.let { "$it km" }
        val batteryText = when {
            r.charging == true -> "Charging" + (r.chargeRemainingMin?.let { " · ${Fmt.duration(it.toLong())} left" } ?: "")
            r.pluggedIn == true -> "Plugged in"
            else -> "Battery"
        }
        val batteryTint = when {
            r.charging == true -> CarColor.GREEN
            soc != null && soc < 20 -> CarColor.RED
            soc != null && soc < 40 -> CarColor.YELLOW
            else -> CarColor.DEFAULT
        }
        items.addItem(tile(listOfNotNull(socText, range).joinToString(" · "), batteryText, icon(R.drawable.ic_car_battery, batteryTint)))

        // Live range: energy left × the km/kWh of this trip (or the last one, or the week's).
        val live = LiveRanges.compute(readings)
        items.addItem(
            if (live == null) {
                tile("—", "No driving yet", icon(R.drawable.ic_car_gauge))
            } else {
                val rate = "%.1f km/kWh".format(live.kmPerKwh)
                val label = when (live.source) {
                    // Kept short so it fits a tile: the newest trip (still going, or just ended) or the 7-day average.
                    EfficiencySource.THIS_TRIP, EfficiencySource.LAST_TRIP -> "Trip $rate"
                    EfficiencySource.WEEK -> "Avg $rate"
                }
                tile(live.rangeKm?.let { "%.0f km left".format(it) } ?: rate, label, icon(R.drawable.ic_car_gauge))
            },
        )

        // Chargers near the car: opens the map.
        val lat = r.latitude
        val lng = r.longitude
        items.addItem(
            if (lat != null && lng != null) {
                tile("Chargers", "Near the car", icon(R.drawable.ic_car_charger, CarColor.BLUE)) {
                    screenManager.push(ChargersScreen(carContext, LatLng(lat, lng)))
                }
            } else {
                tile("Chargers", "No car position yet", icon(R.drawable.ic_car_charger))
            },
        )

        // Tyres.
        val psi = Tyres.values(r)
        val known = psi.filterNotNull()
        val low = psi.count { it != null && it < prefs.tyreLowPsi }
        val lagging = Tyres.lagging(r, prefs.tyreGapPsi).size
        val (tyreTitle, tyreTint) = when {
            known.isEmpty() -> "No reading" to CarColor.DEFAULT
            low > 0 -> (if (low == 1) "1 tyre low" else "$low tyres low") to CarColor.RED
            lagging > 0 -> (if (lagging == 1) "1 tyre lower" else "$lagging tyres lower") to CarColor.YELLOW
            else -> "All normal" to CarColor.DEFAULT
        }
        val tyreText = if (known.isEmpty()) "Tyres" else "Tyres · %.0f–%.0f psi".format(known.min(), known.max())
        items.addItem(tile(tyreTitle, tyreText, icon(R.drawable.ic_car_tyre, tyreTint)))

        // Lock and anything left open.
        val open = r.openItems.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val lockTitle = when (r.locked) { true -> "Locked"; false -> "Unlocked"; null -> "Lock unknown" }
        val lockText = when (open.size) { 0 -> "All closed"; 1 -> "${open[0]} open"; else -> "${open.size} open" }
        val lockTint = if (r.locked == false || open.isNotEmpty()) CarColor.YELLOW else CarColor.DEFAULT
        items.addItem(tile(lockTitle, lockText, icon(if (r.locked == false) R.drawable.ic_car_unlocked else R.drawable.ic_car_locked, lockTint)))

        // Cabin.
        items.addItem(
            tile(
                r.interiorTemp?.let { "$it°C inside" } ?: "Cabin",
                listOfNotNull(r.exteriorTemp?.let { "$it° out" }, if (r.climateOn == true) "AC on" else "AC off").joinToString(" · "),
                icon(R.drawable.ic_car_temp, if (r.climateOn == true) CarColor.BLUE else CarColor.DEFAULT),
            ),
        )

        // 12V battery.
        val v = r.auxVoltage?.takeIf { it > 0 }
        val (vText, vTint) = when {
            v == null -> "12V battery" to CarColor.DEFAULT
            v < prefs.auxLowVolts -> "12V · weak" to CarColor.RED
            v < 12.2 -> "12V · low" to CarColor.YELLOW
            else -> "12V · healthy" to CarColor.DEFAULT
        }
        items.addItem(tile(v?.let { "%.1f V".format(it) } ?: "—", vText, icon(R.drawable.ic_car_12v, vTint)))

        val refreshAction = Action.Builder()
            .setTitle(if (refreshing) "Refreshing…" else "Refresh")
            .setOnClickListener { refresh(force = true) }
            .build()
        val updated = problem ?: "Updated ${Fmt.ago(r.timeMs)}"
        return GridTemplate.Builder()
            .setTitle("Windsor · $updated")
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(ActionStrip.Builder().addAction(refreshAction).build())
            .setSingleList(items.build())
            .build()
    }

    private companion object {
        // Just over the repository's 3-minute reuse window, so each tick really asks the car.
        const val LIVE_EVERY_MS = 3 * 60_000L + 5_000L
    }
}

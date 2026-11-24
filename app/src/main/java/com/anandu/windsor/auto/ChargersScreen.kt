package com.anandu.windsor.auto

import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.anandu.windsor.plan.Charger
import com.anandu.windsor.plan.GoogleMaps
import com.anandu.windsor.plan.GoogleSource
import com.anandu.windsor.plan.LatLng
import com.anandu.windsor.plan.MapSource
import com.anandu.windsor.plan.OpenMaps
import com.anandu.windsor.plan.metresTo
import com.anandu.windsor.store.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Fast chargers near the car, on Android Auto's own map, nearest first. Tapping one hands it to
 * the car's navigation app (Google Maps) to drive there. Uses Google when the user has added a
 * Google key, otherwise OpenStreetMap and Open Charge Map, the same as the trip planner.
 */
class ChargersScreen(carContext: CarContext, private val car: LatLng) : Screen(carContext) {
    private var chargers: List<Charger>? = null
    private var problem: String? = null
    private var job: Job? = null

    init { load() }

    private fun source(): MapSource {
        val s = Settings.get(carContext)
        val g = s.mapsKey.value
        return if (g != null) GoogleSource(GoogleMaps.forApp(carContext, g)) else OpenMaps(s.ocmKey.value)
    }

    private fun load() {
        job?.cancel()
        chargers = null
        problem = null
        job = lifecycleScope.launch {
            try {
                chargers = source().chargersNear(car, RADIUS_M).take(MAX_ROWS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Couldn't load chargers. Check the phone's internet and try again."
            }
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val builder = PlaceListMapTemplate.Builder()
            .setTitle("Chargers near the car")
            .setHeaderAction(Action.BACK)
            .setAnchor(Place.Builder(CarLocation.create(car.lat, car.lng)).build())
        val list = chargers
        if (list == null && problem == null) return builder.setLoading(true).build()

        val items = ItemList.Builder()
        when {
            problem != null -> items.setNoItemsMessage(problem!!)
            list.isNullOrEmpty() -> items.setNoItemsMessage("No fast chargers within 15 km of the car")
        }
        list?.forEachIndexed { i, c -> items.addItem(row(i, c)) }
        return builder
            .setItemList(items.build())
            .setOnContentRefreshListener { load(); invalidate() }
            .build()
    }

    private fun row(index: Int, c: Charger): Row {
        // The first character is replaced by the distance, which Android Auto formats for the driver.
        val detail = listOfNotNull(
            c.maxKw.takeIf { it > 0 }?.let { "%.0f kW".format(it) },
            c.free?.let { "$it free" } ?: c.plugs?.let { if (it == 1) "1 plug" else "$it plugs" },
            if (c.open24h == true) "24 h" else null,
        ).joinToString(" · ")
        val text = SpannableString(if (detail.isEmpty()) " " else "  ·  $detail")
        val km = c.at.metresTo(car) / 1000.0
        text.setSpan(DistanceSpan.create(Distance.create(km, Distance.UNIT_KILOMETERS)), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        val place = Place.Builder(CarLocation.create(c.at.lat, c.at.lng))
            .setMarker(PlaceMarker.Builder().setLabel("${index + 1}").build())
            .build()
        return Row.Builder()
            .setTitle(c.name)
            .addText(text)
            .apply { c.address?.let { addText(it) } }
            .setMetadata(Metadata.Builder().setPlace(place).build())
            .setOnClickListener { navigateTo(c) }
            .build()
    }

    private fun navigateTo(c: Charger) {
        val uri = Uri.parse("geo:0,0?q=${c.at.lat},${c.at.lng}(${Uri.encode(c.name)})")
        try {
            carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE).setData(uri))
        } catch (e: Exception) {
            CarToast.makeText(carContext, "No navigation app to open", CarToast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val RADIUS_M = 15_000
        const val MAX_ROWS = 6
    }
}

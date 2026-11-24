package com.anandu.windsor.mg

import org.json.JSONArray
import org.json.JSONObject

data class Vehicle(
    val vin: String,
    val name: String,
    val brand: String?,
    val model: String?,
    val modelYear: String?,
    val colorName: String?,
    val series: String?,
    val isElectric: Boolean,
)

data class Capabilities(
    val climate: Boolean = false,
    val doorLock: Boolean = false,
    val findMyCar: Boolean = false,
    val tailgate: Boolean = false,
    val sunroof: Boolean = false,
    val heatedSeats: Boolean = false,
    val windowParamIds: List<Int> = emptyList(),
)

data class GpsPosition(
    val latitude: Double?,
    val longitude: Double?,
    val speedKmh: Double?,
    val headingDeg: Int?,
    val hasFix: Boolean,
)

data class CarStatus(
    val statusTime: Long?,
    val locked: Boolean?,
    val driverDoorOpen: Boolean?,
    val passengerDoorOpen: Boolean?,
    val rearLeftDoorOpen: Boolean?,
    val rearRightDoorOpen: Boolean?,
    val bootOpen: Boolean?,
    val bonnetOpen: Boolean?,
    val driverWindowOpen: Boolean?,
    val passengerWindowOpen: Boolean?,
    val rearLeftWindowOpen: Boolean?,
    val rearRightWindowOpen: Boolean?,
    val sunroofOpen: Boolean?,
    val climateRunning: Boolean?,
    val interiorTemperature: Int?,
    val exteriorTemperature: Int?,
    /** On India EVs this field carries the battery percentage. */
    val fuelLevel: Int?,
    val rangeKm: Double?,
    val odometerKm: Double?,
    val auxBatteryVoltage: Double?,
    val tyreFrontLeftPsi: Double?,
    val tyreFrontRightPsi: Double?,
    val tyreRearLeftPsi: Double?,
    val tyreRearRightPsi: Double?,
    val handbrake: Boolean?,
    val gps: GpsPosition?,
    val charge: ChargeStatus? = null,
    val sideLightsOn: Boolean? = null,
    val dippedBeamOn: Boolean? = null,
    val mainBeamOn: Boolean? = null,
    /** Raw vehicleAlarmStatus; its codes are undocumented, so only changes are reported. */
    val alarmStatus: Int? = null,
    /** Raw engineStatus; 1 is taken to mean the car is switched on (as other SAIC clients do). */
    val engineStatus: Int? = null,
    val powerMode: Int? = null,
    val lastKeySeen: Int? = null,
    val journeyId: Long? = null,
    /** currentJourneyDistance, read in 0.1 km steps. */
    val journeyKm: Double? = null,
    /** frontLeft/RightSeatHeatLevel. Labelled heating; on a ventilated-seat Windsor it may carry ventilation. */
    val seatLevelDriver: Int? = null,
    val seatLevelPassenger: Int? = null,
) {
    val lightsOn: Boolean? get() = listOfNotNull(sideLightsOn, dippedBeamOn, mainBeamOn).takeIf { it.isNotEmpty() }?.any { it }

    /** Human names of everything currently open, e.g. ["Boot", "Driver window"]. */
    val openItems: List<String>
        get() = listOfNotNull(
            "Driver door".takeIf { driverDoorOpen == true },
            "Passenger door".takeIf { passengerDoorOpen == true },
            "Rear left door".takeIf { rearLeftDoorOpen == true },
            "Rear right door".takeIf { rearRightDoorOpen == true },
            "Boot".takeIf { bootOpen == true },
            "Bonnet".takeIf { bonnetOpen == true },
            "Driver window".takeIf { driverWindowOpen == true },
            "Passenger window".takeIf { passengerWindowOpen == true },
            "Rear left window".takeIf { rearLeftWindowOpen == true },
            "Rear right window".takeIf { rearRightWindowOpen == true },
            "Sunroof".takeIf { sunroofOpen == true },
        )

    /** Charging frame's SOC when we have it, else the status frame's. */
    val batterySoc: Double? get() = charge?.soc ?: fuelLevel?.toDouble()
}

data class ChargeStatus(
    val isCharging: Boolean,
    val isPluggedIn: Boolean,
    val soc: Double?,
    val rangeKm: Double,
    val chargingVoltage: Double,
    val chargingCurrent: Double,
    /** Energy currently in the pack, kWh, as the battery management system measures it. */
    val batteryEnergyKwh: Double,
    val chargeTimeElapsedS: Long?,
    val startTime: Long?,
    val chargeTimeRemainingMin: Int?,
    val chargingPileId: String?,
    val chargingPileSupplier: String?,
    val odometerKm: Double,
    val distanceSinceLastChargeKm: Double?,
    val powerUsageSinceLastChargeKwh: Double?,
    val statusTime: Long,
) {
    val chargingPowerKw: Double get() = chargingVoltage * chargingCurrent / 1000
}

internal object VehicleParsing {
    fun parse(raw: JSONObject): Vehicle {
        val vin = listOf("vin", "VIN", "vinNo", "vehicleVin").firstNotNullOfOrNull { raw.str(it) }
            ?: throw MgException("Vehicle response did not include a VIN")
        val series = raw.str("series")
        val modelName = raw.str("modelName")
        val brand = raw.str("brandName")
        val name = series ?: modelName ?: brand ?: vin.takeLast(6)
        val model = modelName ?: series
        val ev = config(raw, "EV")
        val btype = config(raw, "BType")
        val electric = listOfNotNull(ev, btype).any { it.trim() == "1" } ||
            Regex("\\bev\\b|electric|comet|windsor", RegexOption.IGNORE_CASE)
                .containsMatchIn(listOf(name, model, brand, ev, btype).joinToString(" ") { it ?: "" })
        return Vehicle(
            vin = vin,
            name = name,
            brand = brand,
            model = model,
            modelYear = raw.str("modelYear"),
            colorName = raw.str("colorName"),
            series = series,
            isElectric = electric,
        )
    }

    private fun config(raw: JSONObject, code: String): String? {
        for (block in listOf("configuration", "config", "modelConfig")) {
            val obj = raw.optJSONObject(block) ?: continue
            if (obj.has(code)) return obj.opt(code)?.toString()
        }
        val items = raw.optJSONArray("vehicleModelConfiguration") ?: return null
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (item.optString("itemCode") == code) return item.opt("itemValue")?.toString()
        }
        return null
    }
}

internal fun JSONObject.str(key: String): String? =
    if (has(key) && !isNull(key)) opt(key)?.toString()?.takeIf { it.isNotEmpty() } else null

/** MG wraps lists in different envelopes depending on the endpoint. */
internal fun asList(data: Any?): List<Any?> {
    if (data is JSONArray) return List(data.length()) { data.opt(it) }
    if (data is JSONObject) {
        for (key in listOf("list", "vehicleList", "vehicles", "vinList", "result")) {
            val arr = data.optJSONArray(key)
            if (arr != null) return asList(arr)
        }
        val nested = data.opt("data")
        if (nested is JSONObject || nested is JSONArray) return asList(nested)
    }
    return emptyList()
}

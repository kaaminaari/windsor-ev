package com.anandu.windsor.domain

import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading

data class Alert(val key: String, val channel: String, val title: String, val text: String)

object AlertChannels {
    const val CHARGING = "charging"
    const val SECURITY = "security"
    const val HEALTH = "health"
    const val COMFORT = "comfort"
}

/**
 * Decides which notifications a new reading deserves. Each alert has a key; once it
 * has fired it stays quiet until its condition clears, so a car left unlocked all
 * night produces one notification, not one every poll.
 */
object Alerts {
    /** vehicleAlarmStatus values that are normal: 0 (off) and 2 (armed, seen on a locked car). */
    val NORMAL_ALARM_CODES = setOf(0, 2)

    data class Outcome(val toSend: List<Alert>, val fired: Set<String>)

    fun evaluate(prev: Reading?, cur: Reading, prefs: Prefs, fired: Set<String>): Outcome {
        val active = mutableMapOf<String, Alert>()
        val soc = cur.socPct
        val socText = soc?.let { "${it.toInt()}%" } ?: "—"
        val parked = prev != null && prev.odometerKm != null && prev.odometerKm == cur.odometerKm

        if (prefs.alertCharging) {
            if (prev?.charging == true && cur.charging == false) {
                // An edge, not a state: it fires once, at the moment we see charging stop.
                active["chargeDone"] = Alert(
                    "chargeDone", AlertChannels.CHARGING, "Charging stopped",
                    "Battery at $socText, ${cur.rangeKm?.toInt() ?: "—"} km range." +
                        if (cur.pluggedIn == true) " Still plugged in." else "",
                )
            }
            if (cur.charging == true && soc != null && soc >= prefs.targetSocPct) {
                active["target"] = Alert(
                    "target", AlertChannels.CHARGING, "Reached ${prefs.targetSocPct}%",
                    "Battery at $socText. Unplug now if you don't need a full charge.",
                )
            }
            if (cur.charging != true && soc != null && soc < prefs.lowSocPct) {
                active["lowSoc"] = Alert(
                    "lowSoc", AlertChannels.CHARGING, "Battery low",
                    "Battery at $socText, ${cur.rangeKm?.toInt() ?: "—"} km left.",
                )
            }
        }

        if (prefs.alertSecurity && parked) {
            if (cur.locked == false && prev?.locked == false) {
                active["unlocked"] = Alert(
                    "unlocked", AlertChannels.SECURITY, "Car left unlocked",
                    "Your Windsor has been parked unlocked. Tap to open the app and lock it.",
                )
            }
            if (cur.openItems.isNotEmpty() && prev?.openItems?.isNotEmpty() == true) {
                active["open:${cur.openItems}"] = Alert(
                    "open:${cur.openItems}", AlertChannels.SECURITY, "Left open",
                    "${cur.openItems.replace(",", ", ")} open while parked.",
                )
            }
        }

        if (prefs.alertSecurity) {
            if (parked && !cur.carOn && cur.lightsOn == true && prev?.lightsOn == true) {
                active["lights"] = Alert(
                    "lights", AlertChannels.SECURITY, "Lights left on",
                    "Your Windsor is parked with its lights on. They drain the 12V battery.",
                )
            }
            val alarm = cur.alarmStatus
            // Seen on this car: 2 while locked and parked, i.e. armed. Only other non-zero codes are reported.
            if (alarm != null && alarm !in NORMAL_ALARM_CODES) {
                // MG doesn't document these codes; any non-zero value is reported once until it clears.
                active["alarm:$alarm"] = Alert(
                    "alarm:$alarm", AlertChannels.SECURITY, "Car alarm",
                    "Your Windsor reports alarm status $alarm. Check on the car.",
                )
            }
        }

        if (prefs.guardOn) {
            val movedKm = if (prefs.guardOdometerKm != null && cur.odometerKm != null) cur.odometerKm - prefs.guardOdometerKm else 0.0
            val movedM = if (prefs.guardLat != null && prefs.guardLon != null && cur.latitude != null && cur.longitude != null) {
                Geo.metres(prefs.guardLat, prefs.guardLon, cur.latitude, cur.longitude)
            } else 0.0
            if (movedKm >= 0.5 || movedM >= 300 || cur.carOn) {
                active["guard"] = Alert(
                    "guard", AlertChannels.SECURITY, "Guard: your car is moving",
                    when {
                        movedKm >= 0.5 -> "It has driven %.1f km since you set Guard mode.".format(movedKm)
                        movedM >= 300 -> "It is %.0f m from where you set Guard mode.".format(movedM)
                        else -> "It has been switched on while Guard mode is set."
                    },
                )
            }
        }

        if (prefs.alertHealth) {
            val tyres = listOf("Front left" to cur.tyreFl, "Front right" to cur.tyreFr, "Rear left" to cur.tyreRl, "Rear right" to cur.tyreRr)
                .filter { (_, psi) -> psi != null && psi < prefs.tyreLowPsi }
            if (tyres.isNotEmpty()) {
                val names = tyres.joinToString { (name, psi) -> "$name ${"%.1f".format(psi)} psi" }
                active["tyre:${tyres.joinToString { it.first }}"] = Alert(
                    "tyre:${tyres.joinToString { it.first }}", AlertChannels.HEALTH, "Low tyre pressure", names,
                )
            }
            // A tyre that sits below the other three on two readings in a row is likely losing air.
            // Tyres already under the fixed limit are covered by the alert above.
            if (prev != null) {
                val gaps = Tyres.gaps(cur)
                val lagging = (Tyres.lagging(cur, prefs.tyreGapPsi) intersect Tyres.lagging(prev, prefs.tyreGapPsi))
                    .filter { i -> (Tyres.values(cur)[i] ?: 0.0) >= prefs.tyreLowPsi }
                if (gaps != null && lagging.isNotEmpty()) {
                    val key = "tyreGap:" + lagging.joinToString { Tyres.NAMES[it] }
                    active[key] = Alert(
                        key, AlertChannels.HEALTH, "Possible slow puncture",
                        lagging.joinToString(" ") { i ->
                            "${Tyres.NAMES[i]} is at %.1f psi, %.1f psi below the other tyres.".format(Tyres.values(cur)[i], gaps[i])
                        } + " Check it before it goes flat.",
                    )
                }
            }
            val aux = cur.auxVoltage
            if (aux != null && aux > 0 && aux < prefs.auxLowVolts) {
                active["aux"] = Alert(
                    "aux", AlertChannels.HEALTH, "12V battery is low",
                    "12V battery at ${"%.1f".format(aux)} V. A weak 12V battery can stop the car from starting.",
                )
            }
        }

        val toSend = active.filterKeys { it !in fired && it != "chargeDone" }.values.toMutableList()
        active["chargeDone"]?.let { toSend += it }
        // Keep only the keys whose condition still holds; the rest may fire again later.
        val stillFired = active.keys.filter { it != "chargeDone" }.toSet()
        return Outcome(toSend, stillFired)
    }
}

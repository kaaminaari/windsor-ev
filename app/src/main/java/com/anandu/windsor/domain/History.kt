package com.anandu.windsor.domain

import com.anandu.windsor.store.ChargeSession
import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import java.io.Writer
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * One drive, cut from the readings: a run of consecutive polls in which the odometer kept
 * rising. Polls are 15–30 min apart, so start and end are the polls on either side of the drive,
 * not the exact moments the car moved.
 */
data class Trip(
    val startMs: Long,
    val endMs: Long,
    val km: Double,
    /** Pack energy used, when every interval in the trip had a falling, non-charging energy reading. */
    val kwh: Double?,
    val startLat: Double?,
    val startLon: Double?,
    val endLat: Double?,
    val endLon: Double?,
    val startSoc: Double?,
    val endSoc: Double?,
    val avgOutsideC: Double?,
) {
    val kmPerKwh: Double? get() = kwh?.takeIf { it >= 0.3 }?.let { km / it }
}

/** Efficiency for one outside-temperature band. */
data class TempBand(val label: String, val km: Double, val kwh: Double) {
    val kmPerKwh: Double? get() = if (kwh >= 0.3) km / kwh else null
}

data class MonthReport(
    val month: YearMonth,
    val totals: Totals,
    val drivingKwh: Double,
    val trips: Int,
    val sessions: Int,
    val chargedKwh: Double,
    val chargeCost: Double,
    val publicSessions: Int,
)

object History {
    private const val MAX_KM_PER_HOUR = 200.0

    private fun movedKm(a: Reading, b: Reading): Double {
        val oa = a.odometerKm ?: return 0.0
        val ob = b.odometerKm ?: return 0.0
        val hours = ((b.timeMs - a.timeMs) / 3_600_000.0).coerceAtLeast(1.0)
        val d = ob - oa
        return if (d > 0.05 && d <= MAX_KM_PER_HOUR * hours) d else 0.0
    }

    fun trips(readings: List<Reading>): List<Trip> {
        val sorted = readings.sortedBy { it.timeMs }
        val out = mutableListOf<Trip>()
        var i = 1
        while (i < sorted.size) {
            if (movedKm(sorted[i - 1], sorted[i]) == 0.0) { i++; continue }
            val start = sorted[i - 1]
            var end = sorted[i]
            var endMs = end.timeMs
            var km = 0.0
            var kwh: Double? = 0.0
            val temps = mutableListOf<Int>()
            while (i < sorted.size) {
                val a = sorted[i - 1]
                val b = sorted[i]
                val d = movedKm(a, b)
                if (d == 0.0) break
                // A new journey ID on both sides means two separate drives between polls.
                if (b.journeyId != null && a.journeyId != null && b.journeyId != a.journeyId && km > 0 && a !== start) break
                km += d
                val ea = a.energyKwh
                val eb = b.energyKwh
                kwh = if (kwh != null && ea != null && eb != null && ea >= eb && a.charging != true && b.charging != true) kwh + (ea - eb) else null
                b.exteriorTemp?.let { temps += it }
                end = b
                endMs = Stats.driveEndMs(a, b)
                i++
            }
            out += Trip(
                startMs = start.timeMs, endMs = endMs, km = km, kwh = kwh,
                startLat = start.latitude, startLon = start.longitude, endLat = end.latitude, endLon = end.longitude,
                startSoc = start.socPct, endSoc = end.socPct, avgOutsideC = temps.takeIf { it.isNotEmpty() }?.average(),
            )
        }
        return out.asReversed().toList()
    }

    fun tempBands(readings: List<Reading>): List<TempBand> {
        val sorted = readings.sortedBy { it.timeMs }
        val bands = linkedMapOf("Below 25°C" to DoubleArray(2), "25–30°C" to DoubleArray(2), "30–35°C" to DoubleArray(2), "Above 35°C" to DoubleArray(2))
        for (i in 1 until sorted.size) {
            val a = sorted[i - 1]
            val b = sorted[i]
            val d = movedKm(a, b)
            val ea = a.energyKwh
            val eb = b.energyKwh
            val t = b.exteriorTemp ?: a.exteriorTemp ?: continue
            if (d == 0.0 || ea == null || eb == null || ea <= eb || a.charging == true || b.charging == true) continue
            val key = when {
                t < 25 -> "Below 25°C"
                t < 30 -> "25–30°C"
                t < 35 -> "30–35°C"
                else -> "Above 35°C"
            }
            bands[key]!![0] += d
            bands[key]!![1] += ea - eb
        }
        return bands.map { (label, v) -> TempBand(label, v[0], v[1]) }
    }

    fun months(readings: List<Reading>, sessions: List<ChargeSession>, prefs: Prefs, zone: ZoneId = ZoneId.systemDefault()): List<MonthReport> {
        fun month(ms: Long) = YearMonth.from(Instant.ofEpochMilli(ms).atZone(zone))
        val days = Stats.days(readings, zone).groupBy { YearMonth.from(it.date) }
        val trips = trips(readings).groupBy { month(it.endMs) }
        val bySession = sessions.groupBy { month(it.startMs) }
        val costs = Stats.sessionCosts(sessions, prefs, zone)
        val all = (days.keys + bySession.keys).distinct().sortedDescending()
        return all.map { m ->
            val d = days[m].orEmpty()
            val s = bySession[m].orEmpty()
            MonthReport(
                month = m,
                totals = Stats.totals(d, prefs),
                drivingKwh = d.sumOf { it.drivingKwh },
                trips = trips[m]?.size ?: 0,
                sessions = s.size,
                chargedKwh = s.sumOf { it.energyAddedKwh ?: 0.0 },
                chargeCost = s.sumOf { costs[it.id] ?: 0.0 },
                publicSessions = s.count { it.isPublic },
            )
        }
    }

    /** Readings taken during a charging session, for its power curve. */
    fun sessionReadings(session: ChargeSession, readings: List<Reading>): List<Reading> {
        val end = session.endMs ?: Long.MAX_VALUE
        return readings.filter { it.timeMs in session.startMs..end && it.charging == true && it.chargePowerKw != null }
    }
}

object Export {
    private fun csv(v: Any?): String {
        val s = v?.toString() ?: ""
        return if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun time(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime().toString() } ?: ""

    fun write(out: Writer, readings: List<Reading>, sessions: List<ChargeSession>) {
        out.write(
            "time,odometer_km,soc_pct,range_km,energy_kwh,energy_measured,charging,plugged_in,charge_kw,charge_v,charge_a," +
                "locked,open,ac_on,aux_v,tyre_fl,tyre_fr,tyre_rl,tyre_rr,lat,lon,inside_c,outside_c,speed_kmh,heading," +
                "engine_status,power_mode,handbrake,lights_on,alarm_status,journey_id,journey_km\n",
        )
        readings.forEach { r ->
            out.write(
                listOf(
                    time(r.timeMs), r.odometerKm, r.socPct, r.rangeKm, r.energyKwh, r.energyMeasured, r.charging, r.pluggedIn,
                    r.chargePowerKw, r.chargeVoltage, r.chargeCurrent, r.locked, r.openItems, r.climateOn, r.auxVoltage,
                    r.tyreFl, r.tyreFr, r.tyreRl, r.tyreRr, r.latitude, r.longitude, r.interiorTemp, r.exteriorTemp,
                    r.speedKmh, r.headingDeg, r.engineStatus, r.powerMode, r.handbrake, r.lightsOn, r.alarmStatus, r.journeyId, r.journeyKm,
                ).joinToString(",") { csv(it) } + "\n",
            )
        }
        out.write("\ncharge_start,charge_end,start_soc,end_soc,start_kwh,end_kwh,added_kwh,max_kw,public,supplier,lat,lon\n")
        sessions.forEach { s ->
            out.write(
                listOf(
                    time(s.startMs), time(s.endMs), s.startSoc, s.endSoc, s.startEnergyKwh, s.endEnergyKwh, s.energyAddedKwh,
                    s.maxPowerKw, s.isPublic, s.supplier, s.latitude, s.longitude,
                ).joinToString(",") { csv(it) } + "\n",
            )
        }
    }
}

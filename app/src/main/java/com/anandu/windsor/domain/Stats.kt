package com.anandu.windsor.domain

import com.anandu.windsor.store.ChargeSession
import com.anandu.windsor.store.Prefs
import com.anandu.windsor.store.Reading
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Everything history-related is worked out from consecutive pairs of readings.
 * The car keeps no trip log, so a day's km is the odometer gained between the last
 * reading before the day and the last reading in it. Each pair's distance belongs
 * to the day of the later reading.
 */
data class DayStats(
    val date: LocalDate,
    val km: Double,
    /** Battery energy used while driving, from intervals where the pack only went down. */
    val drivingKwh: Double,
    /** Km covered in the intervals that [drivingKwh] was measured over. */
    val drivingKwhKm: Double,
    /** Battery % lost while parked (odometer unchanged, not charging). */
    val parkedDrainPct: Double,
    val parkedHours: Double,
) {
    val kmPerKwh: Double? get() = if (drivingKwh >= 0.3 && drivingKwhKm > 0) drivingKwhKm / drivingKwh else null
}

data class Totals(val km: Double, val kmPerKwh: Double?, val evCost: Double, val petrolCost: Double) {
    val saved: Double get() = petrolCost - evCost
    val costPerKm: Double? get() = if (km > 0) evCost / km else null
}

object Stats {
    /** Ignore glitches: odometer going backwards, or a jump no Windsor could drive between two polls. */
    private const val MAX_KM_PER_HOUR = 200.0

    fun days(readings: List<Reading>, zone: ZoneId = ZoneId.systemDefault()): List<DayStats> {
        val sorted = readings.sortedBy { it.timeMs }
        val acc = LinkedHashMap<LocalDate, MutableList<Double>>()
        for (i in 1 until sorted.size) {
            val a = sorted[i - 1]
            val b = sorted[i]
            val date = Instant.ofEpochMilli(b.timeMs).atZone(zone).toLocalDate()
            val slot = acc.getOrPut(date) { mutableListOf(0.0, 0.0, 0.0, 0.0, 0.0) }
            val hours = (b.timeMs - a.timeMs) / 3_600_000.0
            val oa = a.odometerKm
            val ob = b.odometerKm
            var dKm = 0.0
            if (oa != null && ob != null) {
                val d = ob - oa
                if (d > 0 && d <= MAX_KM_PER_HOUR * hours.coerceAtLeast(1.0)) dKm = d
            }
            val charging = a.charging == true || b.charging == true
            val ea = a.energyKwh
            val eb = b.energyKwh
            val usedKwh = if (!charging && ea != null && eb != null && ea > eb && dKm > 0) ea - eb else 0.0
            // A drive inside a gap that crosses midnight is shared between the days by time.
            // If the car was found charging, the drive ended no later than the charge started.
            if (dKm > 0) {
                for ((day, share) in driveDays(a, b, zone)) {
                    val s = acc.getOrPut(day) { mutableListOf(0.0, 0.0, 0.0, 0.0, 0.0) }
                    s[0] += dKm * share
                    if (usedKwh > 0) {
                        s[1] += usedKwh * share
                        s[2] += dKm * share
                    }
                }
            }
            val sa = a.socPct
            val sb = b.socPct
            if (!charging && dKm == 0.0 && oa != null && ob != null && sa != null && sb != null) {
                slot[3] += (sa - sb).coerceAtLeast(0.0)
                slot[4] += hours
            }
        }
        return acc.toSortedMap().map { (date, s) -> DayStats(date, s[0], s[1], s[2], s[3], s[4]) }
    }

    /** When the drive between [a] and [b] could have ended: at [b], or earlier if [b] shows a charge that began in between. */
    fun driveEndMs(a: Reading, b: Reading): Long {
        val chargeStart = b.chargeStartTime?.times(1000)
        return if (a.charging != true && chargeStart != null && chargeStart > a.timeMs && chargeStart < b.timeMs) chargeStart else b.timeMs
    }

    /** Each local day the interval a→b touches, with the share of the interval's time that falls in it. */
    internal fun driveDays(a: Reading, b: Reading, zone: ZoneId): List<Pair<LocalDate, Double>> {
        val start = a.timeMs
        val end = driveEndMs(a, b)
        val total = (end - start).toDouble()
        val first = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        val last = Instant.ofEpochMilli(end).atZone(zone).toLocalDate()
        if (first == last || total <= 0) return listOf(last to 1.0)
        val out = mutableListOf<Pair<LocalDate, Double>>()
        var day = first
        while (!day.isAfter(last)) {
            val from = maxOf(start, day.atStartOfDay(zone).toInstant().toEpochMilli())
            val to = minOf(end, day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            if (to > from) out += day to (to - from) / total
            day = day.plusDays(1)
        }
        return out
    }

    /** Running cost per battery kWh, grid losses included. */
    fun costPerBatteryKwh(prefs: Prefs, public: Boolean): Double =
        (if (public) prefs.publicTariff else Tariff.homeRate(prefs)) / lossFactor(prefs)

    private fun lossFactor(prefs: Prefs) = (1 - prefs.chargingLossPct / 100).coerceAtLeast(0.5)

    /**
     * Cost of each session by id. Like [sessionCost], but with a slab tariff the home sessions of a
     * month are priced in order, each at the slabs left after the house and the earlier charges.
     */
    fun sessionCosts(sessions: List<ChargeSession>, prefs: Prefs, zone: ZoneId = ZoneId.systemDefault()): Map<Long, Double?> {
        val out = sessions.associate { it.id to sessionCost(it, prefs) }.toMutableMap()
        val slabs = Tariff.slabs(prefs)
        if (slabs.isEmpty()) return out
        sessions.filter { !it.isPublic && it.paid == null && it.rate == null && it.energyAddedKwh != null }
            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.startMs).atZone(zone)) }
            .values.forEach { month ->
                var used = prefs.householdUnits
                month.sortedBy { it.startMs }.forEach { s ->
                    val grid = s.energyAddedKwh!! / lossFactor(prefs)
                    out[s.id] = Tariff.extra(used, grid, slabs)
                    used += grid
                }
            }
        return out
    }

    /**
     * What a charge cost: the total paid if entered; else the session's own rate per unit (grid
     * losses included, as chargers bill what they deliver); else the default home or public rate.
     */
    fun sessionCost(session: ChargeSession, prefs: Prefs): Double? {
        session.paid?.let { return it }
        val kwh = session.energyAddedKwh ?: return null
        val rate = session.rate ?: return kwh * costPerBatteryKwh(prefs, session.isPublic)
        return kwh * rate / lossFactor(prefs)
    }

    /**
     * EV cost is the energy actually used for driving, priced at home rates (where most
     * charging happens). Days without measured energy fall back to the period's efficiency.
     */
    fun totals(days: List<DayStats>, prefs: Prefs): Totals {
        val km = days.sumOf { it.km }
        val kwh = days.sumOf { it.drivingKwh }
        val kwhKm = days.sumOf { it.drivingKwhKm }
        val efficiency = if (kwh >= 0.3 && kwhKm > 0) kwhKm / kwh else null
        val evCost = efficiency?.let { km / it * costPerBatteryKwh(prefs, public = false) } ?: 0.0
        val petrol = if (prefs.petrolKmpl > 0) km / prefs.petrolKmpl * prefs.petrolPrice else 0.0
        return Totals(km, efficiency, evCost, petrol)
    }

    /** Usable capacity implied by each measured reading: kWh in the pack / SOC. Low SOC is too noisy to trust. */
    fun capacityByMonth(readings: List<Reading>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<YearMonth, Double>> =
        readings.filter { it.energyMeasured && it.energyKwh != null && (it.socPct ?: 0.0) >= 30 }
            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.timeMs).atZone(zone)) }
            .map { (month, rows) -> month to rows.map { it.energyKwh!! / (it.socPct!! / 100) }.average() }
            .sortedBy { it.first }

    fun latestCapacity(readings: List<Reading>): Double? =
        readings.lastOrNull { it.energyMeasured && it.energyKwh != null && (it.socPct ?: 0.0) >= 30 }
            ?.let { it.energyKwh!! / (it.socPct!! / 100) }

    /** Average % lost per day parked, over days with at least 6 parked hours. */
    fun parkedDrainPerDay(days: List<DayStats>): Double? {
        val usable = days.filter { it.parkedHours >= 6 }
        val hours = usable.sumOf { it.parkedHours }
        if (hours <= 0) return null
        return usable.sumOf { it.parkedDrainPct } / hours * 24
    }
}

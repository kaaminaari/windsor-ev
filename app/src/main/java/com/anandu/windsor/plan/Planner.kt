package com.anandu.windsor.plan

import kotlin.math.abs
import kotlin.math.ceil

/**
 * What the planner needs to know about the car. Efficiency comes from this car's own trip log;
 * highway driving is assumed to use about a fifth more per km than town driving.
 */
data class Vehicle(
    val usableKwh: Double = 51.6,
    val cityKmPerKwh: Double = 7.3,
    val highwayKmPerKwh: Double = 7.3 * 0.82,
    /** Car + driver + a passenger and bags. */
    val massKg: Double = 1_750.0,
    val driveEfficiency: Double = 0.85,
    val regenEfficiency: Double = 0.6,
    /** Battery % → the most DC power the car accepts there (Windsor 52.9 kWh, 60 kW peak). */
    val dcCurve: List<Pair<Double, Double>> = listOf(0.0 to 50.0, 55.0 to 50.0, 80.0 to 32.0, 90.0 to 18.0, 100.0 to 8.0),
)

data class PlanSettings(
    /** Never arrive at a charger with less than this. */
    val minAtChargerPct: Int = 10,
    /** Arrive at the destination with at least this. */
    val minAtDestinationPct: Int = 15,
    /** Don't plan charging above this; it gets slow. */
    val maxChargePct: Int = 80,
    /** Ignore chargers more than this far off the route. */
    val maxDetourKm: Double = 3.0,
)

data class Charger(
    val id: String,
    val name: String,
    val at: LatLng,
    val maxKw: Double,
    /** From the start of the route to where you leave it for this charger. */
    val alongM: Double,
    /** How far it is off the route, one way. */
    val offRouteM: Double,
    val address: String? = null,
    val plugs: Int? = null,
    val free: Int? = null,
    val open24h: Boolean? = null,
)

data class Stop(
    val charger: Charger,
    val arrivePct: Double,
    val departPct: Double,
    val chargeMin: Double,
    /** Another charger you can reach instead if this one is busy or broken. */
    val backup: Charger? = null,
)

data class SocPoint(val distanceM: Double, val pct: Double, val elevationM: Double)

data class TripPlan(
    val stops: List<Stop>,
    val arrivePct: Double,
    /** Battery % along the route, with the jumps at charging stops. */
    val trace: List<SocPoint>,
    val distanceM: Double,
    val climbM: Double,
    /** Battery % the hills add (climbing minus what regen gets back). */
    val terrainPct: Double,
    /** The longest stretch with no fast charger: what you'd face if the plan goes wrong. */
    val longestGapM: Double,
    /** Set when the trip can't be done with the chargers found: where the battery would run low. */
    val strandedAtM: Double? = null,
) {
    val chargeMin: Double get() = stops.sumOf { it.chargeMin }
    val ok: Boolean get() = strandedAtM == null
}

class EnergyModel(private val v: Vehicle) {
    fun kmPerKwh(speedKmh: Double): Double = when {
        speedKmh <= 40 -> v.cityKmPerKwh
        speedKmh >= 80 -> v.highwayKmPerKwh
        else -> v.cityKmPerKwh + (v.highwayKmPerKwh - v.cityKmPerKwh) * (speedKmh - 40) / 40
    }

    private fun potentialKwh(dh: Double) = v.massKg * 9.81 * dh / 3.6e6

    /** Battery % along [points] from [startPct]. Climbs cost m·g·h through the motor; descents give some back. */
    fun simulate(points: List<ProfilePoint>, startPct: Double, capPct: Double = 100.0): List<SocPoint> {
        if (points.isEmpty()) return emptyList()
        val perPct = v.usableKwh / 100
        var pct = startPct
        var pending = 0.0
        val out = ArrayList<SocPoint>(points.size)
        out += SocPoint(points[0].distanceM, pct, points[0].elevationM)
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            var kwh = (b.distanceM - a.distanceM) / 1000 / kmPerKwh((a.speedKmh + b.speedKmh) / 2)
            pending += b.elevationM - a.elevationM
            // Height changes count once they pass 2 m, so elevation-data jitter on flat roads isn't "climbing".
            if (abs(pending) >= 2) {
                kwh += if (pending > 0) potentialKwh(pending) / v.driveEfficiency else -potentialKwh(-pending) * v.regenEfficiency
                pending = 0.0
            }
            pct = minOf(capPct, pct - kwh / perPct)
            out += SocPoint(b.distanceM, pct, b.elevationM)
        }
        return out
    }

    /** Battery % the hills cost overall (climb energy minus regen). */
    fun terrainPct(points: List<ProfilePoint>): Double {
        var kwh = 0.0
        var pending = 0.0
        for (i in 1 until points.size) {
            pending += points[i].elevationM - points[i - 1].elevationM
            if (abs(pending) >= 2) {
                kwh += if (pending > 0) potentialKwh(pending) / v.driveEfficiency else -potentialKwh(-pending) * v.regenEfficiency
                pending = 0.0
            }
        }
        return kwh / v.usableKwh * 100
    }
}

object ChargeTime {
    fun curveKw(curve: List<Pair<Double, Double>>, pct: Double): Double {
        if (pct <= curve.first().first) return curve.first().second
        if (pct >= curve.last().first) return curve.last().second
        val hi = curve.indexOfFirst { it.first >= pct }
        val (p0, k0) = curve[hi - 1]
        val (p1, k1) = curve[hi]
        return k0 + (k1 - k0) * (pct - p0) / (p1 - p0)
    }

    /** Minutes from [from] to [to] % on a charger that gives at most [chargerKw] (the car's curve caps it too). */
    fun minutes(v: Vehicle, from: Double, to: Double, chargerKw: Double): Double {
        if (to <= from) return 0.0
        // A charger whose power isn't listed (common on OpenStreetMap) is taken as a modest 30 kW.
        val rated = if (chargerKw > 0) chargerKw else 30.0
        var pct = from
        var hours = 0.0
        while (pct < to) {
            val step = minOf(0.5, to - pct)
            // Real chargers rarely hold their label rating; assume 85 % of it.
            val kw = minOf(curveKw(v.dcCurve, pct + step / 2), rated * 0.85).coerceAtLeast(2.0)
            hours += v.usableKwh * step / 100 / kw
            pct += step
        }
        return hours * 60
    }
}

/**
 * Greedy stop choice: drive as far as the battery buffer allows, stop at the furthest good charger
 * before that point, and charge just enough to finish (or reach the next stop) with the buffer.
 */
class Planner(private val v: Vehicle, private val s: PlanSettings = PlanSettings()) {
    private val model = EnergyModel(v)

    fun plan(points: List<ProfilePoint>, startPct: Double, chargers: List<Charger>): TripPlan {
        require(points.size >= 2) { "Route needs at least two points" }
        val total = points.last().distanceM
        val candidates = chargers.filter { it.alongM in 1.0..<total && it.offRouteM <= s.maxDetourKm * 1000 }.sortedBy { it.alongM }
        val climb = RouteMath.ascentM(points.map { it.elevationM })
        val terrain = model.terrainPct(points)
        val gap = longestGap(candidates, total)
        val trace = ArrayList<SocPoint>()
        val stops = ArrayList<Stop>()
        var from = 0
        var pct = startPct
        while (true) {
            val sim = model.simulate(points.subList(from, points.size), pct)
            val arrive = sim.last().pct
            if (arrive >= s.minAtDestinationPct) {
                trace += sim
                return TripPlan(stops, arrive, trace, total, climb, terrain, gap)
            }
            val limitM = sim.firstOrNull { it.pct < s.minAtChargerPct }?.distanceM ?: total
            val reachable = candidates.filter { c -> c.alongM > sim.first().distanceM + 1 && c.alongM <= limitM && arrivalAt(sim, c) >= s.minAtChargerPct }
            // The furthest reachable charger, preferring a faster one if it is within 15 km of the furthest.
            val furthest = reachable.maxByOrNull { it.alongM }
            val pick = furthest?.let { f -> reachable.filter { f.alongM - it.alongM <= 15_000 }.maxWithOrNull(compareBy<Charger> { it.maxKw >= 50 }.thenBy { it.alongM }) }
            if (pick == null) {
                trace += sim.takeWhile { it.distanceM <= limitM }
                return TripPlan(stops, sim.last().pct, trace, total, climb, terrain, gap, strandedAtM = limitM)
            }
            val arrivePct = arrivalAt(sim, pick)
            val idx = points.indexOfFirst { it.distanceM >= pick.alongM }.coerceAtLeast(from + 1)
            val dropToEnd = arrivePct - model.simulate(points.subList(idx, points.size), arrivePct, capPct = 1_000.0).last().pct
            val depart = minOf(s.maxChargePct.toDouble(), maxOf(arrivePct + 5, ceil((dropToEnd + s.minAtDestinationPct + 3) / 5) * 5)).coerceAtMost(100.0)
            if (depart <= arrivePct + 0.5) {
                trace += sim
                return TripPlan(stops, sim.last().pct, trace, total, climb, terrain, gap, strandedAtM = limitM)
            }
            val backup = reachable.filter { it.id != pick.id }.minByOrNull { abs(it.alongM - pick.alongM) }
            stops += Stop(pick, arrivePct, depart, ChargeTime.minutes(v, arrivePct, depart, pick.maxKw), backup)
            trace += sim.takeWhile { it.distanceM < pick.alongM }
            trace += SocPoint(points[idx].distanceM, arrivePct, points[idx].elevationM)
            pct = depart
            from = idx
            if (stops.size > 15) error("Planner did not converge")
        }
    }

    /** % at a charger: the battery where you leave the route, less half the detour at town efficiency. */
    private fun arrivalAt(sim: List<SocPoint>, c: Charger): Double {
        val atExit = sim.lastOrNull { it.distanceM <= c.alongM }?.pct ?: sim.first().pct
        return atExit - c.offRouteM / 1000 / v.cityKmPerKwh / v.usableKwh * 100
    }

    private fun longestGap(chargers: List<Charger>, total: Double): Double {
        val marks = listOf(0.0) + chargers.map { it.alongM } + total
        return marks.zipWithNext { a, b -> b - a }.maxOrNull() ?: total
    }
}

/** Builds the 500 m route profile from Google's path, its per-step speeds and the elevations. */
object Profile {
    fun build(stepSpeeds: List<Pair<Double, Double>>, elevations: List<Double>, samples: List<Pair<Double, LatLng>>): List<ProfilePoint> {
        // Elevation data is a surface model (trees, buildings, cuttings) at 30–90 m resolution: a running median
        // over 7 samples (3 km) keeps real hills and drops the bumps that would add up to false climbing.
        val smooth = RouteMath.median(elevations, 7)
        // stepSpeeds: (distance of the step, km/h), in order along the route.
        val ends = ArrayList<Pair<Double, Double>>()
        var acc = 0.0
        stepSpeeds.forEach { (len, kmh) -> acc += len; ends += acc to kmh }
        return samples.mapIndexed { i, (d, at) ->
            val kmh = ends.firstOrNull { it.first >= d }?.second ?: ends.lastOrNull()?.second ?: 60.0
            ProfilePoint(d, smooth.getOrElse(i) { smooth.lastOrNull() ?: 0.0 }, kmh.coerceIn(10.0, 120.0), at)
        }
    }
}

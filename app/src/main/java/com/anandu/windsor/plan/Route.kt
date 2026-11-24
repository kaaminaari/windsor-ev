package com.anandu.windsor.plan

import com.anandu.windsor.domain.Geo

data class LatLng(val lat: Double, val lng: Double)

fun LatLng.metresTo(o: LatLng) = Geo.metres(lat, lng, o.lat, o.lng)

/** One sample of a route: how far along, how high, and how fast traffic should move there. */
data class ProfilePoint(val distanceM: Double, val elevationM: Double, val speedKmh: Double, val at: LatLng)

/** Google's encoded polyline format (precision 1e-5). */
object Polyline {
    fun decode(encoded: String): List<LatLng> {
        val out = ArrayList<LatLng>()
        var i = 0
        var lat = 0
        var lng = 0
        fun next(): Int {
            var result = 0
            var shift = 0
            var b: Int
            do {
                b = encoded[i++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            return if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }
        while (i < encoded.length) {
            lat += next()
            lng += next()
            out += LatLng(lat / 1e5, lng / 1e5)
        }
        return out
    }

    fun encode(points: List<LatLng>): String {
        val sb = StringBuilder()
        var pLat = 0
        var pLng = 0
        fun put(v: Int) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) {
                sb.append(((0x20 or (x and 0x1f)) + 63).toChar())
                x = x shr 5
            }
            sb.append((x + 63).toChar())
        }
        for (p in points) {
            val lat = Math.round(p.lat * 1e5).toInt()
            val lng = Math.round(p.lng * 1e5).toInt()
            put(lat - pLat)
            put(lng - pLng)
            pLat = lat
            pLng = lng
        }
        return sb.toString()
    }
}

object RouteMath {
    /** Cumulative distance (m) at each vertex of [path]. */
    fun cumulative(path: List<LatLng>): DoubleArray {
        val d = DoubleArray(path.size)
        for (i in 1 until path.size) d[i] = d[i - 1] + path[i - 1].metresTo(path[i])
        return d
    }

    /** Points every [stepM] along [path] (plus the last vertex), interpolated between vertices. */
    fun resample(path: List<LatLng>, stepM: Double = 500.0): List<Pair<Double, LatLng>> {
        if (path.size < 2) return path.map { 0.0 to it }
        val cum = cumulative(path)
        val total = cum.last()
        val out = ArrayList<Pair<Double, LatLng>>()
        var seg = 1
        var d = 0.0
        while (d < total) {
            while (seg < path.lastIndex && cum[seg] < d) seg++
            val a = path[seg - 1]
            val b = path[seg]
            val len = cum[seg] - cum[seg - 1]
            val t = if (len > 0) ((d - cum[seg - 1]) / len).coerceIn(0.0, 1.0) else 0.0
            out += d to LatLng(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
            d += stepM
        }
        out += total to path.last()
        return out
    }

    /**
     * Distance along the route of the point on it nearest to [p], and how far off the route [p] is.
     * Checks vertices only, which is close enough at Google's point spacing.
     */
    fun locate(path: List<LatLng>, cum: DoubleArray, p: LatLng): Pair<Double, Double> {
        var best = 0
        var bestD = Double.MAX_VALUE
        for (i in path.indices) {
            val d = path[i].metresTo(p)
            if (d < bestD) { bestD = d; best = i }
        }
        return cum[best] to bestD
    }

    /** Running median over [window] samples (odd), shrinking at the ends. */
    fun median(values: List<Double>, window: Int): List<Double> {
        val half = window / 2
        return values.indices.map { i -> values.subList(maxOf(0, i - half), minOf(values.size, i + half + 1)).sorted().let { it[it.size / 2] } }
    }

    /**
     * Total climbing, ignoring wiggles under [thresholdM]: elevation samples every few hundred metres pick up
     * bridges, cuttings and data noise that a plain sum would add up to hundreds of metres.
     */
    fun ascentM(elevations: List<Double>, thresholdM: Double = 20.0): Double {
        if (elevations.isEmpty()) return 0.0
        var total = 0.0
        var low = elevations.first()
        var high = low
        var rising = false
        for (e in elevations) {
            if (rising) {
                if (e > high) high = e
                else if (high - e >= thresholdM) { total += high - low; low = e; high = e; rising = false }
            } else {
                if (e < low) { low = e; high = e }
                else if (e - low >= thresholdM) { high = e; rising = true }
            }
        }
        if (rising) total += high - low
        return total
    }
}

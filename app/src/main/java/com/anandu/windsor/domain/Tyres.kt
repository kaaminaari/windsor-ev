package com.anandu.windsor.domain

import com.anandu.windsor.store.Reading

/**
 * Slow-puncture check. All four tyres rise and fall together with heat and load, so a tyre that
 * sits clearly below the other three is losing air, long before it falls under a fixed limit.
 */
object Tyres {
    val NAMES = listOf("Front left", "Front right", "Rear left", "Rear right")

    fun values(r: Reading): List<Double?> = listOf(r.tyreFl, r.tyreFr, r.tyreRl, r.tyreRr)

    /** How far each tyre sits below the average of the other three (negative = above). Null unless all four are known. */
    fun gaps(r: Reading): List<Double>? {
        val v = values(r)
        if (v.any { it == null || it <= 0 }) return null
        val psi = v.map { it!! }
        return psi.indices.map { i -> (psi.sum() - psi[i]) / 3 - psi[i] }
    }

    /** One tyre's last week: the first reading of each day (the car has usually stood overnight, so cold). */
    data class Trend(val index: Int, val series: List<Double>, val sinceMs: Long) {
        /** Psi lost over the week; negative means it gained. */
        val drop: Double get() = series.first() - series.last()
    }

    fun trends(readings: List<Reading>, nowMs: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Trend> {
        val from = nowMs - 7 * 86_400_000L
        val daily = readings.filter { it.timeMs in from..nowMs && gaps(it) != null }
            .groupBy { java.time.Instant.ofEpochMilli(it.timeMs).atZone(zone).toLocalDate() }
            .toSortedMap().values.map { day -> day.minBy { it.timeMs } }
        if (daily.size < 2) return emptyList()
        return (0..3).map { i -> Trend(i, daily.map { values(it)[i]!! }, daily.first().timeMs) }
    }

    /**
     * The tyre losing the most air over the week, when it has lost at least 1 psi: the same rule the
     * Health tyre card uses for "a slow loss", so the banner, the tag and the Home tile all agree.
     */
    fun slowLoss(readings: List<Reading>, nowMs: Long = System.currentTimeMillis()): Trend? =
        trends(readings, nowMs).maxByOrNull { it.drop }?.takeIf { it.drop >= 1 }

    /** Indices of tyres at least [gapPsi] below the others. */
    fun lagging(r: Reading, gapPsi: Double): Set<Int> =
        gaps(r)?.withIndex()?.filter { it.value >= gapPsi }?.map { it.index }?.toSet() ?: emptySet()
}

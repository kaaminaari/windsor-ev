package com.anandu.windsor.domain

import com.anandu.windsor.store.Prefs

/** One step of a telescopic tariff: units up to [upTo] (cumulative for the month) cost [rate]; null = everything above. */
data class Slab(val upTo: Double?, val rate: Double)

/**
 * Slab ("telescopic") electricity pricing, the way Indian boards such as KSEB bill homes: the first
 * units of the month are cheap, later ones dearer. The car's units come on top of the rest of the
 * house, so they are priced at the slabs the house has not used up yet.
 */
object Tariff {
    /** Units a typical month of home charging adds, for a running-cost rate when no sessions are known. */
    const val TYPICAL_EV_UNITS = 150.0

    /** "50:3.3,100:4.2,0:7" → slabs; an upper limit of 0 (or blank) means "above that". */
    fun parse(text: String): List<Slab> = text.split(',').mapNotNull { part ->
        val bits = part.split(':')
        if (bits.size != 2) return@mapNotNull null
        val rate = bits[1].trim().toDoubleOrNull() ?: return@mapNotNull null
        Slab(bits[0].trim().toDoubleOrNull()?.takeIf { it > 0 }, rate)
    }.let(::ordered)

    fun format(slabs: List<Slab>): String = slabs.joinToString(",") { "${it.upTo ?: 0}:${it.rate}" }

    /** Rising limits first, the open-ended slab last; only one open-ended slab is kept. */
    fun ordered(slabs: List<Slab>): List<Slab> =
        slabs.filter { it.upTo != null }.sortedBy { it.upTo } + listOfNotNull(slabs.lastOrNull { it.upTo == null })

    /** What [units] in one month cost. Units past the last limit, with no open slab, pay the last rate. */
    fun bill(units: Double, slabs: List<Slab>): Double {
        if (units <= 0 || slabs.isEmpty()) return 0.0
        var cost = 0.0
        var from = 0.0
        for (s in slabs) {
            val top = s.upTo ?: Double.MAX_VALUE
            if (units <= from) break
            cost += (minOf(units, top) - from).coerceAtLeast(0.0) * s.rate
            from = maxOf(from, top)
        }
        if (units > from) cost += (units - from) * slabs.last().rate
        return cost
    }

    /** Cost of [units] more when [already] units have been used this month. */
    fun extra(already: Double, units: Double, slabs: List<Slab>): Double = bill(already + units, slabs) - bill(already, slabs)

    fun slabs(prefs: Prefs): List<Slab> = if (prefs.slabOn) parse(prefs.slabs) else emptyList()

    /** Average ₹ per grid unit for home charging: the flat rate, or a typical month's units on top of the house's. */
    fun homeRate(prefs: Prefs): Double {
        val slabs = slabs(prefs)
        if (slabs.isEmpty()) return prefs.homeTariff
        return extra(prefs.householdUnits, TYPICAL_EV_UNITS, slabs) / TYPICAL_EV_UNITS
    }
}

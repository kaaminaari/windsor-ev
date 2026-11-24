package com.anandu.windsor.domain

import com.anandu.windsor.store.Reading

/**
 * Our own time-to-charge, because the car's figure is unreliable. On this Windsor overnight it
 * said 7 h 07 at 29 % and was still 3 h off near the end: it counts down at roughly half the
 * real rate. What is reliable is the battery side: pack voltage × current matches the measured
 * kWh gained (2.3 kW on the home charger), so the estimate is
 *
 *     energy still needed ÷ the average charging power of the last half hour,
 *
 * with a taper near the top: DC chargers slow sharply above 80 %, AC only in the last few %.
 * Energy is worked in kWh from the car's measured pack energy, not from the whole-number %.
 */
object ChargeEta {
    /** Usable pack size when no measured reading is available yet (this car measures ~51.6 kWh). */
    const val DEFAULT_CAPACITY_KWH = 51.6
    private const val SMOOTH_MS = 30 * 60_000L

    data class Eta(
        /** Charging power the estimate uses, kW at the battery. */
        val kw: Double,
        val dc: Boolean,
        val limitPct: Int,
        /** Minutes to [limitPct], or null when the battery is already there. */
        val toLimitMin: Int?,
        val toFullMin: Int?,
    )

    /** Mean battery-side power over the last half hour of this charge, so one noisy poll doesn't swing the time. */
    fun smoothedKw(r: Reading, recent: List<Reading>): Double? {
        val window = recent.filter { it.charging == true && it.timeMs in (r.timeMs - SMOOTH_MS)..r.timeMs && (it.chargePowerKw ?: 0.0) > 0.2 }
            .map { it.chargePowerKw!! }
        return window.takeIf { it.isNotEmpty() }?.average() ?: r.chargePowerKw?.takeIf { it > 0.2 }
    }

    /** Share of full power the battery still takes at [socPct]. */
    internal fun taper(socPct: Double, dc: Boolean): Double = when {
        // DC fast charging: full power to 80 %, falling to about a quarter by 100 %.
        dc -> if (socPct < 80) 1.0 else (1.0 - (socPct - 80) / 20 * 0.75).coerceAtLeast(0.25)
        // AC: the onboard charger is far below what the pack can take, so only the last 3 % slow down.
        else -> if (socPct < 97) 1.0 else 0.6
    }

    /** Minutes to go from [fromKwh] to [toKwh] in a pack of [capacityKwh] at [kw], tapering as it fills. */
    internal fun minutes(fromKwh: Double, toKwh: Double, capacityKwh: Double, kw: Double, dc: Boolean): Double {
        if (toKwh <= fromKwh || kw <= 0) return 0.0
        val step = 0.1
        var e = fromKwh
        var hours = 0.0
        while (e < toKwh) {
            val d = minOf(step, toKwh - e)
            hours += d / (kw * taper((e + d / 2) / capacityKwh * 100, dc))
            e += d
        }
        return hours * 60
    }

    fun estimate(r: Reading, recent: List<Reading>, capacityKwh: Double?, limitPct: Int): Eta? {
        if (r.charging != true) return null
        val kw = smoothedKw(r, recent) ?: return null
        val cap = capacityKwh?.takeIf { it in 30.0..70.0 } ?: DEFAULT_CAPACITY_KWH
        val now = r.energyKwh ?: r.socPct?.let { it / 100 * cap } ?: return null
        val dc = kw > 8 || r.pileSupplier != null
        val limit = limitPct.coerceIn(50, 100)
        fun to(pct: Int) = (pct / 100.0 * cap).let { goal -> if (goal <= now + 0.05) null else minutes(now, goal, cap, kw, dc).toInt().coerceAtLeast(1) }
        return Eta(kw, dc, limit, to(limit), to(100))
    }
}

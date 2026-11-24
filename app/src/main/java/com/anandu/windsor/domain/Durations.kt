package com.anandu.windsor.domain

/**
 * Durations in words, the same everywhere (app, widget, live charging notification):
 * "11 hrs and 5 mins", "1 hr", "45 mins", "1 min".
 */
object Durations {
    fun words(minutes: Long): String {
        val m = minutes.coerceAtLeast(0)
        val h = m / 60
        val rest = m % 60
        val hours = if (h > 0) "$h ${if (h == 1L) "hr" else "hrs"}" else null
        val mins = if (rest > 0 || h == 0L) "$rest ${if (rest == 1L) "min" else "mins"}" else null
        return listOfNotNull(hours, mins).joinToString(" and ")
    }

    fun words(minutes: Int): String = words(minutes.toLong())

    /**
     * Minutes still to go on an estimate of [minutes] made at [madeAtMs], as of [nowMs], so a
     * figure worked out at the last reading keeps counting down between readings. At least 1.
     */
    fun remaining(minutes: Int, madeAtMs: Long, nowMs: Long = System.currentTimeMillis()): Long =
        (minutes - (nowMs - madeAtMs).coerceAtLeast(0) / 60_000).coerceAtLeast(1)
}

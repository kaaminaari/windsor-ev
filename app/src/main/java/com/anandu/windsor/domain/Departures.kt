package com.anandu.windsor.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Learns when the car usually leaves, from the trip log. A habit is a time of day the car has
 * left at (within half an hour) on at least [MIN_DAYS] separate days in the last four weeks,
 * counted separately for weekdays and weekends. Trip starts are the last poll before the drive,
 * so habits run slightly early, which suits pre-cooling.
 */
object Departures {
    const val MIN_DAYS = 3
    private const val WINDOW_DAYS = 28L
    private const val SPREAD_MIN = 30
    private const val EARLIEST_MIN = 5 * 60

    data class Habit(val minuteOfDay: Int, val weekend: Boolean, val days: Int)

    private fun weekend(d: LocalDate) = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY

    fun habits(trips: List<Trip>, now: ZonedDateTime): List<Habit> {
        val from = now.minusDays(WINDOW_DAYS).toInstant().toEpochMilli()
        val starts = trips.filter { it.startMs in from..now.toInstant().toEpochMilli() }
            .map { Instant.ofEpochMilli(it.startMs).atZone(now.zone) }
            .map { it.toLocalDate() to it.hour * 60 + it.minute }
            .filter { it.second >= EARLIEST_MIN }
        return listOf(false, true).flatMap { wk ->
            val pool = starts.filter { weekend(it.first) == wk }.toMutableList()
            val found = mutableListOf<Habit>()
            while (pool.isNotEmpty()) {
                // The departure with the most separate days close to it starts the next habit.
                val best = pool.maxByOrNull { c -> pool.filter { kotlin.math.abs(it.second - c.second) <= SPREAD_MIN }.map { it.first }.toSet().size }!!
                val near = pool.filter { kotlin.math.abs(it.second - best.second) <= SPREAD_MIN }
                // One per day: the earliest departure that day.
                val perDay = near.groupBy { it.first }.map { (_, v) -> v.minOf { it.second } }.sorted()
                if (perDay.size < MIN_DAYS) break
                found += Habit(perDay[perDay.size / 2], wk, perDay.size)
                pool.removeAll(near)
            }
            found
        }.sortedBy { it.minuteOfDay }
    }

    /** The next usual departure whose suggestion time ([leadMin] before it) is still ahead of [now]. */
    fun next(habits: List<Habit>, now: ZonedDateTime, leadMin: Long = 15): ZonedDateTime? {
        for (offset in 0L..7L) {
            val day = now.toLocalDate().plusDays(offset)
            habits.filter { it.weekend == weekend(day) }.sortedBy { it.minuteOfDay }.forEach { h ->
                val at = day.atStartOfDay(now.zone).plusMinutes(h.minuteOfDay.toLong())
                if (at.minusMinutes(leadMin).isAfter(now.plusMinutes(1))) return at
            }
        }
        return null
    }

    fun nextFromTrips(trips: List<Trip>, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault()), leadMin: Long = 15): ZonedDateTime? =
        next(habits(trips, now), now, leadMin)
}

package com.anandu.windsor.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationsTest {
    @Test
    fun wordsReadNaturally() {
        assertEquals("11 hrs and 5 mins", Durations.words(665))
        assertEquals("1 hr", Durations.words(60))
        assertEquals("1 hr and 1 min", Durations.words(61))
        assertEquals("2 hrs", Durations.words(120))
        assertEquals("45 mins", Durations.words(45))
        assertEquals("1 min", Durations.words(1))
        assertEquals("0 mins", Durations.words(0))
    }

    @Test
    fun remainingCountsDownFromTheEstimate() {
        val made = 1_000_000L
        assertEquals(90L, Durations.remaining(100, made, made + 10 * 60_000))
        // Never shows zero or less while still charging.
        assertEquals(1L, Durations.remaining(5, made, made + 30 * 60_000))
    }
}

package com.ftapps.pathayam.ui.trackers

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DayClockTest {
    @Test
    fun waitsUntilJustAfterMidnight() {
        val now = LocalDateTime.of(2026, 11, 26, 23, 0, 0)
        assertEquals(3_600_000L + 500L, DayClock.millisUntilNextDay(now))
    }

    @Test
    fun startOfDayWaitsAFullDay() {
        val now = LocalDateTime.of(2026, 11, 26, 0, 0, 0)
        assertEquals(86_400_000L + 500L, DayClock.millisUntilNextDay(now))
    }

    @Test
    fun neverWaitsLessThanOneSecond() {
        val now = LocalDateTime.of(2026, 11, 26, 23, 59, 59, 999_000_000)
        assertEquals(1_000L, DayClock.millisUntilNextDay(now))
    }
}

package com.ftapps.pathayam.log

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogFilesTest {
    private val today = LocalDate.of(2026, 11, 26)

    @Test
    fun fileNameRoundTrips() {
        val name = LogFiles.fileName(today)
        assertEquals("app-2026-11-26.log", name)
        assertEquals(today, LogFiles.dateOf(name))
    }

    @Test
    fun ignoresUnrelatedFiles() {
        assertNull(LogFiles.dateOf("notes.txt"))
        assertNull(LogFiles.dateOf("app-yesterday.log"))
    }

    @Test
    fun oneDayRetentionKeepsOnlyToday() {
        val names = listOf("app-2026-11-26.log", "app-2026-11-25.log", "other.txt")
        assertEquals(listOf("app-2026-11-25.log"), LogFiles.namesToDelete(names, today, 1))
    }

    @Test
    fun sevenDayRetentionKeepsSevenCalendarDays() {
        val names = (0L..9L).map { LogFiles.fileName(today.minusDays(it)) }
        val deleted = LogFiles.namesToDelete(names, today, 7)
        assertEquals(listOf("app-2026-11-19.log", "app-2026-11-18.log", "app-2026-11-17.log"), deleted)
    }

    @Test
    fun formatsLineWithLevelCode() {
        val time = OffsetDateTime.of(2026, 11, 26, 9, 5, 7, 123_000_000, ZoneOffset.ofHoursMinutes(5, 30))
        assertEquals(
            "2026-11-26 09:05:07.123 +05:30 W Sync: slow",
            LogFiles.formatLine(time, LogLevel.WARNING, "Sync", "slow"),
        )
    }
}

package com.ftapps.pathayam.log

import com.ftapps.pathayam.ui.settings.parseLog
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class LogParseTest {
    private val time = OffsetDateTime.of(2026, 11, 26, 9, 5, 7, 123_000_000, ZoneOffset.ofHoursMinutes(5, 30))

    @Test
    fun readsLevelsFromFormattedLines() {
        val lines = listOf(
            LogFiles.formatLine(time, LogLevel.INFO, "App", "started"),
            LogFiles.formatLine(time, LogLevel.ERROR, "Sync", "failed"),
        )
        val entries = parseLog(lines)
        assertEquals(listOf(LogLevel.INFO, LogLevel.ERROR), entries.map { it.level })
    }

    @Test
    fun stackTraceLinesJoinThePreviousEntry() {
        val lines = listOf(
            LogFiles.formatLine(time, LogLevel.ERROR, "Sync", "failed"),
            "java.lang.IllegalStateException: boom",
            "\tat com.example.Foo.bar(Foo.kt:10)",
            LogFiles.formatLine(time, LogLevel.DEBUG, "Sync", "retry"),
        )
        val entries = parseLog(lines)
        assertEquals(2, entries.size)
        assertEquals(3, entries[0].text.lines().size)
        assertEquals(LogLevel.DEBUG, entries[1].level)
    }
}

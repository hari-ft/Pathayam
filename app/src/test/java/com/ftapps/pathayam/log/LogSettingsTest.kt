package com.ftapps.pathayam.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogSettingsTest {
    @Test
    fun defaultsAreInfoAndSevenDays() {
        val settings = LogSettings()
        assertEquals(LogLevel.INFO, settings.level)
        assertEquals(7, settings.retentionDays)
    }

    @Test
    fun unsupportedRetentionFallsBackToDefault() {
        assertEquals(7, LogSettings.normalizeRetention(3))
        assertEquals(60, LogSettings.normalizeRetention(60))
    }

    @Test
    fun levelFiltering() {
        assertTrue(LogLevel.INFO.allows(LogLevel.ERROR))
        assertTrue(LogLevel.INFO.allows(LogLevel.INFO))
        assertFalse(LogLevel.INFO.allows(LogLevel.DEBUG))
        assertTrue(LogLevel.DEBUG.allows(LogLevel.DEBUG))
        assertFalse(LogLevel.ERROR.allows(LogLevel.WARNING))
    }
}

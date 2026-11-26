package com.ftapps.pathayam.domain.backup

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant

class BackupScheduleTest {

    private val now = Instant.parse("2026-11-27T10:00:00Z")

    private fun nameDaysAgo(days: Long): String = BackupFormat.fileName("Home", now.minus(Duration.ofDays(days)))

    @Test
    fun deletesOnlyBackupsOlderThanTheKeepPeriod() {
        val names = listOf(nameDaysAgo(1), nameDaysAgo(10), nameDaysAgo(31), nameDaysAgo(90))
        assertEquals(listOf(nameDaysAgo(31), nameDaysAgo(90)), BackupSchedule.namesOlderThan(names, now, 30))
    }

    @Test
    fun alwaysKeepsTheNewestBackupEvenWhenOld() {
        val names = listOf(nameDaysAgo(100), nameDaysAgo(200))
        assertEquals(listOf(nameDaysAgo(200)), BackupSchedule.namesOlderThan(names, now, 30))
    }

    @Test
    fun foreverKeepsEverything() {
        val names = listOf(nameDaysAgo(1), nameDaysAgo(900))
        assertEquals(emptyList<String>(), BackupSchedule.namesOlderThan(names, now, BackupSchedule.FOREVER))
    }

    @Test
    fun ignoresFilesThatAreNotBackups() {
        val names = listOf("notes.txt", nameDaysAgo(60), nameDaysAgo(2))
        assertEquals(listOf(nameDaysAgo(60)), BackupSchedule.namesOlderThan(names, now, 7))
    }

    @Test
    fun normalizesUnknownValuesToDefaults() {
        assertEquals(BackupSchedule.DEFAULT_EVERY_DAYS, BackupSchedule.normalizeEveryDays(5))
        assertEquals(0, BackupSchedule.normalizeEveryDays(0))
        assertEquals(BackupSchedule.DEFAULT_HOUR, BackupSchedule.normalizeHour(24))
        assertEquals(23, BackupSchedule.normalizeHour(23))
        assertEquals(BackupSchedule.DEFAULT_KEEP_DAYS, BackupSchedule.normalizeKeepDays(null))
        assertEquals(0, BackupSchedule.normalizeKeepDays(0))
        assertEquals(BackupSchedule.DEFAULT_SAFETY_KEEP, BackupSchedule.normalizeSafetyKeep(4))
        assertEquals(10, BackupSchedule.normalizeSafetyKeep(10))
    }
}

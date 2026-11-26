package com.ftapps.pathayam.domain.backup

import java.time.Duration
import java.time.Instant

object BackupSchedule {
    const val OFF = 0
    const val FOREVER = 0
    const val DEFAULT_EVERY_DAYS = 1
    const val DEFAULT_HOUR = 2
    const val DEFAULT_KEEP_DAYS = 30
    const val DEFAULT_SAFETY_KEEP = 3
    const val MIN_KEEP_NEWEST = 1

    val EVERY_DAYS_OPTIONS = listOf(OFF, 1, 2, 3, 7, 14, 30)
    val HOUR_OPTIONS = (0..23).toList()
    val KEEP_DAYS_OPTIONS = listOf(7, 14, 30, 90, 180, 365, FOREVER)
    val SAFETY_KEEP_OPTIONS = listOf(1, 3, 5, 10)

    fun normalizeEveryDays(value: Int?): Int = value?.takeIf { it in EVERY_DAYS_OPTIONS } ?: DEFAULT_EVERY_DAYS

    fun normalizeHour(value: Int?): Int = value?.takeIf { it in HOUR_OPTIONS } ?: DEFAULT_HOUR

    fun normalizeKeepDays(value: Int?): Int = value?.takeIf { it in KEEP_DAYS_OPTIONS } ?: DEFAULT_KEEP_DAYS

    fun normalizeSafetyKeep(value: Int?): Int = value?.takeIf { it in SAFETY_KEEP_OPTIONS } ?: DEFAULT_SAFETY_KEEP

    fun namesOlderThan(fileNames: List<String>, now: Instant, keepDays: Int, keepNewest: Int = MIN_KEEP_NEWEST): List<String> {
        if (keepDays <= FOREVER) return emptyList()
        val cutoff = now.minus(Duration.ofDays(keepDays.toLong()))
        val newestFirst = fileNames.distinct()
            .mapNotNull { name -> BackupFormat.timeFromFileName(name)?.let { name to it } }
            .sortedWith(compareByDescending<Pair<String, Instant>> { it.second }.thenByDescending { it.first })
        return newestFirst.drop(keepNewest.coerceAtLeast(1)).filter { it.second.isBefore(cutoff) }.map { it.first }
    }
}

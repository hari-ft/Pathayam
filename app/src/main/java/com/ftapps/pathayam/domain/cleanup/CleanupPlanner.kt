package com.ftapps.pathayam.domain.cleanup

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

data class BinItem(val id: String, val deletedAt: Instant)

object CleanupPlanner {
    const val ACTIVITY_DAYS = 90
    const val ACTIVITY_MARGIN_DAYS = 1

    fun activityDays(isOwner: Boolean, retentionDays: Int): Int =
        if (isOwner) retentionDays.coerceIn(1, ACTIVITY_DAYS) else ACTIVITY_DAYS

    fun activityCutoff(now: Instant, days: Int, marginDays: Int = ACTIVITY_MARGIN_DAYS): Instant =
        now.minus(Duration.ofDays(days.coerceAtLeast(1).toLong() + marginDays.coerceAtLeast(0).toLong()))

    fun expiredBinItems(items: List<BinItem>, now: Instant, binDays: Int): List<String> {
        val cutoff = now.minus(Duration.ofDays(binDays.coerceAtLeast(0).toLong()))
        return items.filter { !it.deletedAt.isAfter(cutoff) }.map { it.id }
    }

    fun billImageCutoff(now: Instant, months: Int, zone: ZoneId = ZoneOffset.UTC): Instant? {
        if (months <= 0) return null
        return now.atZone(zone).minusMonths(months.toLong()).toInstant()
    }

    fun shouldRun(lastRun: Instant?, now: Instant, minHours: Long = 12): Boolean {
        if (lastRun == null || lastRun.isAfter(now)) return true
        return Duration.between(lastRun, now) >= Duration.ofHours(minHours)
    }
}

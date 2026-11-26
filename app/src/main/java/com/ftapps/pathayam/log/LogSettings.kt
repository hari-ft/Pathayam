package com.ftapps.pathayam.log

data class LogSettings(
    val level: LogLevel = DEFAULT_LEVEL,
    val retentionDays: Int = DEFAULT_RETENTION_DAYS,
) {
    companion object {
        val DEFAULT_LEVEL = LogLevel.INFO
        const val DEFAULT_RETENTION_DAYS = 7
        val RETENTION_OPTIONS = listOf(1, 7, 14, 30, 60, 90)

        fun normalizeRetention(days: Int): Int =
            if (days in RETENTION_OPTIONS) days else DEFAULT_RETENTION_DAYS
    }
}

package com.ftapps.pathayam.log

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

object LogFiles {
    private const val PREFIX = "app-"
    private const val SUFFIX = ".log"
    private val timestampFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS xxx")

    fun fileName(date: LocalDate): String = "$PREFIX$date$SUFFIX"

    fun dateOf(fileName: String): LocalDate? {
        if (!fileName.startsWith(PREFIX) || !fileName.endsWith(SUFFIX)) return null
        val datePart = fileName.removePrefix(PREFIX).removeSuffix(SUFFIX)
        return try {
            LocalDate.parse(datePart)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun namesToDelete(fileNames: Collection<String>, today: LocalDate, retentionDays: Int): List<String> {
        val oldestKept = today.minusDays((retentionDays - 1).toLong())
        return fileNames.filter { name -> dateOf(name)?.isBefore(oldestKept) == true }
    }

    fun formatLine(time: OffsetDateTime, level: LogLevel, tag: String, message: String): String =
        "${timestampFormat.format(time)} ${level.code} $tag: $message"
}

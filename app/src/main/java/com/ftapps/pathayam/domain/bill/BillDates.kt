package com.ftapps.pathayam.domain.bill

import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

internal object BillDates {

    private const val MONTH =
        "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)(?![a-z])"

    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private val yearFirst = Regex("(?<!\\d)(\\d{4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})(?!\\d)")
    private val dayFirst = Regex("(?<!\\d)(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4}|\\d{2})(?!\\d)")
    private val dayMonthName = Regex("(?i)(?<![\\da-z])(\\d{1,2})(?:st|nd|rd|th)?[\\s\\-/.]*$MONTH\\.?[\\s\\-/.,']*(\\d{4}|\\d{2})(?!\\d)")
    private val monthNameDay = Regex("(?i)(?<![a-z])$MONTH\\.?\\s*(\\d{1,2})(?:st|nd|rd|th)?,?\\s*(\\d{4})(?!\\d)")

    fun find(text: String): LocalDate? {
        yearFirst.findAll(text).forEach { m ->
            build(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { return it }
        }
        dayFirst.findAll(text).forEach { m ->
            build(m.groupValues[3], m.groupValues[2].toInt(), m.groupValues[1].toInt())?.let { return it }
        }
        dayMonthName.findAll(text).forEach { m ->
            build(m.groupValues[3], monthOf(m.groupValues[2]), m.groupValues[1].toInt())?.let { return it }
        }
        monthNameDay.findAll(text).forEach { m ->
            build(m.groupValues[3], monthOf(m.groupValues[1]), m.groupValues[2].toInt())?.let { return it }
        }
        return null
    }

    private fun monthOf(name: String): Int = months.indexOf(name.lowercase(Locale.ROOT).take(3)) + 1

    private fun build(yearText: String, month: Int, day: Int): LocalDate? {
        val year = yearText.toInt().let { if (yearText.length == 2) 2000 + it else it }
        if (year !in 2000..2099 || month !in 1..12) return null
        return try {
            LocalDate.of(year, month, day)
        } catch (e: DateTimeException) {
            null
        }
    }
}

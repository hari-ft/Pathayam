package com.ftapps.pathayam.util

import com.ftapps.pathayam.domain.units.Units
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object Formats {
    private val locale: Locale get() = Locale.getDefault()
    private val rupees: NumberFormat
        get() = NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("en").setRegion("IN").build()).apply {
            maximumFractionDigits = 2
            minimumFractionDigits = 0
        }

    fun money(amount: Double): String = rupees.format(amount)

    fun moneyExact(amount: Double): String = rupees.apply { minimumFractionDigits = 2 }.format(amount)

    fun plain(value: Double): String = Units.format(value)

    fun quantity(value: Double, unitKey: String): String = "${Units.format(value)} $unitKey"

    fun date(instant: Instant): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(instant.atZone(ZoneId.systemDefault()))

    fun date(date: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)

    fun dateTime(instant: Instant): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).format(instant.atZone(ZoneId.systemDefault()))

    fun percent(value: Double): String = "${if (value >= 0) "+" else ""}${"%.1f".format(locale, value)}%"
}

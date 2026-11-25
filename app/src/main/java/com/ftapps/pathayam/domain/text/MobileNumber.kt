package com.ftapps.pathayam.domain.text

object MobileNumber {

    private const val INDIA = "+91"
    private val countryCodePattern = Regex("^\\+\\d{1,3}$")
    private val tenDigits = Regex("^\\d{10}$")

    fun normalize(countryCode: String, number: String): String? {
        val code = countryCode.trim()
        if (!countryCodePattern.matches(code)) return null
        val digits = number.filterNot { it.isWhitespace() || it == '-' }
        if (!tenDigits.matches(digits)) return null
        if (code == INDIA && digits[0] !in '6'..'9') return null
        return code + digits
    }
}

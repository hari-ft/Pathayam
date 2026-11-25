package com.ftapps.pathayam.log

object LogRedactor {
    private val secretAssignment =
        Regex("(?i)\\b(password|passwd|pwd|token|secret|otp|authorization|bearer)(\\s*[:=]\\s*|\\s+)\\S+")
    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val jwt = Regex("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*")
    private val longToken = Regex("(?<![A-Za-z0-9_-])[A-Za-z0-9_-]{32,}(?![A-Za-z0-9_-])")
    private val phoneCandidate = Regex("(?<![\\d+])\\+?\\d[\\d \\-]{8,}\\d(?!\\d)")

    fun redact(text: String): String {
        var result = secretAssignment.replace(text) { "${it.groupValues[1]}=[redacted]" }
        result = email.replace(result, "[email]")
        result = jwt.replace(result, "[token]")
        result = longToken.replace(result, "[token]")
        result = phoneCandidate.replace(result) { match ->
            if (match.value.count(Char::isDigit) >= 10) "[phone]" else match.value
        }
        return result
    }
}

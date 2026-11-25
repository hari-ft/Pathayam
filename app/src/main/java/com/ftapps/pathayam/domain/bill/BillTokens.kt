package com.ftapps.pathayam.domain.bill

import java.util.Locale

internal enum class TokenKind { TEXT, NUMBER, UNIT, TIMES, IGNORABLE }

internal data class BillToken(
    val raw: String,
    val kind: TokenKind,
    val value: Double = 0.0,
    val decimals: Int = 0,
    val unit: String? = null,
)

internal object BillTokens {

    val unitAliases: Map<String, String> = mapOf(
        "kg" to "kg", "kgs" to "kg", "kilo" to "kg",
        "g" to "g", "gm" to "g", "gms" to "g", "gr" to "g", "grm" to "g", "gram" to "g", "grams" to "g",
        "l" to "l", "lt" to "l", "ltr" to "l", "ltrs" to "l", "litre" to "l", "litres" to "l", "liter" to "l", "liters" to "l",
        "ml" to "ml", "mls" to "ml",
        "pc" to "pcs", "pcs" to "pcs", "piece" to "pcs", "pieces" to "pcs", "nos" to "nos",
        "pkt" to "pkt", "pkts" to "pkt", "pack" to "pkt", "packet" to "pkt",
        "dz" to "dozen", "doz" to "dozen", "dozen" to "dozen", "bunch" to "bunch",
        "btl" to "btl", "bottle" to "btl", "box" to "box", "tin" to "tin", "jar" to "jar", "bag" to "bag",
    )

    private val currency = Regex("(?i)(?<![a-z])(rs|inr)\\.?(?=\\s|\\d|$)")
    private val times = Regex("(\\d)\\s*[xX×*]\\s*(\\d[\\d,]*(?:\\.\\d+)?)(?![\\d.a-zA-Z])")
    private val spaces = Regex("\\s+")
    private val attachedUnit = Regex("^(\\d+(?:[.,]\\d+)?)([a-zA-Z]+)\\.?$")
    private val percent = Regex("^\\d+(?:\\.\\d+)?%$")
    private val expiry = Regex("^(\\d{1,2})/(\\d{2}|\\d{4})$")
    private val ocrNumber = Regex("^[0-9OoIl.,]+$")
    private val grouped = Regex("^\\d{1,3}(?:,\\d{2,3})*,\\d{3}(?:\\.\\d+)?$")
    private val decimalComma = Regex("^\\d+,\\d{2}$")
    private val plain = Regex("^\\d*\\.?\\d+$")
    private val timesWords = setOf("x", "×", "*", "@")

    fun clean(row: String): String =
        row.replace('₹', ' ')
            .replace('|', ' ')
            .replace(currency, " ")
            .replace(times) { "${it.groupValues[1]} x ${it.groupValues[2]}" }
            .replace(spaces, " ")
            .trim()

    fun tokenize(row: String): List<BillToken> =
        clean(row).split(' ').mapNotNull { classify(it) }

    fun parseNumber(token: String): Pair<Double, Int>? {
        var s = token.trim().removePrefix("@").removeSuffix("/-").trim('(', ')', '=')
        if (s.isEmpty()) return null
        if (ocrNumber.matches(s) && s.any { it.isDigit() } && s.last().isDigit()) {
            s = s.replace('O', '0').replace('o', '0').replace('I', '1').replace('l', '1')
        }
        s = when {
            grouped.matches(s) -> s.replace(",", "")
            decimalComma.matches(s) -> s.replace(',', '.')
            else -> s
        }
        if (!plain.matches(s)) return null
        val value = s.toDoubleOrNull() ?: return null
        return value to s.substringAfter('.', "").length
    }

    private fun classify(piece: String): BillToken? {
        val raw = piece.trim().trimEnd(',', ':', ';').trimStart(':')
        if (raw.isEmpty()) return null
        val lower = raw.lowercase(Locale.ROOT)
        if (lower in timesWords) return BillToken(raw, TokenKind.TIMES)
        if (raw.none { it.isLetterOrDigit() }) return null
        if (percent.matches(raw)) return BillToken(raw, TokenKind.IGNORABLE)
        expiry.matchEntire(raw)?.let {
            if (it.groupValues[1].toInt() in 1..12) return BillToken(raw, TokenKind.IGNORABLE)
        }
        parseNumber(raw)?.let { return BillToken(raw, TokenKind.NUMBER, it.first, it.second) }
        attachedUnit.matchEntire(raw)?.let { m ->
            val unit = unitAliases[m.groupValues[2].lowercase(Locale.ROOT)]
            val number = parseNumber(m.groupValues[1])
            if (unit != null && number != null) {
                return BillToken(raw, TokenKind.NUMBER, number.first, number.second, unit)
            }
        }
        unitAliases[lower.trimEnd('.')]?.let { return BillToken(raw, TokenKind.UNIT, unit = it) }
        return BillToken(raw, TokenKind.TEXT)
    }
}

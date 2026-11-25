package com.ftapps.pathayam.domain.bulk

import com.ftapps.pathayam.domain.units.Measure
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units

data class BulkLine(val raw: String, val name: String, val quantity: Double?, val unit: UnitKey?)

object BulkLineParser {

    private val options = setOf(RegexOption.IGNORE_CASE)
    private const val SPACE = "[\\s\\u00A0\\u202F]"
    private const val TIME = "\\d{1,2}[:.]\\d{2}(?:[:.]\\d{2})?(?:$SPACE*[ap]\\.?$SPACE?m\\.?)?"
    private const val DATE = "\\d{1,4}[/.-]\\d{1,2}[/.-]\\d{1,4}"
    private const val SENDER = "[^:\\]]{1,60}?:"

    private val bracketedExportPrefix = Regex("^\\[$DATE,?$SPACE+$TIME]$SPACE*$SENDER$SPACE*", options)
    private val dashedExportPrefix = Regex("^$DATE,?$SPACE+$TIME$SPACE+-$SPACE+$SENDER$SPACE*", options)
    private val leadingMarker = Regex(
        "^(?:[-*•·–—+>]+|\\[\\s*[xX✓✔]?\\s*]|\\(\\s*[xX✓✔]?\\s*\\)|\\d{1,3}[.)](?!\\d)|\\d{1,3}\\s+-\\s+)\\s*",
    )

    private val number = Units.numberPattern
    private val unit = Units.unitPattern
    private val measure = "$number\\s*(?:$unit)?"

    private val trailingParenthesis = Regex("^(.+?)\\s*\\(\\s*($measure)\\s*\\)$", options)
    private val trailingTimes = Regex("^(.+?)\\s+[x×*]\\s*($number)$", options)
    private val leadingTimes = Regex("^($number)\\s*[x×*]\\s+(.+)$", options)
    private val trailingMeasure = Regex("^(.+?)(?:\\s*[-:–=,]\\s*|\\s+)($measure)$", options)
    private val leadingMeasure = Regex("^($measure)(?:\\s*[-:–]\\s*|\\s+)(.+)$", options)
    private val whitespaceRun = Regex("\\s+")

    fun parse(text: String): List<BulkLine> =
        text.split("\r\n", "\n", "\r").mapNotNull { parseLine(it) }

    private fun parseLine(line: String): BulkLine? {
        val raw = line.trim()
        if (raw.isEmpty()) return null
        var cleaned = raw
        cleaned = bracketedExportPrefix.replaceFirst(cleaned, "")
        cleaned = dashedExportPrefix.replaceFirst(cleaned, "")
        cleaned = stripEmoji(cleaned)
        cleaned = normaliseSpaces(cleaned)
        cleaned = stripLeadingMarkers(cleaned)
        if (cleaned.isEmpty() || cleaned.endsWith(":")) return null
        val (name, found) = splitQuantity(cleaned)
        val finalName = tidyName(name)
        if (finalName.isEmpty()) return null
        return BulkLine(raw = raw, name = finalName, quantity = found?.quantity, unit = found?.unit)
    }

    private fun splitQuantity(text: String): Pair<String, Measure?> {
        trailingParenthesis.matchEntire(text)?.let { match ->
            Units.parseMeasure(match.groupValues[2])?.let { return match.groupValues[1] to it }
        }
        trailingTimes.matchEntire(text)?.let { match ->
            Units.parseQuantity(match.groupValues[2])?.let { return match.groupValues[1] to Measure(it, null) }
        }
        leadingTimes.matchEntire(text)?.let { match ->
            Units.parseQuantity(match.groupValues[1])?.let { return match.groupValues[2] to Measure(it, null) }
        }
        trailingMeasure.matchEntire(text)?.let { match ->
            Units.parseMeasure(match.groupValues[2])?.let { return match.groupValues[1] to it }
        }
        leadingMeasure.matchEntire(text)?.let { match ->
            val rest = match.groupValues[2]
            if (Units.parseUnit(rest) == null) {
                Units.parseMeasure(match.groupValues[1])?.let { return rest to it }
            }
        }
        return text to null
    }

    private fun stripLeadingMarkers(text: String): String {
        var current = text.trim()
        while (true) {
            val next = leadingMarker.replaceFirst(current, "").trim()
            if (next == current) return current
            current = next
        }
    }

    private fun stripEmoji(text: String): String {
        val codePoints = text.codePoints().toArray()
        val removed = BooleanArray(codePoints.size) { isEmojiPart(codePoints[it]) }
        val kept = StringBuilder()
        codePoints.forEachIndexed { index, codePoint ->
            val joinsEmoji = codePoint == ZERO_WIDTH_JOINER &&
                ((index > 0 && removed[index - 1]) || (index + 1 < codePoints.size && removed[index + 1]))
            if (!removed[index] && !joinsEmoji) kept.appendCodePoint(codePoint)
        }
        return kept.toString()
    }

    private fun isEmojiPart(codePoint: Int): Boolean = when {
        Character.getType(codePoint) == Character.OTHER_SYMBOL.toInt() -> true
        codePoint in SKIN_TONE_START..SKIN_TONE_END -> true
        codePoint == VARIATION_SELECTOR_EMOJI || codePoint == VARIATION_SELECTOR_TEXT -> true
        codePoint == COMBINING_KEYCAP -> true
        codePoint in TAG_START..TAG_END -> true
        else -> false
    }

    private fun normaliseSpaces(text: String): String =
        text.replace('\u00A0', ' ').replace('\u202F', ' ').replace(whitespaceRun, " ").trim()

    private fun tidyName(name: String): String {
        val trimmed = name.replace(whitespaceRun, " ").trim().trimEnd('-', ':', ',', '–', '=').trim()
        if (trimmed.isEmpty()) return trimmed
        val first = trimmed.codePointAt(0)
        val firstLength = Character.charCount(first)
        return String(Character.toChars(Character.toUpperCase(first))) + trimmed.substring(firstLength)
    }

    private const val ZERO_WIDTH_JOINER = 0x200D
    private const val SKIN_TONE_START = 0x1F3FB
    private const val SKIN_TONE_END = 0x1F3FF
    private const val VARIATION_SELECTOR_TEXT = 0xFE0E
    private const val VARIATION_SELECTOR_EMOJI = 0xFE0F
    private const val COMBINING_KEYCAP = 0x20E3
    private const val TAG_START = 0xE0020
    private const val TAG_END = 0xE007F
}

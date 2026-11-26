package com.ftapps.pathayam.domain.bill

import com.ftapps.pathayam.domain.units.Units
import java.util.Locale

enum class MatchSource { LEARNED, BUY_LIST, ALL_ITEMS, NONE }

data class MatchCandidate(val itemId: String, val name: String, val onBuyList: Boolean)

data class MatchResult(val itemId: String?, val confidence: Double, val source: MatchSource)

object BillMatcher {

    private const val BUY_LIST_THRESHOLD = 0.55
    private const val ALL_ITEMS_THRESHOLD = 0.7
    private const val BUY_LIST_MARGIN = 0.1

    private val abbreviations = mapOf(
        "pwd" to "powder", "pdr" to "powder",
        "chk" to "chicken", "chkn" to "chicken",
        "veg" to "vegetable",
        "tom" to "tomato",
        "pot" to "potato",
        "oni" to "onion",
        "frsh" to "fresh",
        "mlk" to "milk",
        "btr" to "butter",
        "chs" to "cheese",
        "bisc" to "biscuit", "bis" to "biscuit", "bisk" to "biscuit",
        "choc" to "chocolate",
        "sft" to "soft",
        "drk" to "drink",
        "tblt" to "tablet", "tab" to "tablet",
        "shmp" to "shampoo",
        "dtrgnt" to "detergent",
    )

    private val plural = Regex("\\d+'s\\b")
    private val sizes = Regex(
        "\\b\\d+(?:[.,]\\d+)?\\s*(?:kg|kgs|g|gm|gms|gr|grm|gram|grams|l|lt|ltr|ltrs|litre|litres|liter|liters|ml|mls|mg|pc|pcs|nos|pkt|pack|s)\\b"
    )
    private val multiples = Regex("\\bx\\s*\\d+\\b|\\b\\d+\\s*x\\b")
    private val nonAlphanumeric = Regex("[^a-z0-9]+")

    fun normalize(text: String): String {
        val lowered = text.lowercase(Locale.ROOT)
            .replace(plural, " ")
            .replace(sizes, " ")
            .replace(multiples, " ")
            .replace(nonAlphanumeric, " ")
        return lowered.split(' ')
            .filter { it.isNotBlank() && !it.all(Char::isDigit) }
            .map { abbreviations[it] ?: it }
            .joinToString(" ")
    }

    fun similarity(a: String, b: String): Double {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        val ta = na.split(' ').distinct()
        val tb = nb.split(' ').distinct()
        val matchedA = ta.count { x -> tb.any { tokensMatch(x, it) } }
        val matchedB = tb.count { y -> ta.any { tokensMatch(it, y) } }
        val dice = (matchedA + matchedB).toDouble() / (ta.size + tb.size)
        val coverage = if (ta.size <= tb.size) matchedA.toDouble() / ta.size else matchedB.toDouble() / tb.size
        val overlap = maxOf(dice, coverage * 0.8)
        val joined = maxOf(
            jaroWinkler(na, nb),
            jaroWinkler(ta.sorted().joinToString(" "), tb.sorted().joinToString(" ")),
        )
        return (0.7 * overlap + 0.3 * joined).coerceIn(0.0, 1.0)
    }

    fun learnKey(text: String): String {
        val lowered = text.lowercase(Locale.ROOT)
            .replace(plural, " ")
            .replace(sizes) { " " + sizeToken(it.value) + " " }
            .replace(multiples, " ")
            .replace(nonAlphanumeric, " ")
        return lowered.split(' ')
            .filter { it.isNotBlank() && !it.all(Char::isDigit) }
            .map { abbreviations[it] ?: it }
            .joinToString(" ")
    }

    fun learnedItem(lineText: String, learned: Map<String, String>): String? {
        val sized = learnKey(lineText)
        val plain = normalize(lineText)
        if (sized.isEmpty() && plain.isEmpty()) return null
        return learned[sized]
            ?: learned[plain]
            ?: learned.entries.firstOrNull { (key, _) -> key.none(Char::isDigit) && normalize(key) == plain }?.value
    }

    fun match(lineText: String, learned: Map<String, String>, candidates: List<MatchCandidate>): MatchResult {
        val learnedId = learnedItem(lineText, learned)
        if (learnedId != null && candidates.any { it.itemId == learnedId }) {
            return MatchResult(learnedId, 1.0, MatchSource.LEARNED)
        }
        val scored = candidates.map { it to similarity(lineText, it.name) }
        val bestBuy = scored.filter { it.first.onBuyList }.maxByOrNull { it.second }
        val bestAll = scored.maxByOrNull { it.second }
        if (bestBuy != null && bestBuy.second >= BUY_LIST_THRESHOLD) {
            val bestAllClearlyBetter = bestAll != null &&
                bestAll.second >= ALL_ITEMS_THRESHOLD &&
                bestAll.second - bestBuy.second > BUY_LIST_MARGIN
            if (!bestAllClearlyBetter) return MatchResult(bestBuy.first.itemId, bestBuy.second, MatchSource.BUY_LIST)
        }
        if (bestAll != null && bestAll.second >= ALL_ITEMS_THRESHOLD) {
            val source = if (bestAll.first.onBuyList) MatchSource.BUY_LIST else MatchSource.ALL_ITEMS
            return MatchResult(bestAll.first.itemId, bestAll.second, source)
        }
        return MatchResult(null, bestAll?.second ?: 0.0, MatchSource.NONE)
    }

    private val sizeParts = Regex("^(\\d+(?:[.,]\\d+)?)\\s*([a-z]+)$")

    private fun sizeToken(size: String): String {
        val parts = sizeParts.matchEntire(size.trim()) ?: return size.replace(Regex("\\s+"), "")
        val amount = parts.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return size.replace(Regex("\\s+"), "")
        val (scaled, unit) = when (parts.groupValues[2]) {
            "kg", "kgs" -> amount * 1000 to "g"
            "g", "gm", "gms", "gr", "grm", "gram", "grams" -> amount to "g"
            "l", "lt", "ltr", "ltrs", "litre", "litres", "liter", "liters" -> amount * 1000 to "ml"
            "ml", "mls" -> amount to "ml"
            "mg" -> amount to "mg"
            "pc", "pcs", "nos", "s" -> amount to "pc"
            "pkt", "pack" -> amount to "pack"
            else -> amount to parts.groupValues[2]
        }
        return Units.format(scaled).replace('.', 'p') + unit
    }

    fun rank(lineText: String, candidates: List<MatchCandidate>, limit: Int = 5): List<Pair<MatchCandidate, Double>> =
        candidates.map { it to similarity(lineText, it.name) }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take(limit)

    private fun tokensMatch(a: String, b: String): Boolean {
        if (a == b) return true
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        if (shorter.length >= 3 && longer.startsWith(shorter)) return true
        return jaroWinkler(a, b) >= 0.9
    }

    private fun jaroWinkler(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val window = (maxOf(a.length, b.length) / 2 - 1).coerceAtLeast(0)
        val aMatched = BooleanArray(a.length)
        val bMatched = BooleanArray(b.length)
        var matches = 0
        for (i in a.indices) {
            val from = maxOf(0, i - window)
            val to = minOf(b.length - 1, i + window)
            for (j in from..to) {
                if (!bMatched[j] && a[i] == b[j]) {
                    aMatched[i] = true
                    bMatched[j] = true
                    matches++
                    break
                }
            }
        }
        if (matches == 0) return 0.0
        var transpositions = 0
        var k = 0
        for (i in a.indices) {
            if (!aMatched[i]) continue
            while (!bMatched[k]) k++
            if (a[i] != b[k]) transpositions++
            k++
        }
        val m = matches.toDouble()
        val jaro = (m / a.length + m / b.length + (m - transpositions / 2.0) / m) / 3.0
        var prefix = 0
        while (prefix < minOf(4, a.length, b.length) && a[prefix] == b[prefix]) prefix++
        return jaro + prefix * 0.1 * (1 - jaro)
    }
}

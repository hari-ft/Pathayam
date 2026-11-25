package com.ftapps.pathayam.domain.bill

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class ParsedBill(
    val shopName: String?,
    val date: LocalDate?,
    val total: Double?,
    val lines: List<ParsedBillLine>,
)

data class ParsedBillLine(
    val text: String,
    val quantity: Double,
    val unitText: String?,
    val unitPrice: Double?,
    val amount: Double,
    val mrp: Double?,
)

object BillParser {

    private enum class Role { QTY, RATE, MRP, AMOUNT, DISC, SKIP }

    private data class Num(
        val value: Double,
        val decimals: Int,
        val unit: String?,
        val attached: Boolean,
        val raw: String,
        val timesAfter: Boolean = false,
    )

    private data class Reading(
        val quantity: Double,
        val unit: String?,
        val rate: Double,
        val amount: Double,
        val mrp: Double?,
        val used: Int,
        val score: Double,
    )

    private data class Layout(val roles: List<Role>, val hasBatch: Boolean)

    private data class RowResult(val name: String, val fullText: String, val reading: Reading?)

    private data class Pattern(val roles: List<Role>, val preference: Int)

    private data class TotalKey(val regex: Regex, val rank: Int)

    private const val PLAIN_TOTAL_RANK = 7

    private val patterns = listOf(
        Pattern(listOf(Role.QTY, Role.RATE, Role.AMOUNT), 3),
        Pattern(listOf(Role.MRP, Role.RATE, Role.QTY, Role.AMOUNT), 2),
        Pattern(listOf(Role.QTY, Role.MRP, Role.RATE, Role.AMOUNT), 2),
        Pattern(listOf(Role.RATE, Role.QTY, Role.AMOUNT), 1),
        Pattern(listOf(Role.MRP, Role.QTY, Role.RATE, Role.AMOUNT), 1),
        Pattern(listOf(Role.MRP, Role.RATE, Role.AMOUNT), 1),
        Pattern(listOf(Role.RATE, Role.AMOUNT), 0),
        Pattern(listOf(Role.QTY, Role.AMOUNT), 0),
        Pattern(listOf(Role.MRP, Role.AMOUNT), 0),
        Pattern(listOf(Role.AMOUNT), 0),
    )

    private val totalKeys = listOf(
        TotalKey(Regex("grand\\s*-?\\s*total"), 0),
        TotalKey(Regex("net\\s*amount"), 1),
        TotalKey(Regex("net\\s*payable|total\\s*payable"), 2),
        TotalKey(Regex("(amount|amt)\\s*payable|payable\\s*amount"), 3),
        TotalKey(Regex("bill\\s*(amount|amt|value)|invoice\\s*(amount|value)"), 4),
        TotalKey(Regex("total\\s*(amount|amt)"), 5),
        TotalKey(Regex("net\\s*(amt|total|value)"), 6),
        TotalKey(Regex("\\btotal\\b"), PLAIN_TOTAL_RANK),
        TotalKey(Regex("sub\\s*-?\\s*total"), 8),
    )

    private val totalPrefix = Regex("(sub|grand|net)\\s*-?\\s*$")
    private val totalExcludedAfter =
        Regex("^\\s*[:\\-]?\\s*(qty|quantity|items?|savings?|saved|discount|disc|tax|gst|mrp|weight|wt|pcs|nos|no)\\b")
    private val totalRow = Regex(
        "\\btotal\\b|\\bsubtotal\\b|\\bgrand\\b|net\\s*(amount|amt|payable|total)|(amount|amt)\\s*payable|bill\\s*(amount|amt|value)"
    )
    private val noiseWords = Regex(
        "\\b(gstin|gst|cgst|sgst|igst|utgst|cess|hsn|sac|vat|tax|taxable|invoice|inv|cashier|counter|till|pos|terminal|" +
            "operator|phone|ph|mob|mobile|tel|contact|email|www|thank|thanks|visit|welcome|saved|saving|savings|discount|disc|" +
            "round|roundoff|rounding|cash|card|upi|paytm|gpay|phonepe|change|tendered|tender|balance|bal|paid|payment|items|qty|" +
            "fssai|cin|customer|cust|member|loyalty|points|refund|exchange|terms|conditions|signature|authorised|authorized|" +
            "token|kot|bill|receipt|memo|road|rd|street|nagar|near|opp|opposite|cross|layout|colony|sector|plot|floor|lane|" +
            "marg|date|dt|time|dl|store|shop)\\b"
    )
    private val shopNoise = Regex(
        "\\b(gstin|gst|ph|phone|mob|mobile|tel|email|www|invoice|inv|bill|receipt|memo|tax|date|dt|time|road|rd|street|" +
            "nagar|near|opp|opposite|pin|pincode|cross|main|layout|colony|sector|plot|floor|lane|marg|original|duplicate|" +
            "copy|customer|cashier|counter|fssai|cin|dl|no)\\b"
    )
    private val phone = Regex("\\+91|(?<!\\d)\\d{10}(?!\\d)|(?<!\\d)0\\d{2,4}-\\d{6,8}(?!\\d)")
    private val gstin = Regex("\\b\\d{2}[a-z]{5}\\d{4}[a-z][0-9a-z]{3}\\b")
    private val hsnRow = Regex("\\bhsn\\b")
    private val dateKeyword = Regex("\\b(date|dt|dated)\\b")
    private val serialToken = Regex("^\\d{1,3}[.)]?$")
    private val welcome = Regex("(?i)^\\s*welcome\\s+to\\s+")
    private val spaces = Regex("\\s+")
    private val nonLetters = Regex("[^a-z]+")

    private val nameWords = setOf("item", "items", "particulars", "particular", "description", "desc", "product", "products", "name", "article", "goods")
    private val batchWords = setOf("batch", "exp", "expiry", "mfg")
    private val qtyWords = setOf("qty", "quantity", "qnty", "qt")
    private val rateWords = setOf("rate", "price", "sp", "srate")
    private val amountWords = setOf("amount", "amt", "value", "total", "net")
    private val discWords = setOf("disc", "discount")
    private val skipWords = setOf("hsn", "sac", "gst", "tax", "cgst", "sgst", "igst", "vat", "cess")

    fun parse(rows: List<String>, knownShopNames: List<String> = emptyList()): ParsedBill {
        val clean = rows.map { it.replace(spaces, " ").trim() }.filter { it.isNotEmpty() }
        val headerIndex = clean.indexOfFirst { headerLayout(it) != null }
        val layout = if (headerIndex >= 0) headerLayout(clean[headerIndex]) else null
        val (lines, firstItemRow) = parseItems(clean, headerIndex, layout)
        val dateRow = clean.indexOfFirst { BillDates.find(it) != null }
        val stop = listOf(headerIndex, firstItemRow, dateRow).filter { it >= 0 }.minOrNull() ?: clean.size
        return ParsedBill(
            shopName = findShop(clean, knownShopNames, stop),
            date = findDate(clean),
            total = findTotal(clean),
            lines = lines,
        )
    }

    private fun parseItems(rows: List<String>, headerIndex: Int, layout: Layout?): Pair<List<ParsedBillLine>, Int> {
        val lines = mutableListOf<ParsedBillLine>()
        var firstItemRow = -1
        var pending: String? = null
        var pendingRow = -1
        val start = if (headerIndex >= 0) headerIndex + 1 else 0
        for (i in start until rows.size) {
            val row = rows[i]
            val lower = row.lowercase(Locale.ROOT)
            when {
                headerLayout(row) != null -> pending = null
                totalRow.containsMatchIn(lower) -> break
                row.none { it.isLetterOrDigit() } -> Unit
                BillDates.find(row) != null -> pending = null
                isNoise(lower) -> if (!hsnRow.containsMatchIn(lower)) pending = null
                else -> {
                    val result = parseRow(row, layout)
                    val reading = result.reading
                    when {
                        result.name.isEmpty() -> {
                            if (pending != null && reading != null) {
                                lines += line(pending, reading)
                                if (firstItemRow < 0) firstItemRow = pendingRow
                            }
                            pending = null
                        }
                        reading != null && !(reading.used <= 1 && nextIsNumericItem(rows, i, layout)) -> {
                            lines += line(result.name, reading)
                            if (firstItemRow < 0) firstItemRow = i
                            pending = null
                        }
                        else -> {
                            pending = result.fullText
                            pendingRow = i
                        }
                    }
                }
            }
        }
        return lines to firstItemRow
    }

    private fun line(name: String, reading: Reading) = ParsedBillLine(
        text = name,
        quantity = reading.quantity,
        unitText = reading.unit,
        unitPrice = reading.rate,
        amount = reading.amount,
        mrp = reading.mrp,
    )

    private fun nextIsNumericItem(rows: List<String>, index: Int, layout: Layout?): Boolean {
        val next = rows.getOrNull(index + 1) ?: return false
        val lower = next.lowercase(Locale.ROOT)
        if (totalRow.containsMatchIn(lower) || isNoise(lower) || BillDates.find(next) != null) return false
        val result = parseRow(next, layout)
        return result.name.isEmpty() && (result.reading?.used ?: 0) >= 2
    }

    private fun isNoise(lower: String): Boolean =
        noiseWords.containsMatchIn(lower) || phone.containsMatchIn(lower) || gstin.containsMatchIn(lower)

    private fun parseRow(row: String, layout: Layout?): RowResult {
        val all = BillTokens.tokenize(row)
        val tokens = if (all.size >= 3 && serialToken.matches(all[0].raw) && all[1].kind == TokenKind.TEXT) all.drop(1) else all
        var start = tokens.size
        while (start > 0) {
            val token = tokens[start - 1]
            val accept = when (token.kind) {
                TokenKind.TEXT -> false
                TokenKind.UNIT -> start >= 2 && tokens[start - 2].kind == TokenKind.NUMBER && tokens[start - 2].unit == null
                else -> true
            }
            if (!accept) break
            start--
        }
        val nums = mutableListOf<Num>()
        var i = start
        while (i < tokens.size) {
            val token = tokens[i]
            when (token.kind) {
                TokenKind.NUMBER -> {
                    val next = tokens.getOrNull(i + 1)
                    if (token.unit == null && next?.kind == TokenKind.UNIT) {
                        nums += Num(token.value, token.decimals, next.unit, false, "${token.raw} ${next.raw}")
                        i++
                    } else {
                        nums += Num(token.value, token.decimals, token.unit, token.unit != null, token.raw)
                    }
                }
                TokenKind.TIMES -> if (nums.isNotEmpty()) nums[nums.lastIndex] = nums.last().copy(timesAfter = true)
                else -> Unit
            }
            i++
        }
        val nameTokens = tokens.subList(0, start).map { it.raw }.toMutableList()
        if (layout?.hasBatch == true && nameTokens.size >= 2) {
            val last = nameTokens.last()
            if (last.any { it.isDigit() } && last.any { it.isLetter() }) nameTokens.removeAt(nameTokens.lastIndex)
        }
        val readings = buildList {
            patterns.forEach { p -> evaluate(nums, p.roles, p.preference, false)?.let { add(it) } }
            if (layout != null) evaluate(nums, layout.roles, 0, true)?.let { add(it) }
        }
        val reading = readings.maxByOrNull { it.score }?.takeIf { plausible(it, nums) }
        val leftover = if (reading == null) nums else nums.subList(0, nums.size - reading.used)
        val name = tidy((nameTokens + leftover.filterNot { hsnLike(it) }.map { it.raw }).joinToString(" "))
        val fullText = tidy(tokens.filter { it.kind != TokenKind.IGNORABLE }.joinToString(" ") { it.raw })
        return RowResult(if (name.any { it.isLetter() }) name else "", fullText, reading)
    }

    private fun plausible(reading: Reading, nums: List<Num>): Boolean {
        val amount = nums[nums.size - 1]
        if (reading.amount >= 10_000_000) return false
        return reading.amount < 100_000 || amount.decimals > 0
    }

    private fun hsnLike(num: Num): Boolean =
        num.unit == null && num.decimals == 0 && num.raw.count { it.isDigit() } >= 4

    private fun tidy(text: String): String =
        text.replace(spaces, " ").trim().trim { it.isWhitespace() || it in "-:*|,;#=" }

    private fun evaluate(nums: List<Num>, roles: List<Role>, preference: Int, fromHeader: Boolean): Reading? {
        val n = nums.size
        val k = roles.size
        if (n < k || k == 0) return null
        val tail = nums.subList(n - k, n)
        fun pick(role: Role): Num? = roles.indexOf(role).takeIf { it >= 0 }?.let { tail[it] }
        val amount = pick(Role.AMOUNT) ?: return null
        if (amount.unit != null || amount.value <= 0.0) return null
        val q = pick(Role.QTY)
        val r = pick(Role.RATE)
        val m = pick(Role.MRP)
        val d = pick(Role.DISC)
        if (r?.unit != null || m?.unit != null || d?.unit != null) return null
        if (q != null && q.unit != null && q.attached && q.decimals == 0 && !q.timesAfter) return null
        val rateNum = r ?: if (fromHeader) m else null
        var score = k * 3.0 + preference
        val quantity: Double
        val rate: Double
        when {
            q != null && rateNum != null -> {
                quantity = q.value
                rate = rateNum.value
                val gross = quantity * rate
                if (!close(gross, amount.value) && !close(gross - (d?.value ?: 0.0), amount.value)) return null
            }
            q != null -> {
                if (!quantityLike(q) || q.value <= 0.0) return null
                quantity = q.value
                rate = amount.value / quantity
            }
            rateNum != null -> {
                if (rateNum.value <= 0.0) return null
                val ratio = amount.value / rateNum.value
                val whole = ratio.roundToLong().toDouble()
                quantity = when {
                    whole >= 1 && close(whole * rateNum.value, amount.value) && abs(ratio - whole) < 0.01 -> whole
                    exactThousandths(ratio) && hasPaise(amount) -> {
                        score -= 2
                        round3(ratio)
                    }
                    else -> return null
                }
                rate = rateNum.value
            }
            else -> {
                quantity = 1.0
                rate = amount.value
            }
        }
        if (quantity <= 0.0) return null
        if (m != null && m.value + 0.01 < rate) return null
        if (q != null) {
            if (q.unit != null) score += if (q.decimals > 0 || q.timesAfter) 2 else -4
            if (q.unit == null && q.decimals == 2) score -= 2
            if (quantity > 100 && q.unit != "g" && q.unit != "ml") score -= 3
        }
        if (r != null && r.decimals == 3) score -= 3
        if (q != null && r != null) {
            val qi = roles.indexOf(Role.QTY)
            val ri = roles.indexOf(Role.RATE)
            if (ri == qi + 1 && q.timesAfter) score += 3
            if (qi == ri + 1 && r.timesAfter) score += 3
        }
        if (fromHeader) score += 8
        nums.subList(0, n - k).forEach { score -= leftoverPenalty(it) }
        return Reading(
            quantity = round3(quantity),
            unit = q?.unit,
            rate = round2(rate),
            amount = round2(amount.value),
            mrp = m?.value?.let(::round2),
            used = k,
            score = score,
        )
    }

    private fun quantityLike(q: Num): Boolean = when {
        q.unit != null -> !(q.attached && q.decimals == 0)
        q.decimals == 3 -> true
        else -> q.decimals == 0 && q.value <= 50
    }

    private fun leftoverPenalty(num: Num): Double = when {
        num.unit != null -> 0.0
        hsnLike(num) -> 1.0
        num.decimals == 2 -> 6.0
        else -> 2.0
    }

    private fun close(actual: Double, expected: Double): Boolean =
        abs(actual - expected) <= maxOf(1.0, abs(expected) * 0.01)

    private fun exactThousandths(value: Double): Boolean =
        value > 0 && abs(value * 1000 - (value * 1000).roundToLong()) < 0.05

    private fun hasPaise(num: Num): Boolean = num.decimals >= 2 && (num.value * 100).roundToLong() % 100 != 0L

    private fun round2(value: Double): Double = (value * 100).roundToLong() / 100.0

    private fun round3(value: Double): Double = (value * 1000).roundToLong() / 1000.0

    private fun headerLayout(row: String): Layout? {
        if (row.any { it.isDigit() }) return null
        val words = row.lowercase(Locale.ROOT).split(' ').filter { it.isNotBlank() }
        val roles = mutableListOf<Role>()
        var hasName = false
        var hasBatch = false
        var i = 0
        while (i < words.size) {
            val parts = words[i].split(nonLetters).filter { it.isNotEmpty() }
            val next = words.getOrNull(i + 1)?.replace(nonLetters, "")
            if (parts == listOf("unit") && (next == "price" || next == "rate")) {
                roles += Role.RATE
                i += 2
                continue
            }
            if ((parts == listOf("net") || parts == listOf("total")) && next in amountWords) {
                roles += Role.AMOUNT
                i += 2
                continue
            }
            val role = parts.firstNotNullOfOrNull { roleOf(it) }
            when {
                parts.any { it in nameWords } -> hasName = true
                parts.any { it in batchWords } -> hasBatch = true
                role != null -> roles += role
            }
            i++
        }
        if (Role.AMOUNT !in roles) return null
        if (roles.none { it == Role.QTY || it == Role.RATE || it == Role.MRP }) return null
        if (!hasName && roles.size < 3) return null
        return Layout(roles, hasBatch)
    }

    private fun roleOf(word: String): Role? = when (word) {
        in qtyWords -> Role.QTY
        "mrp" -> Role.MRP
        in rateWords -> Role.RATE
        in amountWords -> Role.AMOUNT
        in discWords -> Role.DISC
        in skipWords -> Role.SKIP
        else -> null
    }

    private fun findDate(rows: List<String>): LocalDate? {
        var fallback: LocalDate? = null
        for (row in rows) {
            val date = BillDates.find(row) ?: continue
            if (dateKeyword.containsMatchIn(row.lowercase(Locale.ROOT))) return date
            if (fallback == null) fallback = date
        }
        return fallback
    }

    private fun findTotal(rows: List<String>): Double? {
        var bestRank = Int.MAX_VALUE
        var bestValue: Double? = null
        rows.forEachIndexed { index, row ->
            val cleaned = BillTokens.clean(row)
            val lower = cleaned.lowercase(Locale.ROOT)
            if (lower.length != cleaned.length) return@forEachIndexed
            var rank = Int.MAX_VALUE
            var end = -1
            for (key in totalKeys) {
                if (key.rank >= rank) continue
                val match = key.regex.findAll(lower).firstOrNull { key.rank != PLAIN_TOTAL_RANK || plainTotalCounts(lower, it) }
                if (match != null) {
                    rank = key.rank
                    end = match.range.last + 1
                }
            }
            if (rank >= bestRank) return@forEachIndexed
            val value = lastAmount(cleaned.substring(end)) ?: rows.getOrNull(index + 1)
                ?.let { BillTokens.clean(it) }
                ?.takeIf { next -> next.none { it.isLetter() } }
                ?.let { lastAmount(it) }
            if (value != null && value > 0) {
                bestRank = rank
                bestValue = round2(value)
            }
        }
        return bestValue
    }

    private fun plainTotalCounts(lower: String, match: kotlin.text.MatchResult): Boolean {
        if (totalPrefix.containsMatchIn(lower.substring(0, match.range.first))) return false
        return !totalExcludedAfter.containsMatchIn(lower.substring(match.range.last + 1))
    }

    private fun lastAmount(text: String): Double? =
        BillTokens.tokenize(text).lastOrNull { it.kind == TokenKind.NUMBER && it.unit == null }?.value

    private fun findShop(rows: List<String>, knownShopNames: List<String>, stop: Int): String? {
        if (knownShopNames.isNotEmpty()) {
            var best: String? = null
            var bestScore = 0.0
            rows.take(6).forEach { row ->
                knownShopNames.forEach { name ->
                    val score = shopScore(row, name)
                    if (score > bestScore) {
                        bestScore = score
                        best = name
                    }
                }
            }
            if (bestScore >= 0.8) return best
        }
        for (row in rows.take(minOf(stop, 8))) {
            val text = row.replace(welcome, "").trim { !it.isLetterOrDigit() }
            val letters = text.count { it.isLetter() }
            val digits = text.count { it.isDigit() }
            if (letters < 3 || digits * 2 > letters) continue
            val lower = text.lowercase(Locale.ROOT)
            if (shopNoise.containsMatchIn(lower) || phone.containsMatchIn(lower) || gstin.containsMatchIn(lower)) continue
            if (BillDates.find(text) != null) continue
            return text
        }
        return null
    }

    private fun shopScore(row: String, name: String): Double {
        val compactRow = compact(row)
        val compactName = compact(name)
        if (compactName.length >= 4 && compactRow.contains(compactName)) return 0.95
        return BillMatcher.similarity(row, name)
    }

    private fun compact(text: String): String = text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}

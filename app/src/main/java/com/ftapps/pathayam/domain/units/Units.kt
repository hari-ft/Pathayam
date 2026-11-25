package com.ftapps.pathayam.domain.units

import java.math.BigDecimal
import java.math.RoundingMode

data class Measure(val quantity: Double, val unit: UnitKey?)

object Units {

    internal val unitAliases: Map<String, UnitKey> = buildMap {
        fun add(unit: UnitKey, vararg names: String) = names.forEach { put(it, unit) }
        add(UnitKey.KG, "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms")
        add(UnitKey.G, "g", "gm", "gms", "gr", "gram", "grams")
        add(UnitKey.L, "l", "lt", "ltr", "ltrs", "litre", "litres", "liter", "liters")
        add(UnitKey.ML, "ml", "mls", "millilitre", "millilitres")
        add(UnitKey.PCS, "pc", "pcs", "piece", "pieces", "nos", "no", "ea", "each")
        add(UnitKey.PACKET, "pkt", "pkts", "packet", "packets")
        add(UnitKey.PACK, "pack", "packs", "pk")
        add(UnitKey.BOTTLE, "btl", "bottle", "bottles")
        add(UnitKey.BOX, "box", "boxes")
        add(UnitKey.TIN, "tin", "tins", "can", "cans")
        add(UnitKey.BUNCH, "bunch", "bunches", "kattu")
        add(UnitKey.DOZEN, "dozen", "doz", "dz")
    }

    private val vulgarFractions: Map<Char, Double> = mapOf(
        '½' to 0.5,
        '¼' to 0.25,
        '¾' to 0.75,
        '⅓' to 1.0 / 3.0,
        '⅔' to 2.0 / 3.0,
        '⅛' to 0.125,
    )

    internal val fractionChars: String = vulgarFractions.keys.joinToString("")

    internal val numberPattern: String =
        "(?:\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d*\\s*[$fractionChars]|\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?|\\.\\d+)"

    internal val unitPattern: String =
        "(?:" + unitAliases.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")\\.?(?![\\p{L}\\d])"

    private val mixedFraction = Regex("^(\\d+)\\s+(\\d+)/(\\d+)$")
    private val simpleFraction = Regex("^(\\d+)/(\\d+)$")
    private val vulgar = Regex("^(\\d*)\\s*([$fractionChars])$")
    private val grouped = Regex("^\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?$")
    private val plain = Regex("^(?:\\d+(?:\\.\\d+)?|\\.\\d+)$")
    private val measure = Regex("^($numberPattern)\\s*([\\p{L}][\\p{L}.]*)?$")

    fun convert(quantity: Double, from: UnitKey, to: UnitKey): Double? {
        if (from == to) return quantity
        return when (from to to) {
            UnitKey.KG to UnitKey.G -> quantity * 1000.0
            UnitKey.G to UnitKey.KG -> quantity / 1000.0
            UnitKey.L to UnitKey.ML -> quantity * 1000.0
            UnitKey.ML to UnitKey.L -> quantity / 1000.0
            else -> null
        }
    }

    fun compatible(a: UnitKey, b: UnitKey): Boolean = convert(1.0, a, b) != null

    fun parseUnit(text: String): UnitKey? {
        val cleaned = text.trim().trimEnd('.').trim().lowercase()
        if (cleaned.isEmpty()) return null
        return unitAliases[cleaned]
    }

    fun parseQuantity(text: String): Double? {
        val cleaned = text.trim()
        mixedFraction.matchEntire(cleaned)?.let { match ->
            val (whole, numerator, denominator) = match.destructured
            val divisor = denominator.toDouble()
            if (divisor == 0.0) return null
            return whole.toDouble() + numerator.toDouble() / divisor
        }
        simpleFraction.matchEntire(cleaned)?.let { match ->
            val (numerator, denominator) = match.destructured
            val divisor = denominator.toDouble()
            if (divisor == 0.0) return null
            return numerator.toDouble() / divisor
        }
        vulgar.matchEntire(cleaned)?.let { match ->
            val (whole, fraction) = match.destructured
            val wholeValue = if (whole.isEmpty()) 0.0 else whole.toDouble()
            return wholeValue + (vulgarFractions[fraction[0]] ?: return null)
        }
        if (grouped.matches(cleaned)) return cleaned.replace(",", "").toDouble()
        if (plain.matches(cleaned)) return cleaned.toDouble()
        return null
    }

    fun parseMeasure(text: String): Measure? {
        val match = measure.matchEntire(text.trim()) ?: return null
        val quantity = parseQuantity(match.groupValues[1]) ?: return null
        val unitText = match.groupValues[2]
        if (unitText.isEmpty()) return Measure(quantity, null)
        val unit = parseUnit(unitText) ?: return null
        return Measure(quantity, unit)
    }

    fun format(quantity: Double): String {
        if (quantity.isNaN() || quantity.isInfinite()) return quantity.toString()
        val rounded = BigDecimal.valueOf(quantity).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros()
        if (rounded.signum() == 0) return "0"
        return rounded.toPlainString()
    }
}

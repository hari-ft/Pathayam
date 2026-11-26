package com.ftapps.pathayam.domain.bill

import com.ftapps.pathayam.domain.units.Measure
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.UnitKind
import com.ftapps.pathayam.domain.units.Units

data class LineQuantity(val quantity: Double, val unit: UnitKey)

object NameSize {

    private val sizeInName = Regex(
        "(?<![\\p{L}\\d.,])(\\d+(?:[.,]\\d+)?)\\s*(kgs|kg|grams|gram|grm|gms|gm|gr|g|litres|litre|liters|liter|ltrs|ltr|lt|l|mls|ml)\\.?(?![\\p{L}\\d])",
        RegexOption.IGNORE_CASE,
    )

    fun sizeIn(text: String): Measure? {
        val found = sizeInName.findAll(text).lastOrNull() ?: return null
        val amount = found.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val unitText = found.groupValues[2].lowercase()
        val unit = if (unitText == "grm") UnitKey.G else Units.parseUnit(unitText) ?: return null
        return Measure(amount, unit)
    }

    fun lineQuantity(text: String, count: Double, readUnit: UnitKey?, itemUnit: UnitKey?): LineQuantity {
        if (readUnit != null) return LineQuantity(count, readUnit)
        if (itemUnit != null && itemUnit.kind == UnitKind.COUNT) return LineQuantity(count, itemUnit)
        val size = sizeIn(text)
        val sizeUnit = size?.unit
        if (size == null || sizeUnit == null) return LineQuantity(count, UnitKey.PCS)
        val total = count * size.quantity
        if (itemUnit == null) return LineQuantity(total, sizeUnit)
        val converted = Units.convert(total, sizeUnit, itemUnit) ?: return LineQuantity(total, sizeUnit)
        return LineQuantity(converted, itemUnit)
    }
}

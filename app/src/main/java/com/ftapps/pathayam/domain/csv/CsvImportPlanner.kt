package com.ftapps.pathayam.domain.csv

import com.ftapps.pathayam.domain.text.NameKey
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units

data class CsvExisting(val id: String, val nameKey: String, val unit: String, val archived: Boolean = false)

data class CsvUpdate(val existingId: String, val row: ItemCsvRow)

data class CsvImportPlan(val updates: List<CsvUpdate>, val creates: List<ItemCsvRow>, val errors: List<CsvRowError>) {
    val size: Int get() = updates.size + creates.size
}

object CsvImportPlanner {

    private const val QUANTITY = "quantity"
    private const val UNIT = "unit"
    private const val NEEDED = "needed_quantity"

    fun plan(rows: List<ItemCsvRow>, existing: List<CsvExisting>): CsvImportPlan {
        val byKey = existing.sortedBy { it.archived }.groupBy { it.nameKey }.mapValues { it.value.first() }
        val updates = mutableListOf<CsvUpdate>()
        val creates = mutableListOf<ItemCsvRow>()
        val errors = mutableListOf<CsvRowError>()
        rows.groupBy { NameKey.of(it.name) }.filterKeys { it.isNotEmpty() }.forEach { (key, group) ->
            val match = byKey[key]
            val targetUnit = if (match != null) UnitKey.fromKey(match.unit) else group.firstOrNull { UNIT in it.filled }?.unit ?: UnitKey.PCS
            val accepted = group.filter { row ->
                val fits = UNIT !in row.filled || (targetUnit != null && Units.compatible(row.unit, targetUnit)) ||
                    (match != null && row.unit.key.equals(match.unit, ignoreCase = true))
                if (!fits) errors += CsvRowError(row.lineNumber, CsvError.UNIT_MISMATCH)
                fits
            }
            if (accepted.isEmpty()) return@forEach
            val merged = merge(accepted, targetUnit)
            if (match != null) updates += CsvUpdate(match.id, merged) else creates += merged
        }
        return CsvImportPlan(updates, creates, errors.sortedBy { it.lineNumber })
    }

    private fun inTarget(row: ItemCsvRow, value: Double, targetUnit: UnitKey?): Double =
        if (UNIT !in row.filled || targetUnit == null) value else Units.convert(value, row.unit, targetUnit) ?: value

    private fun merge(rows: List<ItemCsvRow>, targetUnit: UnitKey?): ItemCsvRow {
        fun <T> last(column: String, pick: (ItemCsvRow) -> T): T? = rows.lastOrNull { column in it.filled }?.let(pick)
        val quantityRows = rows.filter { QUANTITY in it.filled }
        val neededRows = rows.filter { NEEDED in it.filled }
        val first = rows.first()
        val filled = rows.flatMap { it.filled }.toSet()
        return first.copy(
            category = last("category") { it.category },
            subcategory = last("subcategory") { it.subcategory },
            quantity = quantityRows.sumOf { inTarget(it, it.quantity, targetUnit) },
            unit = targetUnit ?: first.unit,
            packSize = last("pack_size") { it.packSize },
            packUnit = last("pack_unit") { it.packUnit },
            location = last("location") { it.location },
            notes = last("notes") { it.notes },
            onBuyList = last("on_buy_list") { it.onBuyList } ?: false,
            neededQuantity = if (neededRows.isEmpty()) null else neededRows.sumOf { inTarget(it, it.neededQuantity ?: 0.0, targetUnit) },
            urgent = last("urgent") { it.urgent } ?: false,
            favourite = last("favourite") { it.favourite } ?: false,
            archived = last("archived") { it.archived } ?: false,
            usualShop = last("usual_shop") { it.usualShop },
            lastPrice = last("last_price") { it.lastPrice },
            filled = filled,
        )
    }
}

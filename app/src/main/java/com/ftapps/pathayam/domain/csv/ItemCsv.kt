package com.ftapps.pathayam.domain.csv

import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units
import java.math.BigDecimal

data class ItemCsvRow(
    val name: String,
    val category: String?,
    val subcategory: String?,
    val quantity: Double,
    val unit: UnitKey,
    val packSize: Double?,
    val packUnit: UnitKey?,
    val location: String?,
    val notes: String?,
    val onBuyList: Boolean,
    val neededQuantity: Double?,
    val urgent: Boolean,
    val favourite: Boolean,
    val archived: Boolean,
    val usualShop: String?,
    val lastPrice: Double?,
    val lineNumber: Int = 0,
    val filled: Set<String> = emptySet(),
)

data class CsvImportResult(val rows: List<ItemCsvRow>, val errors: List<CsvRowError>)

data class CsvRowError(val lineNumber: Int, val error: CsvError)

enum class CsvError { MISSING_HEADER, MISSING_NAME, BAD_NUMBER, UNKNOWN_UNIT, BAD_BOOLEAN, UNIT_MISMATCH }

object ItemCsv {

    val HEADER = listOf(
        "name",
        "category",
        "subcategory",
        "quantity",
        "unit",
        "pack_size",
        "pack_unit",
        "location",
        "notes",
        "on_buy_list",
        "needed_quantity",
        "urgent",
        "favourite",
        "archived",
        "usual_shop",
        "last_price",
    )

    private val trueWords = setOf("true", "yes", "y", "1")
    private val falseWords = setOf("false", "no", "n", "0", "")

    fun export(rows: List<ItemCsvRow>): String {
        val lines = listOf(HEADER) + rows.map { row ->
            listOf(
                row.name,
                row.category.orEmpty(),
                row.subcategory.orEmpty(),
                formatNumber(row.quantity),
                row.unit.key,
                row.packSize?.let(::formatNumber).orEmpty(),
                row.packUnit?.key.orEmpty(),
                row.location.orEmpty(),
                row.notes.orEmpty(),
                formatBoolean(row.onBuyList),
                row.neededQuantity?.let(::formatNumber).orEmpty(),
                formatBoolean(row.urgent),
                formatBoolean(row.favourite),
                formatBoolean(row.archived),
                row.usualShop.orEmpty(),
                row.lastPrice?.let(::formatNumber).orEmpty(),
            )
        }
        return CsvCodec.write(lines)
    }

    fun import(text: String): CsvImportResult {
        val records = CsvCodec.parse(text)
        val header = records.firstOrNull()
            ?: return CsvImportResult(emptyList(), listOf(CsvRowError(1, CsvError.MISSING_HEADER)))
        val columns = header.mapIndexed { index, title -> normaliseTitle(title) to index }
            .reversed()
            .toMap()
        if ("name" !in columns) {
            return CsvImportResult(emptyList(), listOf(CsvRowError(1, CsvError.MISSING_HEADER)))
        }
        val rows = mutableListOf<ItemCsvRow>()
        val errors = mutableListOf<CsvRowError>()
        records.drop(1).forEachIndexed { offset, record ->
            if (record.all { it.isBlank() }) return@forEachIndexed
            val lineNumber = offset + 2
            try {
                rows.add(readRow(RecordReader(record, columns), lineNumber))
            } catch (failure: RowFailure) {
                errors.add(CsvRowError(lineNumber, failure.error))
            }
        }
        return CsvImportResult(rows, errors)
    }

    private fun readRow(reader: RecordReader, lineNumber: Int): ItemCsvRow {
        val name = reader.text("name") ?: throw RowFailure(CsvError.MISSING_NAME)
        return ItemCsvRow(
            name = name,
            category = reader.text("category"),
            subcategory = reader.text("subcategory"),
            quantity = reader.number("quantity") ?: 0.0,
            unit = reader.unit("unit") ?: UnitKey.PCS,
            packSize = reader.number("pack_size"),
            packUnit = reader.unit("pack_unit"),
            location = reader.text("location"),
            notes = reader.text("notes"),
            onBuyList = reader.flag("on_buy_list"),
            neededQuantity = reader.number("needed_quantity"),
            urgent = reader.flag("urgent"),
            favourite = reader.flag("favourite"),
            archived = reader.flag("archived"),
            usualShop = reader.text("usual_shop"),
            lastPrice = reader.number("last_price"),
            lineNumber = lineNumber,
            filled = HEADER.filter { reader.text(it) != null }.toSet(),
        )
    }

    private class RecordReader(private val record: List<String>, private val columns: Map<String, Int>) {

        fun text(column: String): String? {
            val index = columns[column] ?: return null
            return record.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
        }

        fun number(column: String): Double? {
            val value = text(column) ?: return null
            val parsed = value.replace(",", "").toDoubleOrNull()
            if (parsed == null || parsed.isNaN() || parsed.isInfinite() || parsed < 0.0) {
                throw RowFailure(CsvError.BAD_NUMBER)
            }
            return parsed
        }

        fun unit(column: String): UnitKey? {
            val value = text(column) ?: return null
            return UnitKey.fromKey(value) ?: Units.parseUnit(value) ?: throw RowFailure(CsvError.UNKNOWN_UNIT)
        }

        fun flag(column: String): Boolean {
            val value = text(column)?.lowercase().orEmpty()
            return when (value) {
                in trueWords -> true
                in falseWords -> false
                else -> throw RowFailure(CsvError.BAD_BOOLEAN)
            }
        }
    }

    private class RowFailure(val error: CsvError) : RuntimeException(error.name, null, false, false)

    private fun normaliseTitle(title: String): String =
        title.trim().removePrefix("﻿").lowercase().replace(Regex("[\\s-]+"), "_")

    private fun formatNumber(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    private fun formatBoolean(value: Boolean): String = if (value) "yes" else "no"
}

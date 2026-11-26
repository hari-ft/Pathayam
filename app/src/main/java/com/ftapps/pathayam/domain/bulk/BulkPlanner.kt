package com.ftapps.pathayam.domain.bulk

import com.ftapps.pathayam.domain.text.NameKey
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units

data class BulkTarget(val id: String, val nameKey: String, val unit: String, val archived: Boolean = false)

data class BulkPlanEntry(
    val name: String,
    val existingId: String?,
    val quantity: Double,
    val unit: String,
    val mismatch: Boolean,
    val lines: List<BulkLine>,
)

object BulkPlanner {

    fun plan(lines: List<BulkLine>, targets: List<BulkTarget>): List<BulkPlanEntry> {
        val byKey = targets.sortedBy { it.archived }.groupBy { it.nameKey }.mapValues { it.value.first() }
        return lines.groupBy { NameKey.of(it.name) }
            .filterKeys { it.isNotEmpty() }
            .map { (key, group) ->
                val existing = byKey[key]
                if (existing == null) planNew(group) else planExisting(group, existing)
            }
    }

    private fun planExisting(group: List<BulkLine>, existing: BulkTarget): BulkPlanEntry {
        val target = UnitKey.fromKey(existing.unit)
        var mismatch = false
        val total = group.sumOf { line ->
            val quantity = line.quantity ?: 1.0
            val from = line.unit
            when {
                from == null -> quantity
                target == null -> { mismatch = true; 0.0 }
                else -> Units.convert(quantity, from, target) ?: run { mismatch = true; 0.0 }
            }
        }
        return BulkPlanEntry(group.first().name, existing.id, total, existing.unit, mismatch, group)
    }

    private fun planNew(group: List<BulkLine>): BulkPlanEntry {
        val target = group.firstNotNullOfOrNull { it.unit } ?: UnitKey.PCS
        var mismatch = false
        val total = group.sumOf { line ->
            val quantity = line.quantity ?: 1.0
            val from = line.unit ?: target
            Units.convert(quantity, from, target) ?: run { mismatch = true; 0.0 }
        }
        return BulkPlanEntry(group.first().name, null, total, target.key, mismatch, group)
    }
}

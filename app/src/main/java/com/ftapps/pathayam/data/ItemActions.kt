package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.FieldChange
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.domain.text.NameKey
import com.ftapps.pathayam.domain.units.QuantityWrite
import com.ftapps.pathayam.domain.units.QuantityWrites
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.WriteBatch
import kotlinx.coroutines.tasks.await

data class ItemForm(
    val name: String = "",
    val categoryId: String = Category.OTHER_ID,
    val subcategoryId: String? = null,
    val quantity: Double = 0.0,
    val unit: String = UnitKey.PCS.key,
    val packSize: Double? = null,
    val packUnit: String? = null,
    val location: String? = null,
    val notes: String? = null,
    val usualShopId: String? = null,
    val favourite: Boolean = false,
    val onBuyList: Boolean = false,
    val neededQuantity: Double = 0.0,
    val urgent: Boolean = false,
    val archived: Boolean = false,
) {
    companion object {
        fun from(item: Item) = ItemForm(
            name = item.name,
            categoryId = item.categoryId,
            subcategoryId = item.subcategoryId,
            quantity = item.quantity,
            unit = item.unit,
            packSize = item.packSize,
            packUnit = item.packUnit,
            location = item.location,
            notes = item.notes,
            usualShopId = item.usualShopId,
            favourite = item.favourite,
            onBuyList = item.onBuyList,
            neededQuantity = item.neededQuantity,
        )
    }
}

enum class ThumbChange { KEEP, SET, REMOVE }

class ItemActions(private val hid: String, private val actor: Actor) {

    private fun itemRef(id: String): DocumentReference = Fs.items(hid).document(id)

    fun history(batch: WriteBatch, itemId: String, action: String, changes: List<FieldChange> = emptyList()) {
        batch.set(Fs.history(hid, itemId).document(), historyData(action, changes))
    }

    fun historyData(action: String, changes: List<FieldChange> = emptyList()): Map<String, Any?> = mapOf(
        "at" to FieldValue.serverTimestamp(),
        "by" to actor.uid,
        "byName" to actor.name,
        "action" to action,
        "changes" to changes.map { mapOf("field" to it.field, "from" to it.from, "to" to it.to) },
    )

    private fun commit(batch: WriteBatch, what: String) = batch.commitInBackground(TAG, what)

    fun newItemRef(): DocumentReference = Fs.items(hid).document()

    fun addItemTo(batch: WriteBatch, ref: DocumentReference, form: ItemForm, thumb: ByteArray?) {
        val data = hashMapOf<String, Any?>(
            "name" to form.name.trim(),
            "nameKey" to NameKey.of(form.name),
            "categoryId" to form.categoryId,
            "subcategoryId" to form.subcategoryId,
            "hasThumbnail" to (thumb != null),
            "thumbBytes" to (thumb?.size ?: 0),
            "quantity" to form.quantity,
            "unit" to form.unit,
            "packSize" to form.packSize,
            "packUnit" to form.packUnit,
            "location" to form.location?.trim()?.ifBlank { null },
            "notes" to form.notes?.trim()?.ifBlank { null },
            "onBuyList" to form.onBuyList,
            "neededQuantity" to form.neededQuantity,
            "urgent" to (form.onBuyList && form.urgent),
            "usualShopId" to form.usualShopId,
            "favourite" to form.favourite,
            "archived" to form.archived,
            "deletedAt" to null,
            "addedBy" to actor.uid,
            "addedByName" to actor.name,
            "created" to FieldValue.serverTimestamp(),
            "updated" to FieldValue.serverTimestamp(),
            "minLevel" to null,
            "expiryDate" to null,
            "tags" to emptyList<String>(),
        )
        if (thumb != null) data["thumbVersion"] = newThumbVersion()
        batch.set(ref, data)
        if (thumb != null) batch.set(Fs.thumbs(hid).document(ref.id), mapOf("data" to Blob.fromBytes(thumb), "updated" to FieldValue.serverTimestamp()))
        history(batch, ref.id, HISTORY_CREATED, listOf(FieldChange("quantity", null, "${Units.format(form.quantity)} ${form.unit}")))
    }

    fun add(form: ItemForm, thumb: ByteArray?): String {
        val ref = newItemRef()
        val batch = Fs.db.batch()
        addItemTo(batch, ref, form, thumb)
        ActivityLog.add(batch, hid, actor, ActivityLog.ITEM_ADDED, form.name)
        commit(batch, "add item")
        AppLog.i(TAG, "Item added")
        return ref.id
    }

    fun update(old: Item, form: ItemForm, thumbChange: ThumbChange, thumb: ByteArray?) {
        val changes = mutableListOf<FieldChange>()
        val data = hashMapOf<String, Any?>("updated" to FieldValue.serverTimestamp())
        fun track(field: String, before: Any?, after: Any?, value: Any? = after) {
            if (before != after) {
                changes += FieldChange(field, before?.let(::show), after?.let(::show))
                data[field] = value
            }
        }
        track("name", old.name, form.name.trim())
        if (old.name != form.name.trim()) data["nameKey"] = NameKey.of(form.name)
        track("categoryId", old.categoryId, form.categoryId)
        track("subcategoryId", old.subcategoryId, form.subcategoryId)
        track("quantity", old.quantity, form.quantity, quantityValue(QuantityWrites.forTarget(old.storedQuantity, form.quantity)))
        track("unit", old.unit, form.unit)
        track("packSize", old.packSize, form.packSize)
        track("packUnit", old.packUnit, form.packUnit)
        track("location", old.location, form.location?.trim()?.ifBlank { null })
        track("notes", old.notes, form.notes?.trim()?.ifBlank { null })
        track("usualShopId", old.usualShopId, form.usualShopId)
        track("favourite", old.favourite, form.favourite)
        val batch = Fs.db.batch()
        when (thumbChange) {
            ThumbChange.SET -> if (thumb != null) {
                batch.set(Fs.thumbs(hid).document(old.id), mapOf("data" to Blob.fromBytes(thumb), "updated" to FieldValue.serverTimestamp()))
                data["hasThumbnail"] = true
                data["thumbBytes"] = thumb.size
                data["thumbVersion"] = newThumbVersion()
                changes += FieldChange("photo", null, "new")
            }
            ThumbChange.REMOVE -> {
                batch.delete(Fs.thumbs(hid).document(old.id))
                data["hasThumbnail"] = false
                data["thumbBytes"] = 0
                data["thumbVersion"] = newThumbVersion()
                changes += FieldChange("photo", "set", null)
            }
            ThumbChange.KEEP -> Unit
        }
        if (changes.isEmpty()) return
        batch.update(itemRef(old.id), data)
        history(batch, old.id, HISTORY_EDITED, changes)
        ActivityLog.add(batch, hid, actor, ActivityLog.ITEM_EDITED, form.name)
        commit(batch, "update item")
    }

    private fun quantityValue(write: QuantityWrite): Any = when (write) {
        is QuantityWrite.Increment -> FieldValue.increment(write.delta)
        is QuantityWrite.Assign -> write.value
    }

    private fun newThumbVersion(): Long = System.currentTimeMillis()

    fun changeQuantity(item: Item, delta: Double) {
        val after = (item.quantity + delta).coerceAtLeast(0.0)
        val write = QuantityWrites.forDelta(item.storedQuantity, delta)
        val batch = Fs.db.batch()
        batch.update(itemRef(item.id), mapOf("quantity" to quantityValue(write), "updated" to FieldValue.serverTimestamp()))
        history(batch, item.id, HISTORY_QUANTITY, listOf(FieldChange("quantity", Units.format(item.quantity), Units.format(after))))
        commit(batch, "change quantity")
    }

    fun setQuantity(item: Item, quantity: Double) {
        val batch = Fs.db.batch()
        batch.update(itemRef(item.id), mapOf("quantity" to quantity, "updated" to FieldValue.serverTimestamp()))
        history(batch, item.id, HISTORY_QUANTITY, listOf(FieldChange("quantity", Units.format(item.quantity), Units.format(quantity))))
        commit(batch, "set quantity")
    }

    fun finished(item: Item) {
        val batch = Fs.db.batch()
        batch.update(
            itemRef(item.id),
            mapOf(
                "quantity" to 0.0,
                "onBuyList" to true,
                "neededQuantity" to if (item.neededQuantity > 0) item.neededQuantity else 1.0,
                "updated" to FieldValue.serverTimestamp(),
            ),
        )
        history(batch, item.id, HISTORY_FINISHED, listOf(FieldChange("quantity", Units.format(item.quantity), "0")))
        ActivityLog.add(batch, hid, actor, ActivityLog.ITEM_FINISHED, item.name)
        commit(batch, "finished item")
    }

    fun softDelete(item: Item) {
        val batch = Fs.db.batch()
        batch.update(itemRef(item.id), mapOf("deletedAt" to FieldValue.serverTimestamp(), "updated" to FieldValue.serverTimestamp()))
        history(batch, item.id, HISTORY_DELETED)
        ActivityLog.add(batch, hid, actor, ActivityLog.ITEM_DELETED, item.name)
        commit(batch, "delete item")
    }

    fun restore(item: Item) {
        val batch = Fs.db.batch()
        batch.update(itemRef(item.id), mapOf("deletedAt" to null, "mergedInto" to null, "updated" to FieldValue.serverTimestamp()))
        history(batch, item.id, HISTORY_RESTORED)
        ActivityLog.add(batch, hid, actor, ActivityLog.ITEM_RESTORED, item.name)
        commit(batch, "restore item")
    }

    fun purge(items: List<Item>) {
        items.chunked(200).forEach { chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { item ->
                batch.delete(itemRef(item.id))
                if (item.hasThumbnail) batch.delete(Fs.thumbs(hid).document(item.id))
            }
            if (chunk.size == 1) ActivityLog.add(batch, hid, actor, ActivityLog.ITEM_PURGED, chunk.first().name)
            commit(batch, "purge items")
        }
    }

    fun setFavourite(item: Item, value: Boolean) = simpleUpdate(item, "favourite", item.favourite, value)

    fun setArchived(item: Item, value: Boolean) = simpleUpdate(item, "archived", item.archived, value)

    private fun simpleUpdate(item: Item, field: String, before: Any?, after: Any?) {
        val batch = Fs.db.batch()
        batch.update(itemRef(item.id), mapOf(field to after, "updated" to FieldValue.serverTimestamp()))
        history(batch, item.id, HISTORY_EDITED, listOf(FieldChange(field, before?.let(::show), after?.let(::show))))
        commit(batch, "update $field")
    }

    fun addComment(item: Item, text: String) {
        val batch = Fs.db.batch()
        batch.set(
            Fs.comments(hid, item.id).document(),
            mapOf("text" to text.trim(), "by" to actor.uid, "byName" to actor.name, "at" to FieldValue.serverTimestamp()),
        )
        commit(batch, "add comment")
    }

    fun deleteComment(itemId: String, commentId: String) {
        val batch = Fs.db.batch()
        batch.delete(Fs.comments(hid, itemId).document(commentId))
        commit(batch, "delete comment")
    }

    suspend fun merge(source: Item, target: Item): Boolean {
        val sourceUnit = UnitKey.fromKey(source.unit) ?: return false
        val targetUnit = UnitKey.fromKey(target.unit) ?: return false
        val converted = Units.convert(source.quantity, sourceUnit, targetUnit) ?: return false
        val neededConverted = Units.convert(source.neededQuantity, sourceUnit, targetUnit) ?: 0.0
        val batch = Fs.db.batch()
        val targetData = hashMapOf<String, Any?>(
            "quantity" to FieldValue.increment(converted),
            "favourite" to (target.favourite || source.favourite),
            "updated" to FieldValue.serverTimestamp(),
        )
        if (source.onBuyList) {
            targetData["onBuyList"] = true
            targetData["neededQuantity"] = target.neededQuantity + neededConverted
            targetData["urgent"] = target.urgent || source.urgent
        }
        if (!target.hasThumbnail && source.hasThumbnail) {
            val thumb = runCatching { Fs.thumbs(hid).document(source.id).get().await().blobBytes("data") }.getOrNull()
            if (thumb != null) {
                batch.set(Fs.thumbs(hid).document(target.id), mapOf("data" to Blob.fromBytes(thumb), "updated" to FieldValue.serverTimestamp()))
                targetData["hasThumbnail"] = true
                targetData["thumbBytes"] = thumb.size
                targetData["thumbVersion"] = newThumbVersion()
            }
        }
        batch.update(itemRef(target.id), targetData)
        batch.update(
            itemRef(source.id),
            mapOf("deletedAt" to FieldValue.serverTimestamp(), "mergedInto" to target.id, "onBuyList" to false, "updated" to FieldValue.serverTimestamp()),
        )
        history(batch, target.id, HISTORY_MERGED, listOf(FieldChange("merged", source.name, target.name)))
        history(batch, source.id, HISTORY_MERGED, listOf(FieldChange("merged", source.name, target.name)))
        ActivityLog.add(batch, hid, actor, ActivityLog.ITEM_MERGED, "${source.name} → ${target.name}")
        runCatching {
            Fs.prices(hid).whereEqualTo("itemId", source.id).get().await().documents.take(150).forEach {
                batch.update(it.reference, "itemId", target.id)
            }
            Fs.billMatches(hid).whereEqualTo("itemId", source.id).get().await().documents.take(100).forEach {
                batch.update(it.reference, "itemId", target.id)
            }
            listOf(Fs.templates(hid), Fs.dishes(hid)).forEach { collection ->
                collection.get().await().documents.forEach { doc ->
                    val lines = doc.mapList("lines")
                    if (lines.any { it["itemId"] == source.id }) {
                        batch.update(doc.reference, "lines", lines.map { if (it["itemId"] == source.id) it + ("itemId" to target.id) else it })
                    }
                }
            }
        }.onFailure { AppLog.w(TAG, "Could not move references during merge", it) }
        commit(batch, "merge items")
        AppLog.i(TAG, "Items merged")
        return true
    }

    fun setOnBuyList(item: Item, on: Boolean, needed: Double = item.neededQuantity) {
        val batch = Fs.db.batch()
        val data: Map<String, Any?> = if (on) {
            mapOf("onBuyList" to true, "neededQuantity" to if (needed > 0) needed else 1.0, "updated" to FieldValue.serverTimestamp()) + unarchiveFields(item)
        } else {
            mapOf(
                "onBuyList" to false, "neededQuantity" to 0.0, "urgent" to false, "claimedBy" to null,
                "claimedByName" to null, "inCart" to false, "updated" to FieldValue.serverTimestamp(),
            )
        }
        batch.update(itemRef(item.id), data)
        history(batch, item.id, if (on) HISTORY_BUY_ADDED else HISTORY_BUY_REMOVED, if (on) unarchiveChanges(item) else emptyList())
        ActivityLog.add(batch, hid, actor, if (on) ActivityLog.BUY_ADDED else ActivityLog.BUY_REMOVED, item.name)
        commit(batch, "buy list")
    }

    fun setNeeded(item: Item, needed: Double) = simpleUpdate(item, "neededQuantity", item.neededQuantity, needed.coerceAtLeast(0.0))

    fun setUrgent(item: Item, urgent: Boolean) = simpleUpdate(item, "urgent", item.urgent, urgent)

    fun setUsualShop(item: Item, shopId: String?) = simpleUpdate(item, "usualShopId", item.usualShopId, shopId)

    fun claim(item: Item, claim: Boolean) {
        val batch = Fs.db.batch()
        batch.update(
            itemRef(item.id),
            mapOf("claimedBy" to if (claim) actor.uid else null, "claimedByName" to if (claim) actor.name else null, "updated" to FieldValue.serverTimestamp()),
        )
        if (claim) ActivityLog.add(batch, hid, actor, ActivityLog.BUY_CLAIMED, item.name)
        commit(batch, "claim")
    }

    fun setInCart(item: Item, inCart: Boolean) {
        val batch = Fs.db.batch()
        batch.update(itemRef(item.id), mapOf("inCart" to inCart, "updated" to FieldValue.serverTimestamp()))
        commit(batch, "cart")
    }

    fun clearCart(items: List<Item>) {
        items.filter { it.inCart }.chunked(400).forEach { chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { batch.update(itemRef(it.id), "inCart", false) }
            commit(batch, "clear cart")
        }
    }

    fun addLinesToBuyList(lines: List<Pair<Item, Double>>) {
        val grouped = lines.groupBy { it.first.id }.map { (_, entries) -> entries.first().first to entries.sumOf { it.second } }
        grouped.chunked(150).forEach { chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { (item, quantity) ->
                val needed = if (item.onBuyList) item.neededQuantity + quantity else quantity
                val neededValue: Any = if (item.onBuyList) FieldValue.increment(quantity) else quantity
                batch.update(itemRef(item.id), mapOf("onBuyList" to true, "neededQuantity" to neededValue, "updated" to FieldValue.serverTimestamp()) + unarchiveFields(item))
                history(
                    batch,
                    item.id,
                    HISTORY_BUY_ADDED,
                    listOf(FieldChange("neededQuantity", Units.format(item.neededQuantity), Units.format(needed))) + unarchiveChanges(item),
                )
            }
            ActivityLog.add(batch, hid, actor, ActivityLog.BUY_ADDED, chunk.joinToString { it.first.name }.take(180))
            commit(batch, "add lines to buy list")
        }
    }

    private fun unarchiveFields(item: Item): Map<String, Any?> = if (item.archived) mapOf("archived" to false) else emptyMap()

    private fun unarchiveChanges(item: Item): List<FieldChange> =
        if (item.archived) listOf(FieldChange("archived", show(true), show(false))) else emptyList()

    private fun show(value: Any): String = when (value) {
        is Double -> Units.format(value)
        else -> value.toString()
    }

    companion object {
        private const val TAG = "Items"
        const val HISTORY_CREATED = "created"
        const val HISTORY_EDITED = "edited"
        const val HISTORY_QUANTITY = "quantity"
        const val HISTORY_FINISHED = "finished"
        const val HISTORY_DELETED = "deleted"
        const val HISTORY_RESTORED = "restored"
        const val HISTORY_MERGED = "merged"
        const val HISTORY_BUY_ADDED = "buy_added"
        const val HISTORY_BUY_REMOVED = "buy_removed"
        const val HISTORY_PURCHASED = "purchased"
        const val HISTORY_PURCHASE_UNDONE = "purchase_undone"
    }
}

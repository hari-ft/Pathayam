package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.FieldChange
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.ListLine
import com.ftapps.pathayam.data.model.Shop
import com.ftapps.pathayam.data.model.Subcategory
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.WriteBatch
import java.util.UUID

class ListActions(private val hid: String, private val actor: Actor) {

    private fun commit(batch: WriteBatch, what: String) = batch.commitInBackground(TAG, what)

    fun addCategory(name: String, sortOrder: Int): String {
        val ref = Fs.categories(hid).document()
        val batch = Fs.db.batch()
        batch.set(ref, mapOf("name" to name.trim(), "sortOrder" to sortOrder, "subcategories" to emptyList<Any>()))
        ActivityLog.add(batch, hid, actor, ActivityLog.CATEGORY_CHANGED, name)
        commit(batch, "add category")
        return ref.id
    }

    fun renameCategory(category: Category, name: String) {
        val batch = Fs.db.batch()
        batch.update(Fs.categories(hid).document(category.id), "name", name.trim())
        ActivityLog.add(batch, hid, actor, ActivityLog.CATEGORY_CHANGED, name)
        commit(batch, "rename category")
    }

    fun reorder(categories: List<Category>) {
        val batch = Fs.db.batch()
        categories.forEachIndexed { index, category -> batch.update(Fs.categories(hid).document(category.id), "sortOrder", index) }
        commit(batch, "reorder categories")
    }

    fun deleteCategory(category: Category, items: List<Item>) {
        if (category.id == Category.OTHER_ID) return
        val affected = items.filter { it.categoryId == category.id }
        moveItems(affected, "delete category", { item ->
            val changes = mutableListOf(FieldChange("categoryId", category.id, Category.OTHER_ID))
            if (item.subcategoryId != null) changes += FieldChange("subcategoryId", item.subcategoryId, null)
            mapOf("categoryId" to Category.OTHER_ID, "subcategoryId" to null) to changes
        }) { batch ->
            batch.delete(Fs.categories(hid).document(category.id))
            ActivityLog.add(batch, hid, actor, ActivityLog.CATEGORY_CHANGED, category.name)
        }
        AppLog.i(TAG, "Category deleted, ${affected.size} items moved to Other")
    }

    private fun moveItems(
        affected: List<Item>,
        what: String,
        change: (Item) -> Pair<Map<String, Any?>, List<FieldChange>>,
        finish: (WriteBatch) -> Unit,
    ) {
        val itemActions = ItemActions(hid, actor)
        val chunks = affected.chunked(ITEMS_PER_BATCH).ifEmpty { listOf(emptyList()) }
        chunks.forEachIndexed { index, chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { item ->
                val (fields, changes) = change(item)
                batch.update(Fs.items(hid).document(item.id), fields + ("updated" to FieldValue.serverTimestamp()))
                itemActions.history(batch, item.id, ItemActions.HISTORY_EDITED, changes)
            }
            if (index == chunks.lastIndex) finish(batch)
            commit(batch, what)
        }
    }

    private fun subMap(sub: Subcategory): Map<String, Any?> = mapOf("id" to sub.id, "name" to sub.name)

    fun addSubcategory(category: Category, name: String): String {
        val added = Subcategory("${category.id}_${UUID.randomUUID().toString().take(8)}", name.trim())
        val batch = Fs.db.batch()
        batch.update(Fs.categories(hid).document(category.id), "subcategories", FieldValue.arrayUnion(subMap(added)))
        ActivityLog.add(batch, hid, actor, ActivityLog.CATEGORY_CHANGED, name)
        commit(batch, "add subcategory")
        return added.id
    }

    fun renameSubcategory(category: Category, sub: Subcategory, name: String) {
        val renamed = category.subcategories.map { if (it.id == sub.id) it.copy(name = name.trim()) else it }
        val batch = Fs.db.batch()
        batch.update(Fs.categories(hid).document(category.id), "subcategories", renamed.map(::subMap))
        ActivityLog.add(batch, hid, actor, ActivityLog.CATEGORY_CHANGED, name)
        commit(batch, "rename subcategory")
    }

    fun deleteSubcategory(category: Category, sub: Subcategory, items: List<Item>) {
        val cached = category.subcategories.firstOrNull { it.id == sub.id } ?: sub
        val affected = items.filter { it.categoryId == category.id && it.subcategoryId == sub.id }
        moveItems(affected, "delete subcategory", {
            mapOf("subcategoryId" to null) to listOf(FieldChange("subcategoryId", sub.id, null))
        }) { batch ->
            batch.update(Fs.categories(hid).document(category.id), "subcategories", FieldValue.arrayRemove(subMap(cached)))
            ActivityLog.add(batch, hid, actor, ActivityLog.CATEGORY_CHANGED, sub.name)
        }
    }

    fun addShop(name: String, aliases: List<String> = emptyList()): String {
        val ref = Fs.shops(hid).document()
        val batch = Fs.db.batch()
        batch.set(ref, mapOf("name" to name.trim(), "aliases" to aliases.map { it.trim() }.filter { it.isNotEmpty() }.distinct()))
        ActivityLog.add(batch, hid, actor, ActivityLog.SHOP_CHANGED, name)
        commit(batch, "add shop")
        return ref.id
    }

    fun updateShop(shop: Shop, name: String, aliases: List<String>) {
        val batch = Fs.db.batch()
        batch.update(Fs.shops(hid).document(shop.id), mapOf("name" to name.trim(), "aliases" to aliases.map { it.trim() }.filter { it.isNotEmpty() }.distinct()))
        ActivityLog.add(batch, hid, actor, ActivityLog.SHOP_CHANGED, name)
        commit(batch, "update shop")
    }

    fun deleteShop(shop: Shop, items: List<Item>) {
        val affected = items.filter { it.usualShopId == shop.id }
        moveItems(affected, "delete shop", {
            mapOf("usualShopId" to null) to listOf(FieldChange("usualShopId", shop.id, null))
        }) { batch ->
            batch.delete(Fs.shops(hid).document(shop.id))
            ActivityLog.add(batch, hid, actor, ActivityLog.SHOP_CHANGED, shop.name)
        }
    }

    fun saveTemplate(id: String?, name: String, lines: List<ListLine>): String = saveList(Fs.templates(hid), id, name, lines)

    fun deleteTemplate(id: String) {
        val batch = Fs.db.batch()
        batch.delete(Fs.templates(hid).document(id))
        commit(batch, "delete template")
    }

    fun saveDish(id: String?, name: String, lines: List<ListLine>): String = saveList(Fs.dishes(hid), id, name, lines)

    fun deleteDish(id: String) {
        val batch = Fs.db.batch()
        batch.delete(Fs.dishes(hid).document(id))
        commit(batch, "delete dish")
    }

    private fun saveList(collection: com.google.firebase.firestore.CollectionReference, id: String?, name: String, lines: List<ListLine>): String {
        val ref = if (id == null) collection.document() else collection.document(id)
        val batch = Fs.db.batch()
        batch.set(ref, mapOf("name" to name.trim(), "lines" to lines.map { it.toMap() }))
        ActivityLog.add(batch, hid, actor, ActivityLog.TEMPLATE_CHANGED, name)
        commit(batch, "save list")
        return ref.id
    }

    private companion object {
        const val TAG = "Lists"
        const val ITEMS_PER_BATCH = 195
    }
}

package com.ftapps.pathayam.data

import android.util.Base64
import com.ftapps.pathayam.data.model.BillMatch
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.FieldChange
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.Purchase
import com.ftapps.pathayam.data.model.PurchaseLine
import com.ftapps.pathayam.data.model.Shop
import com.ftapps.pathayam.domain.bill.BillMatcher
import com.ftapps.pathayam.domain.bill.MatchSource
import com.ftapps.pathayam.domain.text.DuplicateKey
import com.ftapps.pathayam.domain.text.Money
import com.ftapps.pathayam.domain.units.PricePerUnit
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.FieldValue
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class DraftLine(
    val key: Long,
    val text: String,
    val itemId: String?,
    val suggestedItemId: String?,
    val confidence: Double,
    val source: MatchSource,
    val quantity: Double,
    val unit: String,
    val price: Double,
    val mrp: Double?,
    val newName: String?,
    val newCategoryId: String = Category.OTHER_ID,
    val skip: Boolean = false,
) {
    val isNew: Boolean get() = itemId == null && newName != null
}

data class BillDraft(
    val source: String,
    val shopId: String?,
    val shopName: String,
    val printedShopName: String?,
    val date: LocalDate,
    val total: Double?,
    val lines: List<DraftLine>,
) {
    val linesTotal: Double get() = lines.filter { !it.skip }.sumOf { it.price }
    val effectiveTotal: Double get() = total ?: linesTotal
}

enum class LineProblem { NO_ITEM, UNIT_MISMATCH, BAD_QUANTITY }

class PurchaseService(private val hid: String, private val actor: Actor) {

    fun problem(line: DraftLine, items: Map<String, Item>): LineProblem? {
        if (line.skip) return null
        if (line.quantity <= 0) return LineProblem.BAD_QUANTITY
        if (line.itemId == null && line.newName.isNullOrBlank()) return LineProblem.NO_ITEM
        val item = line.itemId?.let(items::get) ?: return null
        val from = UnitKey.fromKey(line.unit) ?: return LineProblem.UNIT_MISMATCH
        val to = UnitKey.fromKey(item.unit) ?: return LineProblem.UNIT_MISMATCH
        return if (Units.convert(line.quantity, from, to) == null) LineProblem.UNIT_MISMATCH else null
    }

    fun duplicateKey(draft: BillDraft): String =
        DuplicateKey.forPurchase(draft.date, Money.toPaise(draft.effectiveTotal), draft.shopId ?: "name:" + draft.shopName.trim().lowercase())

    suspend fun duplicateExists(draft: BillDraft): Boolean = withTimeoutOrNull(8_000) {
        Fs.purchases(hid).whereEqualTo("duplicateKey", duplicateKey(draft)).limit(1).get().await().isEmpty.not()
    } ?: false

    suspend fun learnedMatches(shopId: String?): Map<String, String> {
        if (shopId == null) return emptyMap()
        return withTimeoutOrNull(8_000) {
            Fs.billMatches(hid).whereEqualTo("shopId", shopId).get().await().documents.map(BillMatch::from).associate { it.text to it.itemId }
        } ?: emptyMap()
    }

    private fun matchId(shopId: String, normalized: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$shopId|$normalized".toByteArray())
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP).take(32)
    }

    fun save(draft: BillDraft, allItems: List<Item>, shops: List<Shop>): String {
        val items = allItems.associateBy { it.id }
        val batch = Fs.db.batch()
        val itemActions = ItemActions(hid, actor)
        val purchaseRef = Fs.purchases(hid).document()
        val dateText = draft.date.toString()

        val shopId = draft.shopId ?: run {
            val ref = Fs.shops(hid).document()
            val aliases = listOfNotNull(draft.printedShopName?.takeIf { !it.equals(draft.shopName, ignoreCase = true) })
            batch.set(ref, mapOf("name" to draft.shopName.trim(), "aliases" to aliases))
            ref.id
        }
        if (draft.shopId != null && draft.printedShopName != null) {
            val shop = shops.firstOrNull { it.id == draft.shopId }
            if (shop != null && !shop.name.equals(draft.printedShopName, ignoreCase = true) && shop.aliases.none { it.equals(draft.printedShopName, ignoreCase = true) }) {
                batch.update(Fs.shops(hid).document(shop.id), "aliases", FieldValue.arrayUnion(draft.printedShopName))
            }
        }

        val lines = mutableListOf<PurchaseLine>()
        val boughtIds = mutableSetOf<String>()
        draft.lines.filter { !it.skip }.forEach { line ->
            val lineUnit = UnitKey.fromKey(line.unit) ?: UnitKey.PCS
            val existing = line.itemId?.let(items::get)
            val itemId: String
            val itemUnit: UnitKey
            val name: String
            val categoryId: String?
            if (existing == null) {
                val ref = itemActions.newItemRef()
                itemActions.addItemTo(batch, ref, ItemForm(name = line.newName ?: line.text, categoryId = line.newCategoryId, unit = lineUnit.key), null)
                itemId = ref.id
                itemUnit = lineUnit
                name = line.newName ?: line.text
                categoryId = line.newCategoryId
            } else {
                itemId = existing.id
                itemUnit = UnitKey.fromKey(existing.unit) ?: lineUnit
                name = existing.name
                categoryId = existing.categoryId
            }
            val delta = Units.convert(line.quantity, lineUnit, itemUnit) ?: line.quantity
            val planned = existing?.onBuyList == true
            val unitPrice = PricePerUnit.of(line.price, delta, itemUnit, existing?.packSize, existing?.packUnit?.let { UnitKey.fromKey(it) })
            val previous = existing?.lastPricePerUnit?.takeIf { existing.lastPriceBasis == unitPrice?.basis?.name }
            val update = hashMapOf<String, Any?>(
                "quantity" to FieldValue.increment(delta),
                "lastPrice" to if (delta > 0) line.price / delta else line.price,
                "lastPricePerUnit" to unitPrice?.value,
                "lastPriceBasis" to unitPrice?.basis?.name,
                "lastShopId" to shopId,
                "inCart" to false,
                "updated" to FieldValue.serverTimestamp(),
            )
            if (planned && existing != null) {
                val remaining = existing.neededQuantity - delta
                if (remaining <= 0.0001) {
                    update["onBuyList"] = false
                    update["neededQuantity"] = 0.0
                    update["urgent"] = false
                    update["claimedBy"] = null
                    update["claimedByName"] = null
                } else {
                    update["neededQuantity"] = remaining
                }
            }
            batch.update(Fs.items(hid).document(itemId), update)
            itemActions.history(
                batch,
                itemId,
                ItemActions.HISTORY_PURCHASED,
                listOf(FieldChange("quantity", existing?.quantity?.let(Units::format) ?: "0", Units.format((existing?.quantity ?: 0.0) + delta))),
            )
            batch.set(
                Fs.prices(hid).document(),
                mapOf(
                    "itemId" to itemId,
                    "shopId" to shopId,
                    "date" to dateText,
                    "price" to line.price,
                    "quantity" to delta,
                    "unit" to itemUnit.key,
                    "mrp" to line.mrp,
                    "pricePerUnit" to unitPrice?.value,
                    "basis" to unitPrice?.basis?.name,
                    "purchaseId" to purchaseRef.id,
                ),
            )
            val normalized = BillMatcher.normalize(line.text)
            val corrected = line.itemId != line.suggestedItemId || existing == null
            if (draft.source == Purchase.SOURCE_BILL && corrected && normalized.isNotBlank()) {
                batch.set(Fs.billMatches(hid).document(matchId(shopId, normalized)), mapOf("shopId" to shopId, "text" to normalized, "itemId" to itemId))
            }
            boughtIds += itemId
            lines += PurchaseLine(
                itemId = itemId,
                text = line.text,
                name = name,
                quantity = line.quantity,
                unit = lineUnit.key,
                price = line.price,
                mrp = line.mrp,
                planned = planned,
                stockDelta = delta,
                prevOnBuyList = existing?.onBuyList ?: false,
                prevNeeded = existing?.neededQuantity ?: 0.0,
                newItem = existing == null,
                perUnit = unitPrice?.value,
                basis = unitPrice?.basis?.name,
                previousPerUnit = previous,
                categoryId = categoryId,
            )
        }
        val missed = allItems.filter { it.onBuyList && !it.isDeleted && !it.archived && it.id !in boughtIds }
            .map { mapOf("itemId" to it.id, "name" to it.name) }
        batch.set(
            purchaseRef,
            mapOf(
                "date" to dateText,
                "shopId" to shopId,
                "shopName" to draft.shopName.trim(),
                "total" to draft.effectiveTotal,
                "source" to draft.source,
                "addedBy" to actor.uid,
                "addedByName" to actor.name,
                "duplicateKey" to duplicateKey(draft),
                "lines" to lines.map { it.toMap() },
                "missed" to missed,
                "at" to FieldValue.serverTimestamp(),
            ),
        )
        ActivityLog.add(batch, hid, actor, ActivityLog.PURCHASE_SAVED, draft.shopName)
        batch.commitInBackground(TAG, "save purchase")
        AppLog.i(TAG, "Purchase saved with ${lines.size} lines")
        return purchaseRef.id
    }

    suspend fun undo(purchase: Purchase, allItems: List<Item>) {
        val items = allItems.associateBy { it.id }
        val batch = Fs.db.batch()
        val itemActions = ItemActions(hid, actor)
        purchase.lines.forEach { line ->
            val id = line.itemId ?: return@forEach
            val item = items[id] ?: return@forEach
            val update = hashMapOf<String, Any?>("quantity" to FieldValue.increment(-line.stockDelta), "updated" to FieldValue.serverTimestamp())
            if (line.planned) {
                update["onBuyList"] = line.prevOnBuyList
                update["neededQuantity"] = line.prevNeeded
            }
            batch.update(Fs.items(hid).document(id), update)
            itemActions.history(
                batch, id, ItemActions.HISTORY_PURCHASE_UNDONE,
                listOf(FieldChange("quantity", Units.format(item.quantity), Units.format((item.quantity - line.stockDelta).coerceAtLeast(0.0)))),
            )
        }
        val prices = withTimeoutOrNull(10_000) { Fs.prices(hid).whereEqualTo("purchaseId", purchase.id).get().await().documents }.orEmpty()
        prices.forEach { batch.delete(it.reference) }
        batch.delete(Fs.purchases(hid).document(purchase.id))
        ActivityLog.add(batch, hid, actor, ActivityLog.PURCHASE_UNDONE, purchase.shopName.orEmpty())
        batch.commitInBackground(TAG, "undo purchase")
        AppLog.i(TAG, "Purchase undone")
    }

    private companion object {
        const val TAG = "Purchases"
    }
}

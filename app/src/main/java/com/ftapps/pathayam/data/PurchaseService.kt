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
import com.ftapps.pathayam.domain.units.UnitPrice
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.WriteBatch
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
    val unitFromBill: Boolean = false,
) {
    val isNew: Boolean get() = itemId == null && newName != null
}

data class BillDraft(
    val hid: String,
    val source: String,
    val shopId: String?,
    val shopName: String,
    val printedShopName: String?,
    val date: LocalDate,
    val total: Double?,
    val lines: List<DraftLine>,
    val imagePaths: List<String> = emptyList(),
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
        if (line.itemId == null) return null
        val item = items[line.itemId] ?: return LineProblem.NO_ITEM
        val from = UnitKey.fromKey(line.unit) ?: return LineProblem.UNIT_MISMATCH
        val to = UnitKey.fromKey(item.unit) ?: return LineProblem.UNIT_MISMATCH
        return if (Units.convert(line.quantity, from, to) == null) LineProblem.UNIT_MISMATCH else null
    }

    private fun duplicateKey(draft: BillDraft, shopRef: String): String =
        DuplicateKey.forPurchase(draft.date, Money.toPaise(draft.effectiveTotal), shopRef)

    private fun nameShopRef(draft: BillDraft): String = "name:" + draft.shopName.trim().lowercase()

    private fun existingShop(draft: BillDraft, shops: List<Shop>): Shop? =
        draft.shopId?.let { id -> shops.firstOrNull { it.id == id } } ?: DraftBuilder.shopByName(draft.shopName, shops)

    fun duplicateKeys(draft: BillDraft, shops: List<Shop>): List<String> {
        val shopId = draft.shopId ?: existingShop(draft, shops)?.id
        return listOfNotNull(shopId?.let { duplicateKey(draft, it) }, duplicateKey(draft, nameShopRef(draft))).distinct()
    }

    suspend fun duplicateExists(draft: BillDraft, shops: List<Shop>): Boolean = withTimeoutOrNull(8_000) {
        Fs.purchases(hid).whereIn("duplicateKey", duplicateKeys(draft, shops)).limit(1).get().await().isEmpty.not()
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

    private class Resolved(
        val line: DraftLine,
        val lineUnit: UnitKey,
        val existing: Item?,
        val itemId: String,
        val itemUnit: UnitKey,
        val name: String,
        val categoryId: String?,
        val delta: Double,
        val unitPrice: UnitPrice?,
        val newItemForm: ItemForm?,
    )

    private class Op(val size: Int, val write: (WriteBatch) -> Unit)

    private fun resolve(line: DraftLine, items: Map<String, Item>, itemActions: ItemActions): Resolved {
        val lineUnit = UnitKey.fromKey(line.unit) ?: UnitKey.PCS
        val existing = line.itemId?.let { items[it] ?: throw IllegalStateException("Purchase line refers to a missing item") }
        if (existing == null) {
            val name = line.newName ?: line.text
            return Resolved(
                line = line,
                lineUnit = lineUnit,
                existing = null,
                itemId = itemActions.newItemRef().id,
                itemUnit = lineUnit,
                name = name,
                categoryId = line.newCategoryId,
                delta = line.quantity,
                unitPrice = PricePerUnit.of(line.price, line.quantity, lineUnit),
                newItemForm = ItemForm(name = name, categoryId = line.newCategoryId, unit = lineUnit.key),
            )
        }
        val itemUnit = UnitKey.fromKey(existing.unit) ?: throw IllegalStateException("Item has an unknown unit")
        val delta = Units.convert(line.quantity, lineUnit, itemUnit) ?: throw IllegalStateException("Purchase line unit does not match its item")
        return Resolved(
            line = line,
            lineUnit = lineUnit,
            existing = existing,
            itemId = existing.id,
            itemUnit = itemUnit,
            name = existing.name,
            categoryId = existing.categoryId,
            delta = delta,
            unitPrice = PricePerUnit.of(line.price, delta, itemUnit, existing.packSize, existing.packUnit?.let { UnitKey.fromKey(it) }),
            newItemForm = null,
        )
    }

    fun save(draft: BillDraft, allItems: List<Item>, shops: List<Shop>, billPages: List<ByteArray> = emptyList()): String {
        val items = allItems.filter { !it.isDeleted }.associateBy { it.id }
        val activeLines = draft.lines.filter { !it.skip }
        check(activeLines.none { problem(it, items) != null }) { "Purchase has lines that cannot be saved" }
        val itemActions = ItemActions(hid, actor)
        val purchaseRef = Fs.purchases(hid).document()
        val dateText = draft.date.toString()
        val core = mutableListOf<Op>()
        val extra = mutableListOf<Op>()

        val knownShop = existingShop(draft, shops)
        val shopId = draft.shopId ?: knownShop?.id ?: run {
            val ref = Fs.shops(hid).document()
            val aliases = listOfNotNull(draft.printedShopName?.trim()?.takeIf { it.isNotEmpty() && !it.equals(draft.shopName.trim(), ignoreCase = true) })
            core += Op(1) { it.set(ref, mapOf("name" to draft.shopName.trim(), "aliases" to aliases)) }
            ref.id
        }
        val printed = draft.printedShopName?.trim()?.takeIf { it.isNotEmpty() }
        if (knownShop != null && printed != null &&
            !knownShop.name.trim().equals(printed, ignoreCase = true) && knownShop.aliases.none { it.trim().equals(printed, ignoreCase = true) }
        ) {
            core += Op(1) { it.update(Fs.shops(hid).document(knownShop.id), "aliases", FieldValue.arrayUnion(printed)) }
        }

        val resolved = activeLines.map { resolve(it, items, itemActions) }
        resolved.forEach { r ->
            r.newItemForm?.let { form -> core += Op(2) { itemActions.addItemTo(it, Fs.items(hid).document(r.itemId), form, null) } }
        }
        resolved.groupBy { it.itemId }.forEach { (itemId, group) ->
            val existing = group.first().existing
            val itemUnit = group.first().itemUnit
            val delta = group.sumOf { it.delta }
            val price = group.sumOf { it.line.price }
            val unitPrice = PricePerUnit.of(price, delta, itemUnit, existing?.packSize, existing?.packUnit?.let { UnitKey.fromKey(it) })
            val update = hashMapOf<String, Any?>(
                "quantity" to FieldValue.increment(delta),
                "lastPrice" to if (delta > 0) price / delta else price,
                "lastPricePerUnit" to unitPrice?.value,
                "lastPriceBasis" to unitPrice?.basis?.name,
                "lastShopId" to shopId,
                "inCart" to false,
                "updated" to FieldValue.serverTimestamp(),
            )
            if (existing != null && existing.onBuyList) {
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
            core += Op(1) { it.update(Fs.items(hid).document(itemId), update) }
            val before = existing?.quantity ?: 0.0
            val change = FieldChange("quantity", existing?.quantity?.let(Units::format) ?: "0", Units.format(before + delta))
            extra += Op(1) { itemActions.history(it, itemId, ItemActions.HISTORY_PURCHASED, listOf(change)) }
        }

        val lines = mutableListOf<PurchaseLine>()
        resolved.forEachIndexed { index, r ->
            val line = r.line
            val existing = r.existing
            val previous = existing?.lastPricePerUnit?.takeIf { existing.lastPriceBasis == r.unitPrice?.basis?.name }
            val priceData = mapOf(
                "itemId" to r.itemId,
                "shopId" to shopId,
                "date" to dateText,
                "price" to line.price,
                "quantity" to r.delta,
                "unit" to r.itemUnit.key,
                "mrp" to line.mrp,
                "pricePerUnit" to r.unitPrice?.value,
                "basis" to r.unitPrice?.basis?.name,
                "purchaseId" to purchaseRef.id,
            )
            extra += Op(1) { it.set(Fs.prices(hid).document(priceId(purchaseRef.id, index)), priceData) }
            val learnKey = BillMatcher.learnKey(line.text)
            val corrected = line.itemId != line.suggestedItemId || r.existing == null
            if (draft.source == Purchase.SOURCE_BILL && corrected && learnKey.isNotBlank()) {
                val matchRef = Fs.billMatches(hid).document(matchId(shopId, learnKey))
                extra += Op(1) { it.set(matchRef, mapOf("shopId" to shopId, "text" to learnKey, "itemId" to r.itemId)) }
            }
            lines += PurchaseLine(
                itemId = r.itemId,
                text = line.text,
                name = r.name,
                quantity = line.quantity,
                unit = r.lineUnit.key,
                price = line.price,
                mrp = line.mrp,
                planned = r.existing?.onBuyList == true,
                stockDelta = r.delta,
                prevOnBuyList = r.existing?.onBuyList ?: false,
                prevNeeded = r.existing?.neededQuantity ?: 0.0,
                prevUrgent = r.existing?.urgent ?: false,
                prevClaimedBy = r.existing?.claimedBy,
                prevClaimedByName = r.existing?.claimedByName,
                prevInCart = r.existing?.inCart ?: false,
                newItem = r.existing == null,
                perUnit = r.unitPrice?.value,
                basis = r.unitPrice?.basis?.name,
                previousPerUnit = previous,
                categoryId = r.categoryId,
            )
        }
        val boughtIds = resolved.mapTo(HashSet()) { it.itemId }
        val missed = allItems.filter { it.onBuyList && !it.isDeleted && !it.archived && it.id !in boughtIds }
            .map { mapOf("itemId" to it.id, "name" to it.name) }
        val shopName = knownShop?.name?.trim() ?: draft.shopName.trim()
        val pages = billPages.filter { it.isNotEmpty() && it.size <= BILL_PAGE_MAX_BYTES }.take(MAX_BILL_PAGES)
        pages.forEachIndexed { page, bytes ->
            val pageData = mapOf(
                "purchaseId" to purchaseRef.id,
                "page" to page,
                "data" to Blob.fromBytes(bytes),
                "by" to actor.uid,
                "at" to FieldValue.serverTimestamp(),
            )
            core += Op(1) { it.set(billImageRef(purchaseRef.id, page), pageData) }
        }
        val billData = if (pages.isEmpty()) emptyMap() else mapOf(
            "billPages" to pages.size,
            "billBytes" to pages.sumOf { it.size.toLong() },
            "billAt" to FieldValue.serverTimestamp(),
        )
        val purchaseData = billData + mapOf(
            "date" to dateText,
            "shopId" to shopId,
            "shopName" to shopName,
            "total" to draft.effectiveTotal,
            "source" to draft.source,
            "addedBy" to actor.uid,
            "addedByName" to actor.name,
            "duplicateKey" to duplicateKey(draft, shopId),
            "lines" to lines.map { it.toMap() },
            "missed" to missed,
            "at" to FieldValue.serverTimestamp(),
        )
        core += Op(1) { it.set(purchaseRef, purchaseData) }
        core += Op(1) { ActivityLog.add(it, hid, actor, ActivityLog.PURCHASE_SAVED, shopName) }

        val batches = OpBatches.split(core, extra, MAX_BATCH_OPS) { it.size }
        batches.forEachIndexed { index, ops ->
            val batch = Fs.db.batch()
            ops.forEach { it.write(batch) }
            batch.commitInBackground(TAG, if (index == 0) "save purchase" else "save purchase details")
        }
        AppLog.i(TAG, "Purchase saved with ${lines.size} lines in ${batches.size} batches")
        return purchaseRef.id
    }

    private fun priceId(purchaseId: String, index: Int): String = "${purchaseId}_$index"

    private fun billImageRef(purchaseId: String, page: Int): DocumentReference = Fs.billImages(hid).document(billImageId(purchaseId, page))

    suspend fun undo(purchase: Purchase, allItems: List<Item>): Boolean {
        val known = allItems.mapTo(HashSet()) { it.id }
        val purchaseRef = Fs.purchases(hid).document(purchase.id)
        val itemActions = ItemActions(hid, actor)
        val priceRefs = (purchase.lines.indices.map { Fs.prices(hid).document(priceId(purchase.id, it)) } + legacyPriceRefs(purchase.id))
            .distinctBy { it.path }
        val linesByItem = purchase.lines
            .mapNotNull { line -> line.itemId?.takeIf { it in known }?.let { it to line } }
            .groupBy({ it.first }, { it.second })
        val task = Fs.db.runTransaction { transaction ->
            val stillSaved = transaction.get(purchaseRef).exists()
            if (stillSaved) {
                val snapshots = linesByItem.keys.associateWith { transaction.get(Fs.items(hid).document(it)) }
                linesByItem.forEach { (itemId, itemLines) ->
                    val snapshot = snapshots.getValue(itemId)
                    if (!snapshot.exists()) return@forEach
                    val delta = itemLines.sumOf { it.stockDelta }
                    val before = snapshot.dblOr("quantity").coerceAtLeast(0.0)
                    val after = (before - delta).coerceAtLeast(0.0)
                    val update = hashMapOf<String, Any?>("quantity" to after, "updated" to FieldValue.serverTimestamp())
                    itemLines.firstOrNull { it.planned }?.let { planned ->
                        update["onBuyList"] = planned.prevOnBuyList
                        update["neededQuantity"] = planned.prevNeeded
                        if (planned.prevUrgent != null) {
                            update["urgent"] = planned.prevUrgent
                            update["claimedBy"] = planned.prevClaimedBy
                            update["claimedByName"] = planned.prevClaimedByName
                        }
                    }
                    itemLines.firstNotNullOfOrNull { it.prevInCart }?.let { update["inCart"] = it }
                    val createdHere = itemLines.all { it.newItem }
                    val removeCreated = createdHere && after <= EMPTY_STOCK && snapshot.getBoolean("onBuyList") != true && snapshot.get("deletedAt") == null
                    if (removeCreated) update["deletedAt"] = FieldValue.serverTimestamp()
                    transaction.update(snapshot.reference, update)
                    val change = FieldChange("quantity", Units.format(before), Units.format(after))
                    transaction.set(Fs.history(hid, itemId).document(), itemActions.historyData(ItemActions.HISTORY_PURCHASE_UNDONE, listOf(change)))
                    if (removeCreated) transaction.set(Fs.history(hid, itemId).document(), itemActions.historyData(ItemActions.HISTORY_DELETED))
                }
                priceRefs.forEach { transaction.delete(it) }
                (0 until purchase.billPages).forEach { transaction.delete(billImageRef(purchase.id, it)) }
                transaction.delete(purchaseRef)
                transaction.set(Fs.activity(hid).document(), ActivityLog.entry(actor, ActivityLog.PURCHASE_UNDONE, purchase.shopName.orEmpty()))
            }
            stillSaved
        }
        val undone = withTimeoutOrNull(UNDO_TIMEOUT_MS) { task.await() } ?: throw IllegalStateException("Undo not confirmed in time")
        AppLog.i(TAG, if (undone) "Purchase undone" else "Purchase was already undone")
        return undone
    }

    private suspend fun legacyPriceRefs(purchaseId: String): List<DocumentReference> = try {
        withTimeoutOrNull(10_000) {
            Fs.prices(hid).whereEqualTo("purchaseId", purchaseId).get().await().documents.map { it.reference }
        }.orEmpty()
    } catch (error: FirebaseFirestoreException) {
        AppLog.w(TAG, "Could not look up older price records", error)
        emptyList()
    }

    companion object {
        const val MAX_BILL_PAGES = 8
        const val BILL_PAGE_MAX_BYTES = 110_000

        fun billImageId(purchaseId: String, page: Int): String = "${purchaseId}_$page"

        private const val TAG = "Purchases"
        private const val MAX_BATCH_OPS = 450
        private const val UNDO_TIMEOUT_MS = 20_000L
        private const val EMPTY_STOCK = 0.0001
    }
}

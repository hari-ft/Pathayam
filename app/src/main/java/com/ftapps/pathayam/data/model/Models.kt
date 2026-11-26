package com.ftapps.pathayam.data.model

import com.ftapps.pathayam.data.blobBytes
import com.ftapps.pathayam.data.bool
import com.ftapps.pathayam.data.dbl
import com.ftapps.pathayam.data.dblOr
import com.ftapps.pathayam.data.instant
import com.ftapps.pathayam.data.lng
import com.ftapps.pathayam.data.mapList
import com.ftapps.pathayam.data.str
import com.ftapps.pathayam.data.strList
import com.ftapps.pathayam.data.strOr
import com.google.firebase.firestore.DocumentSnapshot
import java.time.Instant
import java.time.LocalDate

data class UserProfile(
    val uid: String,
    val name: String,
    val mobile: String,
    val email: String,
    val photo: ByteArray?,
    val householdIds: List<String>,
) {
    override fun equals(other: Any?): Boolean =
        other is UserProfile && other.uid == uid && other.name == name && other.mobile == mobile &&
            other.email == email && other.householdIds == householdIds &&
            (other.photo?.contentEquals(photo) ?: (photo == null))

    override fun hashCode(): Int = uid.hashCode() * 31 + householdIds.hashCode()

    companion object {
        fun from(doc: DocumentSnapshot): UserProfile = UserProfile(
            uid = doc.id,
            name = doc.strOr("name"),
            mobile = doc.strOr("mobile"),
            email = doc.strOr("email"),
            photo = doc.blobBytes("photo"),
            householdIds = doc.strList("householdIds"),
        )
    }
}

data class Household(
    val id: String,
    val name: String,
    val ownerId: String,
    val inviteCode: String,
    val monthlyBudget: Double,
    val recycleBinDays: Int,
    val billImageMonths: Int = DEFAULT_BILL_MONTHS,
) {
    companion object {
        const val DEFAULT_BIN_DAYS = 30
        const val DEFAULT_BILL_MONTHS = 12
        const val BILL_MONTHS_FOREVER = 0
        val BILL_MONTH_OPTIONS = listOf(3, 6, 12, 24, BILL_MONTHS_FOREVER)

        fun from(doc: DocumentSnapshot): Household = Household(
            id = doc.id,
            name = doc.strOr("name"),
            ownerId = doc.strOr("ownerId"),
            inviteCode = doc.strOr("inviteCode"),
            monthlyBudget = doc.dblOr("monthlyBudget"),
            recycleBinDays = (doc.lng("recycleBinDays") ?: DEFAULT_BIN_DAYS.toLong()).toInt(),
            billImageMonths = (doc.lng("billImageMonths") ?: DEFAULT_BILL_MONTHS.toLong()).toInt(),
        )
    }
}

data class Member(val uid: String, val displayName: String, val joinedAt: Instant?) {
    companion object {
        fun from(doc: DocumentSnapshot): Member =
            Member(doc.id, doc.strOr("displayName"), doc.instant("joinedAt"))
    }
}

data class Subcategory(val id: String, val name: String)

data class Category(val id: String, val name: String, val sortOrder: Int, val subcategories: List<Subcategory>) {
    companion object {
        const val OTHER_ID = "other"

        fun from(doc: DocumentSnapshot): Category = Category(
            id = doc.id,
            name = doc.strOr("name"),
            sortOrder = (doc.lng("sortOrder") ?: 0L).toInt(),
            subcategories = doc.mapList("subcategories").mapNotNull { map ->
                val id = map["id"] as? String ?: return@mapNotNull null
                Subcategory(id, map["name"] as? String ?: "")
            },
        )
    }
}

data class Shop(val id: String, val name: String, val aliases: List<String>) {
    companion object {
        fun from(doc: DocumentSnapshot): Shop = Shop(doc.id, doc.strOr("name"), doc.strList("aliases"))
    }
}

data class Item(
    val id: String,
    val name: String,
    val nameKey: String,
    val categoryId: String,
    val subcategoryId: String?,
    val hasThumbnail: Boolean,
    val thumbBytes: Long,
    val quantity: Double,
    val unit: String,
    val packSize: Double?,
    val packUnit: String?,
    val location: String?,
    val notes: String?,
    val onBuyList: Boolean,
    val neededQuantity: Double,
    val urgent: Boolean,
    val claimedBy: String?,
    val claimedByName: String?,
    val inCart: Boolean,
    val usualShopId: String?,
    val lastPrice: Double?,
    val lastPricePerUnit: Double?,
    val lastPriceBasis: String?,
    val lastShopId: String?,
    val favourite: Boolean,
    val archived: Boolean,
    val deletedAt: Instant?,
    val mergedInto: String?,
    val addedBy: String?,
    val addedByName: String?,
    val created: Instant?,
    val updated: Instant?,
    val pendingWrites: Boolean,
    val storedQuantity: Double = quantity,
    val thumbVersion: Long = thumbBytes,
) {
    val isDeleted: Boolean get() = deletedAt != null

    companion object {
        fun from(doc: DocumentSnapshot): Item = Item(
            id = doc.id,
            name = doc.strOr("name"),
            nameKey = doc.strOr("nameKey"),
            categoryId = doc.str("categoryId") ?: Category.OTHER_ID,
            subcategoryId = doc.str("subcategoryId"),
            hasThumbnail = doc.bool("hasThumbnail"),
            thumbBytes = doc.lng("thumbBytes") ?: 0L,
            quantity = doc.dblOr("quantity").coerceAtLeast(0.0),
            unit = doc.str("unit") ?: "pcs",
            packSize = doc.dbl("packSize"),
            packUnit = doc.str("packUnit"),
            location = doc.str("location"),
            notes = doc.str("notes"),
            onBuyList = doc.bool("onBuyList"),
            neededQuantity = doc.dblOr("neededQuantity"),
            urgent = doc.bool("urgent"),
            claimedBy = doc.str("claimedBy"),
            claimedByName = doc.str("claimedByName"),
            inCart = doc.bool("inCart"),
            usualShopId = doc.str("usualShopId"),
            lastPrice = doc.dbl("lastPrice"),
            lastPricePerUnit = doc.dbl("lastPricePerUnit"),
            lastPriceBasis = doc.str("lastPriceBasis"),
            lastShopId = doc.str("lastShopId"),
            favourite = doc.bool("favourite"),
            archived = doc.bool("archived"),
            deletedAt = doc.instant("deletedAt"),
            mergedInto = doc.str("mergedInto"),
            addedBy = doc.str("addedBy"),
            addedByName = doc.str("addedByName"),
            created = doc.instant("created"),
            updated = doc.instant("updated"),
            pendingWrites = doc.metadata.hasPendingWrites(),
            storedQuantity = doc.dblOr("quantity"),
            thumbVersion = doc.lng("thumbVersion") ?: (doc.lng("thumbBytes") ?: 0L),
        )
    }
}

data class FieldChange(val field: String, val from: String?, val to: String?)

data class HistoryEntry(
    val id: String,
    val at: Instant?,
    val by: String,
    val byName: String,
    val action: String,
    val changes: List<FieldChange>,
) {
    companion object {
        fun from(doc: DocumentSnapshot): HistoryEntry = HistoryEntry(
            id = doc.id,
            at = doc.instant("at"),
            by = doc.strOr("by"),
            byName = doc.strOr("byName"),
            action = doc.strOr("action"),
            changes = doc.mapList("changes").map {
                FieldChange(it["field"] as? String ?: "", it["from"] as? String, it["to"] as? String)
            },
        )
    }
}

data class Comment(val id: String, val text: String, val by: String, val byName: String, val at: Instant?) {
    companion object {
        fun from(doc: DocumentSnapshot): Comment =
            Comment(doc.id, doc.strOr("text"), doc.strOr("by"), doc.strOr("byName"), doc.instant("at"))
    }
}

data class ListLine(val itemId: String, val quantity: Double, val unit: String) {
    fun toMap(): Map<String, Any?> = mapOf("itemId" to itemId, "quantity" to quantity, "unit" to unit)

    companion object {
        fun from(map: Map<String, Any?>): ListLine? {
            val itemId = map["itemId"] as? String ?: return null
            return ListLine(itemId, (map["quantity"] as? Number)?.toDouble() ?: 1.0, map["unit"] as? String ?: "pcs")
        }
    }
}

data class Template(val id: String, val name: String, val lines: List<ListLine>) {
    companion object {
        fun from(doc: DocumentSnapshot): Template =
            Template(doc.id, doc.strOr("name"), doc.mapList("lines").mapNotNull(ListLine::from))
    }
}

data class Dish(val id: String, val name: String, val lines: List<ListLine>) {
    companion object {
        fun from(doc: DocumentSnapshot): Dish =
            Dish(doc.id, doc.strOr("name"), doc.mapList("lines").mapNotNull(ListLine::from))
    }
}

data class PurchaseLine(
    val itemId: String?,
    val text: String,
    val name: String,
    val quantity: Double,
    val unit: String,
    val price: Double,
    val mrp: Double?,
    val planned: Boolean,
    val stockDelta: Double,
    val prevOnBuyList: Boolean,
    val prevNeeded: Double,
    val newItem: Boolean,
    val perUnit: Double?,
    val basis: String?,
    val previousPerUnit: Double?,
    val categoryId: String?,
    val prevUrgent: Boolean? = null,
    val prevClaimedBy: String? = null,
    val prevClaimedByName: String? = null,
    val prevInCart: Boolean? = null,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "itemId" to itemId,
        "text" to text,
        "name" to name,
        "quantity" to quantity,
        "unit" to unit,
        "price" to price,
        "mrp" to mrp,
        "planned" to planned,
        "stockDelta" to stockDelta,
        "prevOnBuyList" to prevOnBuyList,
        "prevNeeded" to prevNeeded,
        "newItem" to newItem,
        "perUnit" to perUnit,
        "basis" to basis,
        "previousPerUnit" to previousPerUnit,
        "categoryId" to categoryId,
        "prevUrgent" to prevUrgent,
        "prevClaimedBy" to prevClaimedBy,
        "prevClaimedByName" to prevClaimedByName,
        "prevInCart" to prevInCart,
    )

    companion object {
        fun from(map: Map<String, Any?>): PurchaseLine = PurchaseLine(
            itemId = map["itemId"] as? String,
            text = map["text"] as? String ?: "",
            name = map["name"] as? String ?: "",
            quantity = (map["quantity"] as? Number)?.toDouble() ?: 0.0,
            unit = map["unit"] as? String ?: "pcs",
            price = (map["price"] as? Number)?.toDouble() ?: 0.0,
            mrp = (map["mrp"] as? Number)?.toDouble(),
            planned = map["planned"] as? Boolean ?: false,
            stockDelta = (map["stockDelta"] as? Number)?.toDouble() ?: 0.0,
            prevOnBuyList = map["prevOnBuyList"] as? Boolean ?: false,
            prevNeeded = (map["prevNeeded"] as? Number)?.toDouble() ?: 0.0,
            newItem = map["newItem"] as? Boolean ?: false,
            perUnit = (map["perUnit"] as? Number)?.toDouble(),
            basis = map["basis"] as? String,
            previousPerUnit = (map["previousPerUnit"] as? Number)?.toDouble(),
            categoryId = map["categoryId"] as? String,
            prevUrgent = map["prevUrgent"] as? Boolean,
            prevClaimedBy = map["prevClaimedBy"] as? String,
            prevClaimedByName = map["prevClaimedByName"] as? String,
            prevInCart = map["prevInCart"] as? Boolean,
        )
    }
}

data class MissedItem(val itemId: String, val name: String)

data class Purchase(
    val id: String,
    val date: LocalDate,
    val shopId: String?,
    val shopName: String?,
    val total: Double,
    val source: String,
    val addedBy: String,
    val addedByName: String,
    val duplicateKey: String,
    val lines: List<PurchaseLine>,
    val missed: List<MissedItem>,
    val at: Instant?,
    val pendingWrites: Boolean,
    val billPages: Int = 0,
    val billBytes: Long = 0,
    val billRemoved: Boolean = false,
) {
    companion object {
        const val SOURCE_BILL = "bill"
        const val SOURCE_MANUAL = "manual"

        fun from(doc: DocumentSnapshot): Purchase = Purchase(
            id = doc.id,
            date = doc.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
            shopId = doc.str("shopId"),
            shopName = doc.str("shopName"),
            total = doc.dblOr("total"),
            source = doc.str("source") ?: SOURCE_MANUAL,
            addedBy = doc.strOr("addedBy"),
            addedByName = doc.strOr("addedByName"),
            duplicateKey = doc.strOr("duplicateKey"),
            lines = doc.mapList("lines").map(PurchaseLine::from),
            missed = doc.mapList("missed").mapNotNull { map ->
                val id = map["itemId"] as? String ?: return@mapNotNull null
                MissedItem(id, map["name"] as? String ?: "")
            },
            at = doc.instant("at"),
            pendingWrites = doc.metadata.hasPendingWrites(),
            billPages = (doc.lng("billPages") ?: 0L).toInt().coerceIn(0, 8),
            billBytes = doc.lng("billBytes") ?: 0L,
            billRemoved = doc.getBoolean("billRemoved") == true,
        )
    }
}

data class PriceRecord(
    val id: String,
    val itemId: String,
    val shopId: String?,
    val date: LocalDate,
    val price: Double,
    val quantity: Double,
    val unit: String,
    val mrp: Double?,
    val pricePerUnit: Double?,
    val basis: String?,
    val purchaseId: String?,
) {
    companion object {
        fun from(doc: DocumentSnapshot): PriceRecord = PriceRecord(
            id = doc.id,
            itemId = doc.strOr("itemId"),
            shopId = doc.str("shopId"),
            date = doc.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
            price = doc.dblOr("price"),
            quantity = doc.dblOr("quantity", 1.0),
            unit = doc.str("unit") ?: "pcs",
            mrp = doc.dbl("mrp"),
            pricePerUnit = doc.dbl("pricePerUnit"),
            basis = doc.str("basis"),
            purchaseId = doc.str("purchaseId"),
        )
    }
}

data class BillMatch(val id: String, val shopId: String, val text: String, val itemId: String) {
    companion object {
        fun from(doc: DocumentSnapshot): BillMatch =
            BillMatch(doc.id, doc.strOr("shopId"), doc.strOr("text"), doc.strOr("itemId"))
    }
}

data class Refill(val id: String, val name: String, val lastRefill: LocalDate, val gapDays: Int, val notes: String?) {
    companion object {
        fun from(doc: DocumentSnapshot): Refill = Refill(
            id = doc.id,
            name = doc.strOr("name"),
            lastRefill = doc.str("lastRefill")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
            gapDays = (doc.lng("gapDays") ?: 30L).toInt(),
            notes = doc.str("notes"),
        )
    }
}

data class Appliance(
    val id: String,
    val name: String,
    val purchaseDate: LocalDate?,
    val warrantyEnd: LocalDate?,
    val nextService: LocalDate?,
    val notes: String?,
) {
    companion object {
        fun from(doc: DocumentSnapshot): Appliance = Appliance(
            id = doc.id,
            name = doc.strOr("name"),
            purchaseDate = doc.str("purchaseDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            warrantyEnd = doc.str("warrantyEnd")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            nextService = doc.str("nextService")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            notes = doc.str("notes"),
        )
    }
}

data class Loan(
    val id: String,
    val what: String,
    val withWhom: String,
    val lent: Boolean,
    val date: LocalDate,
    val returned: Boolean,
    val returnBy: LocalDate? = null,
) {
    companion object {
        fun from(doc: DocumentSnapshot): Loan = Loan(
            id = doc.id,
            what = doc.strOr("what"),
            withWhom = doc.strOr("withWhom"),
            lent = doc.bool("lent"),
            date = doc.str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
            returned = doc.bool("returned"),
            returnBy = doc.str("returnBy")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
    }
}

data class ActivityEntry(
    val id: String,
    val at: Instant?,
    val by: String,
    val byName: String,
    val action: String,
    val target: String,
) {
    companion object {
        fun from(doc: DocumentSnapshot): ActivityEntry = ActivityEntry(
            id = doc.id,
            at = doc.instant("at"),
            by = doc.strOr("by"),
            byName = doc.strOr("byName"),
            action = doc.strOr("action"),
            target = doc.strOr("target"),
        )
    }
}

data class AppVersionConfig(val latestVersion: Long, val minVersion: Long, val note: String?) {
    companion object {
        fun from(doc: DocumentSnapshot): AppVersionConfig = AppVersionConfig(
            latestVersion = doc.lng("latestVersion") ?: 0L,
            minVersion = doc.lng("minVersion") ?: 0L,
            note = doc.str("note"),
        )
    }
}

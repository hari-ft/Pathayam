package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.Purchase
import com.ftapps.pathayam.data.model.Shop
import com.ftapps.pathayam.domain.bill.BillMatcher
import com.ftapps.pathayam.domain.bill.MatchCandidate
import com.ftapps.pathayam.domain.bill.MatchSource
import com.ftapps.pathayam.domain.bill.NameSize
import com.ftapps.pathayam.domain.bill.ParsedBill
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.UnitKind
import com.ftapps.pathayam.domain.units.Units
import java.time.LocalDate

object DraftBuilder {
    private const val SHOP_MATCH = 0.8

    fun matchShop(printed: String?, shops: List<Shop>): Shop? {
        if (printed.isNullOrBlank()) return null
        return shops.map { shop ->
            shop to (listOf(shop.name) + shop.aliases).maxOf { BillMatcher.similarity(printed, it) }
        }.filter { it.second >= SHOP_MATCH }.maxByOrNull { it.second }?.first
    }

    fun knownShopNames(shops: List<Shop>): List<String> = shops.flatMap { listOf(it.name) + it.aliases }

    fun fromParsed(hid: String, parsed: ParsedBill, shop: Shop?, learned: Map<String, String>, items: List<Item>): BillDraft {
        val candidates = items.filter { !it.isDeleted }.map { MatchCandidate(it.id, it.name, it.onBuyList) }
        val byId = items.associateBy { it.id }
        val lines = parsed.lines.mapIndexed { index, line ->
            val match = BillMatcher.match(line.text, learned, candidates)
            val item = match.itemId?.let(byId::get)
            val parsedUnit = line.unitText?.let { Units.parseUnit(it) }
            val sized = NameSize.lineQuantity(line.text, line.quantity, parsedUnit, item?.unit?.let(UnitKey::fromKey))
            DraftLine(
                key = index.toLong(),
                text = line.text,
                itemId = match.itemId,
                suggestedItemId = match.itemId,
                confidence = match.confidence,
                source = match.source,
                quantity = sized.quantity,
                unit = sized.unit.key,
                price = line.amount,
                mrp = line.mrp,
                newName = if (match.itemId == null) cleanName(line.text) else null,
                unitFromBill = parsedUnit != null || sized.unit.kind != UnitKind.COUNT,
            )
        }
        return BillDraft(
            hid = hid,
            source = Purchase.SOURCE_BILL,
            shopId = shop?.id,
            shopName = shop?.name ?: parsed.shopName.orEmpty(),
            printedShopName = parsed.shopName,
            date = parsed.date ?: LocalDate.now(),
            total = parsed.total,
            lines = lines,
        )
    }

    fun manual(hid: String, cart: List<Item>, shops: List<Shop>): BillDraft = manualDraft(hid, cart, usualShop(cart, shops))

    private fun usualShop(cart: List<Item>, shops: List<Shop>): Shop? {
        val byId = shops.associateBy { it.id }
        return cart.firstNotNullOfOrNull { item -> item.usualShopId?.let(byId::get) }
    }

    fun shopByName(name: String, shops: List<Shop>): Shop? {
        val wanted = name.trim()
        if (wanted.isEmpty()) return null
        return shops.firstOrNull { shop -> shop.name.trim().equals(wanted, ignoreCase = true) } ?: shops.firstOrNull { shop -> shop.aliases.any { it.trim().equals(wanted, ignoreCase = true) } }
    }

    private fun manualDraft(hid: String, cart: List<Item>, shop: Shop?): BillDraft = BillDraft(
        hid = hid,
        source = Purchase.SOURCE_MANUAL,
        shopId = shop?.id,
        shopName = shop?.name.orEmpty(),
        printedShopName = null,
        date = LocalDate.now(),
        total = null,
        lines = cart.mapIndexed { index, item ->
            val quantity = if (item.neededQuantity > 0) item.neededQuantity else 1.0
            DraftLine(
                key = index.toLong(),
                text = item.name,
                itemId = item.id,
                suggestedItemId = item.id,
                confidence = 1.0,
                source = MatchSource.BUY_LIST,
                quantity = quantity,
                unit = item.unit,
                price = (item.lastPrice ?: 0.0) * quantity,
                mrp = null,
                newName = null,
            )
        },
    )

    fun cleanName(text: String): String =
        text.trim().lowercase().split(Regex("\\s+")).joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
}

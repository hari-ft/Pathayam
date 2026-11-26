package com.ftapps.pathayam.data

import com.ftapps.pathayam.domain.bill.MatchSource
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DraftCodecTest {

    private val draft = BillDraft(
        hid = "h1",
        source = "bill",
        shopId = null,
        shopName = "Fresh Mart",
        printedShopName = "FRESH MART PVT LTD",
        date = LocalDate.of(2026, 11, 20),
        total = 245.5,
        lines = listOf(
            DraftLine(0, "AMUL BUTTER 100G", "i1", "i1", 0.92, MatchSource.BUY_LIST, 100.0, "g", 58.0, 60.0, null, unitFromBill = true),
            DraftLine(1, "PHENYL", null, null, 0.2, MatchSource.NONE, 1.0, "pcs", 90.0, null, "Phenyl", newCategoryId = "cleaning", skip = true),
        ),
    )

    @Test
    fun roundTripKeepsEveryField() {
        assertEquals(draft, DraftCodec.decode(DraftCodec.encode(draft)))
    }

    @Test
    fun roundTripKeepsMissingTotalAndShop() {
        val manual = draft.copy(source = "manual", shopId = "s1", printedShopName = null, total = null, lines = emptyList())
        assertEquals(manual, DraftCodec.decode(DraftCodec.encode(manual)))
    }

    @Test
    fun brokenOrForeignTextGivesNull() {
        assertNull(DraftCodec.decode("not json"))
        assertNull(DraftCodec.decode("{\"format\":99}"))
        assertNull(DraftCodec.decode("{\"format\":1,\"hid\":\"h\"}"))
    }
}

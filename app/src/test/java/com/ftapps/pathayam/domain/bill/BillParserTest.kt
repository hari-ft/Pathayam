package com.ftapps.pathayam.domain.bill

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BillParserTest {

    private fun rows(text: String): List<String> = text.trimIndent().lines()

    private fun assertLine(
        line: ParsedBillLine,
        text: String,
        quantity: Double,
        unit: String?,
        unitPrice: Double,
        amount: Double,
        mrp: Double?,
    ) {
        assertEquals("text", text, line.text)
        assertEquals("quantity of $text", quantity, line.quantity, 0.0005)
        assertEquals("unit of $text", unit, line.unitText)
        assertEquals("price of $text", unitPrice, line.unitPrice!!, 0.005)
        assertEquals("amount of $text", amount, line.amount, 0.005)
        if (mrp == null) assertNull("mrp of $text", line.mrp) else assertEquals("mrp of $text", mrp, line.mrp!!, 0.005)
    }

    private val dmart = rows(
        """
        AVENUE SUPERMARTS LTD
        DMart - Whitefield
        GSTIN: 29AACCA8432H1ZP
        Bill No: 12345   Bill Dt: 26/11/2026 18:42
        Particulars        Qty   N/Rate   Value
        TATA SALT 1KG      1     28.00    28.00
        SUGAR 1 KG         2     45.00    90.00
        TOOR DAL 1KG       1     152.00   152.00
        SAFFOLA GOLD OIL 5L 1    1,050.00 1,050.00
        Items: 4  Qty: 5
        Total: 1,320.00
        You Saved Rs 45.00
        CASH  1,500.00
        Change 180.00
        """
    )

    @Test
    fun dmartStyleBill() {
        val bill = BillParser.parse(dmart)
        assertEquals("AVENUE SUPERMARTS LTD", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 26), bill.date)
        assertEquals(1320.0, bill.total!!, 0.001)
        assertEquals(4, bill.lines.size)
        assertLine(bill.lines[0], "TATA SALT 1KG", 1.0, null, 28.0, 28.0, null)
        assertLine(bill.lines[1], "SUGAR 1 KG", 2.0, null, 45.0, 90.0, null)
        assertLine(bill.lines[2], "TOOR DAL 1KG", 1.0, null, 152.0, 152.0, null)
        assertLine(bill.lines[3], "SAFFOLA GOLD OIL 5L", 1.0, null, 1050.0, 1050.0, null)
    }

    @Test
    fun knownShopNameIsPreferred() {
        val bill = BillParser.parse(dmart, listOf("Reliance Smart", "DMart"))
        assertEquals("DMart", bill.shopName)
    }

    @Test
    fun unknownShopFallsBackToFirstRow() {
        val bill = BillParser.parse(dmart, listOf("Spencer's"))
        assertEquals("AVENUE SUPERMARTS LTD", bill.shopName)
    }

    @Test
    fun relianceStyleBillWithHsnAndMrp() {
        val bill = BillParser.parse(
            rows(
                """
                Reliance SMART
                Reliance Retail Ltd
                Koramangala, 80 Feet Road, Bengaluru 560034
                GSTIN 29AABCR1718E1ZL
                TAX INVOICE
                Invoice No: RS1234567890
                Date: 26-Nov-2026  Time: 11:05
                Description    HSN     Qty  MRP     Rate    Amount
                AASHIRVAAD ATTA 5KG 11010000 1 290.00 262.00 262.00
                AMUL BUTTER 100G 04051000 2 56.00 52.00 104.00
                FORTUNE SUNFLOWER OIL 1L 15121110 1 180.00 155.00 155.00
                Total Qty: 4
                Gross Amount 582.00
                Total Savings 61.00
                Net Payable 521.00
                CGST 2.5% 6.20
                SGST 2.5% 6.20
                """
            )
        )
        assertEquals("Reliance SMART", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 26), bill.date)
        assertEquals(521.0, bill.total!!, 0.001)
        assertEquals(3, bill.lines.size)
        assertLine(bill.lines[0], "AASHIRVAAD ATTA 5KG", 1.0, null, 262.0, 262.0, 290.0)
        assertLine(bill.lines[1], "AMUL BUTTER 100G", 2.0, null, 52.0, 104.0, 56.0)
        assertLine(bill.lines[2], "FORTUNE SUNFLOWER OIL 1L", 1.0, null, 155.0, 155.0, 180.0)
    }

    @Test
    fun moreStyleBillWithSerialsAndLooseWeights() {
        val bill = BillParser.parse(
            rows(
                """
                MORE SUPERMARKET
                Store: Jayanagar 4th Block
                Ph: 080-41234567
                Bill No : 4567 Counter: 2
                Date : 25.11.2026 Time: 19:10
                Sl Item Qty Rate Amount
                1 TATA SALT 1KG 1.000 28.00 28.00
                2 Onion 1.250 kg x 40.00 50.00
                3 TOMATO 0.512 KG 30.00 15.36
                4 AMUL TAAZA MILK 500ML 2.000 27.00 54.00
                Total Items : 4
                Net Amount Rs. 147.36
                UPI 147.36
                Thank you. Visit again
                """
            )
        )
        assertEquals("MORE SUPERMARKET", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 25), bill.date)
        assertEquals(147.36, bill.total!!, 0.001)
        assertEquals(4, bill.lines.size)
        assertLine(bill.lines[0], "TATA SALT 1KG", 1.0, null, 28.0, 28.0, null)
        assertLine(bill.lines[1], "Onion", 1.25, "kg", 40.0, 50.0, null)
        assertLine(bill.lines[2], "TOMATO", 0.512, "kg", 30.0, 15.36, null)
        assertLine(bill.lines[3], "AMUL TAAZA MILK 500ML", 2.0, null, 27.0, 54.0, null)
    }

    @Test
    fun kiranaThermalBillWithoutHeader() {
        val bill = BillParser.parse(
            rows(
                """
                SRI LAKSHMI GENERAL STORES
                12, 3rd Cross, Malleshwaram
                Ph: 9845012345
                Dt: 24/11/26
                Milk 2 x 27 54
                Bread 1 x 45 45
                Eggs 12 x 7 84
                Coriander 10
                Rice Sona Masoori 5 kg x 62.00 310.00
                -----------------
                TOTAL 503
                Cash 510  Bal 7
                """
            )
        )
        assertEquals("SRI LAKSHMI GENERAL STORES", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 24), bill.date)
        assertEquals(503.0, bill.total!!, 0.001)
        assertEquals(5, bill.lines.size)
        assertLine(bill.lines[0], "Milk", 2.0, null, 27.0, 54.0, null)
        assertLine(bill.lines[1], "Bread", 1.0, null, 45.0, 45.0, null)
        assertLine(bill.lines[2], "Eggs", 12.0, null, 7.0, 84.0, null)
        assertLine(bill.lines[3], "Coriander", 1.0, null, 10.0, 10.0, null)
        assertLine(bill.lines[4], "Rice Sona Masoori", 5.0, "kg", 62.0, 310.0, null)
    }

    @Test
    fun pharmacyTwoLineFormat() {
        val bill = BillParser.parse(
            rows(
                """
                APOLLO PHARMACY
                Shop No 5, MG Road, Pune - 411001
                DL No: MH-PZ3-123456
                GSTIN: 27AAACA1234B1Z5
                Bill No: AP/2026/8891
                Date: 2026-11-20
                Particulars Qty Rate Amount
                DOLO 650 TABLET 15S
                1 x 30.91 30.91
                VICKS VAPORUB 50G
                1 x 145.00 145.00
                BAND AID STRIPS
                2 x 25.00 50.00
                HSN 3004 12%
                Sub Total 225.91
                Discount 10% 22.59
                Net Amount 203.32
                """
            )
        )
        assertEquals("APOLLO PHARMACY", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 20), bill.date)
        assertEquals(203.32, bill.total!!, 0.001)
        assertEquals(3, bill.lines.size)
        assertLine(bill.lines[0], "DOLO 650 TABLET 15S", 1.0, null, 30.91, 30.91, null)
        assertLine(bill.lines[1], "VICKS VAPORUB 50G", 1.0, null, 145.0, 145.0, null)
        assertLine(bill.lines[2], "BAND AID STRIPS", 2.0, null, 25.0, 50.0, null)
    }

    @Test
    fun bakeryBillWithMrpThenRate() {
        val bill = BillParser.parse(
            rows(
                """
                IYENGAR'S BAKERY
                #45, 9th Main Road, BTM Layout
                26 Nov 2026 08:15 AM
                AMUL BUTTER 100G 56.00 52.00 1 52.00
                Veg Puff 2 x 20.00 40.00
                Plum Cake 250G 1 120.00 120.00
                Milk Bread 400G 45.00 45.00
                Grand Total ₹257.00
                Paid by GPay
                """
            )
        )
        assertEquals("IYENGAR'S BAKERY", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 26), bill.date)
        assertEquals(257.0, bill.total!!, 0.001)
        assertEquals(4, bill.lines.size)
        assertLine(bill.lines[0], "AMUL BUTTER 100G", 1.0, null, 52.0, 52.0, 56.0)
        assertLine(bill.lines[1], "Veg Puff", 2.0, null, 20.0, 40.0, null)
        assertLine(bill.lines[2], "Plum Cake 250G", 1.0, null, 120.0, 120.0, null)
        assertLine(bill.lines[3], "Milk Bread 400G", 1.0, null, 45.0, 45.0, null)
    }

    @Test
    fun thousandsCommasCurrencyAndOcrConfusions() {
        val bill = BillParser.parse(
            rows(
                """
                VIJAYA SUPER MARKET
                Bill Date: 21/11/2026
                Item Qty Price Value
                BASMATI RICE 5KG 2 Rs.6O5.00 1,21O.00
                SUNFLOWER OIL 1L 3 l55.00 465.00
                CASHEW 500G 1 Rs 450.00 Rs 450.00
                Total Amount Rs. 2,125.00
                Round Off 0.00
                """
            )
        )
        assertEquals("VIJAYA SUPER MARKET", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 21), bill.date)
        assertEquals(2125.0, bill.total!!, 0.001)
        assertEquals(3, bill.lines.size)
        assertLine(bill.lines[0], "BASMATI RICE 5KG", 2.0, null, 605.0, 1210.0, null)
        assertLine(bill.lines[1], "SUNFLOWER OIL 1L", 3.0, null, 155.0, 465.0, null)
        assertLine(bill.lines[2], "CASHEW 500G", 1.0, null, 450.0, 450.0, null)
    }

    @Test
    fun vegetableShopWithHsnNoiseAndTaxSummary() {
        val bill = BillParser.parse(
            rows(
                """
                Fresh Mart Fruits & Vegetables
                GST No: 29ABCDE1234F1Z5
                Invoice: FM-778   Nov 22, 2026
                Description Qty Price Value
                Potato 2.000 kg 30.00 60.00
                Banana Robusta 1 dozen 60.00 60.00
                Apple Shimla 0.750 kg 180.00 135.00
                HSN 0805 0%
                Green Chilli 0.100 kg 80.00 8.00
                Sub Total 263.00
                Amount Payable 263.00
                GST Summary
                0% 263.00 0.00 0.00 263.00
                Total 263.00
                """
            )
        )
        assertEquals("Fresh Mart Fruits & Vegetables", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 22), bill.date)
        assertEquals(263.0, bill.total!!, 0.001)
        assertEquals(4, bill.lines.size)
        assertLine(bill.lines[0], "Potato", 2.0, "kg", 30.0, 60.0, null)
        assertLine(bill.lines[1], "Banana Robusta", 1.0, "dozen", 60.0, 60.0, null)
        assertLine(bill.lines[2], "Apple Shimla", 0.75, "kg", 180.0, 135.0, null)
        assertLine(bill.lines[3], "Green Chilli", 0.1, "kg", 80.0, 8.0, null)
    }

    @Test
    fun medicalShopWithBatchExpiryAndMrpColumn() {
        val bill = BillParser.parse(
            rows(
                """
                WELLNESS MEDICALS
                Date 23-11-2026
                Particulars Batch Exp Qty MRP Amt
                Crocin Advance B12345 08/27 2 20.00 40.00
                Cetirizine 10mg C9988 11/26 10 1.80 18.00
                Total 58.00
                """
            )
        )
        assertEquals("WELLNESS MEDICALS", bill.shopName)
        assertEquals(LocalDate.of(2026, 11, 23), bill.date)
        assertEquals(58.0, bill.total!!, 0.001)
        assertEquals(2, bill.lines.size)
        assertLine(bill.lines[0], "Crocin Advance", 2.0, null, 20.0, 40.0, 20.0)
        assertLine(bill.lines[1], "Cetirizine 10mg", 10.0, null, 1.8, 18.0, 1.8)
    }

    @Test
    fun rowShapesWithoutHeader() {
        val bill = BillParser.parse(
            rows(
                """
                TATA SALT 1KG 1 28.00 28.00
                1 TATA SALT 1KG 1.000 28.00 28.00
                SUGAR 1 KG 2 45.00 90.00
                AMUL BUTTER 100G 56.00 52.00 1 52.00
                Onion 1.250 kg x 40.00 50.00
                TOMATO 0.512 KG 30.00 15.36
                Milk 2 x 27 54
                Good Day Biscuit
                1 x 45.00 45.00
                HSN 1006 5% 2.38 2.38
                Total 362.36
                """
            )
        )
        assertEquals(362.36, bill.total!!, 0.001)
        assertEquals(8, bill.lines.size)
        assertLine(bill.lines[0], "TATA SALT 1KG", 1.0, null, 28.0, 28.0, null)
        assertLine(bill.lines[1], "TATA SALT 1KG", 1.0, null, 28.0, 28.0, null)
        assertLine(bill.lines[2], "SUGAR 1 KG", 2.0, null, 45.0, 90.0, null)
        assertLine(bill.lines[3], "AMUL BUTTER 100G", 1.0, null, 52.0, 52.0, 56.0)
        assertLine(bill.lines[4], "Onion", 1.25, "kg", 40.0, 50.0, null)
        assertLine(bill.lines[5], "TOMATO", 0.512, "kg", 30.0, 15.36, null)
        assertLine(bill.lines[6], "Milk", 2.0, null, 27.0, 54.0, null)
        assertLine(bill.lines[7], "Good Day Biscuit", 1.0, null, 45.0, 45.0, null)
    }

    @Test
    fun dateFormats() {
        fun dateOf(row: String) = BillParser.parse(listOf("Shop", row)).date
        val expected = LocalDate.of(2026, 11, 26)
        assertEquals(expected, dateOf("Date: 26/11/2026"))
        assertEquals(expected, dateOf("Date: 26-11-2026 10:15"))
        assertEquals(expected, dateOf("Dt 26.11.2026"))
        assertEquals(expected, dateOf("Date 26/11/26"))
        assertEquals(expected, dateOf("Bill Date: 26-Nov-2026"))
        assertEquals(expected, dateOf("26 November 2026"))
        assertEquals(expected, dateOf("Nov 26, 2026 7:45 PM"))
        assertEquals(expected, dateOf("2026-11-26T10:15"))
        assertNull(dateOf("Time 10:15:30"))
    }

    @Test
    fun prefersDateOnDateRow() {
        val bill = BillParser.parse(listOf("Shop", "Printed 01/11/2026", "Bill Date: 26/11/2026"))
        assertEquals(LocalDate.of(2026, 11, 26), bill.date)
    }

    @Test
    fun totalPriorityAndExclusions() {
        val bill = BillParser.parse(
            listOf("Total Qty 5", "Total Items 3", "Sub Total 300.00", "TOTAL 300.00", "Total Savings 20.00", "Net Amount 280.00")
        )
        assertEquals(280.0, bill.total!!, 0.001)
        assertEquals(250.0, BillParser.parse(listOf("Sub Total 250.00", "You saved 10.00")).total!!, 0.001)
        assertEquals(99.5, BillParser.parse(listOf("Grand Total", "99.50")).total!!, 0.001)
        assertNull(BillParser.parse(listOf("Total Qty 5", "You saved 10.00")).total)
    }

    @Test
    fun skipsNonItemRows() {
        val bill = BillParser.parse(
            rows(
                """
                GSTIN 29AABCR1718E1ZL
                Invoice No 778 Cashier Ravi Counter 3
                Tel 080 2345 6789
                CGST 2.5% 10.00
                SGST 2.5% 10.00
                Round Off 0.20
                Discount 15.00
                Paytm 400.00
                Bengaluru 560041
                Thank you visit again
                """
            )
        )
        assertEquals(emptyList<ParsedBillLine>(), bill.lines)
    }
}

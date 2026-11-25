package com.ftapps.pathayam.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Random

class TextHelpersTest {

    @Test
    fun nameKeyNormalises() {
        assertEquals("toor dal", NameKey.of("  Toor   Dal "))
        assertEquals("haldirams bhujia", NameKey.of("Haldiram's Bhujia!"))
        assertEquals("rice 5kg", NameKey.of("Rice, 5kg."))
        assertEquals("a b", NameKey.of("a\t\n b"))
        assertEquals("", NameKey.of("  ...  "))
        assertEquals("", NameKey.of(""))
        assertEquals(NameKey.of("Sugar"), NameKey.of("SUGAR"))
    }

    @Test
    fun nameKeyKeepsIndianScripts() {
        assertEquals("പത്തായം", NameKey.of("പത്തായം"))
        assertEquals("चावल 1kg", NameKey.of("चावल - 1kg"))
    }

    @Test
    fun inviteCodeGenerateUsesAlphabetAndLength() {
        val random = Random(42)
        repeat(200) {
            val code = InviteCode.generate(random)
            assertEquals(InviteCode.LENGTH, code.length)
            assertTrue(code.all { it in InviteCode.ALPHABET })
            assertEquals(code, InviteCode.normalize(code))
        }
    }

    @Test
    fun inviteCodeGenerateIsDeterministicForSeed() {
        assertEquals(InviteCode.generate(Random(7)), InviteCode.generate(Random(7)))
        assertNotEquals(InviteCode.generate(Random(7)), InviteCode.generate(Random(8)))
    }

    @Test
    fun inviteCodeDefaultGeneratorWorks() {
        val code = InviteCode.generate()
        assertEquals(8, code.length)
        assertTrue(code.all { it in InviteCode.ALPHABET })
    }

    @Test
    fun inviteCodeNormalize() {
        assertEquals("ABCD2345", InviteCode.normalize("abcd-2345"))
        assertEquals("ABCD2345", InviteCode.normalize(" ab cd 23 45 "))
        assertNull(InviteCode.normalize("ABCD234"))
        assertNull(InviteCode.normalize("ABCD23456"))
        assertNull(InviteCode.normalize("ABCD2340"))
        assertNull(InviteCode.normalize("ABCD234O"))
        assertNull(InviteCode.normalize("ABCD234I"))
        assertNull(InviteCode.normalize("ABCD2341"))
        assertNull(InviteCode.normalize("ABCD_345"))
        assertNull(InviteCode.normalize(""))
    }

    @Test
    fun mobileNumberNormalize() {
        assertEquals("+919876543210", MobileNumber.normalize("+91", "98765 43210"))
        assertEquals("+919876543210", MobileNumber.normalize(" +91 ", "98765-43210"))
        assertEquals("+916000000000", MobileNumber.normalize("+91", "6000000000"))
        assertNull(MobileNumber.normalize("+91", "5876543210"))
        assertNull(MobileNumber.normalize("+91", "0987654321"))
        assertNull(MobileNumber.normalize("+91", "987654321"))
        assertNull(MobileNumber.normalize("+91", "98765432101"))
        assertNull(MobileNumber.normalize("+91", "98765a3210"))
        assertNull(MobileNumber.normalize("+91", "(98765)43210"))
        assertNull(MobileNumber.normalize("91", "9876543210"))
        assertNull(MobileNumber.normalize("+9123", "9876543210"))
        assertNull(MobileNumber.normalize("+", "9876543210"))
        assertNull(MobileNumber.normalize("+a1", "9876543210"))
    }

    @Test
    fun mobileNumberOtherCountriesAllowAnyFirstDigit() {
        assertEquals("+12025550123", MobileNumber.normalize("+1", "2025550123"))
        assertEquals("+9710501234567",MobileNumber.normalize("+971", "0501234567"))
    }

    @Test
    fun moneyToPaiseRoundsHalfUp() {
        assertEquals(125000L, Money.toPaise(1250.0))
        assertEquals(1999L, Money.toPaise(19.99))
        assertEquals(101L, Money.toPaise(1.005))
        assertEquals(100L, Money.toPaise(1.004))
        assertEquals(29L, Money.toPaise(0.285))
        assertEquals(0L, Money.toPaise(0.0))
        assertEquals(-101L, Money.toPaise(-1.005))
        assertEquals(1L, Money.toPaise(0.005))
    }

    @Test(expected = IllegalArgumentException::class)
    fun moneyToPaiseRejectsNaN() {
        Money.toPaise(Double.NaN)
    }

    @Test
    fun moneyFromPaise() {
        assertEquals(1250.0, Money.fromPaise(125000L), 0.0)
        assertEquals(19.99, Money.fromPaise(1999L), 0.0)
        assertEquals(0.01, Money.fromPaise(1L), 0.0)
        assertEquals(-2.5, Money.fromPaise(-250L), 0.0)
    }

    @Test
    fun moneyRoundTrip() {
        listOf(0.01, 0.1, 0.29, 1.15, 99.99, 12345.67).forEach {
            assertEquals(it, Money.fromPaise(Money.toPaise(it)), 0.0)
        }
    }

    @Test
    fun duplicateKeyForPurchase() {
        assertEquals("2026-11-26|125000|shopId", DuplicateKey.forPurchase(LocalDate.of(2026, 11, 26), 125000L, "shopId"))
        assertEquals("2026-01-05|0|abc", DuplicateKey.forPurchase(LocalDate.of(2026, 1, 5), 0L, "abc"))
    }
}

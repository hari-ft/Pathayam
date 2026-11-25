package com.ftapps.pathayam.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LogRedactorTest {
    @Test
    fun masksEmailAddresses() {
        assertEquals("Signed in as [email]", LogRedactor.redact("Signed in as someone.name+x@example.co.in"))
    }

    @Test
    fun masksIndianMobileNumbers() {
        assertEquals("Mobile [phone] saved", LogRedactor.redact("Mobile +91 98765 43210 saved"))
        assertEquals("Mobile [phone] saved", LogRedactor.redact("Mobile 9876543210 saved"))
    }

    @Test
    fun keepsDatesAndShortNumbers() {
        val text = "Bill 2026-11-26 total 1250 items 12"
        assertEquals(text, LogRedactor.redact(text))
    }

    @Test
    fun masksJwtAndLongTokens() {
        val jwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2lnbmF0dXJl"
        assertEquals("id [token]", LogRedactor.redact("id $jwt"))
        assertEquals("key [token]", LogRedactor.redact("key ya29a0AfB_byC1234567890abcdefghijklmnop"))
    }

    @Test
    fun masksSecretAssignments() {
        val redacted = LogRedactor.redact("password=hunter2 token: abc123")
        assertFalse(redacted.contains("hunter2"))
        assertFalse(redacted.contains("abc123"))
    }

    @Test
    fun keepsFirestoreStyleIds() {
        val text = "Item 7fGh2KlmNOpq3RstUv9w updated"
        assertEquals(text, LogRedactor.redact(text))
    }
}

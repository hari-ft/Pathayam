package com.ftapps.pathayam.domain.csv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvCodecTest {

    @Test
    fun parsesSimpleRowsWithLf() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), CsvCodec.parse("a,b\nc,d\n"))
    }

    @Test
    fun parsesCrlfAndMissingFinalNewline() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), CsvCodec.parse("a,b\r\nc,d"))
    }

    @Test
    fun emptyTextGivesNoRows() {
        assertTrue(CsvCodec.parse("").isEmpty())
        assertTrue(CsvCodec.parse("﻿").isEmpty())
    }

    @Test
    fun stripsByteOrderMark() {
        assertEquals(listOf(listOf("name", "unit")), CsvCodec.parse("﻿name,unit\r\n"))
    }

    @Test
    fun quotedFieldsWithCommasQuotesAndNewlines() {
        val text = "\"Rice, basmati\",\"He said \"\"hi\"\"\",\"line1\r\nline2\",\"a\nb\"\r\nx,y,z,w\r\n"
        assertEquals(
            listOf(listOf("Rice, basmati", "He said \"hi\"", "line1\r\nline2", "a\nb"), listOf("x", "y", "z", "w")),
            CsvCodec.parse(text),
        )
    }

    @Test
    fun emptyFieldsArePreserved() {
        assertEquals(listOf(listOf("", "", "")), CsvCodec.parse(",,"))
        assertEquals(listOf(listOf("a", "", "c", "")), CsvCodec.parse("a,,c,\r\n"))
        assertEquals(listOf(listOf("", "b")), CsvCodec.parse("\"\",b"))
    }

    @Test
    fun emptyLinesInMiddleBecomeSingleEmptyField() {
        assertEquals(listOf(listOf("a"), listOf(""), listOf("b")), CsvCodec.parse("a\n\nb\n"))
    }

    @Test
    fun quoteInsideUnquotedFieldIsLiteral() {
        assertEquals(listOf(listOf("5\" pipe", "x")), CsvCodec.parse("5\" pipe,x"))
    }

    @Test
    fun unterminatedQuoteKeepsRest() {
        assertEquals(listOf(listOf("abc\ndef")), CsvCodec.parse("\"abc\ndef"))
    }

    @Test
    fun writeQuotesOnlyWhenNeeded() {
        val written = CsvCodec.write(
            listOf(
                listOf("plain", "with,comma", "with \"quote\"", "multi\nline", ""),
                listOf("a b", "c"),
            ),
        )
        assertEquals(
            "plain,\"with,comma\",\"with \"\"quote\"\"\",\"multi\nline\",\r\na b,c\r\n",
            written,
        )
    }

    @Test
    fun writeEmptyGivesEmptyString() {
        assertEquals("", CsvCodec.write(emptyList()))
    }

    @Test
    fun roundTrip() {
        val rows = listOf(
            listOf("name", "notes"),
            listOf("Rice, basmati", "keep \"dry\"\r\nsecond line"),
            listOf("", ""),
            listOf("﻿odd", "x"),
            listOf("Malayalam അരി", "ok"),
        )
        assertEquals(rows, CsvCodec.parse(CsvCodec.write(rows)))
    }
}

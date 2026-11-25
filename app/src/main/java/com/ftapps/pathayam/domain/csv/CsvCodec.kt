package com.ftapps.pathayam.domain.csv

object CsvCodec {

    private const val BYTE_ORDER_MARK = '﻿'
    private const val LINE_END = "\r\n"

    fun parse(text: String): List<List<String>> {
        val source = text.removePrefix(BYTE_ORDER_MARK.toString())
        val rows = mutableListOf<List<String>>()
        var fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var recordStarted = false
        var index = 0

        fun endField() {
            fields.add(field.toString())
            field.setLength(0)
        }

        fun endRecord() {
            endField()
            rows.add(fields)
            fields = mutableListOf()
            recordStarted = false
        }

        while (index < source.length) {
            val char = source[index]
            if (inQuotes) {
                if (char == '"') {
                    if (index + 1 < source.length && source[index + 1] == '"') {
                        field.append('"')
                        index++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(char)
                }
            } else {
                when (char) {
                    '"' -> {
                        if (field.isEmpty()) inQuotes = true else field.append(char)
                        recordStarted = true
                    }
                    ',' -> {
                        endField()
                        recordStarted = true
                    }
                    '\r' -> {
                        if (index + 1 < source.length && source[index + 1] == '\n') index++
                        endRecord()
                    }
                    '\n' -> endRecord()
                    else -> {
                        field.append(char)
                        recordStarted = true
                    }
                }
            }
            index++
        }
        if (recordStarted || inQuotes || field.isNotEmpty() || fields.isNotEmpty()) endRecord()
        return rows
    }

    fun write(rows: List<List<String>>): String = buildString {
        rows.forEach { row ->
            append(row.joinToString(",") { quoteIfNeeded(it) })
            append(LINE_END)
        }
    }

    private fun quoteIfNeeded(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\r' || it == '\n' } ||
            (value.isNotEmpty() && value[0] == BYTE_ORDER_MARK)
        if (!needsQuotes) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}

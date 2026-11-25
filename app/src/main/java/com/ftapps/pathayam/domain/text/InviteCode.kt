package com.ftapps.pathayam.domain.text

import java.security.SecureRandom
import java.util.Random

object InviteCode {
    const val LENGTH = 8
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun generate(random: Random = SecureRandom()): String =
        buildString(LENGTH) {
            repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        }

    fun normalize(input: String): String? {
        val cleaned = input.uppercase().filterNot { it.isWhitespace() || it == '-' }
        if (cleaned.length != LENGTH) return null
        if (cleaned.any { it !in ALPHABET }) return null
        return cleaned
    }
}

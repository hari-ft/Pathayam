package com.ftapps.pathayam.domain.text

object NameKey {

    fun of(name: String): String {
        val kept = StringBuilder()
        name.lowercase().codePoints().forEach { codePoint ->
            when {
                Character.isLetterOrDigit(codePoint) || isMark(codePoint) -> kept.appendCodePoint(codePoint)
                Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) -> kept.append(' ')
            }
        }
        return kept.toString().trim().replace(Regex(" +"), " ")
    }

    private fun isMark(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> false
    }
}

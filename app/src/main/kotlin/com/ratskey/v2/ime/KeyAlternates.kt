package com.ratskey.v2.ime

/** One source for both displayed hints and actual long-press outputs. */
internal object KeyAlternates {
    private val latin =
        mapOf(
            'a' to "àáâäãåāăąæ",
            'c' to "çćčĉċ",
            'd' to "ďđð",
            'e' to "èéêëēĕėęě",
            'g' to "ğĝġģ",
            'h' to "ĥħ",
            'i' to "ìíîïīĭįı",
            'j' to "ĵ",
            'k' to "ķ",
            'l' to "łĺļľ",
            'n' to "ñńņň",
            'o' to "òóôöõøōŏőœ",
            'r' to "ŕřŗ",
            's' to "ßśšşŝș",
            't' to "ťţțþ",
            'u' to "ùúûüūŭůűų",
            'w' to "ŵ",
            'y' to "ýÿŷ",
            'z' to "źżž",
        )

    fun choices(code: Int, declared: List<Int>, arabic: Boolean): List<String> {
        if (code < 0 || !Character.isValidCodePoint(code)) return emptyList()
        val configured =
            declared
                .filter { it >= 0 && Character.isValidCodePoint(it) }
                .map { String(Character.toChars(it)) }
        val extra =
            if (arabic) ArabicAlternates.forCode(code)
            else latin[code.toChar().lowercaseChar()]?.map(Char::toString).orEmpty()
        return (if (arabic) extra + configured else configured + extra).distinct().filterNot {
            it == String(Character.toChars(code))
        }
    }

    fun output(value: String, capital: Boolean): String = if (capital) value.uppercase() else value

    fun label(value: String): String =
        if (value.isNotEmpty() && Character.getType(value[0]) == Character.NON_SPACING_MARK.toInt())
            "◌$value"
        else value
}

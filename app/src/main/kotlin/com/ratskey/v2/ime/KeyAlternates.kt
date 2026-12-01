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

    private val localized =
        mapOf(
            "de" to mapOf('a' to "ä", 'o' to "ö", 'u' to "ü", 's' to "ß"),
            "es" to
                mapOf(
                    'a' to "á",
                    'e' to "é",
                    'i' to "í",
                    'o' to "ó",
                    'u' to "úü",
                    'n' to "ñ",
                    '?' to "¿",
                    '!' to "¡",
                ),
            "fr" to
                mapOf(
                    'a' to "àâäæ",
                    'e' to "èéêë",
                    'i' to "îï",
                    'o' to "ôœ",
                    'u' to "ùûü",
                    'y' to "ÿ",
                    'c' to "ç",
                ),
            "hu" to mapOf('a' to "á", 'e' to "é", 'i' to "í", 'o' to "óöő", 'u' to "úüű"),
            "it" to mapOf('a' to "à", 'e' to "èé", 'i' to "ìíî", 'o' to "òó", 'u' to "ùú"),
        )

    fun choices(
        code: Int,
        declared: List<Int>,
        arabic: Boolean,
        languageCode: String? = null,
    ): List<String> {
        if (code < 0 || !Character.isValidCodePoint(code)) return emptyList()
        val configured =
            declared
                .filter { it >= 0 && Character.isValidCodePoint(it) }
                .map { String(Character.toChars(it)) }
        val extra =
            if (arabic) ArabicAlternates.forCode(code)
            else latin[code.toChar().lowercaseChar()]?.map(Char::toString).orEmpty()
        val primary =
            localized[languageCode]
                ?.get(code.toChar().lowercaseChar())
                ?.map(Char::toString)
                .orEmpty()
        return (if (arabic) extra + configured else configured + primary + extra)
            .distinct()
            .filterNot { it == String(Character.toChars(code)) }
    }

    fun output(value: String, capital: Boolean): String = if (capital) value.uppercase() else value

    fun label(value: String): String =
        if (value.isNotEmpty() && Character.getType(value[0]) == Character.NON_SPACING_MARK.toInt())
            "◌$value"
        else value
}

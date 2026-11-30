package com.ratskey.v2.ime

internal object ArabicAlternates {
    private val alternatives =
        mapOf(
            'ض' to listOf("َ"),
            'ص' to listOf("ً"),
            'ث' to listOf("ُ"),
            'ق' to listOf("ٌ"),
            'ف' to listOf("لإ"),
            'غ' to listOf("إ"),
            'ع' to listOf("`"),
            'ه' to listOf("÷"),
            'خ' to listOf("×"),
            'ح' to listOf("؛"),
            'ج' to listOf(">"),
            'د' to listOf("<"),
            'ش' to listOf("ِ"),
            'س' to listOf("ٍ"),
            'ي' to listOf("[", "ئ", "~"),
            'ب' to listOf("]"),
            'ل' to listOf("لأ", "لا", "لآ", "لإ"),
            'ا' to listOf("أ", "إ", "آ", "ٱ"),
            'ت' to listOf("ـ"),
            'ن' to listOf("،"),
            'م' to listOf("/"),
            'ك' to listOf(":"),
            'ط' to listOf("\""),
            'ذ' to listOf("ّ"),
            'ء' to listOf("ْ"),
            'ؤ' to listOf("{"),
            'ر' to listOf("}"),
            'ى' to listOf("آ", "ئ", "~"),
            'ة' to listOf("'"),
            'و' to listOf(","),
            'ز' to listOf("."),
            'ظ' to listOf("؟"),
            '،' to listOf(",", "؛", "؟"),
            '.' to listOf("َ", "ُ", "ِ", "ّ", "ْ", "ً", "ٌ", "ٍ", "ٰ", "ٓ", "ـ"),
        ) +
            "١٢٣٤٥٦٧٨٩٠"
                .mapIndexed { index, char ->
                    char to listOf("!@#$%^&*()"[index].toString(), "1234567890"[index].toString())
                }
                .toMap()

    fun forCode(code: Int): List<String> = alternatives[code.toChar()].orEmpty()
}

package com.ratskey.v2.ui

import android.content.SharedPreferences

data class KeyboardTypography(
    val keySp: Int = 21,
    val hintSp: Int = 12,
    val candidateSp: Int = 18,
    val toolbarSp: Int = 15,
) {
    companion object {
        const val KEY = "font_key"
        const val HINT = "font_hint"
        const val CANDIDATE = "font_candidate"
        const val TOOLBAR = "font_toolbar"

        fun isPreference(key: String?) = key in listOf(KEY, HINT, CANDIDATE, TOOLBAR)

        fun read(prefs: SharedPreferences) =
            KeyboardTypography(
                prefs.getInt(KEY, 21).coerceIn(14, 28),
                prefs.getInt(HINT, 12).coerceIn(9, 16),
                prefs.getInt(CANDIDATE, 18).coerceIn(14, 24),
                prefs.getInt(TOOLBAR, 15).coerceIn(12, 19),
            )
    }

    fun write(prefs: SharedPreferences) {
        prefs
            .edit()
            .putInt(KEY, keySp)
            .putInt(HINT, hintSp)
            .putInt(CANDIDATE, candidateSp)
            .putInt(TOOLBAR, toolbarSp)
            .apply()
    }
}

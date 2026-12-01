package com.ratskey.v2.ui

import android.content.SharedPreferences
import com.ratskey.v2.data.ProfileTypography

data class KeyboardTypography(
    val keySp: Int = DEFAULT_KEY_SP,
    val hintSp: Int = 12,
    val candidateSp: Int = 18,
    val toolbarSp: Int = 15,
) {
    companion object {
        const val DEFAULT_KEY_SP = 42
        const val MIN_KEY_SP = 14
        const val MAX_KEY_SP = 64
        const val KEY = "font_key_large"
        private const val LEGACY_KEY = "font_key"
        const val HINT = "font_hint"
        const val CANDIDATE = "font_candidate"
        const val TOOLBAR = "font_toolbar"

        fun isPreference(key: String?) = key in listOf(KEY, LEGACY_KEY, HINT, CANDIDATE, TOOLBAR)

        /** Double the old configured size, not just the old default, unless already migrated. */
        fun resolveKeySize(current: Int?, legacy: Int?): Int =
            current?.coerceIn(MIN_KEY_SP, MAX_KEY_SP)
                ?: (legacy?.coerceIn(14, 28)?.times(2) ?: DEFAULT_KEY_SP)

        fun read(prefs: SharedPreferences, profile: ProfileTypography? = null): KeyboardTypography =
            profile?.normalized()?.let { KeyboardTypography(it.keySp, it.hintSp, it.candidateSp, it.toolbarSp) }
                ?: KeyboardTypography(
                resolveKeySize(
                    if (prefs.contains(KEY)) prefs.getInt(KEY, DEFAULT_KEY_SP) else null,
                    if (prefs.contains(LEGACY_KEY)) prefs.getInt(LEGACY_KEY, 21) else null,
                ),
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

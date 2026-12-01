package com.ratskey.v2.layout

import android.content.SharedPreferences

internal object LayoutPreference {
    val choices =
        linkedMapOf(
            "default" to "Language default",
            "qwerty" to "QWERTY",
            "qwertz" to "QWERTZ",
            "dvorak" to "Dvorak",
        )

    fun key(code: String) = "layout_$code"

    fun resolve(latin: Boolean, saved: String?) =
        if (latin && saved in choices) saved!! else "default"
}

/** A single per-language selection source shared by settings and the running input method. */
class KeyboardSelection(
    private val prefs: SharedPreferences,
    private val layouts: LayoutRepository,
) {
    data class State(val language: Language, val layout: String)

    fun current(): State {
        val language = layouts.language(prefs.getString("language", "en") ?: "en")
        val choice = prefs.getString(LayoutPreference.key(language.code), null)
        return State(language, LayoutPreference.resolve(language.latin, choice))
    }

    fun selectLanguage(language: Language) {
        val current = current()
        if (current.language.code == language.code) return
        prefs
            .edit()
            .putString("previous_language", current.language.code)
            .putString("language", language.code)
            .apply()
    }

    fun selectLayout(choice: String) {
        val state = current()
        if (choice !in choices || !state.language.latin) return
        prefs.edit().putString(LayoutPreference.key(state.language.code), choice).apply()
    }

    companion object {
        val choices
            get() = LayoutPreference.choices

        fun isSelectionPreference(key: String?) =
            key == "language" || key?.startsWith("layout_") == true
    }
}

package com.ratskey.v2.layout

import android.content.SharedPreferences

/** A single selection source shared by settings and the running input method. */
class KeyboardSelection(
    private val prefs: SharedPreferences,
    private val layouts: LayoutRepository,
) {
    data class State(val language: Language, val layout: String)

    fun current(): State {
        val language = layouts.language(prefs.getString("language", "en") ?: "en")
        val choice = prefs.getString("layout", "default") ?: "default"
        return State(language, if (language.latin && choice in choices) choice else "default")
    }

    fun selectLanguage(language: Language) {
        val current = current()
        if (current.language.code == language.code) return
        prefs
            .edit()
            .putString("previous_language", current.language.code)
            .putString("layout_${current.language.code}", current.layout)
            .putString("language", language.code)
            .putString("layout", prefs.getString("layout_${language.code}", "default"))
            .apply()
    }

    fun selectLayout(choice: String) {
        val state = current()
        if (choice !in choices || !state.language.latin) return
        prefs
            .edit()
            .putString("layout", choice)
            .putString("layout_${state.language.code}", choice)
            .apply()
    }

    companion object {
        val choices =
            linkedMapOf(
                "default" to "Language default",
                "qwerty" to "QWERTY",
                "qwertz" to "QWERTZ",
                "dvorak" to "Dvorak",
            )
    }
}

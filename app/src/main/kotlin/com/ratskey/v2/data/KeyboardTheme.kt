package com.ratskey.v2.data

import android.content.Context
import android.graphics.Color
import org.json.JSONObject

data class KeyboardTheme(
    val name: String,
    val deck: Int,
    val key: Int,
    val function: Int,
    val text: Int,
    val accent: Int,
    val border: Int,
    val gradientEnd: Int,
    val gradient: String,
)

class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("keyboard_themes", Context.MODE_PRIVATE)

    private fun color(value: String) = Color.parseColor(value)

    val presets =
        listOf(
            KeyboardTheme(
                "Graphite",
                color("#161B24"),
                color("#242D3A"),
                color("#2F3A4C"),
                Color.WHITE,
                color("#3B82F6"),
                color("#354052"),
                color("#16202E"),
                "Solid",
            ),
            KeyboardTheme(
                "Classic",
                color("#E5E7EB"),
                color("#FFFFFF"),
                color("#CBD5E1"),
                color("#172033"),
                color("#1D4ED8"),
                color("#94A3B8"),
                color("#D1D5DB"),
                "Solid",
            ),
            KeyboardTheme(
                "Purple",
                color("#21152F"),
                color("#493367"),
                color("#624581"),
                Color.WHITE,
                color("#C084FC"),
                color("#8060A0"),
                color("#372052"),
                "Vertical",
            ),
            KeyboardTheme(
                "Ice cream",
                color("#F6E8DC"),
                color("#FFF6EE"),
                color("#DFBDB7"),
                color("#3E2930"),
                color("#BE5270"),
                color("#E4C8C4"),
                color("#F0D7D5"),
                "Vertical",
            ),
        )

    fun active(): KeyboardTheme {
        val name = prefs.getString("active", presets.first().name)
        return profiles().firstOrNull { it.name == name } ?: presets.first()
    }

    fun profiles(): List<KeyboardTheme> =
        presets +
            prefs.all.entries
                .filter { it.key.startsWith("profile:") }
                .mapNotNull { runCatching { decode(it.value as String) }.getOrNull() }
                .sortedBy { it.name }

    fun select(name: String) {
        prefs.edit().putString("active", name).apply()
    }

    fun save(theme: KeyboardTheme) {
        require(theme.name.isNotBlank() && presets.none { it.name == theme.name })
        prefs
            .edit()
            .putString("profile:${theme.name}", encode(theme))
            .putString("active", theme.name)
            .apply()
    }

    fun delete(name: String) {
        if (presets.any { it.name == name }) return
        prefs.edit().remove("profile:$name").putString("active", presets.first().name).apply()
    }

    private fun encode(t: KeyboardTheme) =
        JSONObject()
            .apply {
                put("name", t.name)
                put("deck", t.deck)
                put("key", t.key)
                put("function", t.function)
                put("text", t.text)
                put("accent", t.accent)
                put("border", t.border)
                put("gradientEnd", t.gradientEnd)
                put("gradient", t.gradient)
            }
            .toString()

    private fun decode(text: String) =
        JSONObject(text).let {
            KeyboardTheme(
                it.getString("name"),
                it.getInt("deck"),
                it.getInt("key"),
                it.getInt("function"),
                it.getInt("text"),
                it.getInt("accent"),
                it.getInt("border"),
                it.getInt("gradientEnd"),
                it.getString("gradient"),
            )
        }
}

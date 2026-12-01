package com.ratskey.v2.layout

import android.content.Context
import com.ratskey.engine.CharacterMapping
import com.ratskey.engine.KeyGeometry
import com.ratskey.engine.KeyboardGeometry
import com.ratskey.engine.LanguageRules
import kotlin.math.roundToInt
import org.json.JSONObject

data class Language(
    val code: String,
    val name: String,
    val rtl: Boolean,
    val capitalization: Boolean,
    val latin: Boolean,
    val layout: String,
    val alpha: String,
    val dictionary: String,
    val rules: LanguageRules,
    val nonletters: Set<Char>,
)

data class KeySpec(
    val label: String,
    val codes: List<Int>,
    val width: Double,
    val gap: Double,
    val edges: Set<String>,
    val modifier: Boolean,
) {
    val code: Int
        get() = codes.first()
}

data class PositionedKey(val spec: KeySpec, val geometry: KeyGeometry)

data class KeyboardLayout(
    val keys: List<PositionedKey>,
    val rows: Int,
    val geometry: KeyboardGeometry,
) {
    fun hit(x: Float, y: Float): PositionedKey {
        val key = geometry.hit(geometry.corrected(x, y))
        return keys.first { it.geometry === key }
    }
}

class LayoutRepository(context: Context) {
    private val data =
        JSONObject(context.assets.open("layouts.json").bufferedReader().use { it.readText() })
    private val layoutData = data.getJSONObject("layouts")
    val languages: List<Language> =
        data.getJSONObject("languages").let { all ->
            all.keys()
                .asSequence()
                .map { code ->
                    val value = all.getJSONObject(code)
                    val mapping =
                        value.optJSONObject("mapping")?.let {
                            CharacterMapping.custom(it.getInt("offset"), it.getString("chars"))
                        }
                            ?: when (code) {
                                "fr" ->
                                    CharacterMapping.LATIN.withAliases(
                                        mapOf('œ' to 'o', 'Œ' to 'o', 'æ' to 'a', 'Æ' to 'a')
                                    )
                                else -> CharacterMapping.LATIN
                            }
                    val prefixes =
                        value.getJSONObject("prefixes").let { p ->
                            p.keys().asSequence().associate { it.first() to p.getString(it) }
                        }
                    val nonletters =
                        value
                            .getJSONObject("nonletters")
                            .keys()
                            .asSequence()
                            .map { it.first() }
                            .toSet()
                    Language(
                        code,
                        value.getString("label"),
                        value.getBoolean("rtl"),
                        value.getBoolean("capitalization"),
                        value.getBoolean("latin"),
                        value.getString("layout"),
                        value.getString("alpha"),
                        value.getString("dictionary").also {
                            require(it.endsWith(".dic")) { "Missing dictionary for $code" }
                        },
                        LanguageRules(mapping, prefixes, java.util.Locale.forLanguageTag(code)),
                        nonletters,
                    )
                }
                .toList()
        }

    fun language(code: String): Language =
        languages.firstOrNull { it.code == code } ?: languages.first { it.code == "en" }

    fun names(language: Language, override: String): Pair<String, String> =
        if (!language.latin) language.layout to language.alpha
        else
            when (override) {
                "qwerty" -> "kbd_qwerty_all" to "kbd_qwerty_alpha"
                "qwertz" -> "kbd_qwertz_all" to "kbd_qwertz_alpha"
                "dvorak" -> "kbd_dvorak" to "kbd_dvorak_alpha"
                else -> language.layout to language.alpha
            }

    fun rowCount(name: String): Int = layoutData.getJSONArray(name).length()

    fun build(name: String, width: Int, rowHeight: Int): KeyboardLayout {
        val rows = layoutData.getJSONArray(name)
        val keys = mutableListOf<PositionedKey>()
        for (row in 0 until rows.length()) {
            val rowKeys = rows.getJSONArray(row)
            var x = 0
            for (i in 0 until rowKeys.length()) {
                val k = rowKeys.getJSONObject(i)
                val codes =
                    k.getJSONArray("codes").let { array ->
                        List(array.length()) { array.getInt(it) }
                    }
                val edges =
                    k.getJSONArray("edges").let { array ->
                        List(array.length()) { array.getString(it) }.toSet()
                    }
                val original =
                    KeySpec(
                        k.getString("label"),
                        codes,
                        k.getDouble("width"),
                        k.getDouble("gap"),
                        edges,
                        k.getBoolean("modifier"),
                    )
                val spec =
                    if (name == "kbd_qwerty_ar") {
                        when (original.code) {
                            -120 ->
                                original.copy(label = "،", codes = listOf(1548), modifier = false)
                            -2 -> original.copy(label = "", codes = listOf(-120), modifier = false)
                            1548 ->
                                original.copy(label = "?123", codes = listOf(-2), modifier = true)
                            else -> original
                        }
                    } else if (
                        (name.startsWith("kbd_qwerty") || name.startsWith("kbd_qwertz")) &&
                            !name.endsWith("_alpha") &&
                            name != "kbd_qwerty_ar"
                    ) {
                        when (original.code) {
                            -1 -> original.copy(codes = listOf(-120), modifier = false)
                            -120 -> original.copy(codes = listOf(-1), modifier = true)
                            else -> original
                        }
                    } else original
                x += (spec.gap * width).roundToInt()
                val w = (spec.width * width).roundToInt().coerceAtLeast(1)
                val token = spec.label.firstOrNull() ?: spec.code.toChar()
                val geo =
                    KeyGeometry(
                        token,
                        x,
                        row * rowHeight,
                        w,
                        rowHeight,
                        "left" in edges,
                        "right" in edges,
                        "top" in edges,
                        "bottom" in edges,
                    )
                keys.add(PositionedKey(spec, geo))
                x += w
            }
        }
        return KeyboardLayout(keys, rows.length(), KeyboardGeometry(keys.map { it.geometry }))
    }
}

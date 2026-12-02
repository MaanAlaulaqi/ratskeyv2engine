package com.ratskey.v2.test

import android.content.Context
import android.os.SystemClock
import com.ratskey.v2.data.AppearanceProfile
import com.ratskey.v2.data.FontChoice
import com.ratskey.v2.data.LanguageFontOverride
import com.ratskey.v2.data.forTypingLanguage
import com.ratskey.v2.data.KeyAppearance
import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.ProfileTypography
import com.ratskey.v2.data.SymbolDensity
import com.ratskey.v2.data.ThemeStore
import com.ratskey.v2.data.TrailSettings
import com.ratskey.v2.data.TrailStyle
import org.json.JSONObject

/** Exercises the production JSON codec and persistent profile operations on the test device. */
internal object AppearanceProfileAudit {
    fun run(context: Context) {
        val store = ThemeStore(context)
        val globalPrefs = context.getSharedPreferences("keyboard_preferences", 0)
        val globalBefore = globalPrefs.all.toMap()
        val globalTypography = com.ratskey.v2.ui.KeyboardTypography.read(globalPrefs)
        check(com.ratskey.v2.ui.KeyboardTypography.read(globalPrefs, null) == globalTypography)
        check(com.ratskey.v2.ui.KeyboardTypography.read(globalPrefs, ProfileTypography(39, 13, 19, 17)) ==
            com.ratskey.v2.ui.KeyboardTypography(39, 13, 19, 17))
        val activeBefore = store.active()
        val base = KeyboardTheme.carbon()
        val appearance = AppearanceProfile(
            typography = ProfileTypography(39, 13, 19, 17),
            keyFont = FontChoice("courier-prime", 650),
            candidateFont = FontChoice("noto-sans", 500),
            languageFonts = mapOf("ar" to LanguageFontOverride(FontChoice("amiri"), FontChoice("cairo", 500)),
                "en" to LanguageFontOverride(candidateFont = FontChoice("courier-prime"))),
            keys = KeyAppearance(12f, 2.25f, 1.5f),
            density = SymbolDensity.COMFORTABLE,
            firstTrail = TrailSettings(TrailStyle.EMOJI, 0xff9a50bb.toInt(),
                thicknessDp = 4.25f, particleSizeDp = 21f, opacity = 85,
                glow = 40, spacingDp = 24f, fadeMs = 450, glyph = "👨‍👩‍👧‍👦"),
            secondTrail = TrailSettings(TrailStyle.COMET, 0xff44ffaa.toInt(),
                thicknessDp = 3f, particleSizeDp = 12f, opacity = 70,
                glow = 65, spacingDp = 11f, fadeMs = 600, glyph = "✦"),
            reducedMotion = true,
            textGlow = com.ratskey.v2.data.TextGlow(0xffe02080.toInt(), 3.2f, 70, keys = true, candidates = true),
        )
        val theme = base.copy(appearance = appearance)
        check(store.decode(store.encode(theme)) == theme)
        val v1 = JSONObject(store.encode(theme)).apply {
            getJSONObject("appearance").apply { put("version", 1); remove("languageFonts") }
        }
        check(store.decode(v1.toString()).appearance == appearance.copy(languageFonts = emptyMap()))
        check(theme.forTypingLanguage("ar").appearance.keyFont == FontChoice("amiri"))
        check(theme.forTypingLanguage("en").appearance.keyFont == appearance.keyFont)
        check(theme.forTypingLanguage("de").appearance.candidateFont == appearance.candidateFont)
        val legacy = JSONObject(store.encode(theme)).apply { remove("appearance") }
        check(store.decode(legacy.toString()) == base)
        val malformed = JSONObject(store.encode(theme)).apply {
            put("appearance", JSONObject().apply {
                put("typography", "not-object")
                put("density", "NOT_A_DENSITY")
                put("keyFont", JSONObject().apply { put("id", "../invalid"); put("weight", -1000) })
                put("keys", JSONObject().apply { put("radiusDp", -999); put("gapDp", "bad") })
                put("firstTrail", JSONObject().apply {
                    put("style", "UNKNOWN")
                    put("glow", 200)
                    put("glyph", JSONObject.NULL)
                    put("spacingDp", -999)
                })
                put("secondTrail", JSONObject().apply { put("fadeMs", 999999) })
            })
        }
        val partial = JSONObject(store.encode(base)).apply {
            put("appearance", JSONObject().put("typography", JSONObject().put("keySp", 30)))
        }
        check(store.decode(partial.toString()).appearance.typography == null)
        val repaired = store.decode(malformed.toString()).appearance
        val defaults = AppearanceProfile()
        check(repaired.typography == null && repaired.density == null)
        check(repaired.keyFont == FontChoice("system", 100))
        check(repaired.keys == KeyAppearance(0f, 1.5f, .7f))
        check(repaired.firstTrail == defaults.firstTrail.copy(glow = 100, spacingDp = 6f))
        check(repaired.secondTrail == defaults.secondTrail.copy(fadeMs = 1200))

        val name = "Appearance audit " + SystemClock.uptimeMillis()
        val renamed = "$name renamed"
        try {
            store.duplicate(base, name, activate = false)
            check(store.active() == activeBefore)
            store.save(theme.copy(name = name), activate = false)
            check(ThemeStore(context).profiles().first { it.name == name }.appearance == appearance)
            check(store.original(name) == base.copy(name = name))
            store.rename(name, renamed)
            check(store.profiles().first { it.name == renamed } == theme.copy(name = renamed))
            check(store.original(renamed) == base.copy(name = renamed))
            check(store.active() == activeBefore)
        } finally {
            store.delete(name)
            store.delete(renamed)
        }
        check(globalPrefs.all.toMap() == globalBefore)
        check(store.active() == activeBefore)
    }
}

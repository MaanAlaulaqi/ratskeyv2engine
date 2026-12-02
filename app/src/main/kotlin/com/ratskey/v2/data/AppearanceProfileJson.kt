package com.ratskey.v2.data

import org.json.JSONObject

/** Versioned nested appearance fields. Legacy themes without this member inherit global settings. */
internal object AppearanceProfileJson {
    private const val VERSION = 2

    fun encode(raw: AppearanceProfile): JSONObject {
        val p = raw.normalized()
        return JSONObject().apply {
            put("version", VERSION)
            p.typography?.let { t ->
                put("typography", JSONObject().apply {
                    put("keySp", t.keySp)
                    put("hintSp", t.hintSp)
                    put("candidateSp", t.candidateSp)
                    put("toolbarSp", t.toolbarSp)
                })
            }
            put("keyFont", encodeFont(p.keyFont))
            put("candidateFont", encodeFont(p.candidateFont))
            if (p.languageFonts.isNotEmpty()) put("languageFonts", JSONObject().apply {
                p.languageFonts.toSortedMap().forEach { (code, override) ->
                    put(code, JSONObject().apply {
                        override.keyFont?.let { put("keyFont", encodeFont(it)) }
                        override.candidateFont?.let { put("candidateFont", encodeFont(it)) }
                    })
                }
            })
            put("keys", JSONObject().apply {
                put("radiusDp", p.keys.radiusDp.toDouble())
                put("gapDp", p.keys.gapDp.toDouble())
                put("borderDp", p.keys.borderDp.toDouble())
            })
            p.density?.let { put("density", it.name) }
            put("firstTrail", encodeTrail(p.firstTrail))
            put("secondTrail", encodeTrail(p.secondTrail))
            put("reducedMotion", p.reducedMotion)
            put("textGlow", JSONObject().apply {
                put("color", p.textGlow.color)
                put("radiusDp", p.textGlow.radiusDp.toDouble())
                put("intensity", p.textGlow.intensity)
                put("keys", p.textGlow.keys)
                put("hints", p.textGlow.hints)
                put("candidates", p.textGlow.candidates)
            })
        }
    }

    fun decode(json: JSONObject?): AppearanceProfile {
        val defaults = AppearanceProfile()
        if (json == null) return defaults
        return AppearanceProfile(
            // A partial/malformed override inherits device-wide typography instead of
            // silently installing static defaults. Parse known fields for future versions.
            typography = json.optJSONObject("typography")?.let { t ->
                runCatching {
                    ProfileTypography(t.getInt("keySp"), t.getInt("hintSp"),
                        t.getInt("candidateSp"), t.getInt("toolbarSp"))
                }.getOrNull()
            },
            keyFont = decodeFont(json.optJSONObject("keyFont"), defaults.keyFont),
            candidateFont = decodeFont(json.optJSONObject("candidateFont"), defaults.candidateFont),
            languageFonts = decodeLanguageFonts(json.optJSONObject("languageFonts")),
            keys = json.optJSONObject("keys")?.let { k ->
                KeyAppearance(k.float("radiusDp", 5f), k.float("gapDp", 1.5f), k.float("borderDp", .7f))
            } ?: defaults.keys,
            density = enumOrNull<SymbolDensity>(json.optString("density")),
            firstTrail = decodeTrail(json.optJSONObject("firstTrail"), defaults.firstTrail),
            secondTrail = decodeTrail(json.optJSONObject("secondTrail"), defaults.secondTrail),
            reducedMotion = json.optBoolean("reducedMotion", defaults.reducedMotion),
            textGlow = json.optJSONObject("textGlow")?.let { g ->
                TextGlow(
                    color = g.optInt("color", defaults.textGlow.color),
                    radiusDp = g.float("radiusDp", defaults.textGlow.radiusDp),
                    intensity = g.optInt("intensity", defaults.textGlow.intensity),
                    keys = g.optBoolean("keys", false),
                    hints = g.optBoolean("hints", false),
                    candidates = g.optBoolean("candidates", false),
                )
            } ?: defaults.textGlow,
        ).normalized()
    }

    private fun decodeLanguageFonts(json: JSONObject?): Map<String, LanguageFontOverride> {
        if (json == null) return emptyMap()
        return json.keys().asSequence().filter(::validFontLanguage).mapNotNull { code ->
            val item = json.optJSONObject(code) ?: return@mapNotNull null
            fun role(key: String): FontChoice? = item.optJSONObject(key)?.let {
                if (it.optString("id").isBlank()) null else decodeFont(it, FontChoice())
            }
            val override = LanguageFontOverride(role("keyFont"), role("candidateFont"))
            if (override.empty) null else code to override
        }.take(MAX_FONT_LANGUAGES).toMap()
    }

    private fun encodeFont(f: FontChoice) = JSONObject().apply {
        put("id", f.id)
        put("weight", f.weight)
    }

    private fun decodeFont(json: JSONObject?, fallback: FontChoice): FontChoice =
        if (json != null) FontChoice(json.string("id", fallback.id), json.optInt("weight", fallback.weight))
        else fallback

    private fun encodeTrail(t: TrailSettings) = JSONObject().apply {
        put("style", t.style.name)
        put("color", t.color)
        put("thicknessDp", t.thicknessDp.toDouble())
        put("particleSizeDp", t.particleSizeDp.toDouble())
        put("opacity", t.opacity)
        put("glow", t.glow)
        put("spacingDp", t.spacingDp.toDouble())
        put("fadeMs", t.fadeMs)
        put("glyph", t.glyph)
    }

    private fun decodeTrail(json: JSONObject?, f: TrailSettings): TrailSettings =
        if (json == null) f else TrailSettings(
            style = enumOrNull<TrailStyle>(json.optString("style")) ?: f.style,
            color = json.optInt("color", f.color),
            thicknessDp = json.float("thicknessDp", f.thicknessDp),
            particleSizeDp = json.float("particleSizeDp", f.particleSizeDp),
            opacity = json.optInt("opacity", f.opacity),
            glow = json.optInt("glow", f.glow),
            spacingDp = json.float("spacingDp", f.spacingDp),
            fadeMs = json.optInt("fadeMs", f.fadeMs),
            glyph = json.string("glyph", f.glyph),
        )

    private fun JSONObject.float(key: String, default: Float) = optDouble(key, default.toDouble()).toFloat()
    private fun JSONObject.string(key: String, default: String): String =
        if (isNull(key)) default else optString(key, default)

    private inline fun <reified E : Enum<E>> enumOrNull(value: String): E? =
        enumValues<E>().firstOrNull { it.name == value }
}

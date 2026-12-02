package com.ratskey.v2.data

/** Profile presentation settings deliberately independent of input geometry and recognition. */
data class AppearanceProfile(
    // Null means inherit the accepted device-wide settings rather than overwriting an old theme.
    val typography: ProfileTypography? = null,
    val keyFont: FontChoice = FontChoice(),
    val candidateFont: FontChoice = FontChoice(),
    val keys: KeyAppearance = KeyAppearance(),
    val density: SymbolDensity? = null,
    val firstTrail: TrailSettings = TrailSettings(color = 0xff41d3e2.toInt()),
    val secondTrail: TrailSettings = TrailSettings(color = 0xffbf8cff.toInt()),
    val reducedMotion: Boolean = false,
    val textGlow: TextGlow = TextGlow(),
    val languageFonts: Map<String, LanguageFontOverride> = emptyMap(),
) {
    fun normalized() = copy(
        typography = typography?.normalized(),
        keyFont = keyFont.normalized(),
        candidateFont = candidateFont.normalized(),
        keys = keys.normalized(),
        firstTrail = firstTrail.normalized(),
        secondTrail = secondTrail.normalized(),
        textGlow = textGlow.normalized(),
        languageFonts = languageFonts.asSequence()
            .filter { validFontLanguage(it.key) && !it.value.empty }
            .take(MAX_FONT_LANGUAGES).associate { it.key to it.value.normalized() },
    )

    fun keyFontFor(code: String) = languageFonts[code]?.keyFont ?: keyFont
    fun candidateFontFor(code: String) = languageFonts[code]?.candidateFont ?: candidateFont

    fun withLanguageFonts(code: String, override: LanguageFontOverride): AppearanceProfile {
        if (!validFontLanguage(code)) return this
        return copy(languageFonts = if (override.empty) languageFonts - code else languageFonts + (code to override)).normalized()
    }

    fun trail(index: Int): TrailSettings = if (index % 2 == 0) firstTrail else secondTrail
}

internal const val MAX_FONT_LANGUAGES = 32
private val fontLanguagePattern = Regex("[a-z]{2,8}(-[a-z0-9]{2,8})*")
internal fun validFontLanguage(code: String) = code.length <= 24 && fontLanguagePattern.matches(code)

/** Each null role independently inherits the profile-wide default. */
data class LanguageFontOverride(val keyFont: FontChoice? = null, val candidateFont: FontChoice? = null) {
    val empty get() = keyFont == null && candidateFont == null
    fun normalized() = copy(keyFont = keyFont?.normalized(), candidateFont = candidateFont?.normalized())
}

/** Rendering projection only: storage and editor drafts retain the entire profile. */
internal fun KeyboardTheme.forTypingLanguage(code: String): KeyboardTheme =
    if (appearance.languageFonts.isEmpty()) this
    else copy(appearance = appearance.copy(
        keyFont = appearance.keyFontFor(code),
        candidateFont = appearance.candidateFontFor(code),
        languageFonts = emptyMap(),
    ))

/** Opt-in visual-only text shadow; old profiles render exactly as before. */
data class TextGlow(
    val color: Int = 0xffff46ae.toInt(),
    val radiusDp: Float = 2f,
    val intensity: Int = 60,
    val keys: Boolean = false,
    val hints: Boolean = false,
    val candidates: Boolean = false,
) {
    fun normalized() = copy(
        radiusDp = radiusDp.bounded(0f, 6f, 2f),
        intensity = intensity.coerceIn(0, 100),
    )

    fun shadowColor(): Int = (color and 0x00ffffff) or
        (((color ushr 24) * intensity.coerceIn(0, 100) / 100) shl 24)

    fun active(roleEnabled: Boolean) = roleEnabled && radiusDp > 0f && shadowColor() ushr 24 > 0
}

data class ProfileTypography(
    val keySp: Int = 42,
    val hintSp: Int = 12,
    val candidateSp: Int = 18,
    val toolbarSp: Int = 15,
) {
    fun normalized() = ProfileTypography(
        keySp.coerceIn(14, 64),
        hintSp.coerceIn(9, 16),
        candidateSp.coerceIn(14, 24),
        toolbarSp.coerceIn(12, 19),
    )
}

/** Stable font ID, not a path or embedded resource; unavailable IDs use language-aware fallback. */
data class FontChoice(val id: String = SYSTEM, val weight: Int = 400) {
    fun normalized() = copy(
        id = id.takeIf { it.length in 1..80 && validId.matches(it) } ?: SYSTEM,
        weight = weight.coerceIn(100, 900),
    )

    companion object {
        const val SYSTEM = "system"
        private val validId = Regex("[a-zA-Z0-9_.-]+")
    }
}

/** The bounds below are visual only and must not be used as gesture hit boxes. */
data class KeyAppearance(
    val radiusDp: Float = 5f,
    val gapDp: Float = 1.5f,
    val borderDp: Float = .7f,
) {
    fun normalized() = KeyAppearance(
        radiusDp.bounded(0f, 18f, 5f),
        gapDp.bounded(0f, 5f, 1.5f),
        borderDp.bounded(0f, 3f, .7f),
    )
}

enum class SymbolDensity { COMPACT, COMFORTABLE }

enum class TrailStyle { CLASSIC, NEON, DOTTED, SPARKLES, CHARACTERS, EMOJI, COMET, RAINBOW, OFF }

data class TrailSettings(
    val style: TrailStyle = TrailStyle.CLASSIC,
    val color: Int = 0xff41d3e2.toInt(),
    val thicknessDp: Float = 2f,
    val particleSizeDp: Float = 16f,
    val opacity: Int = 100,
    val glow: Int = 0,
    val spacingDp: Float = 12f,
    /** Zero keeps the legacy completed-trail lifetime instead of scheduling a timed fade. */
    val fadeMs: Int = 0,
    val glyph: String = DEFAULT_GLYPH,
) {
    fun normalized() = copy(
        thicknessDp = thicknessDp.bounded(1f, 12f, 2f),
        particleSizeDp = particleSizeDp.bounded(4f, 32f, 16f),
        opacity = opacity.coerceIn(0, 100),
        glow = glow.coerceIn(0, 100),
        spacingDp = spacingDp.bounded(6f, 40f, 12f),
        fadeMs = fadeMs.coerceIn(0, 1200),
        glyph = normalizedGlyph(glyph),
    )

    companion object {
        const val MAX_GLYPH_CODE_POINTS = 24
        const val DEFAULT_GLYPH = "✦"

        private fun normalizedGlyph(value: String): String = buildString {
            // Keep joiners, variation selectors, skin tones, and valid supplementary scalars.
            // Don't split surrogate pairs, embed line/control characters, or grow an unbounded stamp.
            var index = 0
            var count = 0
            while (index < value.length && count < MAX_GLYPH_CODE_POINTS) {
                val cp = value.codePointAt(index)
                index += Character.charCount(cp)
                if (Character.isISOControl(cp) || cp in 0xd800..0xdfff) continue
                appendCodePoint(cp)
                count++
            }
        }.takeIf { it.isNotBlank() } ?: DEFAULT_GLYPH
    }
}

private fun Float.bounded(min: Float, max: Float, fallback: Float): Float =
    if (isFinite()) coerceIn(min, max) else fallback

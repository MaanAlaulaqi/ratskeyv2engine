package com.ratskey.v2.data

import kotlin.math.pow
import kotlin.random.Random

enum class AppearanceCategory { COLORS, FONTS, KEYS, TRAILS, DENSITY }

/** Pure, seedable draft transformations; no storage, preferences, or input state. */
object AppearanceRandomizer {
    private data class Palette(
        val deck: Int, val key: Int, val function: Int, val pressed: Int,
        val text: Int, val accent: Int, val border: Int, val trail: Int,
    )

    private fun palette(vararg rgb: Int) = rgb.map { it or 0xff000000.toInt() }.let {
        Palette(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7])
    }

    private val palettes = listOf(
        palette(0x101014, 0x24242c, 0x303039, 0x41414c, 0xf5f5fa, 0xa6b5ff, 0x55556a, 0xf8a1dd),
        palette(0x102227, 0x20353b, 0x31474b, 0x3d5156, 0xf6fffc, 0x6fe2d4, 0x526b70, 0xb9e87e),
        palette(0x241721, 0x372632, 0x482f41, 0x594151, 0xfff4fa, 0xffb4dc, 0x775969, 0xf9c68f),
        palette(0x111e31, 0x22334a, 0x2e415b, 0x3d506b, 0xf4f8ff, 0x9fcaff, 0x5c7490, 0xc5a9ff),
        palette(0x251d15, 0x382b20, 0x49382b, 0x584737, 0xfff5ea, 0xf9c589, 0x786651, 0xa5e0b0),
        palette(0xe7ddcc, 0xf5eddf, 0xece0ce, 0xd9cbb8, 0x25221f, 0x654321, 0x8b7b64, 0x245c65),
        palette(0xe4e8ed, 0xf6f8fc, 0xdde5ee, 0xcbd6e3, 0x15243a, 0x274d80, 0x6e849e, 0x824073),
        palette(0xddece5, 0xf1f9f5, 0xd4e9dc, 0xc7ded0, 0x16392a, 0x205a48, 0x698f7b, 0x6f4387),
        palette(0xede2e7, 0xfcf4f7, 0xf0dce5, 0xe4cbd7, 0x3b2030, 0x873f69, 0xa0778e, 0x345981),
    )

    fun randomize(
        source: KeyboardTheme,
        locked: Set<AppearanceCategory> = emptySet(),
        random: Random = Random.Default,
    ): KeyboardTheme {
        var theme = source
        var appearance = source.appearance
        val chosen = palettes.random(random)
        if (AppearanceCategory.COLORS !in locked) {
            val deck = fill(chosen.deck, chosen.key, random)
            val key = fill(chosen.key, chosen.function, random)
            val function = fill(chosen.function, chosen.pressed, random)
            theme = theme.copy(
                deck = chosen.deck, key = chosen.key, function = chosen.function,
                text = chosen.text, accent = chosen.accent, border = chosen.border,
                pressed = chosen.pressed, gradientEnd = key.colors.last(),
                gradient = if (key.mode == FillMode.SOLID) "Solid" else "Vertical",
                deckFill = deck, keyFill = key, functionFill = function,
            )
        }
        if (AppearanceCategory.FONTS !in locked) {
            appearance = appearance.copy(
                keyFont = font(random), candidateFont = font(random),
                textGlow = TextGlow(
                    color = if (AppearanceCategory.COLORS in locked) source.accent else chosen.accent,
                    radiusDp = random.nextInt(10, 31) / 10f, intensity = random.nextInt(35, 76),
                    keys = random.nextBoolean(), hints = random.nextBoolean(), candidates = random.nextBoolean(),
                ),
                languageFonts = appearance.languageFonts.toSortedMap().mapValues { (code, override) ->
                    override.copy(keyFont = override.keyFont?.let { font(random, code) },
                        candidateFont = override.candidateFont?.let { font(random, code) })
                },
                typography = ProfileTypography(
                    random.nextInt(31, 44), random.nextInt(10, 14),
                    random.nextInt(16, 21), random.nextInt(13, 17),
                ),
            )
        }
        if (AppearanceCategory.KEYS !in locked) {
            appearance = appearance.copy(keys = KeyAppearance(
                random.nextInt(2, 15).toFloat(),
                random.nextInt(5, 26) / 10f,
                random.nextInt(3, 15) / 10f,
            ))
        }
        if (AppearanceCategory.DENSITY !in locked) {
            appearance = appearance.copy(density = SymbolDensity.entries.random(random))
        }
        if (AppearanceCategory.TRAILS !in locked) {
            // When colors are locked, use a palette-independent pair; never overwrite the palette.
            val colors = if (AppearanceCategory.COLORS in locked)
                palettes.random(random).let { it.accent to it.trail }
            else chosen.accent to chosen.trail
            appearance = appearance.copy(
                firstTrail = trail(colors.first, random),
                secondTrail = trail(colors.second, random),
            )
        }
        // Reduced motion belongs to the user, not to the randomized look.
        return theme.copy(appearance = appearance)
    }

    private fun fill(start: Int, end: Int, random: Random): ThemeFill {
        val mode = FillMode.entries.random(random)
        if (mode == FillMode.SOLID) return ThemeFill.solid(start)
        return ThemeFill(
            mode = mode, continuous = random.nextBoolean(), angle = random.nextInt(360),
            centerX = random.nextInt(25, 76), centerY = random.nextInt(25, 76),
            radius = random.nextInt(60, 111), colors = listOf(start, end),
        )
    }

    private fun font(random: Random, code: String? = null): FontChoice {
        val entry = FontCatalog.entries.filter { code == null || if (code == "ar") it.supportsArabic else it.supportsLatin }.random(random)
        val weight = entry.supportedWeight(listOf(400, 500, 600).random(random))
        return FontChoice(entry.id, weight)
    }

    private fun trail(color: Int, random: Random): TrailSettings {
        val style = TrailStyle.entries.filterNot { it == TrailStyle.OFF }.random(random)
        val glyph = when (style) {
            TrailStyle.EMOJI -> listOf("✨|🌙", "🦝|🐾", "💫|⭐", "🌸|🍃").random(random)
            else -> listOf("✦|·", "◇|✧", "♡|☆", "❋|✿").random(random)
        }
        return TrailSettings(
            style = style, color = color, thicknessDp = random.nextInt(15, 46) / 10f,
            particleSizeDp = random.nextInt(10, 23).toFloat(), opacity = random.nextInt(75, 101),
            glow = if (style == TrailStyle.NEON) random.nextInt(45, 81) else random.nextInt(0, 41),
            spacingDp = random.nextInt(12, 26).toFloat(), fadeMs = random.nextInt(180, 551),
            glyph = glyph,
        )
    }

    internal fun contrast(first: Int, second: Int): Double {
        fun luminance(color: Int): Double {
            fun linear(shift: Int): Double {
                val channel = ((color ushr shift) and 255) / 255.0
                return if (channel <= .04045) channel / 12.92 else ((channel + .055) / 1.055).pow(2.4)
            }
            return .2126 * linear(16) + .7152 * linear(8) + .0722 * linear(0)
        }
        val a = luminance(first)
        val b = luminance(second)
        return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
    }
}

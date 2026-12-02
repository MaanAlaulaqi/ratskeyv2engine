package com.ratskey.v2.data

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class AppearanceRandomizerTest {
    private val source = KeyboardTheme.carbon().copy(
        appearance = AppearanceProfile(
            keyFont = FontChoice("amiri"), density = null, reducedMotion = true,
        ),
        functionFill = ThemeFill.solid(0xff151617.toInt()).copy(
            mode = FillMode.RADIAL, continuous = true, radius = 99,
        ),
    )

    @Test fun seedDeterministicAndSourceUntouched() {
        val a = AppearanceRandomizer.randomize(source, random = Random(12))
        assertEquals(a, AppearanceRandomizer.randomize(source, random = Random(12)))
        assertNotEquals(a, AppearanceRandomizer.randomize(source, random = Random(13)))
        assertEquals("Carbon", a.name)
        assertEquals(FontChoice("amiri"), source.appearance.keyFont)
        assertTrue(a.appearance.reducedMotion)
    }

    @Test fun locksPreserveEveryFieldIncludingInheritance() {
        val colors = AppearanceRandomizer.randomize(source, setOf(AppearanceCategory.COLORS), Random(3))
        assertEquals(source, colors.copy(appearance = source.appearance))
        for (category in AppearanceCategory.entries) {
            val a = AppearanceRandomizer.randomize(source, setOf(category), Random(9)).appearance
            when (category) {
                AppearanceCategory.COLORS -> Unit
                AppearanceCategory.FONTS -> {
                    assertEquals(source.appearance.keyFont, a.keyFont)
                    assertEquals(source.appearance.candidateFont, a.candidateFont)
                    assertEquals(source.appearance.typography, a.typography)
                    assertEquals(source.appearance.textGlow, a.textGlow)
                }
                AppearanceCategory.KEYS -> assertEquals(source.appearance.keys, a.keys)
                AppearanceCategory.TRAILS -> {
                    assertEquals(source.appearance.firstTrail, a.firstTrail)
                    assertEquals(source.appearance.secondTrail, a.secondTrail)
                }
                AppearanceCategory.DENSITY -> assertNull(a.density)
            }
            assertTrue(a.reducedMotion)
        }
        assertEquals(source, AppearanceRandomizer.randomize(source, AppearanceCategory.entries.toSet(), Random(9)))
    }

    @Test fun languageOverridesRespectFontLockAndScriptWithoutCreatingNewOverrides() {
        val original = source.copy(appearance = source.appearance
            .withLanguageFonts("ar", LanguageFontOverride(keyFont = FontChoice("amiri")))
            .withLanguageFonts("en", LanguageFontOverride(candidateFont = FontChoice("courier-prime"))))
        val locked = AppearanceRandomizer.randomize(original, setOf(AppearanceCategory.FONTS), Random(8))
        assertEquals(original.appearance.languageFonts, locked.appearance.languageFonts)
        for (seed in 0..49) {
            val result = AppearanceRandomizer.randomize(original, random = Random(seed))
            assertEquals(original.appearance.languageFonts.keys, result.appearance.languageFonts.keys)
            assertNull(result.appearance.languageFonts.getValue("ar").candidateFont)
            assertNull(result.appearance.languageFonts.getValue("en").keyFont)
            assertTrue(FontCatalog.find(result.appearance.keyFontFor("ar").id)!!.supportsArabic)
            assertTrue(FontCatalog.find(result.appearance.candidateFontFor("en").id)!!.supportsLatin)
        }
    }

    @Test fun allGeneratedProfilesAreBoundedAndReadable() {
        val seenFonts = mutableSetOf<String>()
        val seenStyles = mutableSetOf<TrailStyle>()
        val seenFills = mutableSetOf<FillMode>()
        for (seed in 0..499) {
            val t = AppearanceRandomizer.randomize(source, random = Random(seed))
            assertEquals(t.appearance, t.appearance.normalized())
            val backgrounds = listOf(t.deck, t.key, t.function, t.pressed) +
                t.deckFill.colors + t.keyFill.colors + t.functionFill.colors
            for (bg in backgrounds) {
                assertEquals(255, bg ushr 24)
                assertTrue("seed $seed $bg", AppearanceRandomizer.contrast(t.text, bg) >= 4.5)
            }
            assertTrue(AppearanceRandomizer.contrast(t.accent, t.deck) >= 4.5)
            for (font in listOf(t.appearance.keyFont, t.appearance.candidateFont)) {
                val entry = FontCatalog.find(font.id)!!
                assertTrue(font.weight in entry.minWeight..entry.maxWeight)
                seenFonts.add(font.id)
            }
            seenStyles.add(t.appearance.firstTrail.style)
            seenStyles.add(t.appearance.secondTrail.style)
            seenFills.add(t.deckFill.mode)
        }
        assertEquals(FontCatalog.entries.map { it.id }.toSet(), seenFonts)
        assertEquals(TrailStyle.entries.filterNot { it == TrailStyle.OFF }.toSet(), seenStyles)
        assertEquals(FillMode.entries.toSet(), seenFills)
    }
}

package com.ratskey.v2.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EmojiCategoryTest {
    @Test
    fun everyCatalogCategoryHasAUniqueStableFilter() {
        assertEquals(
            mapOf(
                "Faces" to 0, "People" to 1, "Hearts" to 2,
                "Animals" to 3, "Food" to 4, "Activities" to 5,
                "Travel" to 6, "Objects" to 7, "Flags" to 8,
                "Symbols" to 9, "Components" to 10,
            ),
            EmojiCategory.entries.associate { it.label to it.catalogId },
        )
        assertEquals(EmojiCategory.entries.size, EmojiCategory.entries.map { it.catalogId }.toSet().size)
    }

    @Test
    fun pinnedAssetMatchesThePickerCategorySemantics() {
        val catalog = listOf(
            File("src/main/assets/emoji/catalog.tsv"),
            File("app/src/main/assets/emoji/catalog.tsv"),
        ).firstOrNull { it.isFile } ?: error("Pinned emoji catalog is missing")
        val entries = catalog.readLines().filter { it.isNotBlank() }.map { line ->
            val (id, glyph, _) = line.split('\t', limit = 3)
            glyph to id.toInt()
        }
        assertEquals(3972, entries.size)
        assertEquals(EmojiCategory.entries.map { it.catalogId }.toSet(), entries.map { it.second }.toSet())
        assertEquals(entries.size, entries.map { it.first }.toSet().size)

        // Independent representative glyphs from every semantic group. These
        // catch the old off-by-one heart omission and swapped category IDs.
        val samples = mapOf(
            EmojiCategory.FACES to "😀",
            EmojiCategory.PEOPLE to "👋",
            EmojiCategory.HEARTS to "💌",
            EmojiCategory.ANIMALS to "🐵",
            EmojiCategory.FOOD to "🍇",
            EmojiCategory.ACTIVITIES to "🎃",
            EmojiCategory.TRAVEL to "🌍",
            EmojiCategory.OBJECTS to "👓",
            EmojiCategory.FLAGS to "🏁",
            EmojiCategory.SYMBOLS to "🏧",
            EmojiCategory.COMPONENTS to "🏻",
        )
        val ids = entries.toMap()
        samples.forEach { (category, glyph) ->
            assertNotNull("Missing representative ${category.label} emoji", ids[glyph])
            assertEquals(category.label, category.catalogId, ids.getValue(glyph))
            assertTrue(entries.any { it.second == category.catalogId })
        }
    }
}

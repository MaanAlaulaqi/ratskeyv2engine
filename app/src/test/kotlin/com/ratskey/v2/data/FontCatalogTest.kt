package com.ratskey.v2.data

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class FontCatalogTest {
    @Test fun distinctCatalogEntriesAndWeights() {
        assertTrue(FontCatalog.entries.size >= 42)
        assertEquals(FontCatalog.entries.size, FontCatalog.entries.map { it.id }.toSet().size)
        assertEquals(FontCatalog.entries.size, FontCatalog.entries.map { it.label }.toSet().size)
        assertEquals(FontCatalog.entries.size + 1, FontCatalog.ids.size)
        assertTrue("system" in FontCatalog.ids)
        assertNull(FontCatalog.find("system"))
        assertNull(FontCatalog.find("../font.ttf"))
        assertNotNull(FontCatalog.find("courier-prime"))
        assertNotNull(FontCatalog.find("noto-sans"))
        assertNotNull(FontCatalog.find("noto-sans-mono"))
        assertTrue(FontCatalog.find("noto-sans-arabic")!!.supportsArabic)
        assertTrue(FontCatalog.find("noto-naskh-arabic")!!.supportsArabic)
        val additionalArabic = FontCatalog.entries.filter { it.category == "Arabic" }
        assertTrue(additionalArabic.size >= 8)
        assertTrue(additionalArabic.all { it.supportsArabic })
        assertTrue(additionalArabic.map { it.id }.containsAll(
            listOf("amiri", "cairo", "tajawal", "almarai", "reem-kufi",
                "aref-ruqaa", "noto-kufi-arabic", "markazi-text"),
        ))

        assertEquals(400, FontCatalog.find("courier-prime")!!.supportedWeight(900))
        for (entry in FontCatalog.entries) {
            assertTrue(entry.id.matches(Regex("[a-z0-9-]+")))
            assertTrue(entry.minWeight in 100..900)
            assertTrue(entry.maxWeight in entry.minWeight..900)
            assertEquals(entry.minWeight, entry.supportedWeight(-1))
            assertEquals(entry.maxWeight, entry.supportedWeight(999))
        }
    }

    @Test fun everyBundledFontAndLicenseMatchesPinnedProvenance() {
        val assets = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .firstOrNull { File(it, FontCatalog.ASSET_ROOT).isDirectory }
            ?: error("Personalization font assets missing")
        val manifest = File(assets, "${FontCatalog.ASSET_ROOT}/catalog-provenance.tsv")
            .readLines().drop(1).associate { row -> row.split('\t').let { it[0] to it } }
        assertEquals(FontCatalog.entries.map { it.id }.toSet(), manifest.keys)
        assertEquals(FontCatalog.entries.size, manifest.values.map { it[3] }.toSet().size)
        assertEquals(FontCatalog.entries.size, manifest.values.map { it[6] }.toSet().size)
        val provenance = File(assets, "${FontCatalog.ASSET_ROOT}/catalog-provenance.json").readText()
        assertTrue(provenance.contains("3be84ecb1cb6f259e6766badc72d86fcb28f5232"))
        assertTrue(provenance.contains("https://github.com/google/fonts"))
        for (entry in FontCatalog.entries) {
            val row = manifest.getValue(entry.id)
            val file = File(assets, entry.assetPath)
            val license = File(assets, entry.licensePath)
            assertTrue(row[4].startsWith("ofl/") && row[5].endsWith("/OFL.txt"))
            assertEquals(entry.label, row[1])
            assertEquals(entry.category, row[2])
            assertEquals(row[8].toLong(), file.length())
            assertEquals(row[6], sha(file))
            assertEquals(row[7], sha(license))
            assertTrue(license.readText().contains("SIL OPEN FONT LICENSE", ignoreCase = true))
            assertEquals(entry.minWeight, row[9].toInt().coerceAtLeast(100))
            assertEquals(entry.maxWeight, row[10].toInt().coerceAtMost(900))
            assertEquals(entry.supportsLatin, row[11].toBoolean())
            assertEquals(entry.supportsArabic, row[12].toBoolean())
        }
    }

    private fun sha(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val size = input.read(buf)
                if (size < 0) break
                digest.update(buf, 0, size)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

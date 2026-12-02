package com.ratskey.v2.ui

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationResourcesTest {
    private data class Entry(val text: String, val translatable: Boolean)
    private fun read(folder: String): Map<String, Entry> {
        val root = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(root, "$folder/strings.xml")).getElementsByTagName("string")
        val output = linkedMapOf<String, Entry>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as org.w3c.dom.Element
            val name = node.getAttribute("name")
            assertFalse("Duplicate resource: $name", output.containsKey(name))
            output[name] = Entry(node.textContent, node.getAttribute("translatable") != "false")
        }
        return output
    }

    @Test
    fun arabicHasEveryTranslatableResourceAndSameFormatArguments() {
        val english = read("values").filterValues { it.translatable }
        val arabic = read("values-ar")
        assertEquals("Arabic resource coverage", english.keys, arabic.keys)
        val placeholder = Regex("%(\\d+)\\$([sd])")
        fun arguments(s: String) = placeholder.findAll(s).map { it.value }.sorted().toList()
        english.forEach { (name, entry) ->
            val translated = arabic.getValue(name).text
            assertTrue("Empty Arabic resource: $name", translated.isNotBlank())
            assertEquals("Format arguments for $name", arguments(entry.text), arguments(translated))
        }
    }
}

package com.radba.remoto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationTest {
    private val resDir = File("src/main/res")

    private fun readStrings(folder: String): List<Pair<String, String>> {
        val file = File(resDir, "$folder/strings.xml")
        assertTrue("Missing $file", file.isFile)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length).map { index ->
            val element = nodes.item(index) as Element
            element.getAttribute("name") to (element.textContent ?: "")
        }
    }

    @Test
    fun everyLocaleHasTheSameKeysAsTheDefault() {
        val base = readStrings("values").map { it.first }
        for (locale in listOf("values-en", "values-pt", "values-es", "values-de")) {
            val keys = readStrings(locale).map { it.first }
            assertEquals("Missing keys in $locale", base.sorted(), keys.sorted())
        }
    }

    @Test
    fun noLocaleHasDuplicateKeys() {
        for (locale in listOf("values", "values-en", "values-pt", "values-es", "values-de")) {
            val keys = readStrings(locale).map { it.first }
            assertEquals("Duplicate keys in $locale", keys.distinct().size, keys.size)
        }
    }

    @Test
    fun noLocaleHasEmptyStrings() {
        for (locale in listOf("values", "values-en", "values-pt", "values-es", "values-de")) {
            val empty = readStrings(locale).filter { it.second.isBlank() }.map { it.first }
            assertTrue("Empty strings in $locale: $empty", empty.isEmpty())
        }
    }

    @Test
    fun everyLocaleUsesTheSamePlaceholdersAsTheDefault() {
        val placeholder = Regex("""%(\d+)\$[a-zA-Z]""")
        val malformed = Regex("""%\d+(?!\$)""")
        val base = readStrings("values").toMap()
        for (locale in listOf("values-en", "values-pt", "values-es", "values-de")) {
            for ((key, value) in readStrings(locale)) {
                val expected = placeholder.findAll(base[key] ?: "").map { it.value }.toSortedSet()
                val actual = placeholder.findAll(value).map { it.value }.toSortedSet()
                assertEquals("Placeholder mismatch for $key in $locale", expected, actual)
                assertTrue(
                    "Malformed placeholder (missing conversion) in $key in $locale: $value",
                    malformed.find(value) == null,
                )
            }
        }
    }
}

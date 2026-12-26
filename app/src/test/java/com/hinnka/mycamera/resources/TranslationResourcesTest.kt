package com.hinnka.mycamera.resources

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TranslationResourcesTest {
    private val root = File(requireNotNull(System.getProperty("photeditor.resourcesDir")))

    private data class TextResource(val text: String, val translatable: Boolean, val formatted: Boolean)

    private fun readStrings(directory: File): Map<String, TextResource> {
        val strings = linkedMapOf<String, TextResource>()
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        directory.listFiles().orEmpty().filter { it.extension == "xml" }.sorted().forEach { file ->
            val elements = factory.newDocumentBuilder().parse(file).getElementsByTagName("string")
            for (index in 0 until elements.length) {
                val element = elements.item(index) as Element
                val name = element.getAttribute("name")
                assertFalse("Duplicate $name in $directory", name in strings)
                strings[name] = TextResource(
                    element.textContent,
                    element.getAttribute("translatable") != "false",
                    element.getAttribute("formatted") != "false",
                )
            }
        }
        return strings
    }

    private val formatArgument = Regex("%(?:(\\d+)\\$)?[-#+ 0,(<]*\\d*(?:\\.\\d+)?([a-zA-Z%])")

    private fun arguments(text: String): List<Pair<Int, Char>> {
        var implicitIndex = 0
        return formatArgument.findAll(text).mapNotNull { match ->
            val type = match.groupValues[2].single()
            if (type == '%' || type == 'n') null
            else (match.groupValues[1].toIntOrNull() ?: ++implicitIndex) to type.lowercaseChar()
        }.toList().sortedWith(compareBy({ it.first }, { it.second }))
    }

    @Test fun androidLanguagePickerMatchesTheShippedTranslations() {
        val resources = root.listFiles().orEmpty().filter {
            it.name.startsWith("values-") && File(it, "strings.xml").isFile
        }.map { directory ->
            val qualifier = directory.name.removePrefix("values-")
            val tag = qualifier.removePrefix("b+").replace('+', '-').replace("-r", "-")
            java.util.Locale.forLanguageTag(tag).toLanguageTag()
        }.toSet() + "en"
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val nodes = factory.newDocumentBuilder().parse(File(root, "xml/editor_locales.xml")).getElementsByTagName("locale")
        val listed = (0 until nodes.length).map {
            val tag = (nodes.item(it) as Element).getAttribute("android:name")
            java.util.Locale.forLanguageTag(tag).toLanguageTag()
        }
        assertEquals("Duplicated picker language", listed.toSet().size, listed.size)
        assertEquals("App language picker differs from the available translations", resources, listed.toSet())
    }

    @Test fun everyQuantityMatchesTheDefaultFormatInEveryShippedLocale() {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        fun read(directory: File): Map<String, Map<String, String>> {
            val result = linkedMapOf<String, Map<String, String>>()
            val plurals = factory.newDocumentBuilder().parse(File(directory, "plurals.xml")).getElementsByTagName("plurals")
            for (index in 0 until plurals.length) {
                val element = plurals.item(index) as Element
                val name = element.getAttribute("name")
                val items = element.getElementsByTagName("item")
                val forms = linkedMapOf<String, String>()
                for (i in 0 until items.length) {
                    val item = items.item(i) as Element
                    val quantity = item.getAttribute("quantity")
                    assertFalse("Duplicate $quantity in $directory/$name", quantity in forms)
                    assertTrue("Empty $quantity in $directory/$name", item.textContent.isNotBlank())
                    forms[quantity] = item.textContent
                }
                assertTrue("Missing other in $directory/$name", "other" in forms)
                assertFalse("Duplicate $name in $directory", name in result)
                result[name] = forms
            }
            return result
        }
        val base = read(File(root, "values"))
        assertTrue(base.isNotEmpty())
        val needsSingular = setOf("values", "values-es", "values-de", "values-fr", "values-pt-rBR")
        val needsMany = setOf("values-es", "values-fr", "values-pt-rBR")
        root.listFiles().orEmpty().filter { it.name.startsWith("values") && File(it, "strings.xml").isFile }.forEach { directory ->
            val translated = read(directory)
            assertEquals(directory.name, base.keys, translated.keys)
            translated.forEach { (name, forms) ->
                if (directory.name in needsSingular) assertTrue("Missing one in $directory/$name", "one" in forms)
                if (directory.name in needsMany) assertTrue("Missing many in $directory/$name", "many" in forms)
                val expected = arguments(base.getValue(name).getValue("other"))
                forms.forEach { (quantity, text) ->
                    assertEquals("$directory/$name/$quantity", expected, arguments(text))
                }
            }
        }
    }

    @Test fun everyShippedLocaleHasCompleteStringsAndMatchingFormatArguments() {
        val base = readStrings(File(root, "values"))
        assertTrue("Default resources were not loaded", base.isNotEmpty())
        val locales = root.listFiles().orEmpty().filter {
            it.name.startsWith("values-") && File(it, "strings.xml").isFile
        }
        assertTrue("No translated resources were loaded", locales.isNotEmpty())
        val errors = mutableListOf<String>()
        locales.forEach { directory ->
            val translated = readStrings(directory)
            base.filterValues { it.translatable }.forEach { (name, original) ->
                val value = translated[name]
                val label = "${directory.name}/$name"
                when {
                    value == null -> errors += "$label is missing"
                    value.text.isBlank() && original.text.isNotBlank() -> errors += "$label is empty"
                    value.text.contains('▁') || value.text.contains(Regex("98765\\d{3,}")) ->
                        errors += "$label contains an unresolved translation marker"
                    original.formatted && arguments(original.text) != arguments(value.text) ->
                        errors += "$label has incompatible format arguments"
                }
            }
        }
        assertEquals(errors.joinToString("\n"), emptyList<String>(), errors)
    }
}

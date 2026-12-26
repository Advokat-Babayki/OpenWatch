package com.openwatch.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringResourcesTest {
    @Test
    fun `ru and en string resources have same keys and placeholders`() {
        val en = loadStrings("src/main/res/values/strings.xml")
        val ru = loadStrings("src/main/res/values-ru/strings.xml")
        assertEquals(en.keys, ru.keys)
        val placeholder = Regex("%\\d+\\$[sd]")
        for (key in en.keys) {
            assertEquals(
                key,
                placeholder.findAll(en.getValue(key)).map { it.value }.toSet(),
                placeholder.findAll(ru.getValue(key)).map { it.value }.toSet(),
            )
        }
    }

    private fun loadStrings(path: String): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = document.getElementsByTagName("string")
        val result = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes.getNamedItem("name").nodeValue
            val value = node.textContent
            check(result.put(name, value) == null) { "Duplicate string $name in $path" }
        }
        return result
    }
}

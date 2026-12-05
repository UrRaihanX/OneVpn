package com.urraihanx.onevpn.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** English and Bengali string files must define the same keys with the same format arguments. */
class StringsParityTest {

    private val entry = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
    private val arg = Regex("""%(?:\d+\$)?[sdf]""")

    private fun load(path: String): List<Pair<String, String>> {
        val file = File(path)
        assertTrue("missing $path (cwd ${File(".").absolutePath})", file.exists())
        return entry.findAll(file.readText()).map { it.groupValues[1] to it.groupValues[2] }.toList()
    }

    private val en get() = load("src/main/res/values/strings.xml")
    private val bn get() = load("src/main/res/values-bn/strings.xml")

    @Test fun noDuplicateKeys() {
        for ((label, list) in listOf("en" to en, "bn" to bn)) {
            val dupes = list.groupBy { it.first }.filterValues { it.size > 1 }.keys
            assertTrue("$label has duplicate keys: $dupes", dupes.isEmpty())
        }
    }

    @Test fun sameKeys() {
        val e = en.map { it.first }.toSet()
        val b = bn.map { it.first }.toSet()
        assertTrue("only in en: ${e - b}", (e - b).isEmpty())
        assertTrue("only in bn: ${b - e}", (b - e).isEmpty())
    }

    @Test fun sameFormatArguments() {
        val b = bn.toMap()
        for ((key, value) in en) {
            val x = arg.findAll(value).map { it.value.last() }.sorted().toList()
            val y = arg.findAll(b[key].orEmpty()).map { it.value.last() }.sorted().toList()
            assertEquals("format arguments differ for $key", x, y)
        }
    }
}

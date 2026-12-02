package com.focusstudy.poc

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Release gate for Arabic copy: scans every string literal in the app sources that contains
 * Arabic letters for typing mistakes that are always wrong in user-facing text.
 */
class ArabicTextGateTest {
    private val literal = Regex("\"((?:[^\"\\\\\\n]|\\\\.)*)\"")
    private val arabic = Regex("[\\u0600-\\u06FF]")
    private val rules = mapOf(
        "double space between Arabic words" to Regex("[\\u0600-\\u06FF]  +[\\u0600-\\u06FF]"),
        "space before Arabic punctuation" to Regex("[\\u0600-\\u06FF] [\\u060C\\u061F\\u061B]"),
        "kashida followed by a space and an Arabic word" to Regex("\\u0640 [\\u0600-\\u06FF]"),
        "Persian yeh or kaf instead of the Arabic letter" to Regex("[\\u06CC\\u06A9]")
    )

    private fun sources(): List<File> {
        val roots = listOf(File("src/main/java"), File("../desktop/src/main/kotlin"))
        return roots.flatMap { r -> r.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    @Test
    fun noArabicTypingMistakesInStringLiterals() {
        val files = sources()
        assertTrue("sources not found from ${File(".").absolutePath}", files.isNotEmpty())
        val problems = mutableListOf<String>()
        files.forEach { f ->
            f.readLines(Charsets.UTF_8).forEachIndexed { i, line ->
                val code = line.trimStart()
                if (code.startsWith("//") || code.startsWith("*") || code.startsWith("/*")) return@forEachIndexed
                literal.findAll(line).forEach { m ->
                    val text = m.groupValues[1]
                    if (!arabic.containsMatchIn(text)) return@forEach
                    rules.forEach { (name, rx) ->
                        if (rx.containsMatchIn(text)) problems += "${f.name}:${i + 1} $name: ${text.take(60)}"
                    }
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}

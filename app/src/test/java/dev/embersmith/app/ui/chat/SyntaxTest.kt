package dev.embersmith.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntaxTest {

    private fun joined(code: String, language: String?) =
        tokenize(code, language).joinToString("") { it.text }

    @Test
    fun `kotlin keywords strings comments numbers and annotations are classified`() {
        val code = """
            @Composable
            fun Greet(name: String): String {
                // say hi
                val count = 42
                return "Hello, ${'$'}name" + count
            }
        """.trimIndent()
        val tokens = tokenize(code, "kotlin")

        assertEquals(code, tokens.joinToString("") { it.text })
        assertTrue(tokens.any { it.text == "@Composable" && it.type == TokenType.Annotation })
        assertTrue(tokens.any { it.text == "fun" && it.type == TokenType.Keyword })
        assertTrue(tokens.any { it.text == "// say hi" && it.type == TokenType.Comment })
        assertTrue(tokens.any { it.text == "42" && it.type == TokenType.Number })
        assertTrue(tokens.any { it.type == TokenType.String && it.text.startsWith("\"Hello, ") })
        assertTrue(tokens.none { it.text == "Greet" && it.type == TokenType.Keyword })
    }

    @Test
    fun `python triple quoted strings and hash comments stay whole`() {
        val code = "def f():\n    \"\"\"doc\n    line\"\"\"\n    # note\n    return 3.14"
        val tokens = tokenize(code, "python")

        assertEquals(code, joined(code, "python"))
        assertTrue(tokens.any { it.type == TokenType.String && it.text == "\"\"\"doc\n    line\"\"\"" })
        assertTrue(tokens.any { it.type == TokenType.Comment && it.text == "# note" })
        assertTrue(tokens.any { it.text == "def" && it.type == TokenType.Keyword })
    }

    @Test
    fun `block comments and escaped quotes do not leak in c-like code`() {
        val code = """val s = "a \"b\" c"; /* open
        close */ int x = 7;"""
        val tokens = tokenize(code, "java")

        assertEquals(code, joined(code, "java"))
        assertTrue(tokens.any { it.type == TokenType.Comment && it.text.startsWith("/*") })
        assertTrue(tokens.any { it.type == TokenType.String && it.text == "\"a \\\"b\\\" c\"" })
        assertTrue(tokens.any { it.text == "int" && it.type == TokenType.Keyword })
        assertTrue(tokens.any { it.text == "7" && it.type == TokenType.Number })
    }

    @Test
    fun `json literals and numbers highlight but identifiers do not`() {
        val code = """{"ok": true, "count": 12, "name": "embersmith"}"""
        val tokens = tokenize(code, "json")

        assertEquals(code, joined(code, "json"))
        assertTrue(tokens.any { it.text == "true" && it.type == TokenType.Keyword })
        assertTrue(tokens.any { it.text == "12" && it.type == TokenType.Number })
        assertTrue(tokens.none { it.text == "count" && it.type == TokenType.Keyword })
        assertTrue(tokens.none { it.type == TokenType.Annotation })
    }

    @Test
    fun `shell lines after hash are comments`() {
        val code = "# build\n./gradlew assembleDebug --stacktrace"
        val tokens = tokenize(code, "bash")

        assertEquals(code, joined(code, "bash"))
        assertTrue(tokens.any { it.text == "# build" && it.type == TokenType.Comment })
        assertTrue(tokens.none { it.text == "assembleDebug" && it.type == TokenType.Keyword })
    }

    @Test
    fun `unknown or missing language is one plain token`() {
        val code = "anything at all\n"
        assertEquals(listOf(SyntaxToken(code, TokenType.Plain)), tokenize(code, null))
        assertEquals(listOf(SyntaxToken(code, TokenType.Plain)), tokenize(code, "mermaid"))
    }
}

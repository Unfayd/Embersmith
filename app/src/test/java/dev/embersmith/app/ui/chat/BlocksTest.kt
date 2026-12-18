package dev.embersmith.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocksTest {

    @Test
    fun `plain text stays one block`() {
        val blocks = parseBlocks("Just a reply, no code.")
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is Block.Text)
    }

    @Test
    fun `fenced code gets its own block with a language`() {
        val raw = """
            Here is the row.

            ```kotlin
            Row(Modifier.height(64.dp))
            ```

            Then the caption.
        """.trimIndent()

        val blocks = parseBlocks(raw)
        assertEquals(3, blocks.size)
        assertEquals("Here is the row.", (blocks[0] as Block.Text).text)

        val code = blocks[1] as Block.Code
        assertEquals("kotlin", code.language)
        assertEquals("Row(Modifier.height(64.dp))", code.code)

        assertEquals("Then the caption.", (blocks[2] as Block.Text).text)
    }

    @Test
    fun `unclosed fence renders what arrived so far`() {
        val blocks = parseBlocks("Working on it\n\n```kotlin\nfun main() {")
        assertEquals(2, blocks.size)
        assertEquals("kotlin", (blocks[1] as Block.Code).language)
        assertEquals("fun main() {", (blocks[1] as Block.Code).code)
    }

    @Test
    fun `fence without a language reports null`() {
        val blocks = parseBlocks("```\nplain\n```")
        assertEquals(null, (blocks[0] as Block.Code).language)
        assertEquals("plain", (blocks[0] as Block.Code).code)
    }
}

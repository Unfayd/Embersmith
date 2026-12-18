package dev.embersmith.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {

    @Test
    fun `headings paragraphs lists quotes and rules become blocks`() {
        val blocks = parseMarkdown(
            """
            # Title

            First line
            second line

            - one
              - nested
            3. three

            > quoted

            ---
            """.trimIndent(),
        )

        assertEquals(MdBlock.Heading(1, listOf(MdInline("Title"))), blocks[0])
        assertEquals(
            MdBlock.Paragraph(listOf(MdInline("First line\nsecond line"))),
            blocks[1],
        )
        assertEquals(MdBlock.ListItem("• ", listOf(MdInline("one"))), blocks[2])
        assertEquals(MdBlock.ListItem("◦ ", listOf(MdInline("nested"))), blocks[3])
        assertEquals(MdBlock.ListItem("3. ", listOf(MdInline("three"))), blocks[4])
        assertEquals(MdBlock.Quote(listOf(MdInline("quoted"))), blocks[5])
        assertEquals(MdBlock.Rule, blocks[6])
    }

    @Test
    fun `inline bold code and links carry their attributes`() {
        val spans = parseInline("see **docs** and `code` at [site](https://example.com)")

        val bold = spans.first { it.text == "docs" }
        assertTrue(bold.bold)

        val code = spans.first { it.text == "code" }
        assertTrue(code.code)

        val link = spans.first { it.text == "site" }
        assertEquals("https://example.com", link.link)
    }

    @Test
    fun `italic markers wrap text but snake case stays plain`() {
        val italic = parseInline("*really*").single()
        assertTrue(italic.italic)
        assertEquals("really", italic.text)

        val snake = parseInline("use snake_case_names here")
        assertEquals("use snake_case_names here", snake.joinToString("") { it.text })
        assertTrue(snake.none { it.italic || it.bold || it.code || it.link != null })
    }

    @Test
    fun `non web link targets are shown as plain text`() {
        val spans = parseInline("[tap](javascript:void)")
        assertEquals("tap", spans.joinToString("") { it.text })
        assertNull(spans.firstOrNull { it.link != null })
        assertFalse(spans.any { it.code })
    }

    @Test
    fun `escaped markers and unmatched backticks survive as text`() {
        val escaped = parseInline("""\*not italic\*""").joinToString("") { it.text }
        assertEquals("*not italic*", escaped)

        val unmatched = parseInline("a ` b").single()
        assertEquals("a ` b", unmatched.text)
        assertFalse(unmatched.code)
    }

    @Test
    fun `code fences inside prose are left for the block splitter`() {
        val blocks = parseMarkdown("before\n```\nafter")
        assertEquals(
            listOf(MdBlock.Paragraph(listOf(MdInline("before"))), MdBlock.Paragraph(listOf(MdInline("after")))),
            blocks,
        )
    }
}

package dev.embersmith.app.ui.chat

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.embersmith.app.ui.theme.EmbersmithPalette
import dev.embersmith.app.ui.theme.JetBrainsMono
import dev.embersmith.app.ui.theme.embersmith

/** Inline markdown: bold, italic, inline code and links. Plain data so it can be tested. */
data class MdInline(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
)

sealed interface MdBlock {
    data class Heading(val level: Int, val spans: List<MdInline>) : MdBlock
    data class Paragraph(val spans: List<MdInline>) : MdBlock
    data class ListItem(val marker: String, val spans: List<MdInline>) : MdBlock
    data class Quote(val spans: List<MdInline>) : MdBlock
    data object Rule : MdBlock
}

/**
 * Block-level markdown for the prose between code fences: headings, bullet and numbered
 * lists, quotes, rules, paragraphs and inline emphasis. Tables and HTML are left as text.
 */
fun parseMarkdown(text: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val paragraph = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks += MdBlock.Paragraph(parseInline(paragraph.joinToString("\n")))
            paragraph.clear()
        }
    }

    text.lines().forEach { rawLine ->
        val line = rawLine.trimEnd()
        val trimmed = line.trimStart()
        when {
            trimmed.isEmpty() -> flushParagraph()

            trimmed.startsWith("```") -> flushParagraph()

            HEADING.matches(trimmed) -> {
                flushParagraph()
                val match = HEADING.find(trimmed)!!
                blocks += MdBlock.Heading(
                    level = match.groupValues[1].length,
                    spans = parseInline(match.groupValues[2].trim()),
                )
            }

            RULE.matches(trimmed) -> {
                flushParagraph()
                blocks += MdBlock.Rule
            }

            BULLET.matches(line) -> {
                flushParagraph()
                val match = BULLET.find(line)!!
                val indent = match.groupValues[1].length
                blocks += MdBlock.ListItem(
                    marker = if (indent >= 2) "◦ " else "• ",
                    spans = parseInline(match.groupValues[2]),
                )
            }

            ORDERED.matches(line) -> {
                flushParagraph()
                val match = ORDERED.find(line)!!
                blocks += MdBlock.ListItem(
                    marker = "${match.groupValues[2]}. ",
                    spans = parseInline(match.groupValues[3]),
                )
            }

            trimmed.startsWith(">") -> {
                flushParagraph()
                blocks += MdBlock.Quote(parseInline(trimmed.removePrefix(">").trim()))
            }

            else -> paragraph += trimmed
        }
    }
    flushParagraph()
    return blocks
}

fun parseInline(text: String): List<MdInline> = inline(text, bold = false, italic = false, link = null)

private fun inline(text: String, bold: Boolean, italic: Boolean, link: String?): List<MdInline> {
    val out = mutableListOf<MdInline>()
    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isNotEmpty()) {
            out += MdInline(buffer.toString(), bold = bold, italic = italic, link = link)
            buffer.clear()
        }
    }

    var i = 0
    while (i < text.length) {
        val c = text[i]

        if (c == '\\' && i + 1 < text.length) {
            buffer.append(text[i + 1])
            i += 2
            continue
        }

        if (c == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                flush()
                out += MdInline(
                    text = text.substring(i + 1, end),
                    bold = bold,
                    italic = italic,
                    code = true,
                )
                i = end + 1
                continue
            }
        }

        if (c == '*' && i + 1 < text.length && text[i + 1] == '*') {
            val end = text.indexOf("**", i + 2)
            if (end > i + 2) {
                flush()
                out += inline(text.substring(i + 2, end), bold = true, italic = italic, link = link)
                i = end + 2
                continue
            }
        }

        if (c == '*' || c == '_') {
            val before = if (i == 0) ' ' else text[i - 1]
            val canOpen = if (c == '_') !before.isLetterOrDigit() else !before.isLetterOrDigit()
            if (canOpen) {
                val end = italicClose(text, c, i + 1, afterOpen = i)
                if (end > 0) {
                    flush()
                    out += inline(text.substring(i + 1, end), bold = bold, italic = true, link = link)
                    i = end + 1
                    continue
                }
            }
        }

        if (c == '[') {
            val closeLabel = text.indexOf(']', i + 1)
            if (closeLabel > i && closeLabel + 1 < text.length && text[closeLabel + 1] == '(') {
                val closeUrl = text.indexOf(')', closeLabel + 2)
                if (closeUrl > closeLabel + 2) {
                    val label = text.substring(i + 1, closeLabel)
                    val url = text.substring(closeLabel + 2, closeUrl).trim()
                        .takeIf { it.startsWith("https://") || it.startsWith("http://") }
                    flush()
                    out += inline(label, bold = bold, italic = italic, link = url ?: link)
                    i = closeUrl + 1
                    continue
                }
            }
        }

        buffer.append(c)
        i += 1
    }
    flush()
    return out
}

/** Finds the closing single `*` or `_`, ignoring doubles, spaces and snake_case. */
private fun italicClose(text: String, marker: Char, from: Int, afterOpen: Int): Int {
    var j = from
    while (j < text.length) {
        if (text[j] == marker) {
            if (j + 1 < text.length && text[j + 1] == marker) {
                j += 2
                continue
            }
            val before = text[j - 1]
            val after = if (j + 1 < text.length) text[j + 1] else ' '
            val ok = !before.isWhitespace() && j > afterOpen + 1 && !after.isLetterOrDigit()
            if (ok) return j
        }
        j += 1
    }
    return -1
}

private val HEADING = Regex("""^(#{1,6})\s+(.*)$""")
private val RULE = Regex("""^(-{3,}|\*{3,}|_{3,})$""")
private val BULLET = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val ORDERED = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")

@Composable
fun MarkdownText(text: String, showCaret: Boolean, modifier: Modifier = Modifier) {
    val palette = embersmith
    val blocks = remember(text) { parseMarkdown(text) }
    val annotated = remember(blocks, showCaret, palette) {
        buildMarkdownString(blocks, palette, showCaret)
    }
    val inlineContent = remember {
        mapOf(
            CARET to InlineTextContent(
                Placeholder(
                    width = 2.sp,
                    height = 16.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                ),
            ) {
                StreamingCaret()
            },
        )
    }

    SelectionContainer {
        Text(
            text = annotated,
            modifier = modifier,
            inlineContent = inlineContent,
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textPrimary,
        )
    }
}

private fun buildMarkdownString(
    blocks: List<MdBlock>,
    palette: EmbersmithPalette,
    showCaret: Boolean,
) = buildAnnotatedString {
    blocks.forEachIndexed { index, block ->
        if (index > 0) {
            val previous = blocks[index - 1]
            append(if (previous is MdBlock.ListItem && block is MdBlock.ListItem) "\n" else "\n\n")
        }
        when (block) {
            is MdBlock.Heading -> withStyle(
                SpanStyle(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (block.level <= 2) 1.25.em else 1.08.em,
                    color = palette.textPrimary,
                ),
            ) {
                appendSpans(block.spans, palette)
            }

            is MdBlock.Paragraph -> appendSpans(block.spans, palette)

            is MdBlock.ListItem -> {
                withStyle(SpanStyle(color = palette.accentInk)) { append(block.marker) }
                appendSpans(block.spans, palette)
            }

            is MdBlock.Quote -> {
                withStyle(SpanStyle(color = palette.accentInk.copy(alpha = 0.7f))) { append("│ ") }
                withStyle(SpanStyle(color = palette.textSecondary)) { appendSpans(block.spans, palette) }
            }

            MdBlock.Rule -> withStyle(SpanStyle(color = palette.textMuted)) { append("────────") }
        }
    }
    if (showCaret) appendInlineContent(CARET, "\u258C")
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendSpans(
    spans: List<MdInline>,
    palette: EmbersmithPalette,
) {
    spans.forEach { span ->
        if (span.code) {
            withStyle(
                SpanStyle(
                    fontFamily = JetBrainsMono,
                    fontSize = 13.sp,
                    background = palette.raised,
                    color = palette.textPrimary,
                ),
            ) {
                append(span.text)
            }
            return@forEach
        }
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.SemiBold else null,
            fontStyle = if (span.italic) FontStyle.Italic else null,
        )
        val link = span.link
        if (link != null) {
            val linkStyle = SpanStyle(
                color = palette.accentInk,
                textDecoration = TextDecoration.Underline,
            )
            withLink(LinkAnnotation.Url(url = link, styles = TextLinkStyles(style = linkStyle))) {
                withStyle(style + linkStyle) { append(span.text) }
            }
        } else {
            withStyle(style) { append(span.text) }
        }
    }
}

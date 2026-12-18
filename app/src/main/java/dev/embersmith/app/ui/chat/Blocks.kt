package dev.embersmith.app.ui.chat

/** Splits a reply into plain text and fenced code so code can get its own surface. */
sealed interface Block {
    data class Text(val text: String) : Block
    data class Code(val language: String?, val code: String) : Block
}

private const val FENCE = "```"

fun parseBlocks(raw: String): List<Block> {
    if (!raw.contains(FENCE)) {
        return listOf(Block.Text(raw.trim()))
    }

    val blocks = mutableListOf<Block>()
    val text = StringBuilder()
    val code = StringBuilder()
    var language: String? = null
    var inCode = false

    raw.lineSequence().forEach { line ->
        if (line.trimStart().startsWith(FENCE)) {
            if (inCode) {
                blocks += Block.Code(language, code.toString().trimEnd())
                code.clear()
                language = null
                inCode = false
            } else {
                val pending = text.toString().trim()
                if (pending.isNotEmpty()) blocks += Block.Text(pending)
                text.clear()
                language = line.trimStart().removePrefix(FENCE).trim().ifEmpty { null }
                inCode = true
            }
        } else {
            if (inCode) code.appendLine(line) else text.appendLine(line)
        }
    }

    // A fence still open mid-stream: show what arrived so far.
    if (inCode) {
        blocks += Block.Code(language, code.toString().trimEnd())
    } else {
        val pending = text.toString().trim()
        if (pending.isNotEmpty()) blocks += Block.Text(pending)
    }

    return blocks
}

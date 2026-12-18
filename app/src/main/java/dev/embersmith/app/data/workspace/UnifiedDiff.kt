package dev.embersmith.app.data.workspace

/**
 * A small unified-diff reader and applier. It deliberately supports the common shape a
 * model emits — `--- a/path`, `+++ b/path`, `@@` hunks — not the whole patch grammar.
 * Hunks are applied against the file that is on disk, and a hunk whose context does not
 * match is rejected rather than guessed at.
 */
data class DiffLine(val kind: Char, val text: String) {
    val isAddition: Boolean get() = kind == '+'
    val isRemoval: Boolean get() = kind == '-'
    val isContext: Boolean get() = kind == ' '
}

data class DiffHunk(
    val oldStart: Int,
    val oldCount: Int,
    val newStart: Int,
    val newCount: Int,
    val header: String,
    val lines: List<DiffLine>,
) {
    val additions: Int get() = lines.count { it.isAddition }
    val removals: Int get() = lines.count { it.isRemoval }
}

data class FileDiff(
    val oldPath: String?,
    val newPath: String?,
    val hunks: List<DiffHunk> = emptyList(),
) {
    /** Path to write, relative to the workspace root. */
    val path: String? get() = newPath ?: oldPath
    val isNew: Boolean get() = oldPath == null && newPath != null
    val isDelete: Boolean get() = newPath == null && oldPath != null
    val additions: Int get() = hunks.sumOf { it.additions }
    val removals: Int get() = hunks.sumOf { it.removals }
    val applicable: Boolean get() = path != null && (hunks.isNotEmpty() || isDelete)
}

object UnifiedDiff {

    fun parse(text: String): List<FileDiff> {
        val files = mutableListOf<FileDiff>()
        var oldPath: String? = null
        var newPath: String? = null
        var hunks = mutableListOf<DiffHunk>()
        var hunk: DiffHunk? = null
        var lines = mutableListOf<DiffLine>()

        fun flushHunk() {
            val current = hunk
            if (current != null) {
                hunks += current.copy(lines = lines.toList())
            }
            hunk = null
            lines = mutableListOf()
        }

        fun flushFile() {
            flushHunk()
            if (oldPath != null || newPath != null) {
                files += FileDiff(oldPath, newPath, hunks.toList())
            }
            oldPath = null
            newPath = null
            hunks = mutableListOf()
        }

        text.lineSequence().forEach { raw ->
            when {
                raw.startsWith("--- ") -> {
                    flushFile()
                    oldPath = pathOf(raw.removePrefix("--- "))
                }

                raw.startsWith("+++ ") -> {
                    newPath = pathOf(raw.removePrefix("+++ "))
                }

                raw.startsWith("@@") -> {
                    flushHunk()
                    val match = HUNK_HEADER.find(raw)
                    if (match != null) {
                        hunk = DiffHunk(
                            oldStart = match.groupValues[1].toIntOrNull() ?: 0,
                            oldCount = match.groupValues[2].toIntOrNull() ?: 1,
                            newStart = match.groupValues[3].toIntOrNull() ?: 0,
                            newCount = match.groupValues[4].toIntOrNull() ?: 1,
                            header = raw,
                            lines = emptyList(),
                        )
                    }
                }

                hunk != null -> {
                    val marker = raw.firstOrNull()
                    when {
                        raw.isEmpty() -> lines += DiffLine(' ', "")
                        marker == ' ' || marker == '+' || marker == '-' ->
                            lines += DiffLine(marker, raw.drop(1))

                        marker == '\\' -> Unit // "\ No newline at end of file"
                        else -> flushHunk()
                    }
                }
            }
        }
        flushFile()
        return files.filter { it.oldPath != null || it.newPath != null }
    }

    /**
     * Applies the accepted hunks to [original]. [accepted] holds hunk indices; rejected
     * hunks keep their original text. Fails when a hunk no longer matches the file.
     */
    fun apply(original: String, file: FileDiff, accepted: Set<Int>): PatchResult {
        if (file.hunks.isEmpty()) {
            return if (file.isNew) PatchResult.Applied("") else PatchResult.Applied(original)
        }

        // Keep a final empty element to represent the trailing newline.
        val rawLines = if (original.isEmpty()) emptyList() else original.split("\n")
        val trailing = rawLines.lastOrNull().orEmpty().isEmpty() && rawLines.isNotEmpty()
        val source = if (trailing) rawLines.dropLast(1) else rawLines

        val output = mutableListOf<String>()
        var cursor = 0

        file.hunks.forEachIndexed { index, hunk ->
            val start = (hunk.oldStart - 1).coerceAtLeast(0)
            if (start < cursor) {
                return PatchResult.Failed("Hunk ${index + 1} overlaps the previous hunk")
            }
            if (start > source.size) {
                return PatchResult.Failed("Hunk ${index + 1} points past the end of ${file.path ?: "the file"}")
            }
            output += source.subList(cursor, start)

            var position = start
            val replacement = mutableListOf<String>()
            var matches = true
            hunk.lines.forEach { line ->
                when {
                    line.isContext -> {
                        val actual = source.getOrNull(position)
                        if (actual == null || !sameLine(actual, line.text)) {
                            matches = false
                        } else {
                            replacement += actual
                        }
                        position += 1
                    }

                    line.isRemoval -> {
                        val actual = source.getOrNull(position)
                        if (actual == null || !sameLine(actual, line.text)) {
                            matches = false
                        }
                        position += 1
                    }

                    line.isAddition -> replacement += line.text
                }
            }

            if (!matches) {
                return PatchResult.Failed(
                    "Hunk ${index + 1} no longer matches ${file.path ?: "the file"}; refresh and ask for a fresh diff",
                )
            }

            if (index in accepted) {
                output += replacement
            } else {
                output += source.subList(start, position.coerceAtMost(source.size))
            }
            cursor = position.coerceAtMost(source.size)
        }

        output += source.subList(cursor, source.size)
        val body = output.joinToString("\n")
        val content = when {
            trailing -> "$body\n"
            original.isEmpty() && output.isNotEmpty() -> "$body\n"
            else -> body
        }
        return PatchResult.Applied(content)
    }

    private fun sameLine(actual: String, expected: String): Boolean =
        actual.trimEnd('\r') == expected.trimEnd('\r')

    private fun pathOf(value: String): String? {
        val cleaned = value.trim().trim('"')
        if (cleaned == "/dev/null") return null
        return cleaned
            .removePrefix("a/")
            .removePrefix("b/")
            .removePrefix("./")
            .takeIf { it.isNotBlank() }
    }

    private val HUNK_HEADER = Regex("""@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@.*""")
}

sealed interface PatchResult {
    data class Applied(val content: String) : PatchResult
    data class Failed(val reason: String) : PatchResult
}

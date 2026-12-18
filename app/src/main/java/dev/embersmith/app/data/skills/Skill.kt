package dev.embersmith.app.data.skills

/**
 * One installed skill, compatible with the `SKILL.md` convention used by Claude Code,
 * Anthropic Agent Skills and other coding agents.
 *
 * A skill is instructions only: Embersmith never executes scripts that ship with one.
 */
data class Skill(
    val id: String,
    val name: String,
    val description: String,
    val source: String,
    /** Full SKILL.md text, frontmatter included. */
    val body: String,
    /** Relative paths inside the skill folder, including SKILL.md. */
    val files: List<String> = emptyList(),
    val installedAt: Long = System.currentTimeMillis(),
) {
    /** How the user addresses this skill in the composer. */
    val mention: String get() = "@$name"
}

data class SkillFrontmatter(
    val name: String? = null,
    val description: String? = null,
)

/** Reads the YAML frontmatter of a SKILL.md and the instructions below it. */
object SkillMarkdown {

    private const val FENCE = "---"

    fun parse(text: String): SkillFrontmatter {
        val normalized = text.replace("\r\n", "\n").removePrefix("\uFEFF")
        if (!normalized.startsWith(FENCE)) return SkillFrontmatter()
        val end = normalized.indexOf("\n$FENCE", FENCE.length)
        if (end < 0) return SkillFrontmatter()
        val yaml = normalized.substring(FENCE.length, end)
        var name: String? = null
        var description: String? = null
        val lines = yaml.lines()
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val colon = line.indexOf(':')
            if (colon <= 0 || line.startsWith(' ') || line.startsWith('\t')) {
                index += 1
                continue
            }
            val key = line.substring(0, colon).trim().lowercase()
            if (key != "name" && key != "description") {
                index += 1
                continue
            }
            var value = line.substring(colon + 1).trim()
            val folded = value.startsWith(">")
            val literal = value.startsWith("|")
            if (folded || literal) {
                val block = StringBuilder()
                index += 1
                while (index < lines.size) {
                    val next = lines[index]
                    if (next.isNotBlank() && !next.startsWith(' ') && !next.startsWith('\t')) break
                    if (block.isNotEmpty()) block.append(if (folded) ' ' else '\n')
                    block.append(next.trim())
                    index += 1
                }
                value = block.toString().trim()
            } else {
                value = unquote(value)
            }
            if (key == "name") {
                name = value.ifBlank { null }
            } else {
                description = value.ifBlank { null }
            }
            index += 1
        }
        return SkillFrontmatter(name, description)
    }

    /** The instruction body without the frontmatter fence. */
    fun body(text: String): String {
        val normalized = text.replace("\r\n", "\n").removePrefix("\uFEFF")
        if (!normalized.startsWith(FENCE)) return normalized.trim()
        val end = normalized.indexOf("\n$FENCE", FENCE.length)
        if (end < 0) return normalized.trim()
        return normalized.substring(end + FENCE.length + 1).trim()
    }

    /** A stable, filesystem-safe id from a skill name. */
    fun slug(value: String): String {
        val cleaned = value.trim().lowercase()
            .map { character ->
                when {
                    character.isLetterOrDigit() -> character
                    character == '.' || character == '_' || character == '-' -> character
                    else -> '-'
                }
            }
            .joinToString("")
            .trim('-', '.', '_')
            .replace(Regex("-{2,}"), "-")
        return cleaned.take(48).ifBlank { "skill" }
    }

    fun fromMarkdown(
        text: String,
        fallbackName: String,
        id: String,
        source: String,
        files: List<String>,
    ): Skill {
        val frontmatter = parse(text)
        val name = frontmatter.name?.takeIf { it.isNotBlank() } ?: fallbackName
        val description = frontmatter.description?.takeIf { it.isNotBlank() }
            ?: firstParagraph(text).take(280)
        return Skill(
            id = id,
            name = name,
            description = description,
            source = source,
            body = text,
            files = files,
        )
    }

    private fun firstParagraph(text: String): String = body(text)
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith('#') }
        .take(3)
        .joinToString(" ")

    private fun unquote(value: String): String {
        if (value.length >= 2 && (value.first() == '"' || value.first() == '\'')) {
            val quote = value.first()
            if (value.last() == quote) return value.substring(1, value.length - 1)
        }
        return value
    }
}

/** A mention typed in the composer, resolved against installed skills and EmberAgents. */
data class MentionMatch(
    val skills: List<Skill>,
    val agents: List<String>,
)

object SkillMentions {

    /**
     * Finds `@name` tokens that match a known skill or agent. The longest known name wins,
     * so "Code Reviewer" beats "Code". Names are matched case-insensitively and must end at
     * a word boundary.
     */
    fun match(
        text: String,
        skills: List<Skill>,
        agents: List<String>,
    ): MentionMatch {
        val candidates = buildList {
            skills.forEach { add(it.name to it) }
            skills.forEach { skill ->
                if (skill.id != skill.name) add(skill.id to skill)
            }
            agents.forEach { add(it to null) }
        }.sortedByDescending { it.first.length }

        val matchedSkills = LinkedHashMap<String, Skill>()
        val matchedAgents = LinkedHashSet<String>()
        var index = text.indexOf('@')
        while (index >= 0) {
            if (index == 0 || text[index - 1].isWhitespace() || text[index - 1] in "([{\"'") {
                val rest = text.substring(index + 1)
                val hit = candidates.firstOrNull { (name, _) ->
                    rest.startsWith(name, ignoreCase = true) && boundary(rest, name.length)
                }
                if (hit != null) {
                    if (hit.second != null) {
                        matchedSkills[hit.second!!.id] = hit.second!!
                    } else {
                        matchedAgents += hit.first
                    }
                    index = text.indexOf('@', index + 1 + hit.first.length)
                    continue
                }
            }
            index = text.indexOf('@', index + 1)
        }
        return MentionMatch(matchedSkills.values.toList(), matchedAgents.toList())
    }

    private fun boundary(text: String, length: Int): Boolean {
        if (length >= text.length) return true
        val next = text[length]
        return !next.isLetterOrDigit() && next != '_' && next != '-'
    }

    /** Text safe to send after a mention is inserted, keeping the user's trailing words. */
    fun replaceQuery(input: String, name: String): String {
        val at = input.lastIndexOf('@')
        if (at < 0) return "$input@$name "
        return input.substring(0, at) + "@" + name + " "
    }

    /** The text typed after the last `@`, or null when the composer is not mentioning. */
    fun query(input: String): String? {
        val at = input.lastIndexOf('@')
        if (at < 0) return null
        if (at > 0 && !input[at - 1].isWhitespace() && input[at - 1] !in "([{\"'") return null
        val after = input.substring(at + 1)
        if (after.any { it == '\n' || it == ' ' || it == '\t' }) return null
        return after
    }
}

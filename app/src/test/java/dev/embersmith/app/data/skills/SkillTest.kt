package dev.embersmith.app.data.skills

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillMarkdownTest {

    @Test
    fun `reads simple frontmatter`() {
        val text = """
            ---
            name: pdf-tools
            description: Read and fill PDF forms.
            ---
            # PDF tools

            Use the scripts.
        """.trimIndent()

        val frontmatter = SkillMarkdown.parse(text)
        assertEquals("pdf-tools", frontmatter.name)
        assertEquals("Read and fill PDF forms.", frontmatter.description)
        assertTrue(SkillMarkdown.body(text).startsWith("# PDF tools"))
    }

    @Test
    fun `reads folded and quoted values and ignores other keys`() {
        val text = """
            ---
            license: MIT
            name: "Code Reviewer"
            description: >
              Review a diff for bugs
              and regressions.
            allowed-tools: Read, Grep
            ---
            Body
        """.trimIndent()

        val frontmatter = SkillMarkdown.parse(text)
        assertEquals("Code Reviewer", frontmatter.name)
        assertEquals("Review a diff for bugs and regressions.", frontmatter.description)
        assertEquals("Body", SkillMarkdown.body(text))
    }

    @Test
    fun `handles missing frontmatter and crlf`() {
        assertNull(SkillMarkdown.parse("# Just docs").name)
        val crlf = "---\r\nname: a\r\ndescription: b\r\n---\r\nBody\r\n"
        assertEquals("a", SkillMarkdown.parse(crlf).name)
        assertEquals("b", SkillMarkdown.parse(crlf).description)
    }

    @Test
    fun `slug is filesystem safe and stable`() {
        assertEquals("code-reviewer", SkillMarkdown.slug("Code Reviewer"))
        assertEquals("pdf-tools", SkillMarkdown.slug("  PDF Tools  "))
        assertEquals("a-b", SkillMarkdown.slug("a///b"))
        assertEquals("skill", SkillMarkdown.slug("***"))
    }

    @Test
    fun `description falls back to the first paragraphs`() {
        val skill = SkillMarkdown.fromMarkdown(
            text = "---\nname: demo\n---\n# Title\n\nFirst line.\nSecond line.\n",
            fallbackName = "folder",
            id = "demo",
            source = "owner/repo",
            files = listOf("SKILL.md"),
        )

        assertEquals("demo", skill.name)
        assertEquals("First line. Second line.", skill.description)
        assertEquals("@demo", skill.mention)
    }
}

class SkillMentionsTest {

    private val skills = listOf(
        skill("pdf-tools", "Fill PDF forms"),
        skill("code-reviewer", "Review a diff"),
        skill("code", "Short name"),
    )

    @Test
    fun `matches skills and agents at word boundaries`() {
        val match = SkillMentions.match(
            text = "Use @code-reviewer on this diff and ask @debugger",
            skills = skills,
            agents = listOf("debugger", "coder"),
        )

        assertEquals(listOf("code-reviewer"), match.skills.map { it.name })
        assertEquals(listOf("debugger"), match.agents)
    }

    @Test
    fun `longest name wins and matching is case insensitive`() {
        val match = SkillMentions.match(
            text = "@Code-Reviewer please",
            skills = skills,
            agents = emptyList(),
        )

        assertEquals(listOf("code-reviewer"), match.skills.map { it.name })
    }

    @Test
    fun `ignores email addresses and partial names`() {
        val match = SkillMentions.match(
            text = "mail me at dev@code.com or use @pdf-tools-extra",
            skills = skills,
            agents = listOf("debugger"),
        )

        assertTrue(match.skills.isEmpty())
        assertTrue(match.agents.isEmpty())
    }

    @Test
    fun `query tracks the partial mention at the cursor`() {
        assertEquals("cod", SkillMentions.query("look at @cod"))
        assertEquals("", SkillMentions.query("@"))
        assertNull(SkillMentions.query("no mention"))
        assertNull(SkillMentions.query("dev@code.com"))
        assertNull(SkillMentions.query("@code done"))
    }

    @Test
    fun `replace query keeps text before the mention`() {
        assertEquals("Use @code-reviewer ", SkillMentions.replaceQuery("Use @cod", "code-reviewer"))
        assertEquals("@pdf-tools ", SkillMentions.replaceQuery("", "pdf-tools"))
    }

    private fun skill(name: String, description: String) = Skill(
        id = name,
        name = name,
        description = description,
        source = "owner/repo",
        body = "---\nname: $name\n---\nBody",
    )
}

class SkillArchiveTest {

    @Test
    fun `finds nested skills and keeps only their own folder`() {
        val zip = zipOf(
            "repo-main/README.md" to "readme",
            "repo-main/skills/pdf/SKILL.md" to "---\nname: pdf\n---\nPDF body",
            "repo-main/skills/pdf/scripts/fill.py" to "print(1)",
            "repo-main/skills/review/SKILL.md" to "---\nname: review\n---\nReview body",
        )

        val skills = SkillArchive.read(zip)

        assertEquals(listOf("skills/pdf", "skills/review"), skills.map { it.directory })
        assertEquals(setOf("SKILL.md", "scripts/fill.py"), skills[0].files.keys)
        assertEquals(setOf("SKILL.md"), skills[1].files.keys)
        assertEquals("pdf", skills[0].fallbackName)
    }

    @Test
    fun `path scopes the archive to one subtree`() {
        val zip = zipOf(
            "repo-main/skills/pdf/SKILL.md" to "pdf",
            "repo-main/skills/review/SKILL.md" to "review",
        )

        val skills = SkillArchive.read(zip, "skills/pdf")

        assertEquals(1, skills.size)
        assertEquals("pdf", skills.single().fallbackName)
    }

    @Test
    fun `rejects traversal entries and skips oversized files`() {
        val zip = zipOf(
            "repo-main/skills/a/SKILL.md" to "a",
            "repo-main/skills/a/../../escape.txt" to "nope",
            "repo-main/skills/a/big.bin" to "x".repeat(600 * 1024),
        )

        val files = SkillArchive.read(zip).single().files.keys

        assertFalse(files.any { it.contains("..") })
        assertFalse(files.contains("big.bin"))
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}

class GitHubUrlTest {

    @Test
    fun `parses repository forms`() {
        assertEquals(
            GitHubTarget("anthropics", "skills"),
            SkillStore.parseGitHubUrl("https://github.com/anthropics/skills"),
        )
        assertEquals(
            GitHubTarget("anthropics", "skills"),
            SkillStore.parseGitHubUrl("anthropics/skills"),
        )
        assertEquals(
            GitHubTarget("anthropics", "skills"),
            SkillStore.parseGitHubUrl("github.com/anthropics/skills.git"),
        )
    }

    @Test
    fun `parses tree and blob links`() {
        assertEquals(
            GitHubTarget("owner", "repo", "dev", "skills/pdf"),
            SkillStore.parseGitHubUrl("https://github.com/owner/repo/tree/dev/skills/pdf"),
        )
        assertEquals(
            GitHubTarget("owner", "repo", "main", "skills/pdf"),
            SkillStore.parseGitHubUrl("https://github.com/owner/repo/blob/main/skills/pdf/SKILL.md"),
        )
    }

    @Test
    fun `rejects non github and malformed links`() {
        assertNull(SkillStore.parseGitHubUrl("https://gitlab.com/owner/repo"))
        assertNull(SkillStore.parseGitHubUrl("owner"))
        assertNull(SkillStore.parseGitHubUrl("https://github.com/owner/repo/issues/1"))
    }
}

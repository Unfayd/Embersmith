package dev.embersmith.app.data.skills

import android.content.Context
import dev.embersmith.app.data.net.Http
import dev.embersmith.app.data.net.USER_AGENT
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

class SkillInstallException(message: String) : Exception(message)

data class GitHubTarget(
    val owner: String,
    val repo: String,
    val branch: String? = null,
    val path: String? = null,
) {
    val slug: String get() = "$owner/$repo"
}

data class SkillInstallResult(
    val skills: List<Skill>,
    val skipped: List<String> = emptyList(),
)

/** One skill folder found inside a downloaded repository zip. */
data class ArchiveSkill(
    val directory: String,
    val files: Map<String, ByteArray>,
) {
    val markdown: String
        get() = files.entries.first { it.key.equals("SKILL.md", ignoreCase = true) }.value.toString(Charsets.UTF_8)

    val fallbackName: String
        get() = directory.substringAfterLast('/').ifBlank { "skill" }
}

/**
 * Reads a GitHub zip without touching the network, so the archive rules are unit-testable.
 * Entries are limited to a skill folder: SKILL.md plus the files that sit beside it.
 */
object SkillArchive {

    private const val MAX_FILE_BYTES = 512 * 1024
    private const val MAX_SKILL_BYTES = 2 * 1024 * 1024
    private const val MAX_SKILLS = 20
    private const val MAX_ENTRIES = 4_000

    fun read(zip: ByteArray, path: String? = null): List<ArchiveSkill> {
        val scope = path?.trim('/')?.takeIf { it.isNotEmpty() }
        val entries = mutableListOf<Pair<String, ByteArray>>()
        var total = 0L
        var count = 0
        ZipInputStream(ByteArrayInputStream(zip)).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                count += 1
                if (count > MAX_ENTRIES) break
                if (entry.isDirectory) continue
                val name = normalize(entry.name) ?: continue
                // Strip the "<repo>-<branch>/" wrapper GitHub adds to archive zips.
                val relative = name.substringAfter('/', name)
                if (scope != null && !relative.startsWith("$scope/") && relative != scope) continue
                if (entry.size > MAX_FILE_BYTES) continue
                val bytes = readCapped(stream, MAX_FILE_BYTES) ?: continue
                total += bytes.size
                if (total > MAX_SKILL_BYTES * MAX_SKILLS) break
                entries += relative to bytes
            }
        }

        val markdowns = entries.filter { (name, _) ->
            name.substringAfterLast('/').equals("SKILL.md", ignoreCase = true)
        }
        return markdowns.take(MAX_SKILLS).mapNotNull { (markdownPath, _) ->
            val directory = markdownPath.substringBeforeLast('/', "")
            val prefix = if (directory.isEmpty()) "" else "$directory/"
            val files = entries
                .filter { (name, _) -> directory.isEmpty() || name.startsWith(prefix) }
                .associate { (name, bytes) ->
                    name.removePrefix(prefix).trimStart('/') to bytes
                }
                .filterKeys { it.isNotEmpty() }
            if (files.values.sumOf { it.size } > MAX_SKILL_BYTES) {
                null
            } else {
                ArchiveSkill(directory, files)
            }
        }
    }

    private fun readCapped(stream: ZipInputStream, cap: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > cap) return null
        }
        return out.toByteArray()
    }

    /** Rejects absolute paths and `..` segments; normalises Windows separators. */
    private fun normalize(name: String): String? {
        val slashed = name.replace('\\', '/').trimStart('/')
        if (slashed.isEmpty()) return null
        if (slashed.split('/').any { it == ".." || it == "." || it.isEmpty() }) return null
        return slashed
    }
}

/**
 * Installs skills from public GitHub repositories.
 *
 * There is no git binary on Android: the app downloads the repository zip, finds every
 * SKILL.md, and copies each skill folder into app-private storage. Skills are instructions,
 * so no script from a repository is ever executed.
 */
class SkillStore(context: Context) {

    private val root = File(context.filesDir, "skills")
    private val client = Http.client.newBuilder()
        .callTimeout(90, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val mutex = Mutex()

    private val _state = MutableStateFlow(scan())
    val state: StateFlow<List<Skill>> = _state.asStateFlow()

    suspend fun install(rawUrl: String): SkillInstallResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val target = parseGitHubUrl(rawUrl)
                ?: throw SkillInstallException(
                    "Paste a GitHub repository link, such as https://github.com/owner/repo",
                )
            val zip = download(target)
                ?: throw SkillInstallException(
                    "Could not download ${target.slug}. Check that the repository is public " +
                        "and the link is correct.",
                )
            val archived = SkillArchive.read(zip, target.path)
            if (archived.isEmpty()) {
                throw SkillInstallException(
                    "No SKILL.md found in ${target.slug}" +
                        (target.path?.let { " at $it" } ?: "") +
                        ". A skill folder contains a SKILL.md file.",
                )
            }

            val installed = mutableListOf<Skill>()
            val skipped = mutableListOf<String>()
            val used = mutableSetOf<String>()
            archived.forEach { archive ->
                val markdown = archive.markdown
                val frontmatter = SkillMarkdown.parse(markdown)
                val name = frontmatter.name?.takeIf { it.isNotBlank() } ?: archive.fallbackName
                val id = uniqueId(SkillMarkdown.slug(name), used)
                used += id
                val directory = File(root, id)
                directory.deleteRecursively()
                if (!directory.mkdirs() && !directory.isDirectory) {
                    skipped += name
                    return@forEach
                }
                archive.files.forEach { (relative, bytes) ->
                    val file = File(directory, relative)
                    file.parentFile?.mkdirs()
                    runCatching { file.writeBytes(bytes) }
                }
                File(directory, SOURCE_FILE).writeText(rawUrl.trim())
                installed += SkillMarkdown.fromMarkdown(
                    text = markdown,
                    fallbackName = name,
                    id = id,
                    source = rawUrl.trim(),
                    files = archive.files.keys.sorted(),
                )
            }
            reloadLocked()
            if (installed.isEmpty()) {
                throw SkillInstallException("Nothing could be installed from ${target.slug}")
            }
            SkillInstallResult(installed, skipped)
        }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val directory = File(root, id)
            if (directory.parentFile == root) directory.deleteRecursively()
            reloadLocked()
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        mutex.withLock { reloadLocked() }
    }

    private fun reloadLocked() {
        _state.value = scan()
    }

    private fun scan(): List<Skill> {
        val directories = root.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return directories.mapNotNull { directory ->
            val markdown = listOf("SKILL.md", "skill.md")
                .map { File(directory, it) }
                .firstOrNull { it.isFile }
                ?: return@mapNotNull null
            val text = runCatching { markdown.readText() }.getOrNull() ?: return@mapNotNull null
            val files = directory.walkTopDown()
                .filter { it.isFile && !it.name.startsWith('.') }
                .map { it.relativeTo(directory).path }
                .sorted()
                .toList()
            SkillMarkdown.fromMarkdown(
                text = text,
                fallbackName = directory.name,
                id = directory.name,
                source = readSource(directory),
                files = files,
            ).copy(installedAt = directory.lastModified())
        }.sortedBy { it.name.lowercase() }
    }

    private fun readSource(directory: File): String =
        runCatching { File(directory, SOURCE_FILE).readText().trim() }.getOrNull().orEmpty()

    private fun uniqueId(slug: String, used: MutableSet<String>): String {
        var candidate = slug
        var suffix = 2
        while (candidate in used) {
            candidate = "$slug-$suffix"
            suffix += 1
        }
        return candidate
    }

    private fun download(target: GitHubTarget): ByteArray? {
        val branches = buildList {
            target.branch?.let { add(it) }
            defaultBranch(target)?.let { add(it) }
            add("main")
            add("master")
        }.distinct()
        for (branch in branches) {
            val url = "https://codeload.github.com/${target.owner}/${target.repo}/zip/refs/heads/$branch"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val bytes: ByteArray? = runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val length = response.body?.contentLength() ?: -1
                    if (length > MAX_ZIP_BYTES) return@use null
                    val body = response.body?.bytes() ?: return@use null
                    body.takeIf { it.size <= MAX_ZIP_BYTES }
                }
            }.getOrNull()
            if (bytes != null) return bytes
        }
        return null
    }

    private fun defaultBranch(target: GitHubTarget): String? {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${target.owner}/${target.repo}")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return runCatching<String?> {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                Http.json.parseToJsonElement(body).jsonObject["default_branch"]
                    ?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    companion object {
        private const val SOURCE_FILE = ".embersmith-source"
        private const val MAX_ZIP_BYTES = 10 * 1024 * 1024

        /**
         * Accepts `https://github.com/owner/repo`, `owner/repo`, an optional `.git` suffix,
         * and a `/tree/<branch>/<path>` link. Branch names containing `/` are not supported.
         */
        fun parseGitHubUrl(raw: String): GitHubTarget? {
            var value = raw.trim()
            if (value.isEmpty()) return null
            value = value.removePrefix("https://").removePrefix("http://").removePrefix("www.")
            value = value.removePrefix("github.com/")
            if (value.contains("://")) return null
            val parts = value.trim('/').split('/').filter { it.isNotBlank() }
            if (parts.size < 2) return null
            val owner = parts[0]
            val repo = parts[1].removeSuffix(".git")
            val valid = Regex("[A-Za-z0-9_.-]+")
            if (!owner.matches(valid) || !repo.matches(valid)) return null
            if (parts.size >= 3 && parts[2] != "tree" && parts[2] != "blob") return null
            if (parts.size < 3) return GitHubTarget(owner, repo)
            if (parts.size < 4) return GitHubTarget(owner, repo)
            val branch = parts[3]
            var path = parts.drop(4).joinToString("/").ifBlank { null }
            if (parts[2] == "blob" && path != null) {
                // A direct SKILL.md link installs the folder that contains it.
                path = path.substringBeforeLast('/', "").ifBlank { null }
            }
            return GitHubTarget(owner, repo, branch, path)
        }
    }
}

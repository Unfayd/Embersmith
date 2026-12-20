package dev.embersmith.app.data.agent

import dev.embersmith.app.data.model.ChatImage
import dev.embersmith.app.data.model.TokenUsage
import dev.embersmith.app.data.workspace.SafWorkspaceRepository
import dev.embersmith.app.data.workspace.WorkspaceRepository
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Fences Embersmith treats as a tool call. `ember_tool` is canonical; `tool` is accepted. */
internal val TOOL_MARKERS = listOf("```ember_tool", "```tool")

const val EMBERSMITH_TOOL_MARKER = "```ember_tool"

data class AgentToolCall(
    val name: String,
    val args: JsonObject,
    val raw: String,
)

data class ParsedAgentTool(
    val call: AgentToolCall,
    val visibleText: String,
)

/** Every tool call in one reply, plus the reply with the tool blocks removed. */
data class ParsedAgentTools(
    val calls: List<AgentToolCall>,
    val visibleText: String,
)

/**
 * Provider-neutral tool protocol. A model asks for tools with fenced JSON blocks;
 * [AgentChatEngine] executes them and sends the results back as the next user turn.
 *
 * One reply may carry several calls (models often batch edits), the fence may be
 * `ember_tool` or `tool`, and a block may be a single object or an array of objects.
 */
object AgentToolParser {

    fun parse(text: String): ParsedAgentTool? {
        val all = parseAll(text) ?: return null
        return ParsedAgentTool(all.calls.first(), all.visibleText)
    }

    fun parseAll(text: String): ParsedAgentTools? {
        val calls = mutableListOf<AgentToolCall>()
        val visible = StringBuilder()
        var cursor = 0
        while (cursor < text.length) {
            val hit = nextMarker(text, cursor) ?: break
            visible.append(text, cursor, hit.start)
            val block = readBlock(text, hit.start, hit.end)
            if (block == null) {
                // Not a tool after all: keep the fence visible and keep scanning after it.
                visible.append(text, hit.start, hit.end)
                cursor = hit.end
            } else {
                calls += block.calls
                cursor = block.end
            }
        }
        visible.append(text, cursor, text.length)
        if (calls.isEmpty()) return null
        return ParsedAgentTools(calls, visible.toString())
    }

    private data class Marker(val start: Int, val end: Int)

    private data class Block(val calls: List<AgentToolCall>, val end: Int)

    private fun nextMarker(text: String, from: Int): Marker? {
        var best: Marker? = null
        TOOL_MARKERS.forEach { marker ->
            var index = text.indexOf(marker, from)
            while (index >= 0) {
                val end = index + marker.length
                val next = text.getOrNull(end)
                if (next == null || next.isWhitespace() || next == '{' || next == '[') {
                    if (best == null || index < best!!.start) best = Marker(index, end)
                    break
                }
                index = text.indexOf(marker, index + 1)
            }
        }
        return best
    }

    private fun readBlock(text: String, start: Int, markerEnd: Int): Block? {
        val closing = CLOSING_FENCE.find(text, markerEnd)
        val end: Int
        val after: Int
        if (closing != null) {
            end = closing.range.first
            after = closing.range.last + 1
        } else {
            val lastBrace = text.lastIndexOf('}')
            val lastBracket = text.lastIndexOf(']')
            val last = maxOf(lastBrace, lastBracket)
            if (last < markerEnd) return null
            end = last + 1
            after = last + 1
        }
        // Some models write a language word after the fence ("```ember_tool json") or
        // pad the block; start at the first JSON token instead.
        val slice = text.substring(markerEnd, end)
        val jsonStart = slice.indexOfFirst { it == '{' || it == '[' }
        val raw = (if (jsonStart >= 0) slice.substring(jsonStart) else slice).trim()
        val parsed = runCatching {
            dev.embersmith.app.data.net.Http.json.parseToJsonElement(raw)
        }.getOrNull() ?: return null
        val calls = when (parsed) {
            is JsonArray -> parsed.mapNotNull { element ->
                (element as? JsonObject)?.let(::toCall)
            }
            is JsonObject -> listOfNotNull(toCall(parsed))
            else -> emptyList()
        }
        if (calls.isEmpty()) return null
        return Block(
            calls = calls.map { it.copy(raw = text.substring(start, after)) },
            end = after,
        )
    }

    private fun toCall(root: JsonObject): AgentToolCall? {
        val name = root["name"]?.jsonPrimitive?.contentOrNull
            ?: root["tool"]?.jsonPrimitive?.contentOrNull
            ?: return null
        val nested = (root["args"] as? JsonObject)
            ?: (root["args"] as? JsonPrimitive)?.contentOrNull?.let(::parseArguments)
            ?: (root["arguments"] as? JsonObject)
            ?: (root["arguments"] as? JsonPrimitive)?.contentOrNull?.let(::parseArguments)
        val args = nested ?: buildJsonObject {
            root.forEach { (key, value) ->
                if (key != "name" && key != "tool") put(key, value)
            }
        }
        return AgentToolCall(name.trim(), args, "")
    }

    /** `args` is normally an object; some models send it as a JSON string. */
    private fun parseArguments(value: String): JsonObject? = runCatching {
        dev.embersmith.app.data.net.Http.json.parseToJsonElement(value.trim()).jsonObject
    }.getOrNull()

    // A line that starts with a fence closes the block: JSON strings cannot contain a raw
    // newline, so an inner markdown fence is always escaped as \n``` and never matches here.
    private val CLOSING_FENCE = Regex("(?m)^```[^\n]*$")

    /** Text safe to stream now; holds back a partial tool marker or a whole tool call. */
    fun streamSafePrefix(text: String): String {
        var cut = text.length
        TOOL_MARKERS.forEach { marker ->
            var index = text.indexOf(marker)
            while (index >= 0) {
                val next = text.getOrNull(index + marker.length)
                if (next == null || next.isWhitespace() || next == '{' || next == '[') {
                    cut = minOf(cut, index)
                    break
                }
                index = text.indexOf(marker, index + 1)
            }
            val max = minOf(text.length, marker.length - 1)
            for (length in max downTo 1) {
                if (text.endsWith(marker.substring(0, length))) {
                    cut = minOf(cut, text.length - length)
                    break
                }
            }
        }
        return text.substring(0, cut)
    }

    fun title(call: AgentToolCall): String = when (call.name) {
        "ember_agent" -> "EmberAgent ${call.args.string("name").orEmpty()}"
        "list_files" -> "List files"
        "read_file" -> "Read ${call.args.string("path").orEmpty()}"
        "read_files" -> "Read ${call.args.paths().size} files"
        "search_files" -> "Search ${call.args.string("query").orEmpty().take(40)}"
        "write_file" -> "Write ${call.args.string("path").orEmpty()}"
        "create_file" -> "New file ${call.args.string("path").orEmpty()}"
        "append_file" -> "Append ${call.args.string("path").orEmpty()}"
        "create_folder" -> "Create folder ${call.args.string("path").orEmpty()}"
        "read_image" -> "View ${call.args.string("path").orEmpty()}"
        else -> call.name
    }
}

fun JsonObject.string(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull

fun JsonObject.boolean(name: String): Boolean =
    (this[name] as? JsonPrimitive)?.booleanOrNull == true ||
        string(name)?.equals("true", ignoreCase = true) == true

/** `paths` may be a JSON array or a comma/newline separated string. */
fun JsonObject.paths(): List<String> {
    val array = this["paths"] as? JsonArray
    val values = array?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        ?: string("paths")?.split(',', '\n')
        ?: emptyList()
    return values.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

data class AgentToolResult(
    val text: String,
    val ok: Boolean = true,
    val images: List<ChatImage> = emptyList(),
    val usage: TokenUsage? = null,
)

class WorkspaceToolExecutor(
    private val workspace: WorkspaceRepository,
    private val agents: () -> List<EmberAgent>,
    private val runAgent: suspend (EmberAgent, String) -> AgentToolResult,
) {

    suspend fun execute(call: AgentToolCall, vision: Boolean): AgentToolResult = try {
        when (call.name) {
            "list_files" -> listFiles(call.args.string("path").orEmpty(), call.args.boolean("recursive"))
            "read_file" -> readFile(call.args.string("path"))
            "read_files" -> readFiles(call.args.paths())
            "search_files" -> searchFiles(call.args)
            "write_file" -> writeFile(call.args.string("path"), call.args.string("content"))
            "create_file" -> createFile(call.args.string("path"))
            "append_file" -> appendFile(call.args.string("path"), call.args.string("content"))
            "create_folder" -> createFolder(call.args.string("path"))
            "read_image" -> readImage(call.args.string("path"), vision)
            "ember_agent" -> delegate(call.args.string("name"), call.args.string("mission"))
            else -> AgentToolResult(
                "Unknown tool ${call.name}. Use list_files, read_file, read_files, search_files, " +
                    "write_file, create_file, append_file, create_folder" +
                    (if (vision) ", read_image" else "") +
                    (if (agents().isNotEmpty()) " or ember_agent" else "") +
                    ".",
                ok = false,
            )
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        AgentToolResult(
            "${call.name} failed: ${error.message?.take(120) ?: "unexpected error"}. " +
                "Check the path and try again.",
            ok = false,
        )
    }

    private fun listFiles(path: String, recursive: Boolean): AgentToolResult {
        if (!workspace.state.value.open) return AgentToolResult("No workspace folder is open", ok = false)
        if (path.isNotBlank() && !SafWorkspaceRepository.safeRelativePath(path)) {
            return AgentToolResult("Use a relative path inside the working directory", ok = false)
        }
        val state = workspace.state.value
        val prefix = path.trim('/')
        val entries = state.files.filter { file ->
            when {
                prefix.isEmpty() -> true
                file.path == prefix -> true
                file.path.startsWith("$prefix/") -> true
                else -> false
            }
        }.filter { file ->
            if (file.path == prefix) return@filter false
            if (recursive) true else {
                val remainder = if (prefix.isEmpty()) file.path else file.path.removePrefix("$prefix/")
                remainder.isNotBlank() && !remainder.contains('/')
            }
        }.sortedWith(compareBy({ !it.directory }, { it.path.lowercase() }))

        val limit = if (recursive) 600 else 300
        val body = buildString {
            append("Working directory: ")
            append(state.name ?: "workspace")
            if (state.directory.isNotBlank()) append(" / ${state.directory}")
            if (path.isNotBlank()) append(" / $path")
            if (recursive) append(" (recursive)")
            appendLine()
            if (entries.isEmpty()) {
                append("No entries")
            } else {
                entries.take(limit).forEach { file ->
                    append(if (file.directory) "dir  " else "file ")
                    append(file.path)
                    if (!file.directory && file.size > 0) append(" (${file.size} B)")
                    appendLine()
                }
                if (entries.size > limit) append("… ${entries.size - limit} more entries")
            }
        }
        return AgentToolResult(body.take(32_000))
    }

    private suspend fun readFile(path: String?): AgentToolResult {
        if (!validFilePath(path)) return AgentToolResult("A safe relative file path is required", ok = false)
        val text = workspace.read(path!!)
            ?: return AgentToolResult("Could not read $path as text", ok = false)
        return AgentToolResult(
            "<file path=\"$path\">\n${text.take(MAX_READ_CHARS)}" +
                (if (text.length > MAX_READ_CHARS) "\n… truncated …" else "") + "\n</file>",
        )
    }

    /** Batch read so one tool step can inspect several files instead of one per round trip. */
    private suspend fun readFiles(paths: List<String>): AgentToolResult {
        if (paths.isEmpty()) return AgentToolResult("read_files needs a paths list", ok = false)
        if (paths.size > MAX_BATCH_FILES) {
            return AgentToolResult(
                "Read at most $MAX_BATCH_FILES files at once; call read_files again for the rest",
                ok = false,
            )
        }
        val body = StringBuilder("<files>\n")
        var budget = MAX_BATCH_CHARS
        var read = 0
        paths.forEach { path ->
            if (!SafWorkspaceRepository.safeRelativePath(path)) {
                body.append("<file path=\"").append(path).append("\" error=\"unsafe path\" />\n")
                return@forEach
            }
            if (budget <= 0) {
                body.append("<file path=\"").append(path).append("\" error=\"budget exhausted\" />\n")
                return@forEach
            }
            val text = workspace.read(path)
            if (text == null) {
                body.append("<file path=\"").append(path).append("\" error=\"not readable as text\" />\n")
                return@forEach
            }
            val clipped = text.take(minOf(MAX_BATCH_FILE_CHARS, budget))
            body.append("<file path=\"").append(path).append("\">\n")
            body.append(clipped)
            if (clipped.length < text.length) body.append("\n… truncated …")
            body.append("\n</file>\n")
            budget -= clipped.length
            read += 1
        }
        body.append("</files>")
        if (read == 0) return AgentToolResult("None of those files could be read", ok = false)
        return AgentToolResult(body.toString())
    }

    /** Find a symbol or phrase across the indexed workspace without opening every file. */
    private suspend fun searchFiles(args: JsonObject): AgentToolResult {
        val query = args.string("query") ?: args.string("q") ?: args.string("text")
        if (query.isNullOrBlank()) return AgentToolResult("search_files needs a query", ok = false)
        if (!workspace.state.value.open) return AgentToolResult("No workspace folder is open", ok = false)
        val base = args.string("path").orEmpty().trim('/')
        if (base.isNotBlank() && !SafWorkspaceRepository.safeRelativePath(base)) {
            return AgentToolResult("Use a relative path inside the working directory", ok = false)
        }
        val include = args.string("include").orEmpty().trim().trimStart('*').lowercase()
        val caseSensitive = args.boolean("case_sensitive")
        val useRegex = args.boolean("regex")
        val pattern = if (useRegex) {
            runCatching { Regex(query, if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)) }
                .getOrElse { return AgentToolResult("Invalid regex: ${it.message?.take(80)}", ok = false) }
        } else {
            null
        }
        val state = workspace.state.value
        val candidates = state.files.filter { file ->
            !file.directory &&
                (base.isEmpty() || file.path == base || file.path.startsWith("$base/")) &&
                (include.isEmpty() || file.path.lowercase().endsWith(include)) &&
                (file.size == 0L || file.size <= MAX_SEARCH_BYTES)
        }.take(MAX_SEARCH_FILES)

        val matches = mutableListOf<String>()
        var scanned = 0
        for (file in candidates) {
            val text = runCatching { workspace.read(file.path) }.getOrNull() ?: continue
            if (text.indexOf('\u0000') >= 0) continue
            scanned += 1
            text.lineSequence().forEachIndexed { index, line ->
                if (matches.size < MAX_MATCHES) {
                    val hit = if (pattern != null) {
                        pattern.containsMatchIn(line)
                    } else {
                        line.contains(query, ignoreCase = !caseSensitive)
                    }
                    if (hit) matches += "${file.path}:${index + 1}: ${line.trim().take(240)}"
                }
            }
            if (matches.size >= MAX_MATCHES) break
        }
        val body = buildString {
            if (matches.isEmpty()) {
                append("No matches for \"$query\" in $scanned files")
            } else {
                append("${matches.size} match")
                if (matches.size != 1) append("es")
                append(" for \"$query\" in $scanned files:\n")
                matches.forEach { appendLine(it) }
                if (matches.size >= MAX_MATCHES) append("… stopped at $MAX_MATCHES matches")
            }
        }
        return AgentToolResult(body.take(32_000))
    }

    private suspend fun writeFile(path: String?, content: String?): AgentToolResult {
        if (!validFilePath(path)) return AgentToolResult("A safe relative file path is required", ok = false)
        if (content == null) return AgentToolResult("write_file needs a content string", ok = false)
        if (content.length > MAX_WRITE_CHARS) {
            return AgentToolResult("File content is over ${MAX_WRITE_CHARS / 1000}k chars", ok = false)
        }
        return if (workspace.write(path!!, content)) {
            AgentToolResult("Wrote $path (${content.length} chars)")
        } else {
            AgentToolResult("Could not write $path", ok = false)
        }
    }

    private suspend fun createFile(path: String?): AgentToolResult {
        if (!validFilePath(path)) return AgentToolResult("A safe relative file path is required", ok = false)
        return if (workspace.createFile(path!!)) {
            AgentToolResult("Created $path")
        } else {
            AgentToolResult("Could not create $path", ok = false)
        }
    }

    private suspend fun appendFile(path: String?, content: String?): AgentToolResult {
        if (!validFilePath(path)) return AgentToolResult("A safe relative file path is required", ok = false)
        if (content.isNullOrEmpty()) return AgentToolResult("append_file needs content", ok = false)
        if (content.length > MAX_WRITE_CHARS) {
            return AgentToolResult("Appended content is over ${MAX_WRITE_CHARS / 1000}k chars", ok = false)
        }
        val existing = workspace.read(path!!)
            ?: return AgentToolResult("No text file at $path; use write_file to create it", ok = false)
        if (existing.length + content.length > MAX_WRITE_CHARS) {
            return AgentToolResult("$path would exceed ${MAX_WRITE_CHARS / 1000}k chars", ok = false)
        }
        return if (workspace.write(path, existing + content)) {
            AgentToolResult("Appended ${content.length} chars to $path")
        } else {
            AgentToolResult("Could not append to $path", ok = false)
        }
    }

    private suspend fun createFolder(path: String?): AgentToolResult {
        if (!validFilePath(path)) return AgentToolResult("A safe relative folder path is required", ok = false)
        return if (workspace.createDirectory(path!!)) {
            AgentToolResult("Created folder $path")
        } else {
            AgentToolResult("Could not create folder $path", ok = false)
        }
    }

    private suspend fun readImage(path: String?, vision: Boolean): AgentToolResult {
        if (!vision) return AgentToolResult("This model does not accept images", ok = false)
        if (!validFilePath(path) || !SafWorkspaceRepository.isImagePath(path!!)) {
            return AgentToolResult("Choose a PNG, JPEG or WebP inside the working directory", ok = false)
        }
        val image = withContext(Dispatchers.IO) {
            val bytes = workspace.readBytes(path) ?: return@withContext null
            ChatImage(
                path = path,
                mime = SafWorkspaceRepository.mimeForImage(path),
                data = Base64.getEncoder().encodeToString(bytes),
            )
        } ?: return AgentToolResult("Could not read image $path", ok = false)
        return AgentToolResult(
            text = "Image $path is attached to this turn.",
            images = listOf(image),
        )
    }

    private suspend fun delegate(name: String?, mission: String?): AgentToolResult {
        if (name.isNullOrBlank() || mission.isNullOrBlank()) {
            return AgentToolResult("ember_agent needs name and mission", ok = false)
        }
        val agent = agents().firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
            ?: return AgentToolResult("No EmberAgent named $name", ok = false)
        val result = runAgent(agent, mission.trim())
        return AgentToolResult(
            text = "<ember_agent name=\"${agent.name}\">\n${result.text.take(20_000)}\n</ember_agent>",
            ok = result.ok,
            usage = result.usage,
        )
    }

    private fun validFilePath(path: String?): Boolean =
        path != null && SafWorkspaceRepository.safeRelativePath(path)

    private companion object {
        const val MAX_BATCH_FILES = 32
        const val MAX_BATCH_FILE_CHARS = 40_000
        const val MAX_BATCH_CHARS = 120_000
        const val MAX_READ_CHARS = 60_000
        const val MAX_WRITE_CHARS = 1_000_000
        const val MAX_SEARCH_FILES = 100
        const val MAX_SEARCH_BYTES = 512_000L
        const val MAX_MATCHES = 200
    }
}

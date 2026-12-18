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

/**
 * Provider-neutral tool protocol. A model asks for one tool with a fenced JSON block;
 * [AgentChatEngine] executes it and sends the result back as the next user turn.
 */
object AgentToolParser {

    fun parse(text: String): ParsedAgentTool? {
        val start = text.indexOf(EMBERSMITH_TOOL_MARKER)
        if (start < 0) return null
        val jsonStart = start + EMBERSMITH_TOOL_MARKER.length
        // A closing fence is a line of its own. Markdown fences inside a JSON string are
        // escaped as \n``` and therefore cannot terminate the tool call early.
        val closing = CLOSING_FENCE.find(text, jsonStart)
        val end: Int
        val after: Int
        if (closing != null) {
            end = closing.range.first
            after = closing.range.last + 1
        } else {
            // Some models forget the closing fence. Accept a complete JSON object that ends
            // the reply; anything else is treated as prose.
            val lastBrace = text.lastIndexOf('}')
            if (lastBrace < jsonStart) return null
            end = lastBrace + 1
            after = lastBrace + 1
        }
        val raw = text.substring(jsonStart, end).trim()
        val root = runCatching {
            dev.embersmith.app.data.net.Http.json.parseToJsonElement(raw).jsonObject
        }.getOrNull() ?: return null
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
        val call = AgentToolCall(name, args, text.substring(start, after))
        return ParsedAgentTool(
            call = call,
            visibleText = text.substring(0, start) + stripToolBlocks(text.substring(after)),
        )
    }

    /** `args` is normally an object; some models send it as a JSON string. */
    private fun parseArguments(value: String): JsonObject? = runCatching {
        dev.embersmith.app.data.net.Http.json.parseToJsonElement(value.trim()).jsonObject
    }.getOrNull()

    /** Only the first call is executed; extra blocks must never leak into the visible reply. */
    private fun stripToolBlocks(text: String): String {
        var result = text
        while (true) {
            val start = result.indexOf(EMBERSMITH_TOOL_MARKER)
            if (start < 0) return result
            val closing = CLOSING_FENCE.find(result, start + EMBERSMITH_TOOL_MARKER.length) ?: return result
            result = result.removeRange(start, closing.range.last + 1)
        }
    }

    private val CLOSING_FENCE = Regex("(?m)^```[ \\t]*$")

    /** Text safe to stream now; holds back a partial tool marker or a whole tool call. */
    fun streamSafePrefix(text: String): String {
        val marker = text.indexOf(EMBERSMITH_TOOL_MARKER)
        if (marker >= 0) return text.substring(0, marker)
        val max = minOf(text.length, EMBERSMITH_TOOL_MARKER.length - 1)
        for (length in max downTo 1) {
            if (text.endsWith(EMBERSMITH_TOOL_MARKER.substring(0, length))) {
                return text.dropLast(length)
            }
        }
        return text
    }

    fun title(call: AgentToolCall): String = when (call.name) {
        "ember_agent" -> "EmberAgent ${call.args.string("name").orEmpty()}"
        "list_files" -> "List files"
        "read_file" -> "Read ${call.args.string("path").orEmpty()}"
        "read_files" -> "Read ${call.args.paths().size} files"
        "search_files" -> "Search ${call.args.string("query").orEmpty().take(40)}"
        "write_file" -> "Write ${call.args.string("path").orEmpty()}"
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
            "create_folder" -> createFolder(call.args.string("path"))
            "read_image" -> readImage(call.args.string("path"), vision)
            "ember_agent" -> delegate(call.args.string("name"), call.args.string("mission"))
            else -> AgentToolResult("Unknown tool ${call.name}", ok = false)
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

        val limit = if (recursive) 300 else 150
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
        return AgentToolResult(body.take(16_000))
    }

    private suspend fun readFile(path: String?): AgentToolResult {
        if (!validFilePath(path)) return AgentToolResult("A safe relative file path is required", ok = false)
        val text = workspace.read(path!!)
            ?: return AgentToolResult("Could not read $path as text", ok = false)
        return AgentToolResult(
            "<file path=\"$path\">\n${text.take(20_000)}" +
                (if (text.length > 20_000) "\n… truncated …" else "") + "\n</file>",
        )
    }

    /** Batch read so one tool step can inspect several files instead of one per round trip. */
    private suspend fun readFiles(paths: List<String>): AgentToolResult {
        if (paths.isEmpty()) return AgentToolResult("read_files needs a paths list", ok = false)
        if (paths.size > MAX_BATCH_FILES) {
            return AgentToolResult("Read at most $MAX_BATCH_FILES files at once", ok = false)
        }
        val body = StringBuilder("<files>\n")
        var budget = MAX_BATCH_CHARS
        var read = 0
        paths.forEach { path ->
            if (!SafWorkspaceRepository.safeRelativePath(path)) {
                body.append("<file path=\"$path\" error=\"unsafe path\" />\n")
                return@forEach
            }
            if (budget <= 0) {
                body.append("<file path=\"$path\" error=\"budget exhausted\" />\n")
                return@forEach
            }
            val text = workspace.read(path)
            if (text == null) {
                body.append("<file path=\"$path\" error=\"not readable as text\" />\n")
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
                if (matches.size < MAX_MATCHES && line.contains(query, ignoreCase = true)) {
                    matches += "${file.path}:${index + 1}: ${line.trim().take(200)}"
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
        return AgentToolResult(body.take(16_000))
    }

    private suspend fun writeFile(path: String?, content: String?): AgentToolResult {
        if (!validFilePath(path)) return AgentToolResult("A safe relative file path is required", ok = false)
        if (content == null) return AgentToolResult("write_file needs a content string", ok = false)
        if (content.length > 100_000) return AgentToolResult("File content is over 100k chars", ok = false)
        return if (workspace.write(path!!, content)) {
            AgentToolResult("Wrote $path (${content.length} chars)")
        } else {
            AgentToolResult("Could not write $path", ok = false)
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
        const val MAX_BATCH_FILES = 8
        const val MAX_BATCH_FILE_CHARS = 12_000
        const val MAX_BATCH_CHARS = 40_000
        const val MAX_SEARCH_FILES = 40
        const val MAX_SEARCH_BYTES = 120_000L
        const val MAX_MATCHES = 80
    }
}

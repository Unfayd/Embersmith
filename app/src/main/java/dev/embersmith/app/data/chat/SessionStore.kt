package dev.embersmith.app.data.chat

import android.content.Context
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.MessageState
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.model.ToolRunState
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One JSON file per conversation under `filesDir/sessions`. Writes go to a temp file and
 * rename, so a kill mid-save keeps the previous copy. The v0.1 single `session.json` is
 * migrated once on first use.
 */
class FileSessionStore(context: Context) : SessionStore {

    private val dir = File(context.filesDir, "sessions")
    private val legacy = File(context.filesDir, "session.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private var migrated = false

    private fun fileFor(id: String) = File(dir, "$id.json")

    override suspend fun list(): List<SessionSummary> = withContext(Dispatchers.IO) {
        mutex.withLock {
            migrateLocked()
            dir.listFiles { file -> file.extension == "json" }
                .orEmpty()
                .mapNotNull { file -> runCatching { readLocked(file) }.getOrNull() }
                .filter { it.messages.isNotEmpty() }
                .sortedByDescending { it.updatedAt }
                .map { session ->
                    val preview = session.messages
                        .lastOrNull { it.text.isNotBlank() }
                        ?.text
                        ?.lineSequence()
                        ?.firstOrNull { it.isNotBlank() }
                        ?.take(120)
                        .orEmpty()
                    SessionSummary(
                        id = session.id,
                        title = session.title,
                        updatedAt = session.updatedAt,
                        messageCount = session.messages.size,
                        preview = preview,
                    )
                }
        }
    }

    override suspend fun load(id: String): ChatSession? = withContext(Dispatchers.IO) {
        mutex.withLock {
            migrateLocked()
            val file = fileFor(id)
            if (!file.exists()) return@withLock null
            runCatching { readLocked(file) }.getOrNull()
        }
    }

    override suspend fun save(session: ChatSession) = withContext(Dispatchers.IO) {
        mutex.withLock {
            dir.mkdirs()
            val temp = File(dir, "${session.id}.json.tmp")
            temp.writeText(json.encodeToString(session))
            val target = fileFor(session.id)
            if (!temp.renameTo(target)) {
                target.writeText(temp.readText())
                temp.delete()
            }
            Unit
        }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            fileFor(id).delete()
            Unit
        }
    }

    override suspend fun rename(id: String, title: String): ChatSession? = withContext(Dispatchers.IO) {
        mutex.withLock {
            migrateLocked()
            val file = fileFor(id)
            if (!file.exists()) return@withLock null
            val session = runCatching { readLocked(file) }.getOrNull() ?: return@withLock null
            val renamed = session.copy(
                customTitle = title.trim().takeIf { it.isNotEmpty() },
                updatedAt = System.currentTimeMillis(),
            )
            dir.mkdirs()
            val temp = File(dir, "${id}.json.tmp")
            temp.writeText(json.encodeToString(renamed))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
            renamed
        }
    }

    override suspend fun exportMarkdown(id: String): String? {
        val session = load(id) ?: return null
        val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())
        return buildString {
            appendLine("# ${session.title}")
            appendLine()
            appendLine("_Exported from Embersmith · ${time.format(Instant.ofEpochMilli(session.updatedAt))}_")
            appendLine()
            session.messages.forEach { message ->
                val who = if (message.role == Role.User) "You" else "Embersmith"
                val model = message.modelLabel?.takeIf { it.isNotBlank() }?.let { " · `$it`" }.orEmpty()
                appendLine("**$who**$model · ${time.format(Instant.ofEpochMilli(message.createdAt))}")
                appendLine()
                appendLine(message.text.trim())
                appendLine()
            }
        }
    }

    private fun readLocked(file: File): ChatSession {
        val session = json.decodeFromString<ChatSession>(file.readText())
        // A reply that was streaming when the process died is no longer streaming, and an
        // empty placeholder for it carries nothing worth restoring.
        val cleaned = session.messages
            .filterNot { it.role == Role.Assistant && it.text.isBlank() }
            .map(::cleanMessage)
        return session.copy(messages = cleaned)
    }

    private fun cleanMessage(message: ChatMessage): ChatMessage {
        val completed = if (message.state == MessageState.Streaming) {
            message.copy(state = MessageState.Complete)
        } else {
            message
        }
        return completed.copy(
            toolRuns = completed.toolRuns.map { run ->
                if (run.state == ToolRunState.Running) {
                    run.copy(state = ToolRunState.Failed, detail = "Interrupted")
                } else {
                    run
                }
            },
        )
    }

    /**
     * Import the v0.1 file once. It is renamed instead of deleted so a failed first launch
     * cannot lose the conversation.
     */
    private fun migrateLocked() {
        if (migrated) return
        migrated = true
        if (!legacy.exists()) return
        val alreadyMigrated = File(dir, "migrated-v1").exists()
        if (alreadyMigrated) {
            legacy.renameTo(File(legacy.parentFile, "session.v1.json"))
            return
        }
        val messages = runCatching {
            json.decodeFromString<List<ChatMessage>>(legacy.readText())
        }.getOrNull().orEmpty()
        if (messages.isNotEmpty()) {
            dir.mkdirs()
            val session = ChatSession(
                id = "legacy-${System.currentTimeMillis()}",
                messages = messages
                    .filterNot { it.role == Role.Assistant && it.text.isBlank() }
                    .map(::cleanMessage),
                createdAt = messages.minOfOrNull { it.createdAt } ?: System.currentTimeMillis(),
                updatedAt = messages.maxOfOrNull { it.createdAt } ?: System.currentTimeMillis(),
            )
            fileFor(session.id).writeText(json.encodeToString(session))
        }
        File(dir, "migrated-v1").writeText("1")
        legacy.renameTo(File(legacy.parentFile, "session.v1.json"))
    }
}

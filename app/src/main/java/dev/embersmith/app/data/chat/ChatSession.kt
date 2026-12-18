package dev.embersmith.app.data.chat

import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.Role
import kotlinx.serialization.Serializable

const val DEFAULT_SESSION_TITLE = "New session"

@Serializable
data class ChatSession(
    val id: String,
    val messages: List<ChatMessage> = emptyList(),
    val customTitle: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Workspace paths attached as context for this conversation. */
    val attachedFiles: List<String> = emptyList(),
    /** The model the session was last used with, for restoring the rail. */
    val model: ModelRef? = null,
) {
    val title: String get() = customTitle?.takeIf { it.isNotBlank() } ?: titleFor(messages)
}

/** The first meaningful line of the first ask, clipped to fit the top bar and drawer. */
fun titleFor(messages: List<ChatMessage>): String =
    messages.firstOrNull { it.role == Role.User }
        ?.text
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.isNotBlank() }
        ?.take(48)
        ?: DEFAULT_SESSION_TITLE

/** Enough to draw the drawer without loading every message. */
data class SessionSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messageCount: Int,
    val preview: String,
)

/** Every conversation, newest first. Empty sessions are never written, so no clutter. */
interface SessionStore {
    suspend fun list(): List<SessionSummary>
    suspend fun load(id: String): ChatSession?
    suspend fun save(session: ChatSession)
    suspend fun delete(id: String)
    suspend fun rename(id: String, title: String): ChatSession?
    suspend fun exportMarkdown(id: String): String?
}

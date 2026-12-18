package dev.embersmith.app.data.model

import dev.embersmith.app.data.net.ProviderErrorKind
import kotlinx.serialization.Serializable

enum class Role { User, Assistant }

enum class MessageState { Streaming, Complete, Failed }

/** Token counts reported by the provider for one turn, when it reports any. */
@Serializable
data class TokenUsage(
    val input: Int? = null,
    val output: Int? = null,
) {
    val total: Int? get() = if (input == null && output == null) null else (input ?: 0) + (output ?: 0)
    val known: Boolean get() = total != null
}

@Serializable
data class ChatMessage(
    val id: String,
    val role: Role,
    val text: String,
    val modelLabel: String? = null,
    val state: MessageState = MessageState.Complete,
    val error: String? = null,
    val errorKind: ProviderErrorKind? = null,
    /** Epoch millis before which Retry is pointless, from the provider's Retry-After. */
    val retryAfterAt: Long? = null,
    val tokensIn: Int? = null,
    val tokensOut: Int? = null,
    /** Tool calls made while producing this reply, shown as small run cards. */
    val toolRuns: List<ToolRun> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

enum class ToolRunState { Running, Complete, Failed }

@Serializable
data class ToolRun(
    val id: String,
    val name: String,
    val title: String,
    val detail: String = "",
    val state: ToolRunState = ToolRunState.Running,
)

/** An image read from the workspace and attached to one provider request. */
data class ChatImage(
    val path: String,
    val mime: String,
    val data: String,
)

data class ChatRequest(
    val model: ModelRef,
    val messages: List<ChatMessage>,
    val systemPrompt: String = EmbersmithPrompts.system,
    /** Images attached to the latest user message, only for vision-capable models. */
    val images: List<ChatImage> = emptyList(),
)

/**
 * One event from a provider stream. Text arrives as deltas so the UI can render as
 * tokens land instead of waiting for the whole reply.
 */
sealed interface ChatEvent {
    data class Delta(val text: String) : ChatEvent
    data class Usage(val usage: TokenUsage) : ChatEvent
    data class Tool(val run: ToolRun) : ChatEvent
    data object Done : ChatEvent

    data class Failed(
        val message: String,
        val kind: ProviderErrorKind = ProviderErrorKind.BadResponse,
        val retryAfterMs: Long? = null,
    ) : ChatEvent
}

object EmbersmithPrompts {
    /**
     * The shipped prompt. The workspace context, when a folder is open, is appended per
     * request by the view model rather than stored here.
     */
    val system: String = """
        You are Embersmith, a coding agent running on the user's Android phone.
        Answer in short, concrete steps. When you show code, keep it in fenced blocks
        tagged with the language and keep each block small enough to read on a phone.
        Ask for the missing file or error only when you cannot continue without it.
        When you change a file, show a unified diff in a fenced block tagged "diff".
    """.trimIndent()
}

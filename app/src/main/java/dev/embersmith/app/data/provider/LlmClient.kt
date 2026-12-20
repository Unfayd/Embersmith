package dev.embersmith.app.data.provider

import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.ProviderTier
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.model.TokenUsage
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** One piece of a streamed answer: text, or the usage the provider reports at the end. */
sealed interface LlmChunk {
    data class Text(val text: String) : LlmChunk
    data class Usage(val usage: TokenUsage) : LlmChunk
}

/**
 * One provider's wire protocol. Streams text and usage; validates a key before it is
 * saved; lists the models a key can actually reach. Implementations throw
 * [dev.embersmith.app.data.net.ProviderException] and never leak a raw response body into the
 * message.
 */
interface LlmClient {
    val provider: ProviderId

    fun stream(credential: StoredCredential, request: ChatRequest): Flow<LlmChunk>

    suspend fun validate(credential: StoredCredential)

    /** Model ids from the provider, best effort. An unsupported endpoint returns empty. */
    suspend fun listModels(credential: StoredCredential): List<String>

    /** Free/paid tier for this key, when the provider exposes it. Never throws. */
    suspend fun accountTier(credential: StoredCredential): ProviderTier? = null
}

/** The messages worth sending: completed turns and the user's current one. */
internal fun List<ChatMessage>.conversation(): List<ChatMessage> =
    filter { it.text.isNotBlank() }

/** OpenAI-shaped `messages` array, shared by NIM and Workers AI. */
internal fun openAiMessages(request: ChatRequest): JsonArray = buildJsonArray {
    addJsonObject {
        put("role", "system")
        put("content", request.systemPrompt)
    }
    val conversation = request.messages.conversation()
    val latest = conversation.lastOrNull()
    conversation.forEach { message ->
        addJsonObject {
            put("role", if (message.role == Role.User) "user" else "assistant")
            if (message === latest && message.role == Role.User && request.images.isNotEmpty() && request.model.vision) {
                put("content", buildJsonArray {
                    addJsonObject {
                        put("type", "text")
                        put("text", message.text)
                    }
                    request.images.forEach { image ->
                        addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:${image.mime};base64,${image.data}")
                            }
                        }
                    }
                })
            } else {
                put("content", message.text)
            }
        }
    }
}

/** Gemini wants `contents[].parts[]`, with consecutive same-role turns merged. */
internal fun geminiContents(request: ChatRequest): JsonArray = buildJsonArray {
    val merged = mutableListOf<Pair<Role, String>>()
    request.messages.conversation().forEach { message ->
        val last = merged.lastOrNull()
        if (last != null && last.first == message.role) {
            merged[merged.lastIndex] = last.first to (last.second + "\n\n" + message.text)
        } else {
            merged += message.role to message.text
        }
    }
    val attachImages = request.images.isNotEmpty() && request.model.vision &&
        request.messages.conversation().lastOrNull()?.role == Role.User
    merged.forEachIndexed { index, (role, text) ->
        addJsonObject {
            put("role", if (role == Role.User) "user" else "model")
            putJsonArray("parts") {
                addJsonObject { put("text", text) }
                if (attachImages && index == merged.lastIndex && role == Role.User) {
                    request.images.forEach { image ->
                        addJsonObject {
                            putJsonObject("inline_data") {
                                put("mime_type", image.mime)
                                put("data", image.data)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun openAiBody(
    request: ChatRequest,
    includeUsage: Boolean = false,
    temperature: Double = 0.4,
    topP: Double = 1.0,
    maxTokens: Int = 8192,
): kotlinx.serialization.json.JsonObject = buildJsonObject {
    put("model", request.model.id)
    put("messages", openAiMessages(request))
    put("stream", true)
    put("temperature", temperature)
    put("top_p", topP)
    put("max_tokens", maxTokens)
    if (includeUsage) {
        putJsonObject("stream_options") { put("include_usage", true) }
    }
}

package dev.embersmith.app.data.provider

import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.TokenUsage
import dev.embersmith.app.data.net.Http
import dev.embersmith.app.data.net.JSON_MEDIA
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.net.ProviderException
import dev.embersmith.app.data.net.ProviderHttp
import dev.embersmith.app.data.net.USER_AGENT
import dev.embersmith.app.data.net.messageFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

/** Pure request and response shapes, kept separate so they can be unit tested. */
internal object GeminiCodec {

    fun body(request: ChatRequest): String = buildJsonObject {
        put("contents", geminiContents(request))
        putJsonObject("systemInstruction") {
            putJsonArray("parts") { addJsonObject { put("text", request.systemPrompt) } }
        }
        putJsonObject("generationConfig") {
            put("temperature", 0.4)
            put("maxOutputTokens", 8192)
        }
    }.toString()

    fun delta(payload: String): String? {
        if (payload == "[DONE]") return null
        val obj = Http.json.parseToJsonElement(payload).jsonObject
        blockReason(obj)?.let { reason ->
            throw ProviderException(ProviderErrorKind.BadResponse, "Prompt blocked: $reason")
        }
        val parts = obj["candidates"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("content")
            ?.jsonObject
            ?.get("parts")
            ?.jsonArray
            ?: return null
        return parts
            .joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
            .ifEmpty { null }
    }

    fun usage(payload: String): TokenUsage? {
        if (payload == "[DONE]") return null
        val obj = runCatching { Http.json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: return null
        val usage = obj["usageMetadata"]?.jsonObject ?: return null
        val input = usage["promptTokenCount"]?.jsonPrimitive?.intOrNull
        val output = usage["candidatesTokenCount"]?.jsonPrimitive?.intOrNull
        return if (input == null && output == null) null else TokenUsage(input, output)
    }

    /** `models[].name` for the ones that can generate content, without the `models/` prefix. */
    fun modelIds(json: String): List<String> {
        val root = runCatching { Http.json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return emptyList()
        return root["models"]?.jsonArray.orEmpty().mapNotNull { element ->
            val model = element.jsonObject
            val methods = model["supportedGenerationMethods"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
            if (methods.isNotEmpty() && "generateContent" !in methods) return@mapNotNull null
            model["name"]?.jsonPrimitive?.contentOrNull
                ?.removePrefix("models/")
                ?.takeIf { it.isNotBlank() }
        }.distinct()
    }

    private fun blockReason(obj: JsonObject): String? {
        val feedback = obj["promptFeedback"]?.jsonObject ?: return null
        return feedback["blockReason"]?.jsonPrimitive?.contentOrNull
    }
}

class GeminiClient(private val http: ProviderHttp = ProviderHttp()) : LlmClient {

    override val provider: ProviderId = ProviderId.Gemini

    override fun stream(credential: StoredCredential, request: ChatRequest): Flow<LlmChunk> = flow {
        val url = "$BASE/models/${request.model.id}:streamGenerateContent?alt=sse"
        val httpRequest = Request.Builder()
            .url(url)
            .header("x-goog-api-key", credential.key)
            .header("Accept", "text/event-stream")
            .header("User-Agent", USER_AGENT)
            .post(GeminiCodec.body(request).toRequestBody(JSON_MEDIA))
            .build()
        http.stream(httpRequest).collect { payload ->
            GeminiCodec.delta(payload)?.let { emit(LlmChunk.Text(it)) }
            GeminiCodec.usage(payload)?.let { emit(LlmChunk.Usage(it)) }
        }
    }

    override suspend fun validate(credential: StoredCredential) {
        try {
            http.check(modelListRequest(credential))
        } catch (error: ProviderException) {
            // Gemini answers a bad key with 400 "API key not valid", not 401/403. The request
            // here is fixed and minimal, so a 400 can only mean the key.
            if (error.kind == ProviderErrorKind.BadResponse) {
                throw ProviderException(ProviderErrorKind.Auth, messageFor(ProviderErrorKind.Auth))
            }
            throw error
        }
    }

    override suspend fun listModels(credential: StoredCredential): List<String> =
        GeminiCodec.modelIds(http.body(modelListRequest(credential)))

    private fun modelListRequest(credential: StoredCredential): Request =
        Request.Builder()
            .url("$BASE/models?pageSize=1000")
            .header("x-goog-api-key", credential.key)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
}

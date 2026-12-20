package dev.embersmith.app.data.provider

import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.TokenUsage
import dev.embersmith.app.data.net.Http
import dev.embersmith.app.data.net.JSON_MEDIA
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.net.ProviderException
import dev.embersmith.app.data.net.ProviderHttp
import dev.embersmith.app.data.net.USER_AGENT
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
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val BASE = "https://integrate.api.nvidia.com/v1"

/** NVIDIA NIM speaks the OpenAI chat-completions dialect. */
internal object NimCodec {

    /**
     * Kimi models on NIM are long-context reasoners: a slightly warmer sample and a much
     * larger output budget keep them from truncating a multi-file answer.
     */
    fun body(request: ChatRequest): String {
        val id = request.model.id.lowercase()
        val kimi = "kimi" in id || "moonshot" in id
        return if (kimi) {
            openAiBody(request, includeUsage = true, temperature = 0.6, topP = 0.95, maxTokens = 16384).toString()
        } else {
            openAiBody(request, includeUsage = true).toString()
        }
    }

    /** One-token request used to prove a key before it is stored. */
    fun probeBody(): String = buildJsonObject {
        put("model", ModelCatalog.defaultFor(ProviderId.Nvidia).id)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                put("content", "ping")
            }
        }
        put("max_tokens", 1)
        put("stream", false)
    }.toString()

    fun delta(payload: String): String? {
        if (payload == "[DONE]") return null
        val obj = Http.json.parseToJsonElement(payload).jsonObject
        errorMessage(obj)?.let { throw ProviderException(ProviderErrorKind.BadResponse, it) }
        val delta = obj["choices"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("delta")
            ?.jsonObject
        val content = delta?.get("content")?.jsonPrimitive?.contentOrNull
        if (!content.isNullOrEmpty()) return content
        // Reasoning models stream their thinking first; showing it keeps the reply alive
        // instead of looking frozen until the first answer token.
        val reasoning = delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
            ?: delta?.get("reasoning")?.jsonPrimitive?.contentOrNull
        return reasoning?.ifEmpty { null }
    }

    fun usage(payload: String): TokenUsage? {
        if (payload == "[DONE]") return null
        val obj = runCatching { Http.json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: return null
        val usage = obj["usage"]?.jsonObject ?: return null
        val input = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull
        val output = usage["completion_tokens"]?.jsonPrimitive?.intOrNull
        return if (input == null && output == null) null else TokenUsage(input, output)
    }

    fun modelIds(json: String): List<String> {
        val root = runCatching { Http.json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return emptyList()
        return root["data"]?.jsonArray.orEmpty().mapNotNull { element ->
            val id = runCatching { element.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            id?.takeIf { looksLikeChatModel(it) }
        }.distinct()
    }

    private fun looksLikeChatModel(id: String): Boolean {
        val lower = id.lowercase()
        val notChat = listOf(
            "embed", "rerank", "retriever", "guard", "safety", "parse", "ocr",
            "whisper", "tts", "speech", "vision-encoder", "clip", "diffusion",
            "esm", "molmim", "rna", "protein", "deplot", "kosmos",
        ).any { it in lower }
        return !notChat
    }

    private fun errorMessage(obj: JsonObject): String? {
        val error = obj["error"]?.jsonObject ?: return null
        val message = error["message"]?.jsonPrimitive?.contentOrNull
        return message?.take(140) ?: "Provider returned an error"
    }
}

class NimClient(private val http: ProviderHttp = ProviderHttp()) : LlmClient {

    override val provider: ProviderId = ProviderId.Nvidia

    override fun stream(credential: StoredCredential, request: ChatRequest): Flow<LlmChunk> = flow {
        val httpRequest = Request.Builder()
            .url("$BASE/chat/completions")
            .header("Authorization", "Bearer ${credential.key}")
            .header("Accept", "text/event-stream")
            .header("User-Agent", USER_AGENT)
            .post(NimCodec.body(request).toRequestBody(JSON_MEDIA))
            .build()
        http.stream(httpRequest).collect { payload ->
            NimCodec.delta(payload)?.let { emit(LlmChunk.Text(it)) }
            NimCodec.usage(payload)?.let { emit(LlmChunk.Usage(it)) }
        }
    }

    override suspend fun validate(credential: StoredCredential) {
        // /v1/models answers 200 even without a key, so it cannot prove anything. A one-token
        // completion on the default model is the cheapest request that does: a bad key is 403.
        http.check(
            Request.Builder()
                .url("$BASE/chat/completions")
                .header("Authorization", "Bearer ${credential.key}")
                .header("User-Agent", USER_AGENT)
                .post(NimCodec.probeBody().toRequestBody(JSON_MEDIA))
                .build(),
        )
    }

    override suspend fun listModels(credential: StoredCredential): List<String> {
        val request = Request.Builder()
            .url("$BASE/models")
            .header("Authorization", "Bearer ${credential.key}")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return NimCodec.modelIds(http.body(request))
    }
}

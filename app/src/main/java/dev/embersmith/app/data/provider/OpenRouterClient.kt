package dev.embersmith.app.data.provider

import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.ProviderTier
import dev.embersmith.app.data.model.TokenUsage
import dev.embersmith.app.data.net.Http
import dev.embersmith.app.data.net.JSON_MEDIA
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.net.ProviderException
import dev.embersmith.app.data.net.ProviderHttp
import dev.embersmith.app.data.net.USER_AGENT
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/*
 * OpenRouter integration note.
 *
 * - Base URL: https://openrouter.ai/api/v1
 * - Streaming: POST /chat/completions with `Authorization: Bearer <key>` and
 *   `Accept: text/event-stream`; request is the OpenAI chat-completions body with
 *   `stream: true` and `stream_options.include_usage: true`.
 * - Models: GET /models returns the public catalog as `data[].id` (plus optional
 *   `architecture` modality metadata). It answers 200 without a valid key, so it cannot
 *   validate credentials.
 * - Validation: a real one-token completion via POST /chat/completions (probeBody).
 * - Attribution: optional `HTTP-Referer: https://embersmith.dev` and `X-Title: Embersmith` headers
 *   are sent on all requests.
 * - Streaming failures can arrive as an `error` object on an HTTP 200 SSE stream; delta()
 *   surfaces them as ProviderException(BadResponse).
 * - Catalog caveat: probeBody uses the first curated OpenRouter model when present, with a
 *   cheap fallback; a reasoning-only default that rejects max_tokens=1 would need changing.
 */

private const val BASE = "https://openrouter.ai/api/v1"
private const val SITE_URL = "https://embersmith.dev"
private const val APP_TITLE = "Embersmith"
private const val FALLBACK_PROBE_MODEL = "openai/gpt-oss-20b"

internal object OpenRouterCodec {

    fun body(request: ChatRequest): String = openAiBody(request, includeUsage = true).toString()

    /** Minimal completion used to prove a key before it is stored. */
    fun probeBody(): String = buildJsonObject {
        put("model", probeModel())
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                put("content", "ping")
            }
        }
        put("max_tokens", 1)
        put("stream", false)
    }.toString()

    private fun probeModel(): String =
        ModelCatalog.byProvider[ProviderId.OpenRouter]?.firstOrNull()?.id ?: FALLBACK_PROBE_MODEL

    fun delta(payload: String): String? {
        if (payload == "[DONE]") return null
        val obj = Http.json.parseToJsonElement(payload).jsonObject
        errorMessage(obj)?.let { throw ProviderException(ProviderErrorKind.BadResponse, it) }
        val content = obj["choices"]
            ?.let { it as? JsonArray }
            ?.firstOrNull()
            ?.let { it as? JsonObject }
            ?.get("delta")
            ?.let { it as? JsonObject }
            ?.get("content")
            ?.let { it as? JsonPrimitive }
            ?.contentOrNull
        return content?.ifEmpty { null }
    }

    fun usage(payload: String): TokenUsage? {
        if (payload == "[DONE]") return null
        val obj = runCatching { Http.json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: return null
        val usage = obj["usage"] as? JsonObject ?: return null
        val input = (usage["prompt_tokens"] as? JsonPrimitive)?.intOrNull
        val output = (usage["completion_tokens"] as? JsonPrimitive)?.intOrNull
        return if (input == null && output == null) null else TokenUsage(input, output)
    }

    /** `/key` reports whether this key is on the free tier; null when the shape is unknown. */
    fun freeTier(json: String): Boolean? {
        val root = runCatching { Http.json.parseToJsonElement(json).jsonObject }.getOrNull()
            ?: return null
        val data = root["data"] as? JsonObject ?: root
        return (data["is_free_tier"] as? JsonPrimitive)?.booleanOrNull
    }

    /** Free-tier keys can only reach the `:free` variants of the catalog. */
    fun freeModelIds(ids: List<String>): List<String> =
        ids.filter { it.endsWith(":free", ignoreCase = true) }

    fun modelIds(json: String): List<String> {
        val root = runCatching { Http.json.parseToJsonElement(json).jsonObject }.getOrNull()
            ?: return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { element ->
            val model = element as? JsonObject ?: return@mapNotNull null
            val id = (model["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            id.takeIf { looksLikeChatModel(it) && architectureSupportsText(model) }
        }.distinct()
    }

    private fun looksLikeChatModel(id: String): Boolean {
        val lower = id.lowercase()
        val notChat = listOf(
            "embed", "bge", "rerank", "whisper", "tts", "text-to-speech", "speech",
            "audio", "moderation", "safety", "guard", "safeguard", "transcribe",
            "image", "diffusion", "flux", "dall-e", "midjourney", "ideogram",
            "recraft", "seedream", "sdxl", "text-to-image", "image-to-image",
            "vision-encoder", "clip",
        ).any { it in lower }
        return !notChat
    }

    /** Uses OpenRouter's modality metadata when present; vision models output text and stay. */
    private fun architectureSupportsText(model: JsonObject): Boolean {
        val architecture = model["architecture"] as? JsonObject ?: return true
        val outputs = architecture["output_modalities"] as? JsonArray
        if (outputs != null) {
            return outputs.any { modality ->
                val name = (modality as? JsonPrimitive)?.contentOrNull
                name != null && name.equals("text", ignoreCase = true)
            }
        }
        val modality = (architecture["modality"] as? JsonPrimitive)?.contentOrNull
        if (modality != null && "->" in modality) {
            return modality.substringAfter("->")
                .split('+')
                .any { it.trim().equals("text", ignoreCase = true) }
        }
        return true
    }

    private fun errorMessage(obj: JsonObject): String? {
        val error = obj["error"]?.takeIf { it !is JsonNull } ?: return null
        val message = when (error) {
            is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull
                ?: (error["code"] as? JsonPrimitive)?.contentOrNull
            is JsonPrimitive -> error.contentOrNull
            else -> null
        }
        return message?.take(140) ?: "OpenRouter returned an error"
    }
}

class OpenRouterClient(private val http: ProviderHttp = ProviderHttp()) : LlmClient {

    override val provider: ProviderId = ProviderId.OpenRouter

    override fun stream(credential: StoredCredential, request: ChatRequest): Flow<LlmChunk> = flow {
        val httpRequest = Request.Builder()
            .url("$BASE/chat/completions")
            .header("Authorization", "Bearer ${credential.key}")
            .header("Accept", "text/event-stream")
            .header("User-Agent", USER_AGENT)
            .header("HTTP-Referer", SITE_URL)
            .header("X-Title", APP_TITLE)
            .post(OpenRouterCodec.body(request).toRequestBody(JSON_MEDIA))
            .build()
        http.stream(httpRequest).collect { payload ->
            OpenRouterCodec.delta(payload)?.let { emit(LlmChunk.Text(it)) }
            OpenRouterCodec.usage(payload)?.let { emit(LlmChunk.Usage(it)) }
        }
    }

    override suspend fun validate(credential: StoredCredential) {
        // /models is public and answers 200 even for a bad key, so a one-token completion on
        // the default model is the cheapest request that proves the key actually works.
        http.check(
            Request.Builder()
                .url("$BASE/chat/completions")
                .header("Authorization", "Bearer ${credential.key}")
                .header("User-Agent", USER_AGENT)
                .header("HTTP-Referer", SITE_URL)
                .header("X-Title", APP_TITLE)
                .post(OpenRouterCodec.probeBody().toRequestBody(JSON_MEDIA))
                .build(),
        )
    }

    override suspend fun accountTier(credential: StoredCredential): ProviderTier? = runCatching {
        val request = Request.Builder()
            .url("$BASE/key")
            .header("Authorization", "Bearer ${credential.key}")
            .header("User-Agent", USER_AGENT)
            .header("HTTP-Referer", SITE_URL)
            .header("X-Title", APP_TITLE)
            .get()
            .build()
        OpenRouterCodec.freeTier(http.body(request))?.let { free ->
            if (free) ProviderTier.Free else ProviderTier.Paid
        }
    }.getOrNull()

    override suspend fun listModels(credential: StoredCredential): List<String> {
        val request = Request.Builder()
            .url("$BASE/models")
            .header("Authorization", "Bearer ${credential.key}")
            .header("User-Agent", USER_AGENT)
            .header("HTTP-Referer", SITE_URL)
            .header("X-Title", APP_TITLE)
            .get()
            .build()
        return OpenRouterCodec.modelIds(http.body(request))
    }
}

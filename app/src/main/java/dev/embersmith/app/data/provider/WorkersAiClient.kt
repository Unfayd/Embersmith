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
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val BASE = "https://api.cloudflare.com/client/v4"

internal object WorkersAiCodec {

    fun runUrl(accountId: String, modelId: String, stream: Boolean): HttpUrl {
        val builder = "$BASE/accounts/$accountId/ai/run/".toHttpUrl().newBuilder()
            .addPathSegments(modelId)
        if (stream) builder.addQueryParameter("stream", "true")
        return builder.build()
    }

    fun searchUrl(accountId: String, page: Int = 1): HttpUrl =
        "$BASE/accounts/$accountId/ai/models/search".toHttpUrl().newBuilder()
            .addQueryParameter("per_page", "100")
            .addQueryParameter("page", page.toString())
            .build()

    fun body(request: ChatRequest): String = buildJsonObject {
        put("messages", openAiMessages(request))
        put("stream", true)
        put("temperature", 0.4)
        put("top_p", 1.0)
        put("max_tokens", 8192)
    }.toString()

    /** A one-token request used to prove the token can actually run Workers AI. */
    fun probeBody(): String = buildJsonObject {
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                put("content", "ping")
            }
        }
        put("max_tokens", 1)
    }.toString()

    fun delta(payload: String): String? {
        if (payload == "[DONE]") return null
        val obj = Http.json.parseToJsonElement(payload).jsonObject

        if (obj["success"]?.jsonPrimitive?.booleanOrNull == false) {
            val detail = obj["errors"]
                ?.jsonArray
                ?.firstOrNull()
                ?.jsonObject
                ?.get("message")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.take(140)
            throw ProviderException(
                ProviderErrorKind.BadResponse,
                detail ?: "Workers AI returned an error",
            )
        }

        return obj["response"]?.jsonPrimitive?.contentOrNull?.ifEmpty { null }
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

    /**
     * The search endpoint returns every task Cloudflare serves. Keep the chat-shaped ones so
     * the picker does not fill with embeddings and image models.
     */
    /** The search endpoint is paginated; callers stop when this is null or reached. */
    fun totalPages(json: String): Int? {
        val root = runCatching { Http.json.parseToJsonElement(json).jsonObject }.getOrNull()
            ?: return null
        val info = root["result_info"]?.jsonObject ?: return null
        return info["total_pages"]?.jsonPrimitive?.intOrNull
    }

    fun modelIds(json: String): List<String> {
        val root = runCatching { Http.json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return emptyList()
        val result = root["result"]?.jsonArray ?: root["models"]?.jsonArray ?: return emptyList()
        return result.mapNotNull { element ->
            val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull
                ?: obj["id"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            name.takeIf { looksLikeChatModel(it) }
        }.distinct()
    }

    private fun looksLikeChatModel(id: String): Boolean {
        if (!id.startsWith("@cf/")) return false
        val lower = id.lowercase()
        val chat = listOf(
            "instruct", "chat", "coder", "llama", "qwen", "gemma", "mistral",
            "deepseek", "nemotron", "gpt-oss", "hermes", "phi-", "llava",
        ).any { it in lower }
        val notChat = listOf(
            "embedding", "embed", "bge-", "rerank", "whisper", "tts", "speech",
            "image", "flux", "stable-diffusion", "guard", "translate",
            "automatic-speech", "text-to-image",
        ).any { it in lower }
        return chat && !notChat
    }
}

class WorkersAiClient(private val http: ProviderHttp = ProviderHttp()) : LlmClient {

    override val provider: ProviderId = ProviderId.Cloudflare

    override fun stream(credential: StoredCredential, request: ChatRequest): Flow<LlmChunk> = flow {
        val url = WorkersAiCodec.runUrl(requireAccountId(credential), request.model.id, stream = true)
        val httpRequest = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${credential.key}")
            .header("Accept", "text/event-stream")
            .header("User-Agent", USER_AGENT)
            .post(WorkersAiCodec.body(request).toRequestBody(JSON_MEDIA))
            .build()
        http.stream(httpRequest).collect { payload ->
            WorkersAiCodec.delta(payload)?.let { emit(LlmChunk.Text(it)) }
            WorkersAiCodec.usage(payload)?.let { emit(LlmChunk.Usage(it)) }
        }
    }

    override suspend fun validate(credential: StoredCredential) {
        // A retired curated model must not reject a perfectly good token: try each known
        // model until one answers, and only surface the failure when none do.
        val accountId = requireAccountId(credential)
        var lastNotFound: ProviderException? = null
        ModelCatalog.byProvider.getValue(ProviderId.Cloudflare).forEach { model ->
            val url = WorkersAiCodec.runUrl(accountId, model.id, stream = false)
            try {
                http.check(
                    Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer ${credential.key}")
                        .header("User-Agent", USER_AGENT)
                        .post(WorkersAiCodec.probeBody().toRequestBody(JSON_MEDIA))
                        .build(),
                )
                return
            } catch (error: ProviderException) {
                if (error.kind == ProviderErrorKind.NotFound) {
                    lastNotFound = error
                } else {
                    throw error
                }
            }
        }
        throw lastNotFound ?: ProviderException(ProviderErrorKind.NotFound)
    }

    override suspend fun listModels(credential: StoredCredential): List<String> {
        val accountId = requireAccountId(credential)
        val ids = mutableListOf<String>()
        for (page in 1..MAX_MODEL_PAGES) {
            val request = Request.Builder()
                .url(WorkersAiCodec.searchUrl(accountId, page))
                .header("Authorization", "Bearer ${credential.key}")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val json = http.body(request)
            val pageIds = WorkersAiCodec.modelIds(json)
            ids += pageIds
            val pages = WorkersAiCodec.totalPages(json)
            if (pageIds.isEmpty() || (pages != null && page >= pages)) break
        }
        return ids.distinct()
    }

    private fun requireAccountId(credential: StoredCredential): String {
        val raw = credential.accountId?.trim().orEmpty()
        // Accept a pasted dashboard URL as well as the bare id.
        val id = raw.substringAfterLast("accounts/", raw).trim('/').substringBefore('/')
        return id.takeIf { it.isNotEmpty() }
            ?: throw ProviderException(
                ProviderErrorKind.Auth,
                "Cloudflare needs an account ID",
            )
    }

    private companion object {
        const val MAX_MODEL_PAGES = 4
    }
}

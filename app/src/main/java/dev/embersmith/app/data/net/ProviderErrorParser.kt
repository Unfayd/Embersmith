package dev.embersmith.app.data.net

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Turns one provider error answer into a kind the UI can act on and a delay it can count
 * down. Only status codes, reason strings and retry hints are used: the provider's raw
 * prose is never shown, so no host or key fragment can reach the screen.
 */
data class ParsedProviderError(
    val kind: ProviderErrorKind,
    val message: String = messageFor(kind),
    val retryAfterMs: Long? = null,
)

object ProviderErrorParser {

    fun parse(status: Int, retryAfterHeader: String?, body: String?): ParsedProviderError {
        val root: JsonObject? = body?.let {
            runCatching { Http.json.parseToJsonElement(it).jsonObject }.getOrNull()
        }
        val reason = reason(root).orEmpty()
        val message = providerMessage(root).orEmpty()
        val lower = message.lowercase()

        val kind = when {
            status == 401 || reason == "PERMISSION_DENIED" -> ProviderErrorKind.Auth
            isOutOfCredit(lower) -> ProviderErrorKind.Quota
            status == 402 -> ProviderErrorKind.Quota
            status == 403 -> ProviderErrorKind.Auth
            status == 404 || status == 410 || reason == "NOT_FOUND" -> ProviderErrorKind.NotFound
            status == 413 -> ProviderErrorKind.TooLong
            status == 429 || reason == "RESOURCE_EXHAUSTED" -> ProviderErrorKind.RateLimit
            isTooLong(lower) -> ProviderErrorKind.TooLong
            isBadKey(lower, status) -> ProviderErrorKind.Auth
            status in 500..599 || status == 408 -> ProviderErrorKind.Server
            else -> ProviderErrorKind.BadResponse
        }

        return ParsedProviderError(
            kind = kind,
            retryAfterMs = retryAfterMs(root, retryAfterHeader),
        )
    }

    private fun reason(root: JsonObject?): String? =
        root?.get("error")?.asObject()?.get("status")?.asText()
            ?: root?.get("status")?.asText()

    /** `error.message`, `errors[0].message`, or a top-level `message`. */
    private fun providerMessage(root: JsonObject?): String? =
        root?.get("error")?.asObject()?.get("message")?.asText()
            ?: root?.get("errors")?.let { errors ->
                runCatching { errors.jsonArray.firstOrNull()?.jsonObject?.get("message")?.asText() }
                    .getOrNull()
            }
            ?: root?.get("message")?.asText()
            ?: root?.get("detail")?.asText()

    private fun isBadKey(lower: String, status: Int): Boolean =
        status == 400 && lower.contains("api key") &&
            (lower.contains("not valid") || lower.contains("invalid") || lower.contains("expired"))

    private fun isTooLong(lower: String): Boolean =
        lower.contains("context length") ||
            lower.contains("maximum context") ||
            lower.contains("token count") && lower.contains("exceed") ||
            lower.contains("prompt is too long") ||
            lower.contains("input is too long") ||
            lower.contains("request too large")

    private fun isOutOfCredit(lower: String): Boolean =
        (lower.contains("insufficient") || lower.contains("exhausted") || lower.contains("out of")) &&
            (lower.contains("credit") || lower.contains("balance") || lower.contains("quota"))

    /**
     * Gemini puts a `retryDelay` of the form `"29s"` in the error details; OpenAI-shaped
     * providers send `Retry-After`. Either can be fractional.
     */
    fun retryAfterMs(root: JsonObject?, retryAfterHeader: String?): Long? {
        val bodyText = root?.toString().orEmpty()
        val delaySeconds = RETRY_DELAY.find(bodyText)?.groupValues?.getOrNull(1)
            ?: RETRY_IN_MESSAGE.find(bodyText)?.groupValues?.getOrNull(1)
        val fromBody = delaySeconds?.toDoubleOrNull()?.let { (it * 1000).toLong().coerceIn(1_000, 10 * 60_000) }
        if (fromBody != null) return fromBody

        val fromHeader = retryAfterHeader?.trim()?.toLongOrNull()
            ?.times(1000)
            ?.coerceIn(1_000, 10 * 60_000)
        return fromHeader
    }

    private val RETRY_DELAY = Regex(
        """"retryDelay"\s*:\s*"([0-9]+(?:\.[0-9]+)?)s"""",
        RegexOption.IGNORE_CASE,
    )

    private val RETRY_IN_MESSAGE = Regex(
        """retry in ([0-9]+(?:\.[0-9]+)?)\s*s""",
        RegexOption.IGNORE_CASE,
    )

    private fun kotlinx.serialization.json.JsonElement.asObject(): JsonObject? =
        runCatching { jsonObject }.getOrNull()

    private fun kotlinx.serialization.json.JsonElement.asText(): String? =
        (this as? JsonPrimitive)?.contentOrNull
}

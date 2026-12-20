package dev.embersmith.app.data.model

import kotlinx.serialization.Serializable

/**
 * Providers Embersmith talks to directly. Each one takes a key the user creates in that
 * provider's console; nothing is proxied through a server of ours.
 */
enum class ProviderId(
    val label: String,
    val keyLabel: String,
    val keyHint: String,
    val consoleUrl: String,
    val needsAccountId: Boolean,
    /** One honest line about what the key costs, shown in the model switcher. */
    val quotaNote: String,
) {
    Gemini(
        label = "Google AI Studio",
        keyLabel = "API key",
        keyHint = "AIza…",
        consoleUrl = "https://aistudio.google.com/apikey",
        needsAccountId = false,
        quotaNote = "Free tier has per-minute limits; paid keys bill per token.",
    ),
    Cloudflare(
        label = "Cloudflare Workers AI",
        keyLabel = "API token",
        keyHint = "Paste the Workers AI token",
        consoleUrl = "https://dash.cloudflare.com/profile/api-tokens",
        needsAccountId = true,
        quotaNote = "Free daily neuron allocation, then paid.",
    ),
    Nvidia(
        label = "NVIDIA NIM",
        keyLabel = "API key",
        keyHint = "nvapi-…",
        consoleUrl = "https://build.nvidia.com",
        needsAccountId = false,
        quotaNote = "Free credits on build.nvidia.com, then paid.",
    ),
    OpenRouter(
        label = "OpenRouter",
        keyLabel = "API key",
        keyHint = "sk-or-…",
        consoleUrl = "https://openrouter.ai/keys",
        needsAccountId = false,
        quotaNote = "Pay-as-you-go credits; free variants have shared limits.",
    ),
    Groq(
        label = "Groq",
        keyLabel = "API key",
        keyHint = "gsk_…",
        consoleUrl = "https://console.groq.com/keys",
        needsAccountId = false,
        quotaNote = "Free tier with rate limits; paid usage is optional.",
    ),
}

/** What a provider says about the account behind a key, when it says anything. */
enum class ProviderTier { Free, Paid }

/** A model a provider serves, addressed by its API id. */
@Serializable
data class ModelRef(
    val provider: ProviderId,
    val id: String,
    val label: String,
    /** Whether image attachments can be sent to this model. */
    val vision: Boolean = false,
)

/**
 * Curated ids for v0.1 so the first run needs no network round trip. Each list is ordered
 * cheap-and-fast first; [defaultFor] picks the first. Ids were checked against the provider
 * catalogs in December 2026 — when a provider retires one, the user sees "That model is no
 * longer available" and can pick another here until refresh-from-provider lands.
 */
object ModelCatalog {

    val byProvider: Map<ProviderId, List<ModelRef>> = mapOf(
        ProviderId.Gemini to listOf(
            ModelRef(ProviderId.Gemini, "gemini-4-hydrogen", "gemini-4-hydrogen", vision = true),
            ModelRef(ProviderId.Gemini, "gemini-4-neon", "gemini-4-neon", vision = true),
            ModelRef(ProviderId.Gemini, "gemini-4-carbon", "gemini-4-carbon", vision = true),
            ModelRef(ProviderId.Gemini, "gemini-3.8-flash", "gemini-3.8-flash", vision = true),
        ),
        ProviderId.Cloudflare to listOf(
            ModelRef(ProviderId.Cloudflare, "@cf/qwen/qwen2.5-coder-32b-instruct", "qwen2.5-coder-32b"),
            ModelRef(ProviderId.Cloudflare, "@cf/meta/llama-3.3-70b-instruct-fp8-fast", "llama-3.3-70b-fast"),
            ModelRef(ProviderId.Cloudflare, "@cf/google/gemma-4-26b-a4b-it", "gemma-4-26b"),
        ),
        ProviderId.Nvidia to listOf(
            ModelRef(ProviderId.Nvidia, "nvidia/nemotron-3.5-lightning-30b-a3b", "nemotron-3.5-lightning"),
            ModelRef(ProviderId.Nvidia, "moonshotai/kimi-k3.1-pro", "kimi-k3.1-pro", vision = true),
            ModelRef(ProviderId.Nvidia, "z-ai/glm-5.3-flash", "glm-5.3-flash"),
            ModelRef(ProviderId.Nvidia, "nvidia/nemotron-3-ultra-550b-a55b", "nemotron-3-ultra"),
        ),
        ProviderId.OpenRouter to listOf(
            ModelRef(ProviderId.OpenRouter, "openai/gpt-4o-mini", "gpt-4o-mini", vision = true),
            ModelRef(ProviderId.OpenRouter, "google/gemini-4-neon", "gemini-4-neon", vision = true),
            ModelRef(ProviderId.OpenRouter, "qwen/qwen4-max", "qwen4-max", vision = true),
            ModelRef(ProviderId.OpenRouter, "meta-llama/llama-3.3-70b-instruct", "llama-3.3-70b"),
            ModelRef(ProviderId.OpenRouter, "nvidia/nemotron-3.5-lightning:free", "nemotron-3.5-lightning (free)"),
            ModelRef(ProviderId.OpenRouter, "google/gemma-4-31b-it:free", "gemma-4-31b (free)", vision = true),
        ),
        ProviderId.Groq to listOf(
            ModelRef(ProviderId.Groq, "llama-3.3-70b-versatile", "llama-3.3-70b"),
            ModelRef(ProviderId.Groq, "llama-3.1-8b-instant", "llama-3.1-8b"),
            ModelRef(ProviderId.Groq, "openai/gpt-oss-20b", "gpt-oss-20b"),
            ModelRef(
                ProviderId.Groq,
                "meta-llama/llama-4-scout-17b-16e-instruct",
                "llama-4-scout",
                vision = true,
            ),
        ),
    )

    fun defaultFor(provider: ProviderId): ModelRef =
        byProvider.getValue(provider).first()

    fun find(provider: ProviderId, id: String): ModelRef? =
        byProvider[provider]?.firstOrNull { it.id == id }

    /** The next known model after [excludeId], used when a model has been retired. */
    fun next(provider: ProviderId, excludeId: String, extra: List<ModelRef> = emptyList()): ModelRef? =
        (extra + byProvider[provider].orEmpty())
            .distinctBy { it.id }
            .firstOrNull { it.id != excludeId }

    fun all(): List<ModelRef> = byProvider.values.flatten()

    /** Build a remote result with a useful short label and best-effort vision metadata. */
    fun remote(provider: ProviderId, id: String): ModelRef =
        find(provider, id) ?: ModelRef(provider, id, labelFor(provider, id), visionFor(provider, id))

    fun labelFor(provider: ProviderId, id: String): String {
        find(provider, id)?.let { return it.label }
        return when (provider) {
            ProviderId.Cloudflare -> id.removePrefix("@cf/")
            ProviderId.Nvidia -> id.substringAfter('/')
            else -> id
        }
    }

    /** Conservative id heuristic until a provider exposes a reliable capability field. */
    fun visionFor(provider: ProviderId, id: String): Boolean {
        val lower = id.lowercase()
        if (listOf("embed", "whisper", "tts", "encoder").any { it in lower }) return false
        return when (provider) {
            ProviderId.Gemini -> true
            ProviderId.Cloudflare -> listOf("llava", "vision", "-vl-", "vision-").any { it in lower }
            ProviderId.Nvidia -> listOf("vision", "-vl-", "neva", "llama-4", "kimi").any { it in lower }
            ProviderId.OpenRouter -> listOf(
                "vision", "-vl-", "gpt-4o", "gemini", "claude", "llama-4", "pixtral",
            ).any { it in lower }

            ProviderId.Groq -> listOf("llama-4", "vision", "-vl-").any { it in lower }
        }
    }
}

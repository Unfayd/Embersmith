package dev.embersmith.app.data.model

/**
 * The model family behind an id, used for the small brand mark in the model switcher.
 * Icons are the vendors' favicons, kept only to identify the model; they stay trademarks
 * of their owners.
 */
enum class ModelBrand(val label: String) {
    OpenAI("OpenAI"),
    Gemini("Gemini"),
    Kimi("Kimi"),
    Qwen("Qwen"),
    Llama("Llama"),
    Mistral("Mistral"),
    DeepSeek("DeepSeek"),
    Glm("GLM"),
    Nvidia("NVIDIA"),
    Cloudflare("Cloudflare"),
    Groq("Groq"),
    OpenRouter("OpenRouter"),
    Anthropic("Claude"),
    ;

    companion object {

        /** Ordered so a specific family wins over a generic one ("openai/gpt-oss" is OpenAI). */
        private val patterns: List<Pair<List<String>, ModelBrand>> = listOf(
            listOf("kimi", "moonshot") to Kimi,
            listOf("deepseek") to DeepSeek,
            listOf("qwen", "qwq") to Qwen,
            listOf("glm", "z-ai/") to Glm,
            listOf("claude", "anthropic") to Anthropic,
            listOf("gemini", "gemma", "google/") to Gemini,
            listOf("gpt", "openai/", "o1-", "o3-", "o4-") to OpenAI,
            listOf("llama", "meta-llama", "meta/") to Llama,
            listOf("mistral", "mixtral", "codestral") to Mistral,
            listOf("nemotron", "nvidia/") to Nvidia,
        )

        fun forModel(provider: ProviderId, id: String): ModelBrand? {
            val lower = id.lowercase()
            patterns.forEach { (needles, brand) ->
                if (needles.any { needle -> lower.contains(needle) }) return brand
            }
            return forProvider(provider)
        }

        fun forProvider(provider: ProviderId): ModelBrand? = when (provider) {
            ProviderId.Gemini -> Gemini
            ProviderId.Cloudflare -> Cloudflare
            ProviderId.Nvidia -> Nvidia
            ProviderId.OpenRouter -> OpenRouter
            ProviderId.Groq -> Groq
        }
    }
}

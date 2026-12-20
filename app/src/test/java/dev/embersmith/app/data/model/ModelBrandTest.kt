package dev.embersmith.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelBrandTest {

    @Test
    fun `matches model families by id`() {
        assertEquals(ModelBrand.OpenAI, ModelBrand.forModel(ProviderId.Groq, "openai/gpt-oss-20b"))
        assertEquals(ModelBrand.Kimi, ModelBrand.forModel(ProviderId.Nvidia, "moonshotai/kimi-k3.1-pro"))
        assertEquals(
            ModelBrand.Gemini,
            ModelBrand.forModel(ProviderId.Cloudflare, "@cf/google/gemma-4-26b-a4b-it"),
        )
        assertEquals(
            ModelBrand.Qwen,
            ModelBrand.forModel(ProviderId.Cloudflare, "@cf/qwen/qwen2.5-coder-32b-instruct"),
        )
        assertEquals(
            ModelBrand.Llama,
            ModelBrand.forModel(ProviderId.OpenRouter, "meta-llama/llama-3.3-70b-instruct"),
        )
        assertEquals(ModelBrand.Glm, ModelBrand.forModel(ProviderId.Nvidia, "z-ai/glm-5.3-flash"))
        assertEquals(ModelBrand.DeepSeek, ModelBrand.forModel(ProviderId.OpenRouter, "deepseek/deepseek-r1"))
        assertEquals(
            ModelBrand.Anthropic,
            ModelBrand.forModel(ProviderId.OpenRouter, "anthropic/claude-sonnet-4.5"),
        )
        assertEquals(ModelBrand.Mistral, ModelBrand.forModel(ProviderId.Groq, "mistral-small-latest"))
    }

    @Test
    fun `falls back to the provider brand`() {
        assertEquals(ModelBrand.Groq, ModelBrand.forModel(ProviderId.Groq, "mystery-model"))
        assertEquals(ModelBrand.OpenRouter, ModelBrand.forModel(ProviderId.OpenRouter, "mystery/model"))
        assertEquals(ModelBrand.Gemini, ModelBrand.forModel(ProviderId.Gemini, "mystery-model"))
        assertEquals(ModelBrand.Nvidia, ModelBrand.forProvider(ProviderId.Nvidia))
    }

    @Test
    fun `kimi 3_1 pro is a curated vision model`() {
        val kimi = ModelCatalog.find(ProviderId.Nvidia, "moonshotai/kimi-k3.1-pro")
        assertEquals("kimi-k3.1-pro", kimi?.label)
        assertEquals(true, kimi?.vision)
    }
}

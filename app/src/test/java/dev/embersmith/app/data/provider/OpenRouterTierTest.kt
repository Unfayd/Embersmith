package dev.embersmith.app.data.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenRouterTierTest {

    @Test
    fun `key info reads is_free_tier`() {
        assertEquals(true, OpenRouterCodec.freeTier("""{"data":{"is_free_tier":true}}"""))
        assertEquals(false, OpenRouterCodec.freeTier("""{"data":{"is_free_tier":false}}"""))
        assertNull(OpenRouterCodec.freeTier("""{"data":{}}"""))
        assertNull(OpenRouterCodec.freeTier("not json"))
    }

    @Test
    fun `free tier keeps only free variants`() {
        val ids = listOf(
            "openai/gpt-4o-mini",
            "z-ai/glm-5.3:free",
            "nvidia/nemotron-3.5-lightning:free",
            "google/gemini-4-neon",
        )
        assertEquals(
            listOf("z-ai/glm-5.3:free", "nvidia/nemotron-3.5-lightning:free"),
            OpenRouterCodec.freeModelIds(ids),
        )
    }
}

package dev.embersmith.app.data.provider

import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.net.ProviderException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterCodecTest {

    private val model = ModelRef(ProviderId.OpenRouter, "openai/gpt-4o-mini", "gpt-4o-mini")

    private val request = ChatRequest(
        model = model,
        messages = listOf(ChatMessage("1", Role.User, "explain this stack trace")),
    )

    @Test
    fun `body is openai shaped and requests usage`() {
        val body = Json.parseToJsonElement(OpenRouterCodec.body(request)).jsonObject
        assertEquals("openai/gpt-4o-mini", body["model"]!!.jsonPrimitive.content)
        assertTrue(body["stream"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(
            true,
            body["stream_options"]!!.jsonObject["include_usage"]!!.jsonPrimitive.content.toBoolean(),
        )

        val messages = body["messages"]!!.jsonArray
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", messages[1].jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test
    fun `probe is one token and not streamed`() {
        val body = Json.parseToJsonElement(OpenRouterCodec.probeBody()).jsonObject
        assertTrue(body["model"]!!.jsonPrimitive.content.isNotBlank())
        assertEquals("1", body["max_tokens"]!!.jsonPrimitive.content)
        assertEquals(false, body["stream"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(1, body["messages"]!!.jsonArray.size)
    }

    @Test
    fun `delta reads choices zero`() {
        val payload = """{"choices":[{"delta":{"content":"Hi"}}]}"""
        assertEquals("Hi", OpenRouterCodec.delta(payload))
    }

    @Test
    fun `delta skips done, empty content and role-only chunks`() {
        assertNull(OpenRouterCodec.delta("[DONE]"))
        assertNull(OpenRouterCodec.delta("""{"choices":[{"delta":{"content":""}}]}"""))
        assertNull(OpenRouterCodec.delta("""{"choices":[{"delta":{"role":"assistant"}}]}"""))
        assertNull(OpenRouterCodec.delta("""{"choices":[]}"""))
    }

    @Test
    fun `error object surfaces its message`() {
        val payload = """{"error":{"message":"Insufficient credits","code":402}}"""
        val error = runCatching { OpenRouterCodec.delta(payload) }.exceptionOrNull()
        assertTrue(error is ProviderException)
        assertEquals("Insufficient credits", error!!.message)
    }

    @Test
    fun `null error field is not a failure`() {
        val payload = """{"error":null,"choices":[{"delta":{"content":"Ok"}}]}"""
        assertEquals("Ok", OpenRouterCodec.delta(payload))
    }

    @Test
    fun `usage reads prompt and completion tokens`() {
        val usage = OpenRouterCodec.usage(
            """{"choices":[],"usage":{"prompt_tokens":9,"completion_tokens":15}}""",
        )
        assertEquals(9, usage?.input)
        assertEquals(15, usage?.output)
        assertNull(OpenRouterCodec.usage("""{"choices":[]}"""))
    }

    @Test
    fun `model list keeps vision chat models and drops non chat models`() {
        val json = """
            {"data":[
              {"id":"openai/gpt-4o-mini","architecture":{"input_modalities":["text"],"output_modalities":["text"]}},
              {"id":"qwen/qwen2.5-vl-72b-instruct",
               "architecture":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"id":"meta-llama/llama-3.2-90b-vision-instruct"},
              {"id":"vendor/multimodal-vision","architecture":{"modality":"text+image->text"}},
              {"id":"openai/text-embedding-3-small","architecture":{"output_modalities":["embeddings"]}},
              {"id":"black-forest-labs/flux-1.1-pro"},
              {"id":"google/gemini-2.5-flash-image-preview"},
              {"id":"vendor/arch-only","architecture":{"output_modalities":["image"]}},
              {"id":"vendor/modality-only","architecture":{"modality":"text->image"}},
              {"id":"openai/whisper-large-v3"},
              {"id":"meta-llama/llama-guard-3-8b"},
              {"id":"openai/gpt-4o-mini"}
            ]}
        """.trimIndent()
        assertEquals(
            listOf(
                "openai/gpt-4o-mini",
                "qwen/qwen2.5-vl-72b-instruct",
                "meta-llama/llama-3.2-90b-vision-instruct",
                "vendor/multimodal-vision",
            ),
            OpenRouterCodec.modelIds(json),
        )
    }

    @Test
    fun `malformed model list returns empty`() {
        assertTrue(OpenRouterCodec.modelIds("not json").isEmpty())
        assertTrue(OpenRouterCodec.modelIds("""{"data":"nope"}""").isEmpty())
    }
}

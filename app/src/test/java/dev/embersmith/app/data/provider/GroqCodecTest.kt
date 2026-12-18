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

class GroqCodecTest {

    private val model = ModelRef(ProviderId.Groq, "openai/gpt-oss-20b", "gpt-oss-20b")

    private val request = ChatRequest(
        model = model,
        messages = listOf(ChatMessage("1", Role.User, "explain this stack trace")),
    )

    @Test
    fun `body is openai shaped and requests usage`() {
        val body = Json.parseToJsonElement(GroqCodec.body(request)).jsonObject
        assertEquals("openai/gpt-oss-20b", body["model"]!!.jsonPrimitive.content)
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
        val body = Json.parseToJsonElement(GroqCodec.probeBody()).jsonObject
        assertTrue(body["model"]!!.jsonPrimitive.content.isNotBlank())
        assertEquals("1", body["max_tokens"]!!.jsonPrimitive.content)
        assertEquals(false, body["stream"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(1, body["messages"]!!.jsonArray.size)
    }

    @Test
    fun `delta reads choices zero`() {
        val payload = """{"choices":[{"delta":{"content":"Hi"}}]}"""
        assertEquals("Hi", GroqCodec.delta(payload))
    }

    @Test
    fun `delta skips done, empty content and role-only chunks`() {
        assertNull(GroqCodec.delta("[DONE]"))
        assertNull(GroqCodec.delta("""{"choices":[{"delta":{"content":""}}]}"""))
        assertNull(GroqCodec.delta("""{"choices":[{"delta":{"role":"assistant"}}]}"""))
        assertNull(GroqCodec.delta("""{"choices":[]}"""))
    }

    @Test
    fun `error object surfaces its message`() {
        val payload = """{"error":{"message":"Invalid API Key","type":"invalid_request_error"}}"""
        val error = runCatching { GroqCodec.delta(payload) }.exceptionOrNull()
        assertTrue(error is ProviderException)
        assertEquals("Invalid API Key", error!!.message)
    }

    @Test
    fun `null error field is not a failure`() {
        val payload = """{"error":null,"choices":[{"delta":{"content":"Ok"}}]}"""
        assertEquals("Ok", GroqCodec.delta(payload))
    }

    @Test
    fun `usage reads prompt and completion tokens`() {
        val usage = GroqCodec.usage(
            """{"choices":[],"usage":{"prompt_tokens":9,"completion_tokens":15}}""",
        )
        assertEquals(9, usage?.input)
        assertEquals(15, usage?.output)
        assertNull(GroqCodec.usage("""{"choices":[]}"""))
    }

    @Test
    fun `model list keeps chat models and drops non chat or inactive ones`() {
        val json = """
            {"object":"list","data":[
              {"id":"openai/gpt-oss-20b","active":true},
              {"id":"llama-3.3-70b-versatile","active":true},
              {"id":"meta-llama/llama-4-scout-17b-16e-instruct","active":true},
              {"id":"meta-llama/llama-guard-4-12b","active":true},
              {"id":"openai/gpt-oss-safeguard-20b","active":true},
              {"id":"openai/whisper-large-v3-turbo","active":true},
              {"id":"playai-tts","active":true},
              {"id":"vendor/text-embedding-3-small","active":true},
              {"id":"vendor/retired-chat","active":false},
              {"id":"openai/gpt-oss-20b","active":true}
            ]}
        """.trimIndent()
        assertEquals(
            listOf(
                "openai/gpt-oss-20b",
                "llama-3.3-70b-versatile",
                "meta-llama/llama-4-scout-17b-16e-instruct",
            ),
            GroqCodec.modelIds(json),
        )
    }

    @Test
    fun `malformed model list returns empty`() {
        assertTrue(GroqCodec.modelIds("not json").isEmpty())
        assertTrue(GroqCodec.modelIds("""{"data":"nope"}""").isEmpty())
    }
}

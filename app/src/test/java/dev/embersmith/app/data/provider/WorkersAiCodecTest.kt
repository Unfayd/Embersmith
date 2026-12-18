package dev.embersmith.app.data.provider

import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.net.ProviderException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkersAiCodecTest {

    private val model = ModelCatalog.defaultFor(ProviderId.Cloudflare)

    private val request = ChatRequest(
        model = model,
        messages = listOf(ChatMessage("1", Role.User, "hi")),
    )

    @Test
    fun `run url keeps the at-cf path and adds the stream flag`() {
        val url = WorkersAiCodec.runUrl("abc123", "@cf/qwen/qwen2.5-coder-32b-instruct", stream = true)
        assertEquals(
            "https://api.cloudflare.com/client/v4/accounts/abc123/ai/run/@cf/qwen/qwen2.5-coder-32b-instruct?stream=true",
            url.toString(),
        )
    }

    @Test
    fun `run url without streaming has no query`() {
        val url = WorkersAiCodec.runUrl("abc123", "@cf/qwen/qwen2.5-coder-32b-instruct", stream = false)
        assertNull(url.queryParameter("stream"))
    }

    @Test
    fun `body carries messages and stream`() {
        val body = Json.parseToJsonElement(WorkersAiCodec.body(request)).jsonObject
        assertTrue(body["stream"]!!.jsonPrimitive.content.toBoolean())
        assertEquals("@cf/qwen/qwen2.5-coder-32b-instruct", model.id)
    }

    @Test
    fun `delta reads the response field`() {
        assertEquals(
            "Hello there",
            WorkersAiCodec.delta("""{"response":"Hello there"}"""),
        )
    }

    @Test
    fun `delta ignores done and empty responses`() {
        assertNull(WorkersAiCodec.delta("[DONE]"))
        assertNull(WorkersAiCodec.delta("""{"response":""}"""))
    }

    @Test
    fun `failed envelope surfaces the provider message`() {
        val payload = """{"success":false,"errors":[{"message":"Account is out of credits"}]}"""
        val error = runCatching { WorkersAiCodec.delta(payload) }.exceptionOrNull()
        assertTrue(error is ProviderException)
        assertEquals("Account is out of credits", error!!.message)
    }

    @Test
    fun `usage reads openai shaped token counts`() {
        val usage = WorkersAiCodec.usage("""{"response":"hi","usage":{"prompt_tokens":5,"completion_tokens":2}}""")
        assertEquals(5, usage?.input)
        assertEquals(2, usage?.output)
        assertNull(WorkersAiCodec.usage("""{"response":"hi"}"""))
    }

    @Test
    fun `model list keeps only cf chat models`() {
        val json = """
            {"result":[
              {"name":"@cf/qwen/qwen2.5-coder-32b-instruct"},
              {"name":"@cf/baai/bge-base-en-v1.5"},
              {"name":"@cf/meta/llama-guard-3-8b"},
              {"name":"@cf/meta/llama-3.3-70b-instruct-fp8-fast"},
              {"name":"openai/whisper"}
            ]}
        """.trimIndent()
        assertEquals(
            listOf(
                "@cf/qwen/qwen2.5-coder-32b-instruct",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
            ),
            WorkersAiCodec.modelIds(json),
        )
    }
}

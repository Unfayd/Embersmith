package dev.embersmith.app.data.provider

import dev.embersmith.app.data.model.ChatImage
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ModelCatalog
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

class NimCodecTest {

    private val request = ChatRequest(
        model = ModelCatalog.defaultFor(ProviderId.Nvidia),
        messages = listOf(ChatMessage("1", Role.User, "explain this stack trace")),
    )

    @Test
    fun `body is openai shaped and streams`() {
        val body = Json.parseToJsonElement(NimCodec.body(request)).jsonObject
        assertEquals("nvidia/nemotron-3.5-lightning-30b-a3b", body["model"]!!.jsonPrimitive.content)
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
        val body = Json.parseToJsonElement(NimCodec.probeBody()).jsonObject
        assertEquals(
            ModelCatalog.defaultFor(ProviderId.Nvidia).id,
            body["model"]!!.jsonPrimitive.content,
        )
        assertEquals("1", body["max_tokens"]!!.jsonPrimitive.content)
        assertEquals(false, body["stream"]!!.jsonPrimitive.content.toBoolean())
    }

    @Test
    fun `delta reads choices zero`() {
        val payload = """{"choices":[{"delta":{"content":"Hi"}}]}"""
        assertEquals("Hi", NimCodec.delta(payload))
    }

    @Test
    fun `delta skips done, empty content and role-only chunks`() {
        assertNull(NimCodec.delta("[DONE]"))
        assertNull(NimCodec.delta("""{"choices":[{"delta":{"content":""}}]}"""))
        assertNull(NimCodec.delta("""{"choices":[{"delta":{"role":"assistant"}}]}"""))
    }

    @Test
    fun `error object surfaces its message`() {
        val payload = """{"error":{"message":"Invalid credentials"}}"""
        val error = runCatching { NimCodec.delta(payload) }.exceptionOrNull()
        assertTrue(error is ProviderException)
        assertEquals("Invalid credentials", error!!.message)
    }

    @Test
    fun `usage reads prompt and completion tokens`() {
        val usage = NimCodec.usage("""{"choices":[],"usage":{"prompt_tokens":9,"completion_tokens":15}}""")
        assertEquals(9, usage?.input)
        assertEquals(15, usage?.output)
        assertNull(NimCodec.usage("""{"choices":[]}"""))
    }

    @Test
    fun `vision request uses openai image url parts`() {
        val vision = ModelRef(ProviderId.Nvidia, "test-vision", "test", vision = true)
        val body = Json.parseToJsonElement(
            NimCodec.body(
                ChatRequest(
                    model = vision,
                    messages = listOf(ChatMessage("1", Role.User, "What is here?")),
                    images = listOf(ChatImage("screen.png", "image/png", "QUJD")),
                ),
            ),
        ).jsonObject
        val content = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertEquals("text", content[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(
            "data:image/png;base64,QUJD",
            content[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content,
        )
    }

    @Test
    fun `kimi gets a larger budget and warmer sampling`() {
        val kimi = ModelRef(ProviderId.Nvidia, "moonshotai/kimi-k3.1-pro", "kimi-k3.1-pro", vision = true)
        val body = Json.parseToJsonElement(NimCodec.body(request.copy(model = kimi))).jsonObject
        assertEquals("0.6", body["temperature"]!!.jsonPrimitive.content)
        assertEquals("0.95", body["top_p"]!!.jsonPrimitive.content)
        assertEquals("16384", body["max_tokens"]!!.jsonPrimitive.content)
    }

    @Test
    fun `other models keep the default sampling`() {
        val body = Json.parseToJsonElement(NimCodec.body(request)).jsonObject
        assertEquals("0.4", body["temperature"]!!.jsonPrimitive.content)
        assertEquals("8192", body["max_tokens"]!!.jsonPrimitive.content)
    }

    @Test
    fun `reasoning streams when there is no content`() {
        assertEquals(
            "Thinking",
            NimCodec.delta("""{"choices":[{"delta":{"reasoning_content":"Thinking"}}]}"""),
        )
        assertEquals(
            "Answer",
            NimCodec.delta(
                """{"choices":[{"delta":{"reasoning_content":"Thinking","content":"Answer"}}]}""",
            ),
        )
    }

    @Test
    fun `model list drops non chat models`() {
        val json = """
            {"data":[
              {"id":"nvidia/nemotron-3.5-lightning-30b-a3b"},
              {"id":"nvidia/nv-embedqa-e5-v5"},
              {"id":"z-ai/glm-5.3-flash"}
            ]}
        """.trimIndent()
        assertEquals(
            listOf("nvidia/nemotron-3.5-lightning-30b-a3b", "z-ai/glm-5.3-flash"),
            NimCodec.modelIds(json),
        )
    }
}

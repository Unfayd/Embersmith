package dev.embersmith.app.data.provider

import dev.embersmith.app.data.model.ChatImage
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.net.ProviderException
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiCodecTest {

    private val model = ModelCatalog.defaultFor(ProviderId.Gemini)

    private fun request(vararg messages: ChatMessage) = ChatRequest(
        model = model,
        messages = messages.toList(),
    )

    @Test
    fun `body carries contents, system instruction and limits`() {
        val body = Json.parseToJsonElement(
            GeminiCodec.body(
                request(
                    ChatMessage("1", Role.User, "Write a list screen"),
                ),
            ),
        ).jsonObject

        val contents = body["contents"]!!.jsonArray
        assertEquals(1, contents.size)
        assertEquals("user", contents[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals(
            "Write a list screen",
            contents[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content,
        )
        assertNotNull(body["systemInstruction"])
        assertEquals(
            8192,
            body["generationConfig"]!!.jsonObject["maxOutputTokens"]!!.jsonPrimitive.content.toInt(),
        )
    }

    @Test
    fun `consecutive turns from one role are merged`() {
        val body = Json.parseToJsonElement(
            GeminiCodec.body(
                request(
                    ChatMessage("1", Role.User, "first"),
                    ChatMessage("2", Role.User, "second"),
                    ChatMessage("3", Role.Assistant, "reply"),
                ),
            ),
        ).jsonObject

        val contents = body["contents"]!!.jsonArray
        assertEquals(2, contents.size)
        assertEquals("model", contents[1].jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test
    fun `blank assistant placeholder is not sent`() {
        val body = Json.parseToJsonElement(
            GeminiCodec.body(
                request(
                    ChatMessage("1", Role.User, "hello"),
                    ChatMessage("2", Role.Assistant, ""),
                ),
            ),
        ).jsonObject

        assertEquals(1, body["contents"]!!.jsonArray.size)
    }

    @Test
    fun `delta joins every text part`() {
        val payload = """
            {"candidates":[{"content":{"parts":[{"text":"Hel"},{"text":"lo"}]}}]}
        """.trimIndent()
        assertEquals("Hello", GeminiCodec.delta(payload))
    }

    @Test
    fun `delta ignores chunks without text`() {
        assertNull(GeminiCodec.delta("""{"candidates":[{"finishReason":"STOP"}]}"""))
    }

    @Test
    fun `delta ignores a done sentinel`() {
        assertNull(GeminiCodec.delta("[DONE]"))
    }

    @Test
    fun `blocked prompt becomes a readable error`() {
        val payload = """{"promptFeedback":{"blockReason":"SAFETY"}}"""
        val error = runCatching { GeminiCodec.delta(payload) }.exceptionOrNull()
        assertTrue(error is ProviderException)
        assertEquals("Prompt blocked: SAFETY", error!!.message)
    }

    @Test
    fun `usage metadata becomes token counts`() {
        val payload = """
            {"candidates":[{"content":{"parts":[{"text":"ok"}]}}],
             "usageMetadata":{"promptTokenCount":11,"candidatesTokenCount":4}}
        """.trimIndent()
        val usage = GeminiCodec.usage(payload)
        assertEquals(11, usage?.input)
        assertEquals(4, usage?.output)
        assertNull(GeminiCodec.usage("""{"candidates":[]}"""))
        assertNull(GeminiCodec.usage("[DONE]"))
    }

    @Test
    fun `vision request adds gemini inline data parts`() {
        val body = Json.parseToJsonElement(
            GeminiCodec.body(
                ChatRequest(
                    model = model,
                    messages = listOf(ChatMessage("1", Role.User, "What is here?")),
                    images = listOf(ChatImage("screen.png", "image/png", "QUJD")),
                ),
            ),
        ).jsonObject
        val parts = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals("What is here?", parts[0].jsonObject["text"]!!.jsonPrimitive.content)
        val image = parts[1].jsonObject["inline_data"]!!.jsonObject
        assertEquals("image/png", image["mime_type"]!!.jsonPrimitive.content)
        assertEquals("QUJD", image["data"]!!.jsonPrimitive.content)
    }

    @Test
    fun `model list keeps only generate content models`() {
        val json = """
            {"models":[
              {"name":"models/gemini-4-carbon","supportedGenerationMethods":["generateContent","countTokens"]},
              {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]},
              {"name":"models/gemini-4-neon","supportedGenerationMethods":["generateContent"]}
            ]}
        """.trimIndent()
        assertEquals(listOf("gemini-4-carbon", "gemini-4-neon"), GeminiCodec.modelIds(json))
    }
}

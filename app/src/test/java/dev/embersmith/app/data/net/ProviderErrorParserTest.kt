package dev.embersmith.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderErrorParserTest {

    @Test
    fun `gemini quota carries the retry delay from the body`() {
        val body = """
            {
              "error": {
                "code": 429,
                "message": "You exceeded your current quota.",
                "status": "RESOURCE_EXHAUSTED",
                "details": [
                  {"@type": "type.googleapis.com/google.rpc.RetryInfo", "retryDelay": "29s"}
                ]
              }
            }
        """.trimIndent()

        val parsed = ProviderErrorParser.parse(429, null, body)

        assertEquals(ProviderErrorKind.RateLimit, parsed.kind)
        assertEquals(29_000L, parsed.retryAfterMs)
    }

    @Test
    fun `retry-after header is used when the body has no hint`() {
        val parsed = ProviderErrorParser.parse(429, "12", """{"error":{"message":"slow down"}}""")
        assertEquals(ProviderErrorKind.RateLimit, parsed.kind)
        assertEquals(12_000L, parsed.retryAfterMs)
    }

    @Test
    fun `a bad gemini key on a 400 is an auth error`() {
        val body = """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key."}}"""
        val parsed = ProviderErrorParser.parse(400, null, body)
        assertEquals(ProviderErrorKind.Auth, parsed.kind)
    }

    @Test
    fun `payment required and credit wording map to quota`() {
        assertEquals(
            ProviderErrorKind.Quota,
            ProviderErrorParser.parse(402, null, """{"error":{"message":"Payment required"}}""").kind,
        )
        assertEquals(
            ProviderErrorKind.Quota,
            ProviderErrorParser.parse(
                403,
                null,
                """{"error":{"message":"Insufficient credits for this request"}}""",
            ).kind,
        )
    }

    @Test
    fun `context overflow is its own kind`() {
        val body = """{"error":{"message":"The token count exceeds the maximum context length"}}"""
        assertEquals(ProviderErrorKind.TooLong, ProviderErrorParser.parse(400, null, body).kind)
        assertEquals(ProviderErrorKind.TooLong, ProviderErrorParser.parse(413, null, null).kind)
    }

    @Test
    fun `retired model and server errors keep their kinds`() {
        assertEquals(ProviderErrorKind.NotFound, ProviderErrorParser.parse(410, null, null).kind)
        assertEquals(ProviderErrorKind.NotFound, ProviderErrorParser.parse(404, null, null).kind)
        assertEquals(ProviderErrorKind.Server, ProviderErrorParser.parse(503, null, null).kind)
        assertEquals(ProviderErrorKind.Server, ProviderErrorParser.parse(504, null, null).kind)
    }

    @Test
    fun `cloudflare errors array is understood`() {
        val body = """{"success":false,"errors":[{"code":10000,"message":"Authentication error"}]}"""
        val parsed = ProviderErrorParser.parse(403, null, body)
        assertEquals(ProviderErrorKind.Auth, parsed.kind)
    }

    @Test
    fun `garbage bodies never throw and never invent a retry`() {
        val parsed = ProviderErrorParser.parse(500, "not-a-number", "<html>oops</html>")
        assertEquals(ProviderErrorKind.Server, parsed.kind)
        assertNull(parsed.retryAfterMs)
    }
}

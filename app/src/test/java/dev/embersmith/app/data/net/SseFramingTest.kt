package dev.embersmith.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Test

class SseFramingTest {

    @Test
    fun `splits events on blank lines`() {
        val lines = listOf(
            "data: {\"a\":1}",
            "",
            "data: {\"a\":2}",
            "",
        )
        assertEquals(
            listOf("{\"a\":1}", "{\"a\":2}"),
            SseFraming.dataPayloads(lines.asSequence()).toList(),
        )
    }

    @Test
    fun `joins multi line data and skips comments and other fields`() {
        val lines = listOf(
            ": keep-alive",
            "event: message",
            "id: 7",
            "data: first",
            "data: second",
            "",
            "retry: 3000",
            "data: third",
            "",
        )
        assertEquals(
            listOf("first\nsecond", "third"),
            SseFraming.dataPayloads(lines.asSequence()).toList(),
        )
    }

    @Test
    fun `flushes a final event with no trailing blank line`() {
        val lines = listOf("data: [DONE]")
        assertEquals(
            listOf("[DONE]"),
            SseFraming.dataPayloads(lines.asSequence()).toList(),
        )
    }

    @Test
    fun `ignores a stream with no data`() {
        val lines = listOf(": ping", "event: open", "")
        assertEquals(emptyList<String>(), SseFraming.dataPayloads(lines.asSequence()).toList())
    }
}

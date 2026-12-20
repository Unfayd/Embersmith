package dev.embersmith.app.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolProtocolTest {

    @Test
    fun `parses several calls in one reply`() {
        val text = "I will write both.\n" +
            "```ember_tool\n{\"name\":\"write_file\",\"args\":{\"path\":\"a.kt\",\"content\":\"a\"}}\n```\n" +
            "```ember_tool\n{\"name\":\"write_file\",\"args\":{\"path\":\"b.kt\",\"content\":\"b\"}}\n```\n" +
            "Done."

        val parsed = AgentToolParser.parseAll(text)!!

        assertEquals(2, parsed.calls.size)
        assertEquals(listOf("a.kt", "b.kt"), parsed.calls.map { it.args.string("path") })
        assertFalse(parsed.visibleText.contains("ember_tool"))
        assertTrue(parsed.visibleText.contains("I will write both."))
        assertTrue(parsed.visibleText.contains("Done."))
    }

    @Test
    fun `accepts the tool fence and a json array of calls`() {
        val text = "```tool\n" +
            "[{\"name\":\"list_files\",\"args\":{}}," +
            "{\"tool\":\"read_file\",\"arguments\":{\"path\":\"a.kt\"}}]\n```"

        val parsed = AgentToolParser.parseAll(text)!!

        assertEquals(listOf("list_files", "read_file"), parsed.calls.map { it.name })
        assertEquals("a.kt", parsed.calls[1].args.string("path"))
    }

    @Test
    fun `args as a json string are decoded`() {
        val parsed = AgentToolParser.parse(
            "```ember_tool\n{\"name\":\"read_file\",\"args\":\"{\\\"path\\\":\\\"a.kt\\\"}\"}\n```",
        )!!

        assertEquals("a.kt", parsed.call.args.string("path"))
    }

    @Test
    fun `flat keys become args when there is no args object`() {
        val parsed = AgentToolParser.parse(
            "```ember_tool\n{\"name\":\"search_files\",\"query\":\"worker\"}\n```",
        )!!

        assertEquals("worker", parsed.call.args.string("query"))
    }

    @Test
    fun `tolerates a language word and a tagged closing fence`() {
        val text = "```ember_tool json\n{\"name\":\"list_files\",\"args\":{}}\n```json"

        val parsed = AgentToolParser.parseAll(text)!!

        assertEquals("list_files", parsed.calls.single().name)
        assertTrue(parsed.visibleText.isBlank())
    }

    @Test
    fun `a malformed fence stays visible prose`() {
        assertNull(AgentToolParser.parseAll("```ember_tool\n{not json}\n```\nAfter"))
        assertNull(AgentToolParser.parseAll("nothing to see"))
    }

    @Test
    fun `streaming holds back every tool marker`() {
        assertEquals("hello ", AgentToolParser.streamSafePrefix("hello ```emb"))
        assertEquals("hello ", AgentToolParser.streamSafePrefix("hello ```to"))
        assertEquals("hello ", AgentToolParser.streamSafePrefix("hello ```tool"))
        assertEquals("hello ", AgentToolParser.streamSafePrefix("hello ```ember_tool{}"))
        assertEquals("```toolbox", AgentToolParser.streamSafePrefix("```toolbox"))
    }
}

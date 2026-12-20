package dev.embersmith.app.data.agent

import dev.embersmith.app.data.chat.ChatEngine
import dev.embersmith.app.data.model.ChatEvent
import dev.embersmith.app.data.model.ChatImage
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.model.TokenUsage
import dev.embersmith.app.data.model.ToolRunState
import dev.embersmith.app.data.workspace.WorkspaceFile
import dev.embersmith.app.data.workspace.WorkspaceRepository
import dev.embersmith.app.data.workspace.WorkspaceState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentChatEngineTest {

    private val model = ModelCatalog.defaultFor(ProviderId.Gemini)

    @Test
    fun `file tool is hidden executed and fed back while text keeps streaming`() = runTest {
        val remote = ScriptedEngine(
            listOf(
                listOf(
                    ChatEvent.Delta("I will inspect.\n"),
                    ChatEvent.Delta("```ember_tool\n{\"name\":\"list_files\",\"args\":{\"path\":\"\"}}\n```"),
                    ChatEvent.Usage(TokenUsage(2, 3)),
                    ChatEvent.Done,
                ),
                listOf(
                    ChatEvent.Delta("There is one file."),
                    ChatEvent.Usage(TokenUsage(4, 5)),
                    ChatEvent.Done,
                ),
            ),
        )
        val workspace = FakeWorkspace()
        val engine = AgentChatEngine(remote, workspace, { emptyList() })

        val attached = ChatImage("screen.png", "image/png", "AQID")
        val events = engine.stream(request(images = listOf(attached))).toList()
        val text = events.filterIsInstance<ChatEvent.Delta>().joinToString("") { it.text }
        val tools = events.filterIsInstance<ChatEvent.Tool>()
        val usage = events.filterIsInstance<ChatEvent.Usage>().last()

        assertEquals("I will inspect.\nThere is one file.", text)
        assertFalse(text.contains("ember_tool"))
        assertEquals(listOf(ToolRunState.Running, ToolRunState.Complete), tools.map { it.run.state })
        assertEquals("List files", tools.last().run.title)
        assertTrue(tools.last().run.detail.contains("Main.kt"))
        assertEquals(6, usage.usage.input)
        assertEquals(8, usage.usage.output)
        assertEquals(2, remote.requests.size)
        assertTrue(remote.requests[0].systemPrompt.contains("## Embersmith tools"))
        assertTrue(remote.requests[1].messages.last().text.contains("<tool_result name=\"list_files\""))
        assertTrue(remote.requests[1].messages.last().text.contains("Main.kt"))
        assertEquals("screen.png", remote.requests[1].images.single().path)
        assertTrue(events.last() is ChatEvent.Done)
    }

    @Test
    fun `embersmith agent runs its mission on its own model and returns findings`() = runTest {
        val debuggerModel = ModelCatalog.defaultFor(ProviderId.Nvidia)
        val debugger = EmberAgent(
            name = "debugger",
            mission = "Find the root cause",
            model = debuggerModel,
        )
        val remote = ScriptedEngine(
            listOf(
                listOf(
                    ChatEvent.Delta(
                        "```ember_tool\n{\"name\":\"ember_agent\",\"args\":{\"name\":\"debugger\",\"mission\":\"Inspect the crash\"}}\n```",
                    ),
                    ChatEvent.Done,
                ),
                listOf(
                    ChatEvent.Delta("Null pointer at line 3"),
                    ChatEvent.Usage(TokenUsage(7, 9)),
                    ChatEvent.Done,
                ),
                listOf(ChatEvent.Delta("Debugger found it."), ChatEvent.Done),
            ),
        )
        val engine = AgentChatEngine(remote, FakeWorkspace(), { listOf(debugger) })

        val events = engine.stream(request()).toList()
        val text = events.filterIsInstance<ChatEvent.Delta>().joinToString("") { it.text }

        assertEquals("Debugger found it.", text)
        assertEquals(3, remote.requests.size)
        assertEquals(debuggerModel, remote.requests[1].model)
        assertTrue(remote.requests[1].systemPrompt.contains("Find the root cause"))
        assertTrue(remote.requests[1].systemPrompt.contains("Inspect the crash").not())
        assertEquals("Inspect the crash", remote.requests[1].messages.single().text)
        assertTrue(remote.requests[2].messages.last().text.contains("Null pointer at line 3"))
        val tool = events.filterIsInstance<ChatEvent.Tool>().last().run
        assertEquals("EmberAgent debugger", tool.title)
        assertEquals(ToolRunState.Complete, tool.state)
        val usage = events.filterIsInstance<ChatEvent.Usage>().last().usage
        assertEquals(7, usage.input)
        assertEquals(9, usage.output)
    }

    @Test
    fun `read image requires vision and returns an attached image`() = runTest {
        val workspace = FakeWorkspace()
        val executor = WorkspaceToolExecutor(workspace, { emptyList() }) { _, _ -> AgentToolResult("unused") }
        val call = AgentToolCall(
            name = "read_image",
            args = kotlinx.serialization.json.buildJsonObject {
                put("path", "screen.png")
            },
            raw = "",
        )

        val rejected = executor.execute(call, vision = false)
        assertFalse(rejected.ok)

        val accepted = executor.execute(call, vision = true)
        assertTrue(accepted.ok)
        assertEquals("screen.png", accepted.images.single().path)
        assertEquals("image/png", accepted.images.single().mime)
        assertEquals("AQID", accepted.images.single().data)
    }

    @Test
    fun `parser preserves prose and complete write file arguments`() {
        val parsed = AgentToolParser.parse(
            "Before\n```ember_tool\n{\"name\":\"write_file\",\"args\":{\"path\":\"a.txt\",\"content\":\"one\\ntwo\"}}\n```\nAfter",
        )!!

        assertEquals("write_file", parsed.call.name)
        assertEquals("a.txt", parsed.call.args.string("path"))
        assertEquals("one\ntwo", parsed.call.args.string("content"))
        assertEquals("Before\n\nAfter", parsed.visibleText)
        assertEquals("hello ", AgentToolParser.streamSafePrefix("hello ```emb"))
        assertEquals("visible", AgentToolParser.streamSafePrefix("visible```ember_tool{}"))
    }

    @Test
    fun `markdown fences inside write file content do not close the tool call`() {
        val parsed = AgentToolParser.parse(
            "Before\n```ember_tool\n{\"name\":\"write_file\",\"args\":{\"path\":\"README.md\",\"content\":\"# Doc\\n```kotlin\\nfun x()\\n```\"}}\n```\nAfter",
        )!!

        assertEquals("# Doc\n```kotlin\nfun x()\n```", parsed.call.args.string("content"))
        assertEquals("Before\n\nAfter", parsed.visibleText)
    }

    @Test
    fun `several calls in one reply all run and feed back together`() = runTest {
        val remote = ScriptedEngine(
            listOf(
                listOf(
                    ChatEvent.Delta(
                        "```ember_tool\n{\"name\":\"write_file\",\"args\":{\"path\":\"a.kt\",\"content\":\"a\"}}\n```\n" +
                            "```ember_tool\n{\"name\":\"write_file\",\"args\":{\"path\":\"b.kt\",\"content\":\"b\"}}\n```",
                    ),
                    ChatEvent.Done,
                ),
                listOf(ChatEvent.Delta("Both written."), ChatEvent.Done),
            ),
        )
        val engine = AgentChatEngine(remote, FakeWorkspace(), { emptyList() })

        val events = engine.stream(request()).toList()
        val tools = events.filterIsInstance<ChatEvent.Tool>()

        assertEquals(4, tools.size)
        assertEquals(2, tools.count { it.run.state == ToolRunState.Complete })
        val feedback = remote.requests[1].messages.last().text
        assertEquals(2, Regex("<tool_result").findAll(feedback).count())
        assertTrue(feedback.contains("<tool_result name=\"write_file\" ok=\"true\">"))
    }

    @Test
    fun `identical calls stop the loop instead of running forever`() = runTest {
        val same = listOf(
            ChatEvent.Delta("```ember_tool\n{\"name\":\"list_files\",\"args\":{\"path\":\"\"}}\n```"),
            ChatEvent.Done,
        )
        val remote = ScriptedEngine(List(5) { same })
        val engine = AgentChatEngine(remote, FakeWorkspace(), { emptyList() })

        val events = engine.stream(request()).toList()
        val text = events.filterIsInstance<ChatEvent.Delta>().joinToString("") { it.text }

        assertTrue(text.contains("I stopped because list_files"))
        assertEquals(4, remote.requests.size)
    }

    @Test
    fun `there is no tool step cap`() = runTest {
        val answers = (1..12).map { index ->
            listOf(
                ChatEvent.Delta(
                    "```ember_tool\n{\"name\":\"list_files\",\"args\":{\"path\":\"dir$index\"}}\n```",
                ),
                ChatEvent.Done,
            )
        } + listOf(listOf(ChatEvent.Delta("Done scanning."), ChatEvent.Done))
        val remote = ScriptedEngine(answers)
        val engine = AgentChatEngine(remote, FakeWorkspace(), { emptyList() })

        val events = engine.stream(request()).toList()
        val text = events.filterIsInstance<ChatEvent.Delta>().joinToString("") { it.text }

        assertEquals(13, remote.requests.size)
        assertTrue(text.contains("Done scanning."))
        assertFalse(text.contains("step limit"))
    }

    private fun request(images: List<ChatImage> = emptyList()) = ChatRequest(
        model = model,
        messages = listOf(ChatMessage("u1", Role.User, "Inspect the project")),
        images = images,
    )

    private class ScriptedEngine(answers: List<List<ChatEvent>>) : ChatEngine {
        private val answers = answers.toList()
        val requests = mutableListOf<ChatRequest>()

        override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
            requests += request
            val answer = answers[(requests.size - 1).coerceAtMost(answers.lastIndex)]
            answer.forEach { emit(it) }
        }
    }

    private class FakeWorkspace : WorkspaceRepository {
        private val flow = MutableStateFlow(
            WorkspaceState(
                treeUri = "content://demo",
                name = "demo",
                files = listOf(WorkspaceFile("Main.kt", 10), WorkspaceFile("screen.png", 3)),
            ),
        )
        override val state: StateFlow<WorkspaceState> = flow

        override suspend fun open(treeUri: String) = Unit
        override suspend fun close() = Unit
        override suspend fun refresh() = Unit
        override suspend fun read(path: String): String? = if (path == "Main.kt") "fun main() {}" else null
        override suspend fun write(path: String, text: String): Boolean = true
        override suspend fun delete(path: String): Boolean = true
        override suspend fun readBytes(path: String): ByteArray? =
            if (path == "screen.png") byteArrayOf(1, 2, 3) else null
    }
}

package dev.embersmith.app.ui.chat

import dev.embersmith.app.data.chat.ChatEngine
import dev.embersmith.app.data.chat.ChatSession
import dev.embersmith.app.data.chat.SessionStore
import dev.embersmith.app.data.chat.SessionSummary
import dev.embersmith.app.data.chat.titleFor
import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ChatEvent
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.MessageState
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.model.TokenUsage
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.settings.ProviderState
import dev.embersmith.app.data.settings.SettingsRepository
import dev.embersmith.app.data.settings.SettingsState
import dev.embersmith.app.data.workspace.FileDiff
import dev.embersmith.app.data.workspace.UnifiedDiff
import dev.embersmith.app.data.workspace.WorkspaceFile
import dev.embersmith.app.data.workspace.WorkspaceRepository
import dev.embersmith.app.data.workspace.WorkspaceState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    private val model = ModelCatalog.defaultFor(ProviderId.Gemini)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `send streams a reply and completes the turn`() = runTest {
        val vm = viewModel(engine = events(ChatEvent.Delta("Hel"), ChatEvent.Delta("lo"), ChatEvent.Done))

        vm.onInputChange("hi")
        vm.send()

        val state = vm.state.value
        assertEquals(2, state.messages.size)
        assertEquals(Role.User, state.messages[0].role)
        assertEquals("hi", state.messages[0].text)
        assertEquals("Hello", state.messages[1].text)
        assertEquals(MessageState.Complete, state.messages[1].state)
        assertFalse(state.streaming)
        assertEquals("", state.input)
        assertEquals("hi", state.title)
    }

    @Test
    fun `usage from the stream is kept on the reply`() = runTest {
        val vm = viewModel(
            engine = events(
                ChatEvent.Delta("ok"),
                ChatEvent.Usage(TokenUsage(input = 12, output = 34)),
                ChatEvent.Done,
            ),
        )

        vm.onInputChange("hi")
        vm.send()

        val reply = vm.state.value.messages.last()
        assertEquals(12, reply.tokensIn ?: -1)
        assertEquals(34, reply.tokensOut ?: -1)
    }

    @Test
    fun `empty reply becomes a failed turn`() = runTest {
        val vm = viewModel(engine = events(ChatEvent.Done))

        vm.onInputChange("hi")
        vm.send()

        val assistant = vm.state.value.messages.last()
        assertEquals(MessageState.Failed, assistant.state)
        assertEquals("The model returned nothing", assistant.error)
    }

    @Test
    fun `failed event shows the provider message and retry delay`() = runTest {
        val vm = viewModel(
            engine = events(
                ChatEvent.Failed(
                    "Rate limit reached",
                    kind = ProviderErrorKind.RateLimit,
                    retryAfterMs = 30_000,
                ),
            ),
        )

        vm.onInputChange("hi")
        vm.send()

        val assistant = vm.state.value.messages.last()
        assertEquals(MessageState.Failed, assistant.state)
        assertEquals("Rate limit reached", assistant.error)
        assertEquals(ProviderErrorKind.RateLimit, assistant.errorKind)
        assertNotNull(assistant.retryAfterAt)
        assertTrue(assistant.retryAfterAt!! > System.currentTimeMillis())
        assertFalse(vm.state.value.streaming)
    }

    @Test
    fun `a retired model offers the next one and uses it on retry`() = runTest {
        var attempt = 0
        val engine = object : ChatEngine {
            override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
                attempt += 1
                if (attempt == 1) {
                    emit(
                        ChatEvent.Failed(
                            "That model is no longer available",
                            kind = ProviderErrorKind.NotFound,
                        ),
                    )
                } else {
                    emit(ChatEvent.Delta("ok"))
                    emit(ChatEvent.Done)
                }
            }
        }
        val vm = viewModel(engine = engine)

        vm.onInputChange("hi")
        vm.send()

        val fallback = vm.state.value.fallbackModel
        assertNotNull(fallback)
        assertTrue(fallback!!.id != model.id)

        vm.useFallbackModel()

        assertEquals(fallback, vm.state.value.model)
        assertEquals("ok", vm.state.value.messages.last().text)
        assertEquals(MessageState.Complete, vm.state.value.messages.last().state)
    }

    @Test
    fun `stop keeps the partial reply`() = runTest {
        val engine = object : ChatEngine {
            override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
                emit(ChatEvent.Delta("partial"))
                awaitCancellation()
            }
        }
        val vm = viewModel(engine = engine)

        vm.onInputChange("hi")
        vm.send()
        assertEquals("partial", vm.state.value.messages.last().text)

        vm.stop()

        val assistant = vm.state.value.messages.last()
        assertEquals("partial", assistant.text)
        assertEquals(MessageState.Complete, assistant.state)
        assertFalse(vm.state.value.streaming)
    }

    @Test
    fun `stop before the first token removes the empty reply`() = runTest {
        val engine = object : ChatEngine {
            override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
                awaitCancellation()
            }
        }
        val vm = viewModel(engine = engine)

        vm.onInputChange("hi")
        vm.send()
        vm.stop()

        assertEquals(1, vm.state.value.messages.size)
        assertEquals(Role.User, vm.state.value.messages[0].role)
        assertFalse(vm.state.value.streaming)
    }

    @Test
    fun `retry replaces the failed turn`() = runTest {
        var attempt = 0
        val engine = object : ChatEngine {
            override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
                attempt += 1
                if (attempt == 1) {
                    emit(ChatEvent.Failed("No connection"))
                } else {
                    emit(ChatEvent.Delta("ok"))
                    emit(ChatEvent.Done)
                }
            }
        }
        val vm = viewModel(engine = engine)

        vm.onInputChange("hi")
        vm.send()
        assertEquals(MessageState.Failed, vm.state.value.messages.last().state)

        vm.retry()

        val messages = vm.state.value.messages
        assertEquals(2, messages.size)
        assertEquals("ok", messages.last().text)
        assertEquals(MessageState.Complete, messages.last().state)
    }

    @Test
    fun `regenerate replaces the last reply and asks again`() = runTest {
        var attempt = 0
        val engine = object : ChatEngine {
            override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
                attempt += 1
                emit(ChatEvent.Delta(if (attempt == 1) "first" else "second"))
                emit(ChatEvent.Done)
            }
        }
        val vm = viewModel(engine = engine)

        vm.onInputChange("hi")
        vm.send()
        assertEquals("first", vm.state.value.messages.last().text)

        vm.regenerate()

        val messages = vm.state.value.messages
        assertEquals(2, messages.size)
        assertEquals(Role.User, messages[0].role)
        assertEquals("second", messages[1].text)
        assertEquals(MessageState.Complete, messages[1].state)
        assertEquals(2, attempt)
    }

    @Test
    fun `refresh all asks each configured provider once`() = runTest {
        val settings = FakeSettings(defaultModel = model)
        val vm = ChatViewModel(settings, events(ChatEvent.Done), FakeSessions())

        vm.refreshAllModels()

        assertEquals(listOf(ProviderId.Gemini), settings.refreshed)
    }

    @Test
    fun `restores the newest saved session and titles it from the first ask`() = runTest {
        val old = ChatSession(
            id = "old",
            messages = listOf(
                ChatMessage("1", Role.User, "Fix the gradle build\nwith details", createdAt = 1L),
                ChatMessage("2", Role.Assistant, "Done", modelLabel = "gemini-4-hydrogen", createdAt = 2L),
            ),
            createdAt = 1L,
            updatedAt = 2L,
        )
        val store = FakeSessions(listOf(old))
        val vm = viewModel(engine = events(ChatEvent.Done), sessions = store)

        assertEquals(2, vm.state.value.messages.size)
        assertEquals("Fix the gradle build", vm.state.value.title)
        assertEquals("old", vm.state.value.sessionId)
    }

    @Test
    fun `a send is ignored until the session restore finishes`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val saved = ChatSession(
            id = "saved",
            messages = listOf(
                ChatMessage("old-1", Role.User, "earlier question", createdAt = 1L),
                ChatMessage("old-2", Role.Assistant, "earlier answer", createdAt = 2L),
            ),
            createdAt = 1L,
            updatedAt = 2L,
        )
        val store = object : FakeSessions(listOf(saved)) {
            override suspend fun load(id: String): ChatSession? {
                gate.await()
                return super.load(id)
            }
        }
        val vm = viewModel(engine = events(ChatEvent.Delta("ok"), ChatEvent.Done), sessions = store)

        vm.onInputChange("new question")
        vm.send()
        assertEquals(0, vm.state.value.messages.size)

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, vm.state.value.messages.size)
        assertEquals("earlier question", vm.state.value.messages[0].text)
        assertFalse(vm.state.value.restoring)

        vm.send()
        assertEquals(4, vm.state.value.messages.size)
        assertEquals("new question", vm.state.value.messages[2].text)
        assertEquals("ok", vm.state.value.messages[3].text)
    }

    @Test
    fun `new session clears the screen but keeps saved sessions`() = runTest {
        val store = FakeSessions()
        val vm = viewModel(engine = events(ChatEvent.Delta("hi"), ChatEvent.Done), sessions = store)

        vm.onInputChange("hello")
        vm.send()
        assertTrue(store.saved.isNotEmpty())

        vm.newSession()

        assertTrue(vm.state.value.messages.isEmpty())
        assertTrue(store.saved.isNotEmpty())
        assertEquals("New session", vm.state.value.title)
        assertNull(vm.state.value.sessionId)
    }

    @Test
    fun `renaming and deleting a session update the drawer`() = runTest {
        val store = FakeSessions()
        val vm = viewModel(engine = events(ChatEvent.Delta("hi"), ChatEvent.Done), sessions = store)
        vm.onInputChange("hello")
        vm.send()
        val id = vm.state.value.sessionId!!

        vm.renameSession(id, "Build fix")
        assertEquals("Build fix", vm.state.value.customTitle)
        assertEquals("Build fix", vm.state.value.sessions.single().title)

        vm.deleteSession(id)
        assertTrue(vm.state.value.messages.isEmpty())
        assertTrue(vm.state.value.sessions.isEmpty())
    }

    @Test
    fun `export produces markdown with both turns`() = runTest {
        val store = FakeSessions()
        val vm = viewModel(engine = events(ChatEvent.Delta("hi"), ChatEvent.Done), sessions = store)
        vm.onInputChange("question")
        vm.send()

        vm.exportActiveSession()

        val text = vm.state.value.exportText.orEmpty()
        assertTrue(text.contains("# question"))
        assertTrue(text.contains("**You**"))
        assertTrue(text.contains("**Embersmith**"))
        assertTrue(text.contains("hi"))
    }

    @Test
    fun `attached workspace files are sent as context`() = runTest {
        val workspace = FakeWorkspace(
            contents = mapOf("app/Main.kt" to "fun main() = println(\"hi\")"),
        )
        var prompt = ""
        val engine = object : ChatEngine {
            override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
                prompt = request.systemPrompt
                emit(ChatEvent.Delta("ok"))
                emit(ChatEvent.Done)
            }
        }
        val vm = viewModel(engine = engine, workspace = workspace)
        advanceUntilIdle()

        vm.toggleAttachment("app/Main.kt")
        vm.onInputChange("review this")
        vm.send()

        assertTrue(prompt.contains("app/Main.kt"))
        assertTrue(prompt.contains("fun main()"))
    }

    @Test
    fun `an approved diff is written and can be undone`() = runTest {
        val workspace = FakeWorkspace(contents = mapOf("notes.txt" to "one\ntwo\nthree\n"))
        val vm = viewModel(engine = events(ChatEvent.Done), workspace = workspace)
        advanceUntilIdle()

        val diff = UnifiedDiff.parse(
            """
            --- a/notes.txt
            +++ b/notes.txt
            @@ -1,3 +1,3 @@
             one
            -two
            +TWO
             three
            """.trimIndent(),
        ).single()

        vm.decideHunk("m1", "notes.txt", 0, true)
        vm.applyDiff("m1", diff)
        advanceUntilIdle()

        assertEquals("one\nTWO\nthree\n", workspace.files["notes.txt"])
        assertNotNull(vm.state.value.appliedFor("m1", "notes.txt"))

        vm.undoDiff("m1", "notes.txt")
        advanceUntilIdle()

        assertEquals("one\ntwo\nthree\n", workspace.files["notes.txt"])
        assertNull(vm.state.value.appliedFor("m1", "notes.txt"))
    }

    @Test
    fun `a new file diff cannot overwrite an existing file`() = runTest {
        val workspace = FakeWorkspace(contents = mapOf("notes.txt" to "keep me\n"))
        val vm = viewModel(engine = events(ChatEvent.Done), workspace = workspace)
        advanceUntilIdle()

        val diff = UnifiedDiff.parse(
            """
            --- /dev/null
            +++ b/notes.txt
            @@ -0,0 +1 @@
            +replacement
            """.trimIndent(),
        ).single()
        vm.decideHunk("m1", "notes.txt", 0, true)
        vm.applyDiff("m1", diff)
        advanceUntilIdle()

        assertEquals("keep me\n", workspace.files["notes.txt"])
        assertTrue(vm.state.value.diffError.orEmpty().contains("already exists"))
        assertNull(vm.state.value.appliedFor("m1", "notes.txt"))
    }

    @Test
    fun `deleting the active session cancels its stream`() = runTest {
        var cancelled = false
        val engine = object : ChatEngine {
            override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
                try {
                    emit(ChatEvent.Delta("partial"))
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            }
        }
        val vm = viewModel(engine = engine)
        vm.onInputChange("hi")
        vm.send()
        val id = vm.state.value.sessionId!!

        vm.deleteSession(id)
        advanceUntilIdle()

        assertTrue(cancelled)
        assertFalse(vm.state.value.streaming)
        assertTrue(vm.state.value.messages.isEmpty())
    }

    @Test
    fun `a rejected hunk keeps its original lines while the accepted one lands`() = runTest {
        val workspace = FakeWorkspace(contents = mapOf("notes.txt" to "alpha\nbeta\ngamma\ndelta\n"))
        val vm = viewModel(engine = events(ChatEvent.Done), workspace = workspace)
        advanceUntilIdle()

        val diff = UnifiedDiff.parse(
            """
            --- a/notes.txt
            +++ b/notes.txt
            @@ -1,2 +1,2 @@
             alpha
            -beta
            +BETA
            @@ -3,2 +3,2 @@
             gamma
            -delta
            +DELTA
            """.trimIndent(),
        ).single()

        vm.decideHunk("m2", "notes.txt", 0, true)
        vm.decideHunk("m2", "notes.txt", 1, false)
        vm.applyDiff("m2", diff)
        advanceUntilIdle()

        assertEquals("alpha\nBETA\ngamma\ndelta\n", workspace.files["notes.txt"])
    }

    private fun events(vararg events: ChatEvent) = object : ChatEngine {
        override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
            events.forEach { emit(it) }
        }
    }

    private fun viewModel(
        engine: ChatEngine,
        sessions: SessionStore = FakeSessions(),
        workspace: WorkspaceRepository? = null,
    ) = ChatViewModel(FakeSettings(defaultModel = model), engine, sessions, workspace)

    private open class FakeSessions(initial: List<ChatSession> = emptyList()) : SessionStore {
        val map = LinkedHashMap<String, ChatSession>().apply {
            initial.forEach { put(it.id, it) }
        }

        val saved: List<ChatSession> get() = map.values.toList()

        override suspend fun list(): List<SessionSummary> = map.values
            .sortedByDescending { it.updatedAt }
            .map {
                SessionSummary(
                    id = it.id,
                    title = it.title,
                    updatedAt = it.updatedAt,
                    messageCount = it.messages.size,
                    preview = it.messages.lastOrNull()?.text.orEmpty(),
                )
            }

        override suspend fun load(id: String): ChatSession? = map[id]

        override suspend fun save(session: ChatSession) {
            map[session.id] = session
        }

        override suspend fun delete(id: String) {
            map.remove(id)
        }

        override suspend fun rename(id: String, title: String): ChatSession? {
            val session = map[id] ?: return null
            val renamed = session.copy(customTitle = title, updatedAt = System.currentTimeMillis())
            map[id] = renamed
            return renamed
        }

        override suspend fun exportMarkdown(id: String): String? {
            val session = map[id] ?: return null
            return "# ${session.title}\n\n" + session.messages.joinToString("\n\n") {
                "**${if (it.role == Role.User) "You" else "Embersmith"}**\n${it.text}"
            }
        }
    }

    private class FakeWorkspace(
        initial: WorkspaceState = WorkspaceState(
            treeUri = "content://demo",
            name = "demo",
            files = listOf(WorkspaceFile("app/Main.kt")),
        ),
        contents: Map<String, String> = emptyMap(),
    ) : WorkspaceRepository {

        val files: MutableMap<String, String> = contents.toMutableMap()

        private val flow = MutableStateFlow(
            initial.copy(
                files = (initial.files + contents.keys.map { WorkspaceFile(it) }).distinctBy { it.path },
            ),
        )
        override val state: StateFlow<WorkspaceState> = flow

        override suspend fun open(treeUri: String) {
            flow.value = flow.value.copy(treeUri = treeUri, name = "demo")
        }

        override suspend fun close() {
            flow.value = WorkspaceState()
        }

        override suspend fun refresh() = Unit

        override suspend fun read(path: String): String? = files[path]

        override suspend fun write(path: String, text: String): Boolean {
            files[path] = text
            return true
        }

        override suspend fun delete(path: String): Boolean {
            files.remove(path)
            return true
        }
    }

    private class FakeSettings(defaultModel: ModelRef?) : SettingsRepository {
        override val state: StateFlow<SettingsState> = MutableStateFlow(
            SettingsState(
                providers = ProviderId.entries.map {
                    ProviderState(
                        provider = it,
                        configured = it == defaultModel?.provider,
                        model = defaultModel?.takeIf { m -> m.provider == it } ?: ModelCatalog.defaultFor(it),
                    )
                },
                defaultModel = defaultModel,
            ),
        )

        val refreshed = mutableListOf<ProviderId>()

        override suspend fun saveCredential(provider: ProviderId, key: String, accountId: String?) = Unit
        override suspend fun removeCredential(provider: ProviderId) = Unit
        override suspend fun setDefaultModel(model: ModelRef) = Unit
        override suspend fun credential(provider: ProviderId): StoredCredential? = null
        override suspend fun refreshModels(provider: ProviderId): Int {
            refreshed += provider
            return 1
        }
    }
}

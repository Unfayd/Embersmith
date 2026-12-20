package dev.embersmith.app.data.agent

import dev.embersmith.app.data.workspace.WorkspaceFile
import dev.embersmith.app.data.workspace.WorkspaceRepository
import dev.embersmith.app.data.workspace.WorkspaceState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchToolsTest {

    private val files = mapOf(
        "Main.kt" to "fun main() {\n    println(Worker().run())\n}\n",
        "src/Worker.kt" to "class Worker {\n    fun run(): Int = 42\n}\n",
        "src/util/Note.kt" to "// Worker helper\nclass Note\n",
        "docs/readme.md" to "# Docs\nNo symbols here.\n",
    )

    private val workspace = MemoryWorkspace(files)

    private fun executor() = WorkspaceToolExecutor(workspace, { emptyList() }) { _, _ ->
        AgentToolResult("unused")
    }

    @Test
    fun `list_files is recursive on request and keeps directories first`() = runTest {
        val executor = executor()

        val flat = executor.execute(call("list_files"), vision = false)
        assertTrue(flat.text.contains("file Main.kt"))
        assertFalse(flat.text.contains("src/Worker.kt"))

        val recursive = executor.execute(
            call("list_files", buildJsonObject {
                put("path", "src")
                put("recursive", true)
            }),
            vision = false,
        )
        assertTrue(recursive.text.contains("src/Worker.kt"))
        assertTrue(recursive.text.contains("src/util/Note.kt"))
        assertFalse(recursive.text.contains("Main.kt"))
    }

    @Test
    fun `list_files rejects paths outside the workspace`() = runTest {
        val result = executor().execute(
            call("list_files", buildJsonObject { put("path", "../secret"); put("recursive", true) }),
            vision = false,
        )

        assertFalse(result.ok)
    }

    @Test
    fun `read_files reads several files in one step with labels`() = runTest {
        val result = executor().execute(
            call("read_files", buildJsonObject {
                put("paths", JsonArray(listOf(JsonPrimitive("Main.kt"), JsonPrimitive("src/Worker.kt"))))
            }),
            vision = false,
        )

        assertTrue(result.ok)
        assertTrue(result.text.contains("<file path=\"Main.kt\">"))
        assertTrue(result.text.contains("println(Worker().run())"))
        assertTrue(result.text.contains("<file path=\"src/Worker.kt\">"))
        assertTrue(result.text.contains("fun run(): Int = 42"))
    }

    @Test
    fun `read_files accepts a comma separated string and reports per-file errors`() = runTest {
        val result = executor().execute(
            call("read_files", buildJsonObject {
                put("paths", "Main.kt, missing.kt, ../escape.kt")
            }),
            vision = false,
        )

        assertTrue(result.ok)
        assertTrue(result.text.contains("path=\"missing.kt\" error="))
        assertTrue(result.text.contains("path=\"../escape.kt\" error="))
        assertTrue(result.text.contains("println"))
    }

    @Test
    fun `read_files caps the batch and rejects an empty list`() = runTest {
        val executor = executor()
        val empty = executor.execute(call("read_files"), vision = false)
        assertFalse(empty.ok)

        val many = buildJsonObject {
            put("paths", JsonArray((1..33).map { JsonPrimitive("f$it.kt") }))
        }
        val rejected = executor.execute(call("read_files", many), vision = false)
        assertFalse(rejected.ok)
        assertTrue(rejected.text.contains("at most 32"))
    }

    @Test
    fun `search_files finds matches across the tree with path and include filters`() = runTest {
        val executor = executor()

        val found = executor.execute(
            call("search_files", buildJsonObject { put("query", "worker") }),
            vision = false,
        )
        assertTrue(found.ok)
        assertTrue(found.text.contains("Main.kt:2:"))
        assertTrue(found.text.contains("src/Worker.kt:1:"))
        assertTrue(found.text.contains("src/util/Note.kt:1:"))
        assertFalse(found.text.contains("docs/readme.md"))

        val scoped = executor.execute(
            call("search_files", buildJsonObject {
                put("query", "worker")
                put("path", "src")
                put("include", "*.kt")
            }),
            vision = false,
        )
        assertTrue(scoped.text.contains("src/Worker.kt"))
        assertFalse(scoped.text.contains("Main.kt"))
    }

    @Test
    fun `search_files reports no matches and validates input`() = runTest {
        val executor = executor()
        val none = executor.execute(
            call("search_files", buildJsonObject { put("query", "zebra") }),
            vision = false,
        )
        assertTrue(none.ok)
        assertTrue(none.text.startsWith("No matches"))

        val blank = executor.execute(call("search_files"), vision = false)
        assertFalse(blank.ok)
    }

    @Test
    fun `create and append file tools`() = runTest {
        val executor = executor()

        val created = executor.execute(
            call("create_file", buildJsonObject { put("path", "notes.py") }),
            vision = false,
        )
        assertTrue(created.ok)
        assertTrue(created.text.contains("Created notes.py"))

        val missing = executor.execute(
            call("append_file", buildJsonObject {
                put("path", "notes.py")
                put("content", "print(1)")
            }),
            vision = false,
        )
        assertFalse(missing.ok)
        assertTrue(missing.text.contains("write_file"))

        val appended = executor.execute(
            call("append_file", buildJsonObject {
                put("path", "Main.kt")
                put("content", "// more\n")
            }),
            vision = false,
        )
        assertTrue(appended.ok)
        assertTrue(appended.text.contains("Appended"))
    }

    @Test
    fun `titles describe batch calls`() {
        assertEquals(
            "Read 2 files",
            AgentToolParser.title(AgentToolCall("read_files", buildJsonObject { put("paths", "a.kt, b.kt") }, "")),
        )
        assertEquals(
            "Search worker",
            AgentToolParser.title(AgentToolCall("search_files", buildJsonObject { put("query", "worker") }, "")),
        )
    }

    private fun call(name: String, args: kotlinx.serialization.json.JsonObject = buildJsonObject {}): AgentToolCall =
        AgentToolCall(name, args, "")

    private class MemoryWorkspace(private val contents: Map<String, String>) : WorkspaceRepository {
        private val flow = MutableStateFlow(
            WorkspaceState(
                treeUri = "content://demo",
                name = "demo",
                files = contents.map { (path, text) -> WorkspaceFile(path, text.length.toLong(), false) },
            ),
        )
        override val state: StateFlow<WorkspaceState> = flow
        override suspend fun open(treeUri: String) = Unit
        override suspend fun close() = Unit
        override suspend fun refresh() = Unit
        override suspend fun read(path: String): String? = contents[path]
        override suspend fun write(path: String, text: String): Boolean = true
        override suspend fun delete(path: String): Boolean = true
        override suspend fun readBytes(path: String): ByteArray? = contents[path]?.toByteArray()
    }
}

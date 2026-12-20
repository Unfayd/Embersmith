package dev.embersmith.app.data.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceTypesTest {

    @Test
    fun `maps common source types`() {
        assertEquals("text/x-python", WorkspaceTypes.mimeFor("script.py"))
        assertEquals("text/html", WorkspaceTypes.mimeFor("index.html"))
        assertEquals("application/json", WorkspaceTypes.mimeFor("data.JSON"))
        assertEquals("text/x-kotlin", WorkspaceTypes.mimeFor("Main.kt"))
        assertEquals("image/png", WorkspaceTypes.mimeFor("screen.png"))
    }

    @Test
    fun `unknown extensions are plain text so any file can be created`() {
        assertEquals("text/plain", WorkspaceTypes.mimeFor("notes.weird"))
        assertEquals("text/plain", WorkspaceTypes.mimeFor("LICENSE"))
    }

    @Test
    fun `every common type round-trips through mimeFor`() {
        WorkspaceTypes.COMMON_TYPES.forEach { type ->
            assertEquals(type.displayName, type.mime, WorkspaceTypes.mimeFor("file.${type.extension}"))
            assertEquals(type, WorkspaceTypes.typeFor(type.extension))
        }
    }

    @Test
    fun `pathWithExtension keeps an explicit extension`() {
        assertEquals("notes.py", WorkspaceTypes.pathWithExtension("notes", "py"))
        assertEquals("notes.md", WorkspaceTypes.pathWithExtension("notes.md", "py"))
        assertEquals("src/util/helper.js", WorkspaceTypes.pathWithExtension("src/util/helper", "js"))
        assertEquals("README", WorkspaceTypes.pathWithExtension("README", ""))
    }

    @Test
    fun `typeFor accepts a leading dot and is case insensitive`() {
        assertEquals(WorkspaceTypes.typeFor("kt"), WorkspaceTypes.typeFor(".KT"))
        assertNull(WorkspaceTypes.typeFor("nope"))
    }
}

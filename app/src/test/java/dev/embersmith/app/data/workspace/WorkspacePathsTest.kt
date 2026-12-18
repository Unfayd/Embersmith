package dev.embersmith.app.data.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspacePathsTest {

    @Test
    fun `tool paths must stay relative and inside the working directory`() {
        assertTrue(SafWorkspaceRepository.safeRelativePath("app/Main.kt"))
        assertTrue(SafWorkspaceRepository.safeRelativePath("notes.txt"))
        assertFalse(SafWorkspaceRepository.safeRelativePath("../secrets.txt"))
        assertFalse(SafWorkspaceRepository.safeRelativePath("app/../secrets.txt"))
        assertFalse(SafWorkspaceRepository.safeRelativePath("/etc/passwd"))
        assertFalse(SafWorkspaceRepository.safeRelativePath(""))
        assertFalse(SafWorkspaceRepository.safeRelativePath("app//Main.kt"))
    }

    @Test
    fun `image detection and mime types cover supported formats`() {
        assertTrue(SafWorkspaceRepository.isImagePath("screen.PNG"))
        assertTrue(SafWorkspaceRepository.isImagePath("photo.jpg"))
        assertTrue(SafWorkspaceRepository.isImagePath("cover.webp"))
        assertFalse(SafWorkspaceRepository.isImagePath("animation.gif"))
        assertFalse(SafWorkspaceRepository.isImagePath("Main.kt"))
        assertEquals("image/png", SafWorkspaceRepository.mimeForImage("screen.png"))
        assertEquals("image/jpeg", SafWorkspaceRepository.mimeForImage("photo.jpeg"))
        assertEquals("image/webp", SafWorkspaceRepository.mimeForImage("cover.webp"))
    }
}

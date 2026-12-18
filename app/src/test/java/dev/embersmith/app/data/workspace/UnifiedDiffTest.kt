package dev.embersmith.app.data.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedDiffTest {

    private val sample = """
        --- a/app/Main.kt
        +++ b/app/Main.kt
        @@ -1,3 +1,3 @@
         fun main() {
        -    println("hi")
        +    println("hello")
         }
    """.trimIndent()

    @Test
    fun `parses git paths and one hunk`() {
        val file = UnifiedDiff.parse(sample).single()

        assertEquals("app/Main.kt", file.path)
        assertEquals(1, file.hunks.size)
        assertEquals(1, file.hunks[0].additions)
        assertEquals(1, file.hunks[0].removals)
        assertEquals(1, file.hunks[0].oldStart)
        assertEquals(3, file.hunks[0].oldCount)
        assertFalse(file.isNew)
    }

    @Test
    fun `applies only approved hunks`() {
        val file = UnifiedDiff.parse(sample).single()
        val result = UnifiedDiff.apply("fun main() {\n    println(\"hi\")\n}\n", file, setOf(0))

        assertEquals(
            "fun main() {\n    println(\"hello\")\n}\n",
            (result as PatchResult.Applied).content,
        )

        val rejected = UnifiedDiff.apply("fun main() {\n    println(\"hi\")\n}\n", file, emptySet())
        assertEquals(
            "fun main() {\n    println(\"hi\")\n}\n",
            (rejected as PatchResult.Applied).content,
        )
    }

    @Test
    fun `a stale hunk fails instead of guessing`() {
        val file = UnifiedDiff.parse(sample).single()
        val result = UnifiedDiff.apply("fun main() {\n    println(\"changed\")\n}\n", file, setOf(0))
        assertTrue(result is PatchResult.Failed)
    }

    @Test
    fun `a new file is built from additions and ends with a newline`() {
        val diff = """
            --- /dev/null
            +++ b/app/New.kt
            @@ -0,0 +1,2 @@
            +package app
            +
        """.trimIndent()
        val file = UnifiedDiff.parse(diff).single()

        assertTrue(file.isNew)
        val result = UnifiedDiff.apply("", file, setOf(0)) as PatchResult.Applied
        assertEquals("package app\n\n", result.content)
    }

    @Test
    fun `a deleted file is recognised`() {
        val diff = """
            --- a/Old.kt
            +++ /dev/null
            @@ -1,1 +0,0 @@
            -package app
        """.trimIndent()
        val file = UnifiedDiff.parse(diff).single()

        assertTrue(file.isDelete)
        assertEquals("Old.kt", file.path)
        assertNull(file.newPath)
    }

    @Test
    fun `two files in one reply are separate`() {
        val text = """
            --- a/One.kt
            +++ b/One.kt
            @@ -1,1 +1,1 @@
            -one
            +ONE
            --- a/Two.kt
            +++ b/Two.kt
            @@ -1,1 +1,1 @@
            -two
            +TWO
        """.trimIndent()
        val files = UnifiedDiff.parse(text)

        assertEquals(listOf("One.kt", "Two.kt"), files.map { it.path })
    }

    @Test
    fun `a diff without headers produces no file`() {
        val text = """
            @@ -1,1 +1,1 @@
            -one
            +ONE
        """.trimIndent()
        assertTrue(UnifiedDiff.parse(text).isEmpty())
    }
}

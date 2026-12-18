package dev.embersmith.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A font file with the wrong bytes still packages fine, then crashes the first text draw with
 * `Resources$NotFoundException: Font resource ID ... could not be retrieved`. Check the sfnt
 * magic here instead of finding out on a phone.
 */
class FontResourcesTest {

    @Test
    fun `every bundled font is a real TrueType or OpenType file`() {
        val fonts = File("src/main/res/font")
            .listFiles { file -> file.extension == "ttf" }
            .orEmpty()
            .sortedBy { it.name }

        assertEquals(
            listOf(
                "inter_medium.ttf",
                "inter_regular.ttf",
                "inter_semibold.ttf",
                "jetbrains_mono_medium.ttf",
                "jetbrains_mono_regular.ttf",
            ),
            fonts.map { it.name },
        )

        fonts.forEach { font ->
            val magic = font.inputStream().use { it.readNBytes(4) }
            val sfnt = magic.contentEquals(byteArrayOf(0, 1, 0, 0)) ||
                magic.contentEquals("true".toByteArray()) ||
                magic.contentEquals("OTTO".toByteArray())
            assertTrue("${font.name} is not a TrueType/OpenType font", sfnt)
        }
    }
}

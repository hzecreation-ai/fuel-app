package app.fuel.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 114 : icône définitive (fleur citron, anneau encre, cœur ambre de `docs/design/store-icone.svg`).
 * Garde-fous : plus de trace de l'icône provisoire (bleu `#00658E`), couleurs de l'icône prises dans la palette J,
 * icône monochrome déclarée, version debug distinguable.
 */
class LauncherIconGuardTest {
    private val src = listOf(File("src"), File("app/src")).first { File(it, "main/res").isDirectory }
    private val mainRes = File(src, "main/res")

    private fun colors(res: File): Map<String, String> = Regex("""<color name="(\w+)">#([0-9A-Fa-f]{8})</color>""")
        .findAll(File(res, "values/colors_launcher.xml").readText())
        .associate { it.groupValues[1] to it.groupValues[2].uppercase() }

    @Test
    fun `no resource keeps the colors of the temporary icon`() {
        val old = listOf("00658E", "00344C")
        val found = src.walkTopDown()
            .filter { it.isFile && it.extension == "xml" && it.invariantSeparatorsPath.contains("/res/") }
            .filter { file -> old.any { file.readText().contains(it, ignoreCase = true) } }
            .map { it.name }
            .toList()
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun `launcher colors come from the dark J palette`() {
        assertEquals(
            mapOf(
                "launcher_background" to "FF0A0C0F",
                "launcher_flower" to "FFC8F03C",
                "launcher_heart" to "FFFFB870"
            ),
            colors(mainRes)
        )
    }

    @Test
    fun `adaptive icon declares background, foreground and monochrome layers`() {
        val icon = File(mainRes, "mipmap-anydpi/ic_launcher.xml").readText()
        listOf("ic_launcher_background", "ic_launcher_foreground", "ic_launcher_monochrome").forEach {
            assertTrue(it, icon.contains("@drawable/$it"))
        }
        val foreground = File(mainRes, "drawable/ic_launcher_foreground.xml").readText()
        assertTrue(foreground.contains("@color/launcher_flower") && foreground.contains("@color/launcher_heart"))
    }

    @Test
    fun `the flower fits the 66 dp safe zone of the 108 dp layer`() {
        // Le tracé de référence a un rayon de 50 (−50…+50) ; la zone sûre est un cercle de 33 dp de rayon.
        val scale = Regex("""android:scaleX="([0-9.]+)"""")
            .find(File(mainRes, "drawable/ic_launcher_foreground.xml").readText())!!.groupValues[1].toDouble()
        assertTrue("rayon ${50 * scale} dp", 50 * scale <= 33.0)
    }

    @Test
    fun `debug build uses another background color from the J palette`() {
        val debug = colors(File(src, "debug/res"))["launcher_background"]
        assertEquals("FF3A2410", debug)
        assertNotEquals(colors(mainRes)["launcher_background"], debug)
    }
}

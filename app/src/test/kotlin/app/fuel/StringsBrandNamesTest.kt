package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Décision du porteur du 10/12/2026 (ticket 085-d1, ADR 014 § 4) : « Ironman » et « 70.3 » (marques déposées) ne
 * s'affichent nulle part dans l'appli. Aucun fichier `strings*.xml` (toutes langues) ne les contient, casse ignorée.
 */
class StringsBrandNamesTest {
    private val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    private val brands = listOf(Regex("ironman", RegexOption.IGNORE_CASE), Regex("""70[.,]3"""))

    @Test
    fun `no strings file contains a brand name`() {
        val files = res.walkTopDown().filter {
            it.isFile && it.name.startsWith("strings") && it.extension == "xml"
        }.toList()
        assertTrue("fichiers de textes trouvés", files.size > 10)
        val found = files.flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> brands.any { it.containsMatchIn(line) } }
                .map { (index, line) -> "${file.name}:${index + 1}: ${line.trim()}" }
        }
        assertEquals("noms de marque dans les textes", emptyList<String>(), found)
    }

    @Test
    fun `the check itself catches a brand name`() {
        assertTrue(brands.any { it.containsMatchIn("Format IRONMAN") })
        assertTrue(brands.any { it.containsMatchIn("Un 70.3") })
    }
}

package app.fuel.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 020 (ENF-10, mode sombre complet) : aucune couleur codée en dur dans les écrans. Toutes les couleurs passent
 * par le thème (`FuelTheme`, `FuelPalette`), qui suit le mode clair ou sombre ; une couleur en dur resterait la même
 * dans les deux modes (texte sombre sur fond sombre, ou l'inverse). Les ressources (`res/`) sont vérifiées aussi :
 * pas de couleur claire forcée dans une mise en page XML.
 *
 * Exceptions connues, toutes sur l'écran Séance en cours, **toujours sombre** (fond noir) quel que soit le thème :
 * elles sont sombres en clair comme en sombre et seront remplacées par la palette au chantier P1 de l'ADR 009.
 */
class HardcodedColorsGuardTest {
    private val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    private val hardcoded = Regex(
        """Color\(0x[0-9A-Fa-f]+\)|Color\.(White|Black|Gray|LightGray|DarkGray|Red|Green|Blue|Yellow|Cyan|Magenta)\b"""
    )

    private val allowed = setOf(
        // Fond noir de la séance en cours (= LiveSessionPalette.background).
        "ui/FuelApp.kt: Color.Black",
        // État « OK » de la séance en cours (= LiveSessionPalette.inTarget).
        "feature/live/LiveSessionScreen.kt: Color(0xFF7DD99A)"
    )

    @Test
    fun `screens take every color from the theme`() {
        val kotlin = File(root, "kotlin/app/fuel")
        val found = kotlin.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.invariantSeparatorsPath.contains("/ui/theme/") }
            .flatMap { file ->
                val relative = file.relativeTo(kotlin).invariantSeparatorsPath
                hardcoded.findAll(file.readText()).map { "$relative: ${it.value}" }
            }
            .toSet()
        assertEquals("Couleurs en dur hors du thème", allowed, found)
    }

    @Test
    fun `layouts and drawables do not force a light color outside the launcher and notification icons`() {
        val res = File(root, "res")
        assertTrue(res.isDirectory)
        val layouts = res.walkTopDown().filter { it.isFile && it.parentFile.name.startsWith("layout") }.toList()
        assertEquals("Mises en page XML inattendues (l'interface est en Compose)", emptyList<File>(), layouts)
        // Les pictogrammes sont blancs et toujours teintés par `Icon(tint = …)`. S'affichent sans teinte : l'icône de
        // l'appli, celle de la barre de notifications (blanche par règle Android) et le logo Intervals.icu (couleurs
        // de la marque, pastille rouge à motif blanc lisible sur les deux fonds).
        val untinted = setOf(
            "ic_launcher_background.xml",
            "ic_launcher_foreground.xml",
            "ic_stat_fuel.xml",
            "ic_intervals_icu.xml"
        )
        val colored = File(res, "drawable").listFiles().orEmpty()
            .filter { it.name !in untinted }
            .filter { Regex("""(fill|stroke)Color="#""").containsMatchIn(it.readText()) }
            .map { it.name }
        assertEquals("Pictogrammes à couleur fixe (non teintables)", emptyList<String>(), colored)
    }
}

package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-182 (`docs/design/024-j-specs.md` §1.3, règle 4 de BUG-101) : entre un nombre et son unité, l'espace est
 * insécable (U+00A0), sinon « 50 » finit une ligne et « % d'humidité » commence la suivante (police à 200 %).
 *
 * Garde-fou : aucune ressource `res/values*` ne contient « paramètre (`%1$s`, `%d`…) ou chiffre + espace normale +
 * unité ». Les commentaires XML ne sont pas affichés : ils sont ignorés.
 */
class NumberUnitSpaceGuardTest {
    private val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    /** Unités affichées par l'appli ; les plus longues d'abord, et jamais suivies d'une lettre (« m » de « mon »). */
    private val units = listOf(
        "g/h", "mL/h", "mg/h", "mg/L", "g/L", "kcal", "kJ", "kg", "km", "min", "mL", "mg", "°C", "%%",
        "g", "W", "m", "L", "h", "s", "%"
    )

    private val breakableSpace = Regex(
        """(%\d+\$[sd]|%[sd]|\d) (""" + units.joinToString("|") { Regex.escape(it) } + """)(?![\p{L}\p{N}_])"""
    )

    private val comment = Regex("""<!--[\s\S]*?-->""")

    @Test
    fun `the guard recognizes a number and its unit split by a normal space`() {
        listOf(
            "%1\$s %% d'humidité",
            "%2\$s °C",
            "%1\$d min",
            "%s g",
            "500 mL",
            "%1\$s g/h.",
            "%1\$s km-effort",
            "(%1\$s mL)",
            "de 0 à 100 %."
        ).forEach { assertTrue(it, breakableSpace.containsMatchIn(it)) }
        listOf(
            "%1\$s %% d'humidité",
            "%1\$s\\u00A0g de glucides",
            "%1\$d séances",
            "%1\$s mon plan",
            "%1\$d sur %2\$d",
            "2 heures",
            "18 ans",
            "Étape %1\$d sur %2\$d",
            "%1\$s %2\$s"
        ).forEach { assertFalse(it, breakableSpace.containsMatchIn(it)) }
    }

    @Test
    fun `no resource separates a number from its unit with a breakable space`() {
        val res = File(root, "res")
        val found = res.listFiles { dir -> dir.isDirectory && dir.name.startsWith("values") }.orEmpty()
            .flatMap { dir -> dir.listFiles { file -> file.extension == "xml" }.orEmpty().toList() }
            .sortedBy { it.invariantSeparatorsPath }
            .flatMap { file ->
                val text = comment.replace(file.readText()) { match -> match.value.replace(Regex("[^\n]"), " ") }
                text.lines().withIndex().flatMap { (index, line) ->
                    breakableSpace.findAll(line).map {
                        "${file.parentFile.name}/${file.name}:${index + 1}: « ${it.value} »"
                    }.toList()
                }
            }
        assertEquals("Nombre et unité séparés par une espace sécable (utiliser U+00A0)", emptyList<String>(), found)
    }
}

package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou du catalogue des sports (ticket 083, CA8) : parcourt le code livré des quatre modules et échoue s'il y
 * trouve un sport comparé à une constante (`sport == Sport.CYCLING`, `Sport.TRAIL != x`, `in setOf(Sport.…)`) ou un
 * `when` sur des constantes de sport avec une branche `else` (un nouveau sport y tomberait en silence). Les règles
 * propres à un sport passent par ses caractéristiques (`Sport.supportsPower`…) ou par un `when` exhaustif.
 * Commentaires et contenu des chaînes ignorés ([BackgroundScopeRules.codeOnly]).
 */
class SportCatalogGuardTest {
    @Test
    fun `shipped code never compares a sport to a constant`() {
        val root = listOf(File("."), File("..")).first { File(it, "engine/src/main").isDirectory }
        val sources = MODULES.flatMap { module ->
            val dir = File(root, "$module/src/main")
            assertTrue("dossier introuvable : $dir", dir.isDirectory)
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { module to it }.toList()
        }
        assertTrue("trop peu de sources trouvées sous $root", sources.size > 50)

        val violations = sources
            .filter { (_, file) -> file.invariantSeparatorsPath.substringAfterLast("/src/main/") !in CATALOGUE }
            .flatMap { (module, file) -> SportCatalogRules.violations("$module/${file.name}", file.readText()) }

        assertEquals(
            "Sport comparé à une constante hors du catalogue (ticket 083) : passer par une caractéristique de " +
                "`Sport` ou un `when` exhaustif",
            emptyList<String>(),
            violations
        )
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            fun bad(sport: Sport, other: Sport?) {
                val a = sport == Sport.CYCLING
                val b = Sport.TRAIL != other
                val c = sport in setOf(Sport.RUNNING, Sport.TRAIL)
                val d = other !in listOf(Sport.CYCLING)
                val e = sport === Sport.RUNNING
                val f = when (sport) {
                    Sport.CYCLING -> 1
                    else -> 2
                }
            }
        """.trimIndent()

        val violations = SportCatalogRules.violations("Sample.kt", sample)

        assertEquals(
            listOf(
                "Sample.kt:2 : comparaison à une constante de sport",
                "Sample.kt:3 : comparaison à une constante de sport",
                "Sample.kt:4 : appartenance à une liste de sports",
                "Sample.kt:5 : appartenance à une liste de sports",
                "Sample.kt:6 : comparaison à une constante de sport",
                "Sample.kt:7 : when sur des sports avec une branche else"
            ),
            violations
        )
    }

    @Test
    fun `characteristics, exhaustive when, defaults and comments are accepted`() {
        val sample = """
            // Avant : if (sport == Sport.CYCLING) { … }
            /** Jamais `sport != Sport.TRAIL` ici. */
            fun ok(sport: Sport, mode: IntensityMode, words: Map<String, Int>): Int {
                val power = sport.supportsPower && mode in setOf(IntensityMode.IF)
                val text = "sport == Sport.CYCLING"
                val form = SessionForm(sport = Sport.CYCLING)
                val fallback = profile.mainSport ?: Sport.CYCLING
                val onFoot = when (sport) {
                    Sport.CYCLING -> false
                    Sport.RUNNING, Sport.TRAIL -> true
                }
                val level = when (mode) {
                    IntensityMode.IF -> when (sport) {
                        Sport.CYCLING -> 1
                        Sport.RUNNING -> 2
                        Sport.TRAIL -> 3
                    }
                    else -> 0
                }
                return if (power) 1 else 0
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), SportCatalogRules.violations("Ok.kt", sample))
    }

    private companion object {
        val MODULES = listOf("app", "data", "network", "engine")

        /** Le catalogue lui-même (chemins relatifs à `src/main/`). */
        val CATALOGUE = setOf("kotlin/app/fuel/engine/Sport.kt")
    }
}

/** Règles du garde-fou [SportCatalogGuardTest], testables sur un texte. */
internal object SportCatalogRules {
    private const val CONSTANT = """\bSport\s*\.\s*[A-Z][A-Z0-9_]*\b"""
    private val comparedTo = Regex("""[!=]==?\s*$CONSTANT""")
    private val comparedFrom = Regex("""$CONSTANT\s*[!=]==?""")
    private val membership = Regex("""!?\bin\s+\w+\s*\([^)]*$CONSTANT""")

    /** Ajout QA 083 : `sport.equals(Sport.X)` / `Sport.X.equals(sport)`. */
    private val equalsCall = Regex("""\.\s*equals\s*\(\s*$CONSTANT|$CONSTANT\s*\.\s*equals\b""")

    /**
     * Ajout QA 083 : liste ou table de sports déclarée hors du catalogue (`val POWER = setOf(Sport.CYCLING)` puis
     * `sport in POWER`, `mapOf(Sport.CYCLING to …)[sport] ?: …`) : un nouveau sport y tomberait en silence.
     */
    private val collection = Regex(
        """\b(setOf|listOf|arrayOf|mutableSetOf|mutableListOf|hashSetOf|linkedSetOf|EnumSet\s*\.\s*of)\s*\(""" +
            """[^)]*$CONSTANT|$CONSTANT\s+to\b|\bto\s+$CONSTANT"""
    )

    /** Ajout QA 083 : `import app.fuel.engine.Sport.CYCLING` permettrait `sport == CYCLING`, invisible sinon. */
    private val constantImport = Regex("""\bimport\s+app\.fuel\.engine\.Sport\s*\.""")

    /** Sujet entre parenthèses, avec un niveau d'imbrication (`when (val s = f(x)) {`, ajout QA 083). */
    private val whenStart = Regex("""\bwhen\s*(\((?:[^()]|\([^()]*\))*\))?\s*\{""")
    private val sportBranch = Regex("""$CONSTANT\s*(,|->)""")
    private val elseBranch = Regex("""\belse\s*->""")

    fun violations(fileName: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        val found = sortedMapOf<Int, MutableList<String>>()
        fun add(index: Int, rule: String) {
            val line = code.substring(0, index).count { it == '\n' } + 1
            found.getOrPut(line) { mutableListOf() } += "$fileName:$line : $rule"
        }

        fun addOnce(index: Int, rule: String) {
            val line = code.substring(0, index).count { it == '\n' } + 1
            if (line !in found) add(index, rule)
        }

        val compared = (comparedTo.findAll(code) + comparedFrom.findAll(code) + equalsCall.findAll(code))
            .map { it.range.first }
        compared.map { code.lineStart(it) }.distinct().forEach { add(it, "comparaison à une constante de sport") }
        membership.findAll(code).forEach { add(it.range.first, "appartenance à une liste de sports") }
        collection.findAll(code).forEach { addOnce(it.range.first, "liste ou table de sports hors du catalogue") }
        constantImport.findAll(code).forEach { add(it.range.first, "import des constantes de sport") }
        whenStart.findAll(code).forEach { match ->
            val open = match.range.last
            val branches = topLevel(code, open)
            if (sportBranch.containsMatchIn(branches) && elseBranch.containsMatchIn(branches)) {
                add(match.range.first, "when sur des sports avec une branche else")
            }
        }
        return found.values.flatten()
    }

    private fun String.lineStart(index: Int): Int = lastIndexOf('\n', index).let { if (it < 0) 0 else it + 1 }

    /** Corps du bloc ouvert en [open], sans le contenu des blocs imbriqués (branches d'un `when` imbriqué…). */
    private fun topLevel(code: String, open: Int): String {
        val out = StringBuilder()
        var depth = 0
        var i = open
        while (i < code.length) {
            val c = code[i]
            if (c == '{') depth++
            if (c == '}') depth--
            if (depth == 0) break
            if (depth == 1 && c != '{') out.append(c)
            i++
        }
        return out.toString()
    }
}

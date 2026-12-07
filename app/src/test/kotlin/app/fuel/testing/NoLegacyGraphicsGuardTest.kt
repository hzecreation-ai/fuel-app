package app.fuel.testing

import app.fuel.BackgroundScopeRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou des tests (BUG-198) : la suite de l'app tourne en rendu `NATIVE` (`robolectric.properties`) ; en rendu
 * `LEGACY`, le texte est mesuré presque sans largeur et les tests de disposition (« texte entier », « sur une ligne »,
 * « empilé faute de place ») ne peuvent plus échouer. Aucune source de `app/src/test` ne doit donc revenir à
 * `GraphicsMode.Mode.LEGACY`. Commentaires et chaînes ignorés. Une exception éventuelle serait nommée dans
 * [NoLegacyGraphicsRules.ALLOWED], justifiée dans son ticket.
 */
class NoLegacyGraphicsGuardTest {
    @Test
    fun `no test source goes back to the LEGACY graphics mode`() {
        val root = listOf(File("."), File("..")).map {
            it.canonicalFile
        }.first { File(it, "settings.gradle.kts").isFile }
        val sources = File(root, "app/src/test").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("aucune source de test trouvée sous $root", sources.size > 100)

        val violations = sources.flatMap { file ->
            NoLegacyGraphicsRules.violations(file.relativeTo(root).invariantSeparatorsPath, file.readText())
        }

        assertEquals("Rendu LEGACY interdit dans les tests (BUG-198)", emptyList<String>(), violations)
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            import org.robolectric.annotation.GraphicsMode
            import org.robolectric.annotation.GraphicsMode.Mode.LEGACY

            @GraphicsMode(GraphicsMode.Mode.LEGACY)
            class SampleTest {
                @Test
                @GraphicsMode(LEGACY)
                fun a() = Unit

                @Test
                @GraphicsMode(mode = LEGACY)
                fun b() = Unit

                @Test
                @GraphicsMode(value = org.robolectric.annotation.GraphicsMode.Mode.LEGACY)
                fun c() = Unit
            }
        """.trimIndent()

        val violations = NoLegacyGraphicsRules.violations("app/src/test/kotlin/SampleTest.kt", sample)

        assertEquals(violations.joinToString("\n"), 5, violations.size)
        assertTrue(violations.first(), violations.first().startsWith("app/src/test/kotlin/SampleTest.kt:2 : "))
    }

    @Test
    fun `NATIVE, comments and strings are accepted`() {
        val sample = """
            // @GraphicsMode(GraphicsMode.Mode.LEGACY) : interdit (commentaire ignoré)
            /** En GraphicsMode.Mode.LEGACY le texte n'a pas de largeur. */
            @GraphicsMode(GraphicsMode.Mode.NATIVE)
            class SampleTest {
                private val legacyLabel = "Mode.LEGACY"
                private val LEGACY_WIDTH = 3
                @Test
                @GraphicsMode(NATIVE)
                fun a() = Unit
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), NoLegacyGraphicsRules.violations("app/src/test/kotlin/SampleTest.kt", sample))
    }
}

/** Règles de [NoLegacyGraphicsGuardTest], testées sur des exemples. */
internal object NoLegacyGraphicsRules {
    /** Fichiers autorisés à utiliser `LEGACY` (aucun aujourd'hui ; chacun justifié dans son ticket). */
    val ALLOWED: Set<String> = emptySet()

    // `Mode.LEGACY` (qualifié, import compris) ou `@GraphicsMode(LEGACY)` après import du membre.
    private val qualified = Regex("""\bMode\s*\.\s*LEGACY\b""")
    private val bare = Regex("""@GraphicsMode\s*\(\s*(?:(?:mode|value)\s*=\s*)?LEGACY\s*\)""")

    fun violations(path: String, source: String): List<String> {
        if (path in ALLOWED) return emptyList()
        val code = BackgroundScopeRules.codeOnly(source)
        return (qualified.findAll(code) + bare.findAll(code)).map { it.range.first }.sorted().map { index ->
            val line = code.substring(0, index).count { it == '\n' } + 1
            "$path:$line : rendu GraphicsMode LEGACY (la suite tourne en NATIVE, voir robolectric.properties)"
        }.toList()
    }
}

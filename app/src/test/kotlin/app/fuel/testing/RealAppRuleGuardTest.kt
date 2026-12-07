package app.fuel.testing

import app.fuel.BackgroundScopeRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou de BUG-197 (ADR 012), sur le modèle de [TestClockGuardTest] (commentaires et chaînes ignorés) :
 * 1. un fichier de `app/src/test` qui compose l'appli réelle (`MainScaffold(`, `FuelApp(`, `FuelRoot(` ou un graphe de
 *    `navigation/`) pose `RealAppRule(` ;
 * 2. un tel fichier n'a ni `MainDispatcherRule(` ni `ViewModelTracker(` (un seul arrêt, ordre garanti par la règle) ;
 * 3. dans `app/src/main`, `viewModelFactory {`, `initializer {` et `ViewModelProvider` n'apparaissent que dans
 *    `navigation/ScreenViewModels.kt`, et chaque `viewModel(` / `by viewModels` reçoit une fabrique : aucun ViewModel
 *    n'échappe au suivi de `RealAppRule`.
 */
class RealAppRuleGuardTest {
    private val root: File = listOf(File("."), File("..")).map { it.canonicalFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun sources(dir: String): List<Pair<String, String>> =
        File(root, dir).walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).invariantSeparatorsPath to it.readText() }.toList()

    @Test
    fun `real app tests use RealAppRule`() {
        val tests = sources("app/src/test")
        assertTrue("aucune source de test trouvée sous $root", tests.size > 100)
        // Les 16 classes de BUG-197 au moins : la règle de détection n'est pas devenue muette.
        assertTrue(tests.count { (_, source) -> RealAppRules.composesRealApp(source) } >= 16)

        val violations = tests.flatMap { (path, source) -> RealAppRules.testViolations(path, source) }

        assertEquals("Règles de RealAppRule (BUG-197) non respectées", emptyList<String>(), violations)
    }

    @Test
    fun `every shipped ViewModel goes through screenViewModelFactory`() {
        val shipped = sources("app/src/main")
        assertTrue("aucune source trouvée", shipped.size > 10)

        val violations = shipped.flatMap { (path, source) -> RealAppRules.mainViolations(path, source) }

        assertEquals("Fabrique unique des ViewModels (BUG-197) non respectée", emptyList<String>(), violations)
    }

    @Test
    fun `faulty samples are caught`() {
        val withoutRule = """
            class ShellTest {
                @get:Rule
                val composeRule = createComposeRule()
                fun f() = composeRule.setContent { MainScaffold() }
            }
        """.trimIndent()
        val withMainDispatcher = """
            class FlowTest {
                @get:Rule(order = 0)
                val realApp = RealAppRule()
                @get:Rule(order = 1)
                val main = MainDispatcherRule()
                private val viewModels = ViewModelTracker()
                fun f() = composeRule.setContent { FuelRoot(gate, onboarding = {}) }
            }
        """.trimIndent()
        val graph = "fun f() = NavHost(nav, Routes.Home) { homeGraph(nav) }"
        val factory = """
            val f = viewModelFactory {
                initializer { HomeViewModel(repo) }
            }
            class Custom : ViewModelProvider.Factory
            val vm: HomeViewModel = viewModel()
            val other: HomeViewModel = viewModel(key = "x")
            private val activityVm: AppViewModel by viewModels()
        """.trimIndent()

        assertEquals(1, RealAppRules.testViolations("app/src/test/ShellTest.kt", withoutRule).size)
        assertEquals(2, RealAppRules.testViolations("app/src/test/FlowTest.kt", withMainDispatcher).size)
        assertEquals(1, RealAppRules.testViolations("app/src/test/GraphTest.kt", graph).size)
        val found = RealAppRules.mainViolations("app/src/main/kotlin/app/fuel/feature/X.kt", factory)
        assertEquals(found.joinToString("\n"), 6, found.size)
    }

    @Test
    fun `valid samples are accepted`() {
        val withRule = """
            class ShellTest {
                @get:Rule(order = 0)
                val realApp = RealAppRule()
                @get:Rule(order = 1)
                val composeRule = createComposeRule()
                fun f() = composeRule.setContent { MainScaffold() }
            }
        """.trimIndent()
        // Commentaire et chaîne citant MainScaffold() : pas un appel ; un test d'écran seul garde ses outils.
        val screenOnly = """
            // Écran seul, sans MainScaffold() ni FuelApp().
            class ScreenTest {
                @get:Rule(order = 0)
                val main = MainDispatcherRule()
                private val viewModels = ViewModelTracker()
                val label = "FuelRoot(gate)"
                fun f() = composeRule.setContent { HomeScreen(ui) }
            }
        """.trimIndent()
        val factory = """
            internal inline fun <reified VM : ViewModel> screenViewModelFactory(): ViewModelProvider.Factory =
                viewModelFactory { initializer { create() } }
        """.trimIndent()
        val calls = """
            val vm: HomeViewModel = viewModel(
                factory = screenViewModelFactory(container) { HomeViewModel(repo) }
            )
            private val app: AppViewModel by viewModels { appViewModelFactory(container) }
            // viewModel() sans fabrique, dans un commentaire : ignoré.
        """.trimIndent()

        assertEquals(emptyList<String>(), RealAppRules.testViolations("app/src/test/ShellTest.kt", withRule))
        assertEquals(emptyList<String>(), RealAppRules.testViolations("app/src/test/ScreenTest.kt", screenOnly))
        assertEquals(emptyList<String>(), RealAppRules.mainViolations(RealAppRules.FACTORY_FILE, factory))
        assertEquals(emptyList<String>(), RealAppRules.mainViolations("app/src/main/kotlin/app/fuel/X.kt", calls))
    }
}

/** Règles de [RealAppRuleGuardTest], testées sur des exemples. */
internal object RealAppRules {
    /** Seul fichier autorisé à construire une fabrique de ViewModels. */
    const val FACTORY_FILE = "app/src/main/kotlin/app/fuel/navigation/ScreenViewModels.kt"

    private val realApp = Regex(
        """\b(MainScaffold|FuelApp|FuelRoot|homeGraph|historyGraph|productsGraph|settingsGraph|sessionGraph|""" +
            """fuelingGraph|liveGraph)\s*\("""
    )
    private val rule = Regex("""\bRealAppRule\s*\(""")
    private val otherStops = Regex("""\b(MainDispatcherRule|ViewModelTracker)\s*\(""")
    private val factoryBuilders = Regex("""\bviewModelFactory\s*\{|\binitializer\s*\{|\bViewModelProvider\b""")
    private val viewModelCall = Regex("""\bviewModel\s*(<[^>]*>)?\s*\(""")
    private val byViewModels = Regex("""\bby\s+viewModels\s*(<[^>]*>)?\s*(\(|\{)?""")

    fun composesRealApp(source: String): Boolean = realApp.containsMatchIn(BackgroundScopeRules.codeOnly(source))

    fun testViolations(path: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        val first = realApp.find(code) ?: return emptyList()
        val found = mutableListOf<String>()
        if (!rule.containsMatchIn(code)) {
            found += "$path:${line(code, first.range.first)} : ${first.groupValues[1]}( sans RealAppRule " +
                "(@get:Rule(order = 0) val realApp = RealAppRule(…))"
        }
        otherStops.findAll(code).forEach {
            found += "$path:${line(code, it.range.first)} : ${it.groupValues[1]} dans un test de l'appli réelle " +
                "(RealAppRule(mainDispatcher) et realApp.track(…))"
        }
        return found
    }

    fun mainViolations(path: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        val found = mutableListOf<String>()
        fun add(index: Int, rule: String) {
            found += "$path:${line(code, index)} : $rule"
        }
        if (path != FACTORY_FILE) {
            factoryBuilders.findAll(code).forEach {
                add(
                    it.range.first,
                    "${it.value.trim()} hors de ScreenViewModels.kt : passer par screenViewModelFactory"
                )
            }
        }
        viewModelCall.findAll(code).forEach {
            val arguments = arguments(code, it.range.last)
            if (!arguments.contains(Regex("""\bfactory\s*="""))) add(it.range.first, "viewModel( sans fabrique")
        }
        byViewModels.findAll(code).forEach {
            if (it.groupValues[2] != "{") add(it.range.first, "by viewModels sans bloc de fabrique")
        }
        return found
    }

    /** Texte entre la parenthèse ouvrante [open] et sa fermante. */
    private fun arguments(code: String, open: Int): String {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return code.substring(open + 1, i)
            }
        }
        return code.substring(open + 1)
    }

    private fun line(code: String, index: Int) = code.substring(0, index).count { it == '\n' } + 1
}

package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou des dépendances entre packages de `:app` (ticket 094, architecture §4) :
 * - `domain/` (services d'application) n'importe ni écran (`feature/`), ni interface (`ui/`), ni Compose ;
 * - `repository/` n'importe aucun `feature/` (CA4) ;
 * - `ui/` n'importe aucun `feature/` (CA5), sauf la coque qui assemble les écrans : `ui/FuelApp.kt` et
 *   `ui/navigation/` (racine de composition, comme `AppContainer` et `MainActivity`) ;
 * - un `feature/x` n'importe d'un autre `feature/y` que des éléments d'**affichage** partagés, listés un par un
 *   dans [SHARED_DISPLAY] ; la logique métier passe par `domain/`.
 * Parcourt le code livré (`src/main`) ; commentaires et chaînes ignorés ([BackgroundScopeRules.codeOnly]).
 */
class PackageDependencyGuardTest {
    @Test
    fun `app packages respect the dependency rules`() {
        val root = listOf(File("."), File("..")).first { File(it, "app/src/main/kotlin/app/fuel").isDirectory }
        val base = File(root, "app/src/main/kotlin/app/fuel")
        val sources = base.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("trop peu de sources trouvées sous $base", sources.size > 50)

        val violations = sources.flatMap { file ->
            PackageDependencyRules.violations(file.relativeTo(base).invariantSeparatorsPath, file.readText())
        }

        assertEquals(
            "Dépendance interdite entre packages (ticket 094) : déplacer la logique partagée dans `domain/`, ou " +
                "ajouter un élément d'affichage partagé à `SHARED_DISPLAY` avec sa justification",
            emptyList<String>(),
            violations
        )
    }

    @Test
    fun `every shared display entry is still used`() {
        val root = listOf(File("."), File("..")).first { File(it, "app/src/main/kotlin/app/fuel").isDirectory }
        val code = File(root, "app/src/main/kotlin/app/fuel/feature").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .joinToString("\n") { it.readText() }

        val unused = PackageDependencyRules.SHARED_DISPLAY.filter { "import app.fuel.feature.$it\n" !in code }

        assertEquals("entrées de SHARED_DISPLAY plus utilisées : à retirer", emptyList<String>(), unused)
    }

    @Test
    fun `faulty samples are caught`() {
        val logic = "package app.fuel.feature.home\n\nimport app.fuel.feature.session.SessionCalculator\n"
        val qualified = "package app.fuel.feature.home\n\nval c = app.fuel.feature.fueling.FuelingViewModel::class\n"
        val domain = "package app.fuel.domain\n\nimport app.fuel.feature.session.SessionFormat\n" +
            "import app.fuel.ui.SportUi\nimport androidx.compose.runtime.Composable\n"
        val repository = "package app.fuel.repository\n\nimport app.fuel.feature.home.UpcomingUi\n"
        val ui = "package app.fuel.ui\n\nimport app.fuel.feature.home.HomeScreen\n"
        val components = "package app.fuel.ui.components\n\nimport app.fuel.feature.session.SessionFormat\n"

        val violations = listOf(
            PackageDependencyRules.violations("feature/home/A.kt", logic),
            PackageDependencyRules.violations("feature/home/B.kt", qualified),
            PackageDependencyRules.violations("domain/C.kt", domain),
            PackageDependencyRules.violations("repository/D.kt", repository),
            PackageDependencyRules.violations("ui/SportUi.kt", ui),
            PackageDependencyRules.violations("ui/components/E.kt", components)
        ).flatten()

        assertEquals(
            listOf(
                "feature/home/A.kt:3 : feature/home dépend de app.fuel.feature.session.SessionCalculator",
                "feature/home/B.kt:3 : feature/home dépend de app.fuel.feature.fueling.FuelingViewModel",
                "domain/C.kt:3 : domain dépend de app.fuel.feature.session.SessionFormat",
                "domain/C.kt:4 : domain dépend de app.fuel.ui.SportUi",
                "domain/C.kt:5 : domain dépend de androidx.compose.runtime.Composable",
                "repository/D.kt:3 : repository dépend de app.fuel.feature.home.UpcomingUi",
                "ui/SportUi.kt:3 : ui dépend de app.fuel.feature.home.HomeScreen",
                "ui/components/E.kt:3 : ui dépend de app.fuel.feature.session.SessionFormat"
            ),
            violations
        )
    }

    @Test
    fun `shared display, own package, composition root and comments are accepted`() {
        val shared = "package app.fuel.feature.fueling\n\nimport app.fuel.feature.session.SessionFormat\n" +
            "import app.fuel.feature.fueling.PlanItemRow\nimport app.fuel.domain.FuelingPlanOps\n" +
            "// Avant : import app.fuel.feature.session.SessionCalculator\n" +
            "val s = \"app.fuel.feature.session.SessionCalculator\"\n"
        val shell = "package app.fuel.ui\n\nimport app.fuel.feature.onboarding.AppViewModel\n"
        val graph = "package app.fuel.ui.navigation\n\nimport app.fuel.feature.home.HomeScreen\n"
        val container = "package app.fuel\n\nimport app.fuel.feature.settings.AppDataManagement\n"

        assertEquals(emptyList<String>(), PackageDependencyRules.violations("feature/fueling/A.kt", shared))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("ui/FuelApp.kt", shell))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("ui/navigation/HomeGraph.kt", graph))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("AppContainer.kt", container))
    }
}

/** Règles de dépendance entre packages de `:app` (ticket 094) ; une ligne par violation. */
internal object PackageDependencyRules {
    /**
     * Éléments d'affichage qu'un `feature/` peut prendre dans un autre (`package.Symbole`, relatif à
     * `app.fuel.feature`) : composables, formats de nombres et textes, et le modèle d'affichage des séances à venir
     * commun à l'accueil et à « Choisir une séance Intervals.icu ». Aucun calcul ni règle métier : ceux-là sont dans
     * `domain/`. Ne pas allonger sans revue.
     */
    val SHARED_DISPLAY: List<String> = listOf(
        // Formats de nombres et textes des codes du moteur (affichage).
        "session.SessionFormat",
        "session.text",
        "session.planWarningText",
        // Boîte de dialogue et message d'erreur Intervals.icu affichés.
        "session.DeleteSessionDialog",
        "session.IntervalsError",
        // Champs du profil, communs à l'accueil (onboarding) et aux Réglages.
        "profile.CarbToleranceSection",
        "profile.CheckRow",
        "profile.HydrationSection",
        "profile.MainSportSection",
        "profile.MeasurementsSection",
        "profile.OtherSportsSection",
        "profile.SPORTS",
        "profile.SweatSection",
        // Produits affichés dans la composition.
        "products.ProductTypeDialog",
        "products.labelRes",
        "products.productSummary",
        // Avertissement santé repris dans « À propos ».
        "onboarding.DisclaimerText",
        // Séances à venir : composables et modèle d'affichage communs à l'accueil et à Nouvelle séance (036).
        "home.ChevronIcon",
        "home.ConnectRow",
        "home.IntervalsLogo",
        "home.UpcomingDays",
        "home.UpcomingItem",
        "home.UpcomingStates",
        "home.UpcomingTarget",
        "home.UpcomingUi",
        "home.target",
        "home.ui"
    )

    /** Racine de composition dans `ui/` : la coque assemble les écrans et peut donc importer `feature/`. */
    private val COMPOSITION_ROOT = listOf("ui/FuelApp.kt", "ui/navigation/")

    private val REFERENCE = Regex("""\b(?:app\.fuel\.(?:feature|ui)|androidx\.compose)(?:\.\w+)+""")

    /** @param path chemin relatif à `app/fuel` (`feature/home/HomeScreen.kt`, `domain/…`). */
    fun violations(path: String, source: String): List<String> {
        val area = area(path) ?: return emptyList()
        return BackgroundScopeRules.codeOnly(source).lines().flatMapIndexed { index, line ->
            if (line.startsWith("package ")) return@flatMapIndexed emptyList()
            REFERENCE.findAll(line).map { it.value }.filter { forbidden(area, it) }
                .map { "$path:${index + 1} : ${area.substringBeforeLast("/").ifEmpty { area }} dépend de $it" }
                .toList()
        }
    }

    /** `feature/x`, `domain`, `repository`, `ui` ; `null` : non contrôlé (racine de composition, autres). */
    private fun area(path: String): String? = when {
        path.startsWith("feature/") -> path.split("/").take(2).joinToString("/") + "/"
        path.startsWith("domain/") -> "domain"
        path.startsWith("repository/") -> "repository"
        COMPOSITION_ROOT.any { path == it || path.startsWith(it) } -> null
        path.startsWith("ui/") -> "ui"
        else -> null
    }

    private fun forbidden(area: String, reference: String): Boolean {
        val feature = reference.startsWith("app.fuel.feature.")
        return when (area) {
            "domain" -> true

            "repository", "ui" -> feature

            else -> feature && !reference.startsWith("app.fuel.$area".replace("/", ".")) &&
                SHARED_DISPLAY.none {
                    reference == "app.fuel.feature.$it" ||
                        reference.startsWith("app.fuel.feature.$it.")
                }
        }
    }
}

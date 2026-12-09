package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou des dépendances entre packages de `:app` (tickets 094 et 101, ADR 011, architecture §4) :
 * - `ui/` (kit graphique, thème, `SportUi`, `HeadlineVerb`) n'importe ni écran (`feature/`) ni coque
 *   (`navigation/`) ;
 * - `domain/` et `repository/` n'importent ni `feature/`, ni `navigation/`, ni `ui/`, ni Compose, ni `app.fuel.R` :
 *   ils renvoient des codes, la traduction en texte se fait à l'écran ;
 * - un `feature/x` n'importe pas la coque, ni d'un autre `feature/y` autre chose que des éléments d'**affichage**
 *   partagés, listés un par un dans [SHARED_DISPLAY] ; la logique métier passe par `domain/` ;
 * - `reminders/` et `location/` n'importent pas la coque ;
 * - `navigation/` et les fichiers de la racine `app.fuel` (`AppContainer`, `MainActivity`…) forment la racine de
 *   composition : non contrôlés, ce sont les seuls à pouvoir importer un `feature/`. Aucune exemption par chemin.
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
            "Dépendance interdite entre packages (tickets 094 et 101, ADR 011) : déplacer la logique partagée dans " +
                "`domain/`, traduire les codes en texte à l'écran, ou ajouter un élément d'affichage partagé à " +
                "`SHARED_DISPLAY` avec sa justification",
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
    fun `composition root faults are caught without any path exemption (ticket 101)`() {
        val shell = "package app.fuel.ui\n\nimport app.fuel.feature.onboarding.AppViewModel\n"
        val kit = "package app.fuel.ui.components\n\nimport app.fuel.navigation.Routes\n"
        val screen = "package app.fuel.feature.home\n\nimport app.fuel.navigation.Routes\n" +
            "val r = app.fuel.navigation.TopLevelDestination::class\n"
        val domain = "package app.fuel.domain\n\nimport app.fuel.R\nimport app.fuel.navigation.Routes\n" +
            "val id = app.fuel.R.string.replan_error_past\n"
        val repository = "package app.fuel.repository\n\nimport app.fuel.R\nimport app.fuel.ui.SportUi\n" +
            "import androidx.compose.runtime.Immutable\n"
        val reminders = "package app.fuel.reminders\n\nimport app.fuel.navigation.Routes\nimport app.fuel.R\n"
        val location = "package app.fuel.location\n\nimport app.fuel.navigation.*\n"

        val violations = listOf(
            PackageDependencyRules.violations("ui/FuelApp.kt", shell),
            PackageDependencyRules.violations("ui/components/A.kt", kit),
            PackageDependencyRules.violations("feature/home/B.kt", screen),
            PackageDependencyRules.violations("domain/C.kt", domain),
            PackageDependencyRules.violations("repository/D.kt", repository),
            PackageDependencyRules.violations("reminders/E.kt", reminders),
            PackageDependencyRules.violations("location/F.kt", location)
        ).flatten()

        assertEquals(
            listOf(
                "ui/FuelApp.kt:3 : ui dépend de app.fuel.feature.onboarding.AppViewModel",
                "ui/components/A.kt:3 : ui dépend de app.fuel.navigation.Routes",
                "feature/home/B.kt:3 : feature/home dépend de app.fuel.navigation.Routes",
                "feature/home/B.kt:4 : feature/home dépend de app.fuel.navigation.TopLevelDestination",
                "domain/C.kt:3 : domain dépend de app.fuel.R",
                "domain/C.kt:4 : domain dépend de app.fuel.navigation.Routes",
                "domain/C.kt:5 : domain dépend de app.fuel.R.string.replan_error_past",
                "repository/D.kt:3 : repository dépend de app.fuel.R",
                "repository/D.kt:4 : repository dépend de app.fuel.ui.SportUi",
                "repository/D.kt:5 : repository dépend de androidx.compose.runtime.Immutable",
                "reminders/E.kt:3 : reminders dépend de app.fuel.navigation.Routes",
                "location/F.kt:3 : location dépend de app.fuel.navigation"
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
        val shell = "package app.fuel.navigation\n\nimport app.fuel.feature.onboarding.AppViewModel\n"
        val graph = "package app.fuel.navigation\n\nimport app.fuel.feature.home.HomeScreen\nimport app.fuel.R\n"
        val container = "package app.fuel\n\nimport app.fuel.feature.settings.AppDataManagement\n"
        val domain =
            "package app.fuel.domain\n\nimport app.fuel.engine.Sport\nimport app.fuel.data.model.UserProfile\n" +
                "import app.fuel.repository.PlannedWorkoutSource\n// Texte choisi à l'écran, pas ici : app.fuel.R\n"
        val kit = "package app.fuel.ui\n\nimport app.fuel.R\nimport app.fuel.uikit.Legacy\n"

        assertEquals(emptyList<String>(), PackageDependencyRules.violations("feature/fueling/A.kt", shared))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("navigation/FuelApp.kt", shell))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("navigation/HomeGraph.kt", graph))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("AppContainer.kt", container))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("domain/A.kt", domain))
        assertEquals(emptyList<String>(), PackageDependencyRules.violations("ui/SportUi.kt", kit))
    }
}

/** Règles de dépendance entre packages de `:app` (tickets 094 et 101) ; une ligne par violation. */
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
        // Contenu d'un arrêt écrit comme sur la carte accompagnateur, repris par la fiche de l'historique (084-j).
        "live.CompanionTexts",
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

    /**
     * Références contrôlées : écrans, coque, interface, `R` de l'appli et Compose. `\b` après `ui`, `navigation` et
     * `R` : `app.fuel.uikit` ou `app.fuel.Registry` ne sont pas visés ; un import étoile (`app.fuel.ui.*`) l'est.
     * `app.fuel.*` (import étoile de la racine) aussi : il donne accès à `R` sans le nommer (QA 101), refusé dans
     * `domain/` et `repository/`, sans effet ailleurs (ni écran ni coque).
     */
    private val REFERENCE =
        Regex("""\b(?:app\.fuel\.(?:feature|ui|navigation|R)\b(?:\.\w+)*|app\.fuel\.\*|androidx\.compose(?:\.\w+)+)""")

    /** Packages contrôlés hors `feature/` ; les autres (racine de composition comprise) ne le sont pas. */
    private val CONTROLLED = setOf("domain", "repository", "ui", "reminders", "location")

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

    /**
     * `feature/x`, `domain`, `repository`, `ui`, `reminders`, `location` ; `null` : non contrôlé (racine de
     * composition `navigation/` et fichiers de la racine `app.fuel`, ADR 011).
     */
    private fun area(path: String): String? = when {
        path.startsWith("feature/") -> path.split("/").take(2).joinToString("/") + "/"
        else -> path.substringBefore("/", missingDelimiterValue = "").takeIf { it in CONTROLLED }
    }

    private fun forbidden(area: String, reference: String): Boolean {
        val navigation = reference.isIn("app.fuel.navigation")
        return when (area) {
            "domain", "repository" -> true
            "ui" -> navigation || reference.isIn("app.fuel.feature")
            "reminders", "location" -> navigation
            else -> navigation || foreignFeature(area, reference)
        }
    }

    /** Élément d'un autre `feature/` que [area] (`feature/x/`) et absent de [SHARED_DISPLAY]. */
    private fun foreignFeature(area: String, reference: String): Boolean = reference.isIn("app.fuel.feature") &&
        !reference.isIn("app.fuel." + area.removeSuffix("/").replace("/", ".")) &&
        SHARED_DISPLAY.none { reference.isIn("app.fuel.feature.$it") }

    /** `this` est le package (ou symbole) [name] lui-même ou un de ses membres. */
    private fun String.isIn(name: String): Boolean = this == name || startsWith("$name.")
}

package app.fuel

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QA tickets 094 et 101 : cas limites du garde-fou [PackageDependencyRules] (import étoile, alias, nom proche d'une entrée
 * de `SHARED_DISPLAY`, package voisin au nom proche, fins de ligne Windows, référence qualifiée dans du code).
 */
class PackageDependencyGuardQaTest {
    private fun violations(path: String, source: String) = PackageDependencyRules.violations(path, source)

    @Test
    fun `star import of another feature is caught`() {
        val source = "package app.fuel.feature.home\n\nimport app.fuel.feature.session.*\n"

        assertEquals(
            listOf("feature/home/A.kt:3 : feature/home dépend de app.fuel.feature.session"),
            violations("feature/home/A.kt", source)
        )
    }

    @Test
    fun `aliased import of business logic is caught`() {
        val source = "package app.fuel.feature.home\n\nimport app.fuel.feature.session.SessionWeatherController as W\n"

        assertEquals(
            listOf("feature/home/A.kt:3 : feature/home dépend de app.fuel.feature.session.SessionWeatherController"),
            violations("feature/home/A.kt", source)
        )
    }

    @Test
    fun `a name that only starts like a shared entry is caught`() {
        // `home.ui` est permis, pas `home.uiState` ; `session.text` est permis, pas `session.textOf`.
        val source = "package app.fuel.feature.session\n\nimport app.fuel.feature.home.uiState\n" +
            "import app.fuel.feature.home.ui\nimport app.fuel.feature.fueling.textOf\n"

        assertEquals(
            listOf(
                "feature/session/A.kt:3 : feature/session dépend de app.fuel.feature.home.uiState",
                "feature/session/A.kt:5 : feature/session dépend de app.fuel.feature.fueling.textOf"
            ),
            violations("feature/session/A.kt", source)
        )
    }

    @Test
    fun `a sibling package with a longer name is not the own package`() {
        // `feature/home` ne doit pas couvrir un futur `feature/homework`.
        val source = "package app.fuel.feature.home\n\nimport app.fuel.feature.homework.Planner\n"

        assertEquals(
            listOf("feature/home/A.kt:3 : feature/home dépend de app.fuel.feature.homework.Planner"),
            violations("feature/home/A.kt", source)
        )
    }

    @Test
    fun `windows line endings and qualified references in code are handled`() {
        val source = "package app.fuel.repository\r\n\r\nimport app.fuel.domain.needsInput\r\n" +
            "fun f() = app.fuel.feature.session.IntervalsListController::class\r\n"

        assertEquals(
            listOf("repository/A.kt:4 : repository dépend de app.fuel.feature.session.IntervalsListController"),
            violations("repository/A.kt", source)
        )
    }

    @Test
    fun `domain may read engine, data and repository but neither R nor anything from screens`() {
        // Ticket 101 (ADR 011) : `domain/` renvoie des codes, le texte est choisi à l'écran ; `R` y est refusé.
        val allowed = "package app.fuel.domain\n\nimport app.fuel.engine.Sport\n" +
            "import app.fuel.data.model.UserProfile\nimport app.fuel.repository.PlannedWorkoutSource\n"
        val resources = "package app.fuel.domain\n\nimport app.fuel.R\n"
        val compose = "package app.fuel.domain\n\nimport androidx.compose.ui.graphics.Color\n"

        assertEquals(emptyList<String>(), violations("domain/A.kt", allowed))
        assertEquals(listOf("domain/R.kt:3 : domain dépend de app.fuel.R"), violations("domain/R.kt", resources))
        assertEquals(
            listOf("domain/B.kt:3 : domain dépend de androidx.compose.ui.graphics.Color"),
            violations("domain/B.kt", compose)
        )
    }

    @Test
    fun `packages outside the rules are not controlled`() {
        // Portée du garde-fou : `reminders/` et `location/` ne sont contrôlés que pour la coque (`navigation/`,
        // ticket 101) ; la racine de composition ne l'est pas (aucun n'importe `feature/` au 04/12/2026).
        val source = "package app.fuel.reminders\n\nimport app.fuel.feature.home.HomeViewModel\n"

        assertEquals(emptyList<String>(), violations("reminders/A.kt", source))
    }
}

package app.fuel.ui

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.navigation.FuelApp
import app.fuel.navigation.MainScaffold
import app.fuel.testing.AccessibilityAudit
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.resetProductionProfile
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 020 (ENF-10, ENF-11, niveau minimal) : audit automatique des écrans de l'appli réelle (`MainScaffold`,
 * données d'exemple), en thème clair puis sombre : chaque élément actionnable a un libellé et une cible ≥ 48 dp, chaque
 * image porteuse de sens a une description (`AccessibilityAudit`). Tous les écarts de tous les écrans sont listés
 * ensemble en cas d'échec.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AccessibilityAuditTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    // Le premier lancement accepte l'avertissement santé dans le vrai DataStore du profil, partagé par toute la JVM
    // de test : on repart d'un profil vide et on le vide à la fin (sinon `FuelAppTest` ne voit plus l'avertissement).
    @Before
    fun startFromAnEmptyProfile() = resetProductionProfile()

    @After
    fun leaveAnEmptyProfile() = resetProductionProfile()

    private lateinit var density: Density
    private val report = mutableListOf<String>()
    private val audited = mutableListOf<String>()

    private fun audit(screen: String) {
        composeRule.waitForIdle()
        audited += screen
        AccessibilityAudit.violations(composeRule, density).distinct().forEach { report += "[$screen] $it" }
    }

    /** Ouvre l'élément libellé [label] (texte), audite [screen], puis revient en arrière. */
    private fun visit(label: String, screen: String, ready: String? = null, back: Boolean = true) {
        try {
            // Ticket 078 : action de clic sémantique (comme `FuelAppTest.clickInList`) : `performScrollTo` amène la
            // ligne au bas de la zone visible, où un appui simulé tomberait sur la barre flottante posée par-dessus.
            composeRule.onAllNodes(hasText(label) and hasClickAction()).onFirst().scrollIfPossible()
                .performSemanticsAction(SemanticsActions.OnClick)
            ready?.let { composeRule.waitForText(it) }
            audit(screen)
        } catch (e: Throwable) {
            report += "[$screen] navigation impossible : ${reason(e)}"
        }
        if (back) goBack()
    }

    /** Fait défiler jusqu'au nœud s'il est dans une liste défilante (pas pour une barre de titre). */
    private fun SemanticsNodeInteraction.scrollIfPossible(): SemanticsNodeInteraction = apply {
        runCatching { performScrollTo() }
    }

    /** Message d'échec avec sa cause (QA 020 : la 1re ligne seule, « Failed to inject touch input. », la cachait). */
    private fun reason(e: Throwable): String =
        e.message.orEmpty().lineSequence().filter { it.isNotBlank() }.take(2).joinToString(" ")

    private fun goBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun tab(id: Int) {
        composeRule.onAllNodes(hasText(text(id)) and hasClickAction()).onFirst().performClick()
        composeRule.waitForIdle()
    }

    private fun seed() = runBlocking {
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        // Ticket 090 : horloge de l'appli fixée à midi du jour (aucune séance ne change de jour vers minuit).
        val now = app.container.useClock().millis()
        // Séance prévue dans une heure, avec plan et horaires : carte complète de l'accueil, ▶, Ravito, Horaires.
        sessions.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = now + 3_600_000),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
        // Séance passée : une ligne dans l'historique.
        sessions.create(
            LiveFixtures.plannedEntity().copy(
                status = SessionStatus.DONE,
                plannedStartAt = now - 86_400_000,
                startedAt = now - 86_400_000,
                endedAt = now - 86_400_000 + 7_200_000
            ),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
    }

    private fun runAudit(dark: Boolean) {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        seed()
        composeRule.setContent {
            density = LocalDensity.current
            FuelTheme(darkTheme = dark) { MainScaffold() }
        }
        val play = hasContentDescription(text(R.string.schedule_start) + " :", substring = true)
        composeRule.waitFor { composeRule.onAllNodes(play).fetchSemanticsNodes().isNotEmpty() }
        audit("Accueil")
        // Ticket 062 : « Nouvelle séance » s'ouvre par le « + » de la barre flottante (auditée avec l'accueil).
        try {
            composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
            composeRule.waitForText(text(R.string.session_title))
            audit("Nouvelle séance")
        } catch (e: Throwable) {
            report += "[Nouvelle séance] navigation impossible : ${reason(e)}"
        }
        goBack()
        // QA 020 : attendre le chargement (jauges), sinon l'audit peut porter sur un écran encore vide.
        // Ticket 063 : la séance prête est au bloc héros (« Voir le plan » + « Démarrer ») ; ses horaires s'ouvrent
        // depuis l'écran du plan.
        visit(text(R.string.home_hero_see_plan), "Ravito", ready = text(R.string.fueling_gauges))
        try {
            composeRule.onAllNodes(hasText(text(R.string.home_hero_see_plan)) and hasClickAction()).onFirst()
                .scrollIfPossible().performClick()
            composeRule.waitForText(text(R.string.fueling_gauges))
            visit(text(R.string.fueling_open_schedule), "Horaires")
        } catch (e: Throwable) {
            report += "[Horaires] navigation impossible : ${reason(e)}"
        }
        goBack()
        try {
            // Ticket 082 : « Démarrer » du héros et de la ligne du jour ; celui du héros d'abord.
            composeRule.onAllNodes(play).onFirst().scrollIfPossible().performClick()
            composeRule.waitForText(text(R.string.live_status_ready))
            audit("Séance prête")
            composeRule.onNode(hasText(text(R.string.live_start))).scrollIfPossible().performClick()
            composeRule.waitForText(text(R.string.live_status_running))
            audit("Séance en cours")
        } catch (e: Throwable) {
            report += "[Séance] navigation impossible : ${reason(e)}"
        }
        goBack()

        tab(R.string.tab_history)
        // QA 020 (BUG-092) : la liste vient de Room, hors de l'horloge de Compose : l'attendre avant l'audit et le clic.
        composeRule.waitFor {
            composeRule.onAllNodes(hasText(text(R.string.history_item_no_feedback), substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        audit("Historique")
        try {
            composeRule
                .onAllNodes(hasClickAction() and hasText(text(R.string.history_item_no_feedback), substring = true))
                .onFirst().scrollIfPossible().performClick()
            composeRule.waitForText(text(R.string.history_j_feedback_add))
            audit("Fiche de séance")
            visit(text(R.string.history_j_feedback_add), "Ressenti")
            goBack()
        } catch (e: Throwable) {
            report += "[Fiche de séance] navigation impossible : ${reason(e)}"
        }

        tab(R.string.tab_products)
        composeRule.waitForText(text(R.string.products_intro))
        audit("Produits")
        // Ticket 073 : le bouton « Ajouter un produit » est retiré, le « + » de la barre ouvre le choix du type.
        composeRule.onNodeWithContentDescription(text(R.string.nav_add_product)).performClick()
        audit("Choix du type")
        visit(text(R.string.product_type_other), "Éditeur de produit", ready = text(R.string.product_name))
        goBack()

        tab(R.string.tab_settings)
        audit("Réglages")
        visit(text(R.string.settings_profile), "Profil")
        visit(text(R.string.settings_reminders), "Rappels et batterie")
        visit(text(R.string.settings_watch_help), "Montre")
        visit(text(R.string.settings_intervals), "Intervals.icu")
        visit(text(R.string.settings_data), "Mes données")
        visit(text(R.string.settings_method), "Méthode")
        visit(text(R.string.settings_about), "À propos")

        val theme = if (dark) "sombre" else "clair"
        println("Audit accessibilité (thème $theme) : ${audited.size} écrans — ${audited.joinToString()}")
        if (report.isNotEmpty()) {
            throw AssertionError("Thème $theme : ${report.size} écart(s)\n" + report.joinToString("\n"))
        }
    }

    @Test
    fun `every screen passes the minimal accessibility audit in light theme`() = runAudit(dark = false)

    @Test
    fun `every screen passes the minimal accessibility audit in dark theme`() = runAudit(dark = true)

    /** Premier lancement : avertissement santé puis premier écran du profil, dans les deux thèmes. */
    @Test
    fun `first launch screens pass the minimal accessibility audit in both themes`() {
        var dark by mutableStateOf(false)
        composeRule.setContent {
            density = LocalDensity.current
            FuelTheme(darkTheme = dark) { FuelApp() }
        }
        for (theme in listOf(false, true)) {
            dark = theme
            composeRule.waitForText(text(R.string.disclaimer_title))
            audit("Avertissement santé (${if (theme) "sombre" else "clair"})")
        }
        // BUG-198 : avec le vrai texte de l'avertissement, la case est sous le pli (contenu défilant).
        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).performClick()
        for (theme in listOf(false, true)) {
            dark = theme
            composeRule.waitForText(text(R.string.onboarding_sport_title))
            audit("Profil, premier écran (${if (theme) "sombre" else "clair"})")
        }
        if (report.isNotEmpty()) throw AssertionError("${report.size} écart(s)\n" + report.joinToString("\n"))
    }
}

package app.fuel.feature.history

import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 016 côté écrans : mode sombre, cibles ≥ 48 dp de **tous** les éléments touchables, contrastes AA des
 * couleurs de l'historique, retour système sur le formulaire de ressenti, valeurs extrêmes (nom et note très longs,
 * durée nulle, note hors échelle).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp")
class HistoryQaScreensTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private var db: FuelDatabase? = null
    private val min = 60_000L

    @After
    fun tearDown() {
        viewModels.stopAll()
        db?.close()
    }

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun record(
        status: SessionStatus = SessionStatus.DONE,
        feedback: FeedbackEntity? = null,
        name: String = "Sortie longue Z2"
    ): SessionRecord {
        val session = LiveFixtures.session(status = status, startedAt = 0, durationMin = 120)
            .copy(endedAt = 120 * min, origin = SessionOrigin.INTERVALS, originName = name)
        val intakes = listOf(
            LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, label = "Gel citron"),
            LiveFixtures.intake(2, 40, IntakeStatus.MISSED, label = "Barre"),
            LiveFixtures.intake(3, 60, IntakeStatus.SKIPPED, label = "Gel")
        )
        val track = HydrationTrack(
            120.0, 10.0, true, false, emptyList(), 1_000.0, 500.0, 83.0, 40.0, 600.0, emptyList(), emptyList(), 3
        )
        return HistoryModel.recordOf(SessionDetails(session, emptyList(), intakes, feedback), track)
    }

    /** Tous les nœuds touchables (boutons, puces, cartes, notes) font au moins 48 × 48 dp. */
    private fun SemanticsNodeInteractionCollection.assertAllTargetsAtLeast48dp(where: String) {
        val nodes = fetchSemanticsNodes()
        assertTrue("$where : aucun élément touchable trouvé", nodes.isNotEmpty())
        val density = composeRule.density
        for (found in nodes) {
            // BUG-198 : la zone de toucher est rognée par la zone visible ; une puce au bout d'une rangée à défilement
            // horizontal (« Période : Tout ») sort de l'écran avec le vrai texte. On l'amène d'abord dans la zone
            // visible (sans effet hors d'un contenu défilant), puis on relit le nœud.
            val one = composeRule.onNode(SemanticsMatcher("nœud ${found.id}") { it.id == found.id })
            runCatching { one.performScrollTo() }
            val node = one.fetchSemanticsNode()
            val label = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.joinToString() +
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString()
            // Zone de toucher (élargie à 48 dp par `minimumInteractiveComponentSize` pour les puces et icônes M3).
            val touch = node.touchBoundsInRoot
            val height = with(density) { touch.height.toDp() }
            val width = with(density) { touch.width.toDp() }
            assertTrue("$where : « $label » haut de $height", height >= 48.dp - 0.5.dp)
            assertTrue("$where : « $label » large de $width", width >= 48.dp - 0.5.dp)
        }
    }

    @Test
    fun `dark mode record - every target is at least 48 dp and the key texts are there`() {
        composeRule.setContent {
            FuelTheme(darkTheme = true) {
                SessionRecordContent(
                    SessionRecordUi(
                        loading = false,
                        record = record(
                            feedback = FeedbackEntity(1, 4, 2, 1, null, setOf(Symptom.CRAMPS), "RAS", createdAt = 0)
                        )
                    )
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.record_mark_all_taken)).performScrollTo()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription(text(R.string.record_feedback_edit)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.record_delete)).performScrollTo()
        composeRule.onAllNodes(hasClickAction()).assertAllTargetsAtLeast48dp("fiche (sombre)")
    }

    @Test
    fun `dark mode list and not started record - every target is at least 48 dp`() {
        val pending = record(status = SessionStatus.PLANNED).let {
            it.copy(session = it.session.copy(id = 2, startedAt = null))
        }
        composeRule.setContent {
            FuelTheme(darkTheme = true) {
                HistoryContent(HistoryUi(loading = false, records = listOf(record(), pending)))
            }
        }
        composeRule.onNodeWithText(text(R.string.history_kind_not_started)).assertExists()
        composeRule.onNodeWithText(text(R.string.history_item_no_feedback)).assertExists()
        composeRule.onAllNodes(hasClickAction()).assertAllTargetsAtLeast48dp("liste (sombre)")
    }

    @Test
    fun `dark mode feedback form - every target is at least 48 dp, ratings 56 dp`() {
        composeRule.setContent {
            FuelTheme(darkTheme = true) {
                FeedbackContent(FeedbackUi(loading = false, record = record()), afterSession = true)
            }
        }
        composeRule.onAllNodes(hasClickAction()).assertAllTargetsAtLeast48dp("ressenti (sombre)")
        // Ticket 034 : chaque tuile de réponse (émoticône + libellé) fait au moins 56 dp de haut et 48 dp de large.
        FeedbackScale.entries.forEach { scale ->
            scale.levels.forEach { value ->
                composeRule.onNodeWithContentDescription(
                    text(R.string.feedback_choice, text(scale.shortNameRes), text(scale.labelRes(value)!!))
                ).performScrollTo().assertHeightIsAtLeast(56.dp).assertWidthIsAtLeast(48.dp)
            }
        }
        composeRule.onNodeWithText(text(R.string.feedback_later)).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `light and dark palettes keep AA contrast for the history texts`() {
        val palettes = mutableListOf<FuelPalette>()
        composeRule.setContent {
            FuelTheme(darkTheme = false) { palettes += LocalFuelPalette.current }
            FuelTheme(darkTheme = true) { palettes += LocalFuelPalette.current }
        }
        composeRule.waitForIdle()
        assertEquals(2, palettes.distinct().size)
        for ((index, p) in palettes.distinct().withIndex()) {
            val mode = if (index == 0) "clair" else "sombre"
            val pairs = mapOf(
                "texte / carte" to (p.onSurface to p.surfaceContainer),
                "texte secondaire / carte" to (p.onSurfaceVariant to p.surfaceContainer),
                "texte secondaire / fond" to (p.onSurfaceVariant to p.background),
                "titre / fond" to (p.onSurface to p.background),
                "statut « Pris » / carte" to (p.primary to p.surfaceContainer),
                "« Ressenti à noter » / carte" to (p.below to p.surfaceContainer),
                "badge « Interrompue » / fond du badge" to (p.below to p.belowContainer),
                "« Supprimer la séance » / fond" to (p.error to p.background),
                "note choisie / bouton" to (p.onPrimary to p.primary)
            )
            for ((what, colors) in pairs) {
                val ratio = contrast(colors.first, colors.second)
                assertTrue("$mode, $what : contraste $ratio < 4,5", ratio >= 4.5)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    @Test
    fun `very long names, a 500 character comment, zero duration and out of scale ratings still render`() {
        val longName = "Sortie très longue ".repeat(15).trim()
        val longComment = "x".repeat(FeedbackForm.COMMENT_MAX_LENGTH)
        val odd = record(
            name = longName,
            feedback = FeedbackEntity(1, 0, 9, 7, 6, Symptom.entries.toSet(), longComment, 0)
        )
            .let { r -> r.copy(session = r.session.copy(durationMin = 0, endedAt = 0), actualMinutes = 0.0) }
        assertNull(odd.realizedCarbsPerHour)
        composeRule.setContent {
            FuelTheme {
                SessionRecordContent(SessionRecordUi(loading = false, record = odd))
            }
        }
        composeRule.onNodeWithText(longName).assertExists()
        composeRule.onNodeWithText("« $longComment »").performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.record_delete)).performScrollTo().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `system back on the feedback form leaves without saving, the session stays done`() {
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext()).also { db = it }
        val now = Instant.parse("2026-11-29T14:00:00Z").toEpochMilli()
        val sessions = SessionRepository(database.sessionDao()) { now }
        val id = runBlocking {
            sessions.create(
                LiveFixtures.session(id = 0, status = SessionStatus.DONE, startedAt = now - 2 * 60 * min)
                    .copy(plannedStartAt = now - 2 * 60 * min, endedAt = now)
            )
        }
        val vm = viewModels.track(
            FeedbackViewModel(
                id,
                sessions,
                inMemoryProfileRepository(),
                SavedStateHandle(),
                Clock.fixed(Instant.ofEpochMilli(now), ZoneId.of("Europe/Paris"))
            )
        )
        composeRule.setContent {
            FuelTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "home") {
                    composable("home") {
                        Button(onClick = { nav.navigate("done") }) { Text("ACCUEIL") }
                    }
                    composable("done") {
                        FeedbackRoute(vm, afterSession = true, onExit = { nav.popBackStack() })
                    }
                }
            }
        }
        composeRule.onNodeWithText("ACCUEIL").performClick()
        composeRule.waitFor { vm.state.value.record != null }
        composeRule.onNodeWithContentDescription(
            text(R.string.feedback_choice, text(R.string.feeling_effort), text(R.string.effort_4))
        ).performClick()
        composeRule.onNodeWithContentDescription(
            text(R.string.feedback_choice, text(R.string.feeling_form), text(R.string.form_3))
        ).performScrollTo().performClick()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        // BUG-112 : deux réponses données, le retour demande confirmation ; « Quitter » sort sans rien écrire.
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.feedback_unsaved_leave)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("ACCUEIL").assertExists()
        composeRule.onNodeWithText(text(R.string.feedback_save)).assertDoesNotExist()
        val details = runBlocking { sessions.getDetails(id)!! }
        assertNull("retour système : rien n'est enregistré", details.feedback)
        assertEquals(SessionStatus.DONE, details.session.status)
    }
}

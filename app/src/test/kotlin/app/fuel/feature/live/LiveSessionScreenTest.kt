package app.fuel.feature.live

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Écran « Séance en cours » (ticket 015, critères SEC du design 015). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class LiveSessionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")

    private fun ui(
        status: SessionStatus = SessionStatus.RUNNING,
        intakes: List<ScheduledIntakeEntity> = listOf(
            LiveFixtures.intake(1, 20, IntakeStatus.TAKEN).copy(sessionItemId = 7),
            LiveFixtures.intake(2, 40, label = "Gel citron").copy(sessionItemId = 7, sodiumMg = 120.0)
        ),
        degraded: Boolean = false
    ) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = 0,
            pausedAt = if (status == SessionStatus.PAUSED) 30 * min else null
        ).copy(originName = "Sortie longue Z2"),
        intakes = intakes,
        products = mapOf(7L to gel),
        degraded = degraded
    )

    private fun show(
        ui: LiveSessionUi,
        now: Long = 33 * min + 40_000,
        actions: LiveScreenActions = LiveScreenActions()
    ) {
        // Thème clair de l'appli : l'écran reste sombre (SEC-1).
        composeRule.setContent { FuelTheme(darkTheme = false) { LiveSessionContent(ui, now, actions) } }
    }

    @Test
    fun `chrono, countdown, what to take with its product icon`() {
        show(ui())
        composeRule.onNodeWithText("Sortie longue Z2").assertExists()
        composeRule.onNodeWithText("0:33:40").assertExists()
        // Prochaine prise à 0:40 : 6:20.
        composeRule.onNodeWithText("6:20").assertExists()
        composeRule.onNodeWithText("Gel citron").assertExists()
        composeRule.onNodeWithText("25 g glucides · 120 mg sodium").assertExists()
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(ShownProductIcon, ProductIcon.FLASK),
            useUnmergedTree = true
        )
            .assertCountEquals(1)
    }

    @Test
    fun `notified intake turns the card into À prendre with a negative countdown and the others waiting (037)`() {
        val intakes = listOf(
            LiveFixtures.intake(1, 20, IntakeStatus.FIRED, label = "Gel citron").copy(sessionItemId = 7),
            LiveFixtures.intake(2, 30, IntakeStatus.FIRED),
            LiveFixtures.intake(3, 60)
        )
        show(ui(intakes = intakes))
        composeRule.onNodeWithTag(LIVE_CARD_DUE_TAG).assertExists()
        composeRule.onNodeWithTag(LIVE_CARD_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.live_to_take)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_next_in)).assertDoesNotExist()
        // Plus ancienne prise (0:20) à 0:33:40 : −13:40.
        composeRule.onNodeWithText("−13:40").assertExists()
        composeRule.onNodeWithText("Gel citron").assertExists()
        composeRule.onNodeWithText("+1 en attente").assertExists()
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(ShownProductIcon, ProductIcon.FLASK),
            useUnmergedTree = true
        )
            .assertCountEquals(1)
        composeRule.onNodeWithContentDescription(text(R.string.live_taken_for, "Gel citron"))
            .assertIsEnabled()
            .assertHeightIsAtLeast(88.dp)
    }

    @Test
    fun `waiting card shows the countdown, without À prendre (037)`() {
        show(ui())
        composeRule.onNodeWithTag(LIVE_CARD_TAG).assertExists()
        composeRule.onNodeWithText(text(R.string.live_to_take)).assertDoesNotExist()
        composeRule.onNodeWithText("+1 en attente").assertDoesNotExist()
    }

    @Test
    fun `paused with an unanswered intake keeps À prendre with the gap frozen (037)`() {
        val intakes = listOf(LiveFixtures.intake(1, 20, IntakeStatus.FIRED), LiveFixtures.intake(2, 40))
        // Pause à 0:30 (voir ui()) : −10:00 quelle que soit l'heure murale.
        show(ui(status = SessionStatus.PAUSED, intakes = intakes), now = 50 * min)
        composeRule.onNodeWithText(text(R.string.live_to_take)).assertExists()
        composeRule.onNodeWithText("−10:00").assertExists()
        composeRule.onNodeWithText(text(R.string.live_suspended)).assertExists()
    }

    @Test
    fun `missed intakes say not to catch up (recette PO, point 2)`() {
        val intakes = listOf(
            LiveFixtures.intake(1, 10, IntakeStatus.MISSED),
            LiveFixtures.intake(2, 20, IntakeStatus.MISSED),
            LiveFixtures.intake(3, 40)
        )
        show(ui(intakes = intakes))
        composeRule.onNodeWithText("2 prises manquées — ne rattrape pas, reprends au rythme prévu").assertExists()
    }

    @Test
    fun `taken and skipped are big labelled buttons (SEC-3)`() {
        var taken = 0
        var skipped = 0
        show(ui(), actions = LiveScreenActions(onTaken = { taken++ }, onSkipped = { skipped++ }))
        composeRule.onNodeWithContentDescription(text(R.string.live_taken_for, "Gel citron"))
            .assertHeightIsAtLeast(72.dp)
            .performClick()
        composeRule.onNodeWithContentDescription(text(R.string.live_skipped_for, "Gel citron"))
            .assertHeightIsAtLeast(72.dp)
            .performClick()
        assertEquals(1, taken)
        assertEquals(1, skipped)
    }

    @Test
    fun `cumulated progress always states OK, late or ahead in words (SEC-5)`() {
        show(ui())
        // À 0:33 : 25 g pris pour une cible de 34 g (tolérance d'une prise, 20 g) ⇒ OK ; sans plan de boisson, eau et sodium « à la soif ».
        // Ticket 068 : espace insécable entre le nombre et l'unité.
        composeRule.onNodeWithContentDescription("Glucides, 25 / 34 g, ${text(R.string.live_state_ok)}").assertExists()
        composeRule.onNodeWithContentDescription("Eau, ${text(R.string.live_by_thirst)}").assertExists()
        composeRule.onNodeWithContentDescription("Sodium, 0 / 224 mg", substring = true).assertExists()
    }

    @Test
    fun `paused screen suspends reminders and makes resume the main button (SEC-7)`() {
        var resumed = 0
        show(ui(status = SessionStatus.PAUSED), now = 33 * min, actions = LiveScreenActions(onResume = { resumed++ }))
        composeRule.onNodeWithText(text(R.string.live_status_paused, "3:00")).assertExists()
        composeRule.onNodeWithText(text(R.string.live_suspended)).assertExists()
        // Chrono figé au début de la pause.
        composeRule.onNodeWithText("0:30:00").assertExists()
        // Pris / Sauté restent actifs en pause (décision du porteur, 30/11).
        composeRule.onNodeWithContentDescription(text(R.string.live_taken_for, "Gel citron")).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.live_resume)).performScrollTo().performClick()
        assertEquals(1, resumed)
    }

    @Test
    fun `finish needs a long press, a short tap only explains (SEC-6)`() {
        var finished = 0
        show(ui(), actions = LiveScreenActions(onFinish = { finished++ }))
        val finish = composeRule.onNodeWithContentDescription(text(R.string.live_finish), substring = true)
        finish.performScrollTo().performClick()
        assertEquals(0, finished)
        composeRule.onAllNodesWithText(text(R.string.live_finish_help)).assertCountEquals(1)
        finish.performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(1, finished)
    }

    @Test
    fun `degraded reminders show a banner leading to Rappels et batterie`() {
        var checked = 0
        show(ui(degraded = true), actions = LiveScreenActions(onCheckReminders = { checked++ }))
        composeRule.onNodeWithText(text(R.string.live_degraded_banner)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_degraded_check)).performClick()
        assertEquals(1, checked)
    }

    @Test
    fun `no more intake shows the planned end`() {
        show(ui(intakes = listOf(LiveFixtures.intake(1, 20, IntakeStatus.TAKEN))), now = 108 * min)
        composeRule.onNodeWithText(text(R.string.live_no_more)).assertExists()
        composeRule.onNodeWithText(text(R.string.live_end_in, "12\u00A0min")).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.live_taken_for, "")).assertIsNotEnabled()
    }

    @Test
    fun `finished session offers to go back home`() {
        var back = 0
        show(ui(status = SessionStatus.DONE), actions = LiveScreenActions(onBack = { back++ }))
        composeRule.onNodeWithText(text(R.string.live_back_home)).assertIsEnabled().performClick()
        assertEquals(1, back)
    }
}

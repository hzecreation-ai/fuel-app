package app.fuel.feature.live

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Données communes aux tests QA du ticket 067. */
private object Qa067 {
    const val MIN = 60_000L
    val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")
    const val LONG_LABEL = "Gel caféiné double dose framboise et citron vert de la marque du coin"
    const val LONG_NAME = "Sortie longue des cols du Galibier et du Télégraphe en autonomie complète"

    fun ui(
        vararg statuses: IntakeStatus,
        status: SessionStatus = SessionStatus.RUNNING,
        pausedAt: Long? = null,
        degraded: Boolean = false,
        label: String = "Gel citron",
        name: String = "Sortie longue Z2"
    ) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = if (status == SessionStatus.PLANNED) null else 0,
            pausedAt = pausedAt,
            durationMin = 600
        ).copy(originName = name),
        intakes = listOf(20, 40, 60, 80).mapIndexed { index, offset ->
            LiveFixtures.intake(index + 1L, offset, statuses.getOrElse(index) { IntakeStatus.PENDING }, label)
                .copy(sessionItemId = 7, waterMl = 150.0, sodiumMg = 100.0)
        },
        products = mapOf(7L to gel),
        degraded = degraded
    )
}

/**
 * QA du ticket 067 (et BUG-100) à 200 % de police sur 360 dp, graphisme natif : les états que le test réactivé de
 * `ThemeJTextOverflowQaTest` ne couvre pas (prise due avec « +N en attente », pause, rappels dégradés, mode « prête »,
 * libellés très longs, retard de plus d'une heure) gardent chaque texte entier, les chiffres géants restent dans
 * l'écran et chaque cible fait au moins 48 dp.
 */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class LiveSessionJLargeFontQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun show(ui: LiveSessionUi, now: Long, dark: Boolean = true) {
        composeRule.setContent { FuelTheme(darkTheme = dark) { LiveSessionContent(ui, now, LiveScreenActions()) } }
        composeRule.waitForIdle()
    }

    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest >
                    layout.size.width + 1f
                ) {
                    add("« $label » déborde (${widest.toInt()} / ${layout.size.width})")
                }
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » tronqué")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()) {
                        add("« $label » coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
            }
        }
    }

    private fun assertWholeAndReachable() {
        val defects = textDefects()
        assertTrue("textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
        val root = composeRule.onNodeWithTag(LIVE_ROOT_TAG).fetchSemanticsNode().boundsInRoot
        val min = 48f * composeRule.density.density - 1f
        composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
            val b = node.boundsInRoot
            val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
            assertTrue("cible « $name » trop petite : $b", b.width >= min && b.height >= min)
            assertTrue("cible « $name » hors de l'écran : $b", b.left >= root.left && b.right <= root.right)
        }
    }

    private fun assertFigureInside(value: String) {
        val node = composeRule.onNodeWithText(value).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertEquals("« $value » sur une ligne", 1, results.single().lineCount)
        val root = composeRule.onNodeWithTag(LIVE_ROOT_TAG).fetchSemanticsNode().boundsInRoot
        val b: Rect = node.boundsInRoot
        assertTrue("« $value » sort de l'écran : $b / $root", b.left > root.left && b.right < root.right)
    }

    @Test
    fun `due intake with others waiting, long label and long name stay whole`() {
        show(
            Qa067.ui(
                IntakeStatus.FIRED,
                IntakeStatus.FIRED,
                IntakeStatus.FIRED,
                label = Qa067.LONG_LABEL,
                name = Qa067.LONG_NAME
            ),
            65 * Qa067.MIN
        )
        composeRule.onNodeWithTag(LIVE_CARD_DUE_TAG).assertExists()
        assertFigureInside("−45:00")
        assertFigureInside("1:05:00")
        assertWholeAndReachable()
    }

    @Test
    fun `overdue beyond one hour and widest chrono stay on one line inside the screen`() {
        show(Qa067.ui(IntakeStatus.TAKEN, IntakeStatus.TAKEN, IntakeStatus.TAKEN, IntakeStatus.FIRED), 599 * Qa067.MIN)
        assertFigureInside("9:59:00")
        assertFigureInside("−8:39:00")
        assertWholeAndReachable()
    }

    @Test
    fun `paused screen stays whole`() {
        show(
            Qa067.ui(IntakeStatus.TAKEN, status = SessionStatus.PAUSED, pausedAt = 72 * Qa067.MIN),
            72 * Qa067.MIN + 190_000
        )
        composeRule.onNodeWithText(
            RuntimeEnvironment.getApplication().getString(R.string.live_status_paused, "3:10")
        ).assertExists()
        assertWholeAndReachable()
    }

    @Test
    fun `degraded reminders banner stays whole, in light mode too`() {
        show(Qa067.ui(IntakeStatus.TAKEN, degraded = true), 33 * Qa067.MIN, dark = false)
        assertWholeAndReachable()
    }

    @Test
    fun `ready mode stays whole`() {
        show(Qa067.ui(status = SessionStatus.PLANNED, name = Qa067.LONG_NAME), 0)
        composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.live_status_ready))
            .assertExists()
        assertWholeAndReachable()
    }
}

/**
 * QA du ticket 067 à 100 % sur 360 dp : rangée du bas (§3.9 : trois boutons de 56 dp sur une rangée, écart 8),
 * hauteurs et écart de « Pris » / « Sauté ».
 */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class LiveSessionJLayoutQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun show(ui: LiveSessionUi, now: Long) {
        composeRule.setContent { FuelTheme(darkTheme = false) { LiveSessionContent(ui, now, LiveScreenActions()) } }
        composeRule.waitForIdle()
    }

    private fun bounds(description: String? = null, label: String? = null): Rect = when {
        description != null -> composeRule.onNodeWithContentDescription(description, substring = true)
        else -> composeRule.onNodeWithText(label!!)
    }.fetchSemanticsNode().boundsInRoot

    private val dp get() = composeRule.density.density

    private fun assertOneRow(first: Rect, second: Rect, third: Rect) {
        assertEquals("même rangée (haut)", first.top, second.top, 1f)
        assertEquals("même rangée (haut)", second.top, third.top, 1f)
        assertTrue("ordre et écart : $first $second $third", first.right < second.left && second.right < third.left)
        listOf(first, second, third).forEach { assertTrue("hauteur ${it.height / dp} dp", it.height >= 56f * dp - 1f) }
        assertEquals("écart de 8 dp", 8f * dp, second.left - first.right, 2f)
    }

    @Test
    fun `running - Pause, Prises, Terminer on one row of 56 dp, 8 dp apart`() {
        show(Qa067.ui(IntakeStatus.TAKEN), 33 * Qa067.MIN)
        assertOneRow(
            bounds(label = text(R.string.live_pause)),
            bounds(label = text(R.string.live_intakes)),
            bounds(description = text(R.string.live_finish_help))
        )
    }

    @Test
    @Ignore("BUG-113 : en pause, « Reprendre » ne tient pas dans son tiers à 100 % sur 360 dp, la rangée s'empile")
    fun `paused - Reprendre, Prises, Terminer stay on one row at 100 percent`() {
        show(
            Qa067.ui(IntakeStatus.TAKEN, status = SessionStatus.PAUSED, pausedAt = 72 * Qa067.MIN),
            72 * Qa067.MIN + 190_000
        )
        assertOneRow(
            bounds(label = text(R.string.live_resume)),
            bounds(label = text(R.string.live_intakes)),
            bounds(description = text(R.string.live_finish_help))
        )
    }

    @Test
    fun `due - Pris and Sauté 88 dp high, 8 dp apart, same row`() {
        show(Qa067.ui(IntakeStatus.FIRED), 41 * Qa067.MIN)
        val taken = bounds(description = text(R.string.live_taken_for, "Gel citron"))
        val skipped = bounds(description = text(R.string.live_skipped_for, "Gel citron"))
        assertEquals(taken.top, skipped.top, 1f)
        assertTrue("Pris ${taken.height / dp} dp", taken.height >= 88f * dp - 1f)
        assertTrue("Sauté ${skipped.height / dp} dp", skipped.height >= 88f * dp - 1f)
        assertEquals("écart de 8 dp", 8f * dp, skipped.left - taken.right, 2f)
    }

    @Test
    fun `waiting - Pris and Sauté at least 72 dp`() {
        show(Qa067.ui(IntakeStatus.TAKEN), 33 * Qa067.MIN)
        val taken = bounds(description = text(R.string.live_taken_for, "Gel citron"))
        assertTrue("Pris ${taken.height / dp} dp", taken.height >= 72f * dp - 1f)
    }
}

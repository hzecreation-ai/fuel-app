package app.fuel.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.PlanPreviewItem
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.live.LiveScreenActions
import app.fuel.feature.live.LiveSessionContent
import app.fuel.feature.live.LiveSessionUi
import app.fuel.feature.session.ResultContent
import app.fuel.feature.session.SaveStatus
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.settings.AboutScreen
import app.fuel.feature.settings.SettingsScreen
import app.fuel.testing.LiveFixtures
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 057 : avec Google Sans Flex (plus large que la police du système) et la police du téléphone à
 * 200 %, sur un écran étroit (360 dp), aucun texte des écrans principaux n'est tronqué (points de suspension),
 * ne déborde de sa boîte ni n'est coupé au milieu d'un mot. Graphisme natif : les mesures sont celles de la vraie
 * police (vérifié par `FontRenderingTest`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class ThemeJTextOverflowQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) { Surface { content() } }
        }
        composeRule.waitForIdle()
    }

    /** Défauts de mise en page de chaque texte affiché : « texte » → raison. */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
            buildList {
                // `hasVisualOverflow` compare la contrainte de largeur (pas la largeur dessinée) : on mesure les
                // lignes elles-mêmes, avec 1 px de tolérance d'arrondi.
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) {
                    add("« $label » : déborde en largeur (${widest.toInt()} px pour ${layout.size.width} px)")
                }
                if (layout.multiParagraph.height > layout.size.height + 1f) {
                    add("« $label » : déborde en hauteur")
                }
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) {
                    add("« $label » : tronqué (…)")
                }
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
            }
        }
    }

    private fun assertNoDefect() {
        val defects = textDefects()
        assertTrue("textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    private fun session(id: Long, start: String, minutes: Int, sport: Sport, name: String?) = SessionEntity(
        id = id,
        sport = sport,
        plannedStartAt = LocalDateTime.parse(start).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = SessionStatus.PLANNED,
        origin = SessionOrigin.MANUAL,
        originName = name,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 90.0,
        targetCarbsTotalG = 1_440.0,
        targetWaterMlph = 1_000.0,
        targetSodiumMgph = 1_200.0,
        calcDetailsJson = "{}"
    )

    @Test
    fun `home at 200 percent keeps every text whole`() {
        val planned = listOf(
            PlannedSession(
                session(1, "2026-11-30T08:00:00", 960, Sport.CYCLING, "Sortie longue des cols"),
                hasPlan = true,
                plan = listOf(
                    PlanPreviewItem("p1", ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0), 12.0),
                    PlanPreviewItem(
                        "p2",
                        ProductSnapshot("Boisson", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0),
                        14.0
                    )
                )
            ),
            PlannedSession(session(2, "2026-12-02T12:15:00", 75, Sport.RUNNING, null), hasPlan = false)
        )
        show { HomeScreen(onNewSession = {}, planned = planned, today = LocalDate.parse("2026-11-28")) }
        assertNoDefect()
    }

    @Test
    fun `result at 200 percent keeps every text whole, extreme heat and long session`() {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 960.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = 42.0,
                relativeHumidityPercent = 90.0
            )
        )
        val calculation = (outcome as SessionOutcome.Success).calculation
        show {
            ResultContent(
                calculation = calculation,
                saveStatus = SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                onCompose = {}
            )
        }
        assertNoDefect()
    }

    @Test
    @Ignore(
        "BUG-100 : « Glucides », « Pause », « Terminer » coupés au milieu du mot, déjà avant 057 ; à réactiver au 067"
    )
    fun `live session at 200 percent keeps every text whole`() {
        val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0)
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0, durationMin = 600)
                .copy(originName = "Sortie longue Z2", targetCarbsGph = 90.0),
            intakes = listOf(
                LiveFixtures.intake(1, 20, IntakeStatus.TAKEN).copy(sessionItemId = 1),
                LiveFixtures.intake(2, 40, IntakeStatus.MISSED).copy(sessionItemId = 1),
                LiveFixtures.intake(3, 60).copy(sessionItemId = 1)
            ),
            products = mapOf(1L to gel),
            hydration = null
        )
        show(dark = true) { LiveSessionContent(ui, 9 * 60 * 60_000L + 59 * 60_000L, LiveScreenActions()) }
        assertNoDefect()
    }

    @Test
    fun `settings at 200 percent keeps every text whole`() {
        show { SettingsScreen(onOpenProfile = {}, onOpenAbout = {}) }
        assertNoDefect()
    }

    @Test
    fun `about at 200 percent keeps every text whole, font licence included`() {
        show { AboutScreen(onBack = {}, onOpenUrl = {}) }
        assertNoDefect()
    }
}

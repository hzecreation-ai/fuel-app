package app.fuel.feature.fueling

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanEvaluation
import app.fuel.engine.composition.PlanLine
import app.fuel.feature.session.SessionCalculation
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.cappedAtSoftCapText
import app.fuel.feature.session.planWarningText
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.waitFor
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA de BUG-172 et de la suite du 097 (docs/tests.md §85) : seuils limites de l'alerte du ravito selon la courbe
 * « intestin entraîné », plafond conservé quand les cibles enregistrées priment, alerte réelle sur l'écran « Composer le
 * ravito » et dans la confirmation d'enregistrement, lisibilité à 200 % sur 360 dp en **rendu natif** (mesure réelle des
 * polices, ce que le test du développeur ne fait pas).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
class SessionCarbsSoftCapQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val resources = RuntimeEnvironment.getApplication().resources
    private val nbsp = ' '
    private val viewModels = ViewModelTracker()
    private var db: FuelDatabase? = null
    private val scale = mutableFloatStateOf(1f)

    @After
    fun tearDown() {
        viewModels.stopAll()
        db?.close()
    }

    private fun ride(minutes: Double, intensityFactor: Double, trainedGut: Boolean = false) = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = minutes,
        ftpWatts = 300.0,
        intensityFactor = intensityFactor,
        trainedGut = trainedGut
    )

    private fun calc(request: SessionRequest) =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation

    private fun targets(calculation: SessionCalculation) =
        SessionTargets.of(calculation.toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL))

    private fun evaluate(targets: CompositionTargets, gramsPerHour: Double): PlanEvaluation {
        val lines = listOf(PlanLine(FuelItem("carbs", gramsPerHour), targets.durationHours))
        return (PlanComposer().evaluate(lines, targets) as EngineResult.Success).value
    }

    private fun alerts(targets: CompositionTargets, gramsPerHour: Double) =
        WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(targets, gramsPerHour).warnings

    // --- Seuils limites ---

    /** QA-172-01 : intestin entraîné, 3 h (plafond 120) ⇒ seuil 132 g/h (règle min(120, P) + 10 %), texte « (120 g/h) ». */
    @Test
    fun `trained gut beyond 2 h 30 alerts above 132 g per hour`() {
        val calculation = calc(ride(180.0, 0.85, trainedGut = true))
        val t = targets(calculation).targets
        assertEquals(120.0, t.sessionCarbsSoftCapGramsPerHour!!, 1e-9)
        assertFalse(alerts(t, 132.0))
        assertTrue(alerts(t, 133.0))
        val text = WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP.planWarningText(
            resources,
            evaluate(t, 133.0),
            calculation.parameters
        )
        assertTrue(text, text.startsWith("Ton ravito prévoit 133${nbsp}g/h") && "(120${nbsp}g/h)" in text)
    }

    /** QA-172-02 : intestin entraîné 1 h 30 (plafond 72) ⇒ 79 g/h sans alerte, 80 g/h avec (seuil 79,2). */
    @Test
    fun `trained gut 1 h 30 alerts above 79 point 2 g per hour`() {
        val t = targets(calc(ride(90.0, 0.95, trainedGut = true))).targets
        assertEquals(72.0, t.sessionCarbsSoftCapGramsPerHour!!, 1e-9)
        assertFalse(alerts(t, 79.0))
        assertTrue(alerts(t, 80.0))
    }

    /** QA-172-03 : non entraîné 1 h 30 (plafond 66,7) ⇒ seuil 73,3 ; le texte arrondit le plafond à 67 g/h. */
    @Test
    fun `untrained 1 h 30 alerts above 73 point 3 and rounds the cap in the text`() {
        val calculation = calc(ride(90.0, 0.95))
        val t = targets(calculation).targets
        assertEquals(200.0 / 3.0, t.sessionCarbsSoftCapGramsPerHour!!, 1e-9)
        assertFalse(alerts(t, 73.0))
        assertTrue(alerts(t, 74.0))
        val text = WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP.planWarningText(
            resources,
            evaluate(t, 74.0),
            calculation.parameters
        )
        assertTrue(text, "(67${nbsp}g/h)" in text)
    }

    /** QA-172-04 : cibles enregistrées différentes du calcul refait (source SAVED) ⇒ le plafond de la séance reste fourni. */
    @Test
    fun `saved targets still carry the session cap`() {
        val calculation = calc(ride(60.0, 0.95))
        val entity = calculation.toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL)
        val saved = SessionTargets.of(entity.copy(targetCarbsGph = 55.0))
        assertEquals(TargetsSource.SAVED, saved.source)
        assertEquals(60.0, saved.targets.sessionCarbsSoftCapGramsPerHour!!, 1e-9)
    }

    /** QA-172-05 : la courbe entraînée suit exactement la droite 60 → 120 entre 1 h 15 et 2 h 30 (pas de palier). */
    @Test
    fun `trained gut curve is the straight line between 1 h 15 and 2 h 30`() {
        val cycling = EngineParameters.DEFAULT.cycling
        for (minutes in 75..150) {
            val hours = minutes / 60.0
            val expected = 60.0 + (hours - 1.25) * 60.0 / 1.25
            assertEquals("$minutes min", expected, cycling.softCapAt(hours, trainedGut = true), 1e-9)
        }
    }

    // --- Écran réel, rendu natif ---

    /**
     * QA-172-06 : vélo 1 h IF 0,95 (cible 60 g/h), 4 gels de 25 g ⇒ l'alerte chiffrée est affichée sous le plan et
     * reprise dans la confirmation d'enregistrement ; à 200 % sur 360 dp, aucun texte coupé, tronqué ni débordant.
     */
    @Test
    fun `fueling screen shows the alert with its values and the save dialog stays whole at 200 percent`() {
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        db = database
        val sessions = SessionRepository(database.sessionDao())
        val products = ProductRepository(database.productDao())
        val sessionId = runBlocking {
            products.add(ProductEntity(name = "Gel test", type = ProductType.GEL, carbsG = 25.0, fructoseRatio = 0.4))
            sessions.create(calc(ride(60.0, 0.95)).toSessionEntity(0L, WeatherSource.NONE))
        }
        val viewModel = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(database.planTemplateDao()),
                SavedStateHandle()
            )
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.floatValue)) {
                FuelTheme { FuelingRoute(viewModel, onExit = {}) }
            }
        }
        composeRule.waitFor {
            viewModel.state.value.evaluation != null && viewModel.state.value.ownProducts.isNotEmpty()
        }
        val gel = viewModel.state.value.ownProducts.first { it.name == "Gel test" }
        composeRule.runOnIdle { repeat(4) { viewModel.addProduct(gel) } }
        composeRule.waitFor { viewModel.state.value.evaluation?.perHour?.carbsGrams == 100.0 }

        val expected = "Ton ravito prévoit 100${nbsp}g/h, au-dessus du plafond conseillé pour cette sortie " +
            "(60${nbsp}g/h). Au-delà, ton intestin risque de ne pas suivre. Si c'est voulu, teste d'abord ces " +
            "quantités à l'entraînement."
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in viewModel.state.value.excessWarnings)
        composeRule.waitForIdle()
        assertTrue(
            "alerte affichée sous le plan",
            composeRule.onAllNodesWithText(expected, substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        )

        scale.floatValue = 2f
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText(resources.getString(R.string.fueling_save)) and hasClickAction())
            .onFirst().performClick()
        composeRule.waitForIdle()
        assertTrue(
            "alerte reprise dans la confirmation",
            composeRule.onAllNodesWithText("• $expected", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        )
        val defects = textDefects()
        assertTrue("textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    /** QA-172-07 : les quatre variantes « plafonné » (dont « 120 g/h ») et l'alerte, rendu natif à 200 % sur 360 dp. */
    @Test
    fun `capped variants and the alert stay whole at 200 percent with native fonts`() {
        val texts = listOf(
            calc(ride(60.0, 0.95)).cappedAtSoftCapText(resources),
            calc(ride(180.0, 0.76)).cappedAtSoftCapText(resources),
            calc(ride(300.0, 0.85, trainedGut = true)).cappedAtSoftCapText(resources),
            calc(
                SessionRequest(
                    sport = Sport.RUNNING,
                    intensityMode = IntensityMode.LEVEL,
                    durationMinutes = 300.0,
                    level = app.fuel.engine.IntensityLevel.RACE
                )
            ).cappedAtSoftCapText(resources),
            "• " + WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP.planWarningText(
                resources,
                evaluate(targets(calc(ride(180.0, 0.85, trainedGut = true))).targets, 133.0),
                EngineParameters.DEFAULT
            )
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme {
                    Surface {
                        Column(
                            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = FuelDimens.screenMargin)
                        ) {
                            texts.forEach { InfoBlock(variant = InfoBlockVariant.Warning, text = it) }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val defects = textDefects()
        assertTrue("textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    /** Défauts de mise en page de chaque texte (même méthode que `FuelingJQaTest`). */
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
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
            }
        }
    }
}

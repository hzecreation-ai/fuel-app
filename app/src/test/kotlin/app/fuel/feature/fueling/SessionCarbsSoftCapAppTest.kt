package app.fuel.feature.fueling

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.CyclingParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanEvaluation
import app.fuel.engine.composition.PlanLine
import app.fuel.feature.session.CappedTextVariant
import app.fuel.feature.session.cappedAtSoftCapText
import app.fuel.feature.session.cappedTextVariant
import app.fuel.feature.session.planWarningText
import app.fuel.feature.session.text
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-172 et suite du 097 (décisions du porteur du 02/12/2026) : plafond de la séance transmis au ravito, texte de
 * l'alerte du plan, quatre variantes du texte « plafonné », lisibilité à 200 % sur 360 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SessionCarbsSoftCapAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources = RuntimeEnvironment.getApplication().resources
    private val nbsp = ' '

    private fun ride(minutes: Double, intensityFactor: Double, trainedGut: Boolean = false) = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = minutes,
        ftpWatts = 300.0,
        intensityFactor = intensityFactor,
        trainedGut = trainedGut
    )

    private val run5h = SessionRequest(
        sport = Sport.RUNNING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = 300.0,
        level = IntensityLevel.RACE
    )

    private fun calc(request: SessionRequest, parameters: EngineParameters = EngineParameters.DEFAULT) =
        (SessionCalculator(parameters).calculate(request) as SessionOutcome.Success).calculation

    private fun targets(calculation: SessionCalculation, engineVersion: Int? = null): CompositionTargets {
        val session = calculation.toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL)
        return SessionTargets.of(engineVersion?.let { session.copy(engineVersion = it) } ?: session).targets
    }

    /** Plan à la main de [gramsPerHour] g/h sur la durée des cibles. */
    private fun evaluate(targets: CompositionTargets, gramsPerHour: Double): PlanEvaluation {
        val lines = listOf(PlanLine(FuelItem("carbs", gramsPerHour), targets.durationHours))
        return (PlanComposer().evaluate(lines, targets) as EngineResult.Success).value
    }

    private fun alert(gramsPerHour: Int, capGramsPerHour: Int) =
        "Ton ravito prévoit $gramsPerHour${nbsp}g/h, au-dessus du plafond conseillé pour cette sortie " +
            "($capGramsPerHour${nbsp}g/h). Au-delà, ton intestin risque de ne pas suivre. Si c'est voulu, teste " +
            "d'abord ces quantités à l'entraînement."

    // --- BUG-172 : alerte du plan au-dessus du plafond de la séance ---

    /** CA : vélo 1 h (plafond 60), ravito à la main 100 g/h ⇒ alerte avec 100 et 60 ; 65 g/h ⇒ pas d'alerte. */
    @Test
    fun `cycling 1 h warns above its 60 g per hour cap`() {
        val calculation = calc(ride(60.0, 0.95))
        assertEquals(60.0, calculation.carbs.values.targetGramsPerHour, 1e-9)
        val targets = targets(calculation)
        assertEquals(60.0, targets.sessionCarbsSoftCapGramsPerHour!!, 1e-9)

        val above = evaluate(targets, 100.0)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in above.warnings)
        assertEquals(
            alert(100, 60),
            WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP.planWarningText(resources, above, calculation.parameters)
        )
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(targets, 65.0).warnings)
    }

    /** CA : course 5 h à 110 g/h ⇒ alerte avec 90. */
    @Test
    fun `running 5 h warns with its 90 g per hour cap`() {
        val calculation = calc(run5h)
        val targets = targets(calculation)
        assertEquals(90.0, targets.sessionCarbsSoftCapGramsPerHour!!, 1e-9)
        val evaluation = evaluate(targets, 110.0)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluation.warnings)
        assertEquals(
            alert(110, 90),
            WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP.planWarningText(resources, evaluation, calculation.parameters)
        )
    }

    /** Vélo sans capteur : plafond de la matrice (90 g/h). */
    @Test
    fun `cycling without power uses the 90 g per hour cap`() {
        val request = SessionRequest(
            sport = Sport.CYCLING,
            intensityMode = IntensityMode.LEVEL,
            durationMinutes = 60.0,
            level = IntensityLevel.TEMPO
        )
        assertEquals(90.0, targets(calc(request)).sessionCarbsSoftCapGramsPerHour!!, 1e-9)
    }

    /** CA : séance enregistrée avant (v6) ⇒ pas de plafond de séance, seuil 120 g/h. */
    @Test
    fun `a version 6 session keeps the 120 g per hour threshold`() {
        val calculation = calc(ride(60.0, 0.95))
        val targets = targets(calculation, engineVersion = 6)
        assertNull(targets.sessionCarbsSoftCapGramsPerHour)
        val evaluation = evaluate(targets, 100.0)
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluation.warnings)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(targets, 121.0).warnings)
        assertEquals(
            alert(121, 120),
            WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP.planWarningText(
                resources,
                evaluate(targets, 121.0),
                calculation.parameters
            )
        )
    }

    /** Paramètres enregistrés illisibles : pas de plafond de séance (on ne devine pas celui d'origine). */
    @Test
    fun `unreadable parameters give no session cap`() {
        val session = calc(
            ride(60.0, 0.95)
        ).toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL)
        assertNull(SessionTargets.of(session.copy(paramsJson = "{not json")).targets.sessionCarbsSoftCapGramsPerHour)
        assertNull(SessionTargets.of(session.copy(inputsJson = "")).targets.sessionCarbsSoftCapGramsPerHour)
    }

    // --- Quatre variantes du texte « plafonné » ---

    private fun cappedText(calculation: SessionCalculation): String {
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in calculation.warnings)
        return WarningCode.CAPPED_AT_SOFT_CAP.text(resources, calculation)
    }

    /** A : vélo ≤ 1 h 15, case cochée ou non. */
    @Test
    fun `variant A for a short ride, gut setting or not`() {
        val expected = "Ta cible est ramenée à 60${nbsp}g/h, le plafond conseillé pour une sortie de cette durée : " +
            "sur un effort court, prendre plus n'apporte pas d'énergie en plus et charge ton intestin."
        listOf(false, true).forEach { trained ->
            val calculation = calc(ride(60.0, 0.95, trained))
            assertEquals(CappedTextVariant.SHORT_EFFORT, calculation.cappedTextVariant())
            assertEquals(expected, cappedText(calculation))
        }
        assertEquals(CappedTextVariant.SHORT_EFFORT, calc(ride(75.0, 0.95)).cappedTextVariant())
    }

    /** B : vélo, case non cochée, la case changerait le plafond (3 h : 90 contre 120 g/h). */
    @Test
    fun `variant B when the gut setting would raise the cap`() {
        val calculation = calc(ride(180.0, 0.76))
        assertEquals(CappedTextVariant.TRAINED_GUT_WOULD_HELP, calculation.cappedTextVariant())
        assertEquals(
            "Ta cible est ramenée à 90${nbsp}g/h, le plafond conseillé pour une sortie de cette durée : au-delà, ton " +
                "intestin risque de ne pas suivre. Si tu t'es habitué à de forts apports sans troubles digestifs, " +
                "indique-le dans ton profil.",
            cappedText(calculation)
        )
        // 1 h 30 : 66,7 contre 72 g/h, la case changerait aussi le plafond.
        assertEquals(CappedTextVariant.TRAINED_GUT_WOULD_HELP, calc(ride(90.0, 0.95)).cappedTextVariant())
    }

    /** C : vélo, case cochée (2 h : 96 g/h ; 5 h : 120 g/h). */
    @Test
    fun `variant C with a trained gut`() {
        val twoHours = calc(ride(120.0, 0.95, trainedGut = true))
        assertEquals(CappedTextVariant.TRAINED_GUT, twoHours.cappedTextVariant())
        assertEquals(
            "Ta cible est ramenée à 96${nbsp}g/h, le plafond conseillé pour cette durée, même avec un intestin " +
                "entraîné : au-delà, tu t'exposes à des troubles digestifs.",
            cappedText(twoHours)
        )
        val fiveHours = calc(ride(300.0, 0.85, trainedGut = true))
        assertTrue(cappedText(fiveHours).startsWith("Ta cible est ramenée à 120${nbsp}g/h"))
    }

    /** Hypothèse : séance v6 (plafond fixe 120 g/h, la case ne change rien) ⇒ variante C, pas « effort court ». */
    @Test
    fun `legacy fixed cap uses variant C`() {
        val legacy = EngineParameters.DEFAULT.copy(cycling = CyclingParameters())
        val calculation = calc(ride(300.0, 0.85), legacy)
        assertEquals(CappedTextVariant.TRAINED_GUT, calculation.cappedTextVariant())
        assertTrue(cappedText(calculation).startsWith("Ta cible est ramenée à 120${nbsp}g/h"))
    }

    /** D : course ou trail (la matrice par défaut ne dépasse pas 90 g/h : texte vérifié directement). */
    @Test
    fun `variant D for running and trail`() {
        val running = calc(run5h)
        assertEquals(CappedTextVariant.RUNNING, running.cappedTextVariant())
        assertEquals(
            "Ta cible est ramenée à 90${nbsp}g/h, le plafond conseillé : à pied, ton intestin tolère " +
                "moins bien de forts apports.",
            running.cappedAtSoftCapText(resources)
        )
        assertEquals(CappedTextVariant.RUNNING, calc(run5h.copy(sport = Sport.TRAIL)).cappedTextVariant())
    }

    /** Les autres avertissements gardent leur texte. */
    @Test
    fun `other warnings keep their text`() {
        val calculation = calc(ride(60.0, 0.95))
        WarningCode.entries.filter { it != WarningCode.CAPPED_AT_SOFT_CAP }.forEach { code ->
            assertEquals(code.text(resources, calculation.parameters), code.text(resources, calculation))
        }
    }

    // --- Lisibilité : 200 % sur 360 dp, aucun mot coupé ---

    @Test
    fun `texts are not cut at 200 percent on 360 dp`() {
        val above = evaluate(targets(calc(ride(60.0, 0.95))), 100.0)
        val texts = listOf(
            cappedText(calc(ride(60.0, 0.95))),
            cappedText(calc(ride(180.0, 0.76))),
            cappedText(calc(ride(120.0, 0.95, trainedGut = true))),
            calc(run5h).cappedAtSoftCapText(resources),
            "• " + WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP.planWarningText(
                resources,
                above,
                EngineParameters.DEFAULT
            )
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme {
                    Surface {
                        // Défilement comme à l'écran : 5 blocs longs à 200 % ne tiennent pas sur 780 dp (BUG-198).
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
        assertEquals(emptyList<String>(), textDefects())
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

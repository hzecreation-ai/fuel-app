package app.fuel.feature.session

import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.CalcStep
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.components.InfoBlockVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Règles d'affichage du résultat et du détail du calcul (ticket 065). */
class ResultScreenModelTest {
    private fun step(id: StepId) = CalcStep(id, 1.0, StepUnit.GRAMS_PER_HOUR)

    @Test
    fun `only the weight loss beyond tolerance is a safety block, every other warning is yellow`() {
        // Décision du PO du 02/12/2026, parcourue sur tous les codes du moteur.
        WarningCode.entries.forEach { code ->
            val expected = if (code == WarningCode.EXPECTED_LOSS_ABOVE_TARGET) {
                InfoBlockVariant.Safety
            } else {
                InfoBlockVariant.Warning
            }
            assertEquals(code.name, expected, ResultScreenModel.warningVariant(code))
        }
    }

    @Test
    fun `health warnings are the safety ones and heat, every code checked`() {
        WarningCode.entries.forEach { code ->
            val expected = code == WarningCode.EXPECTED_LOSS_ABOVE_TARGET || code == WarningCode.HEAT_STRESS
            assertEquals(code.name, expected, ResultScreenModel.isHealthWarning(code))
        }
    }

    @Test
    fun `health warnings come first with safety on top, the others keep the engine order`() {
        val warnings = listOf(
            WarningCode.CAPPED_AT_SOFT_CAP,
            WarningCode.HEAT_STRESS,
            WarningCode.WATER_LIMITED_BY_SWEAT_LOSS,
            WarningCode.EXPECTED_LOSS_ABOVE_TARGET
        )
        assertEquals(
            listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET, WarningCode.HEAT_STRESS),
            ResultScreenModel.healthWarnings(warnings)
        )
        assertEquals(
            listOf(WarningCode.CAPPED_AT_SOFT_CAP, WarningCode.WATER_LIMITED_BY_SWEAT_LOSS),
            ResultScreenModel.otherWarnings(warnings)
        )
    }

    @Test
    fun `hydration steps are split into water and sodium, engine order kept`() {
        val carbs = listOf(step(StepId.DURATION), step(StepId.TARGET_PER_HOUR), step(StepId.TOTAL))
        val hydration = listOf(
            step(StepId.TEMPERATURE),
            step(StepId.SWEAT_RATE),
            step(StepId.WATER_TARGET_PER_HOUR),
            step(StepId.WATER_TOTAL),
            step(StepId.SWEAT_SODIUM_CONCENTRATION),
            step(StepId.SODIUM_NEEDED_PER_HOUR),
            step(StepId.SODIUM_FLOOR),
            step(StepId.SODIUM_TARGET_PER_HOUR),
            step(StepId.SODIUM_TOTAL)
        )

        val sections = ResultScreenModel.detailSections(carbs, hydration)

        assertEquals(listOf(Nutrient.CARBS, Nutrient.WATER, Nutrient.SODIUM), sections.map { it.nutrient })
        assertEquals(carbs, sections[0].steps)
        assertEquals(
            listOf(StepId.TEMPERATURE, StepId.SWEAT_RATE, StepId.WATER_TARGET_PER_HOUR, StepId.WATER_TOTAL),
            sections[1].steps.map { it.id }
        )
        assertEquals(
            listOf(
                StepId.SWEAT_SODIUM_CONCENTRATION,
                StepId.SODIUM_NEEDED_PER_HOUR,
                StepId.SODIUM_FLOOR,
                StepId.SODIUM_TARGET_PER_HOUR,
                StepId.SODIUM_TOTAL
            ),
            sections[2].steps.map { it.id }
        )
        // Aucune étape perdue ni dupliquée.
        assertEquals(carbs.size + hydration.size, sections.sumOf { it.steps.size })
    }

    @Test
    fun `empty sections are left out`() {
        val sections = ResultScreenModel.detailSections(emptyList(), listOf(step(StepId.WATER_TOTAL)))
        assertEquals(listOf(Nutrient.WATER), sections.map { it.nutrient })
    }

    @Test
    fun `real calculation gives three sections with every step`() {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = app.fuel.engine.Sport.CYCLING,
                intensityMode = app.fuel.data.model.IntensityMode.LEVEL,
                durationMinutes = 150.0,
                level = app.fuel.engine.IntensityLevel.TEMPO
            )
        )
        val calc = (outcome as SessionOutcome.Success).calculation
        val sections = ResultScreenModel.detailSections(calc.carbs.steps, calc.hydration.steps)
        assertEquals(listOf(Nutrient.CARBS, Nutrient.WATER, Nutrient.SODIUM), sections.map { it.nutrient })
        assertEquals(calc.carbs.steps.size + calc.hydration.steps.size, sections.sumOf { it.steps.size })
    }

    @Test
    fun `compose replaces save only once the session is saved and composing is possible`() {
        assertEquals(ResultPrimaryAction.Compose, ResultScreenModel.primaryAction(SaveStatus.SAVED, canCompose = true))
        assertEquals(ResultPrimaryAction.Save, ResultScreenModel.primaryAction(SaveStatus.SAVED, canCompose = false))
        assertEquals(ResultPrimaryAction.Save, ResultScreenModel.primaryAction(SaveStatus.NEW, canCompose = true))
        assertEquals(ResultPrimaryAction.Save, ResultScreenModel.primaryAction(SaveStatus.CHANGED, canCompose = true))
    }

    @Test
    fun `save is enabled only when something is to be saved and nothing is in progress`() {
        assertTrue(ResultScreenModel.saveEnabled(SaveStatus.NEW, saving = false))
        assertTrue(ResultScreenModel.saveEnabled(SaveStatus.CHANGED, saving = false))
        assertFalse(ResultScreenModel.saveEnabled(SaveStatus.SAVED, saving = false))
        assertFalse(ResultScreenModel.saveEnabled(SaveStatus.NEW, saving = true))
    }
}

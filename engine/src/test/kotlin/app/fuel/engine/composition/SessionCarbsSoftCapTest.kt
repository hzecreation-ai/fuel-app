package app.fuel.engine.composition

import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.WarningCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * BUG-172 (décision du porteur du 02/12/2026) : l'alerte `PLANNED_CARBS_ABOVE_SOFT_CAP` suit le plafond de la séance
 * (min(120 g/h, plafond) + 10 %) quand les cibles le portent ; sans lui (séance enregistrée avant), seuil à 120 g/h.
 * La proposition automatique n'est pas bridée.
 */
class SessionCarbsSoftCapTest {
    private val composer = PlanComposer()
    private val gel = FuelItem("gel", 25.0)

    /** Plan de [gramsPerHour] g/h : une unité de [gramsPerHour] g par heure. */
    private fun evaluate(gramsPerHour: Double, hours: Double, target: Double, sessionCap: Double?): PlanEvaluation {
        val lines = listOf(PlanLine(FuelItem("carbs", gramsPerHour), hours))
        val result = composer.evaluate(
            lines,
            CompositionTargets(hours, target, sessionCarbsSoftCapGramsPerHour = sessionCap)
        )
        assertTrue(result is EngineResult.Success, "expected success, got $result")
        return (result as EngineResult.Success).value
    }

    /** CA : vélo 1 h (plafond 60 g/h), ravito à la main de 100 g/h ⇒ alerte, valeurs 100 et 60. */
    @Test
    fun `cycling 1 h with a manual plan at 100 g per hour warns with 100 and 60`() {
        val result = composer.evaluate(
            listOf(PlanLine(gel, 4.0)),
            CompositionTargets(1.0, 60.0, sessionCarbsSoftCapGramsPerHour = 60.0)
        )
        val evaluation = (result as EngineResult.Success).value
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluation.warnings)
        assertEquals(100.0, evaluation.perHour.carbsGrams, 1e-9)
        assertEquals(60.0, evaluation.carbsSoftCapGramsPerHour, 1e-9)
    }

    /** CA : même séance à 65 g/h ⇒ pas d'alerte (seuil 66 g/h) ; la limite est stricte. */
    @Test
    fun `cycling 1 h at 65 g per hour does not warn`() {
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(65.0, 1.0, 60.0, 60.0).warnings)
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(66.0, 1.0, 60.0, 60.0).warnings)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(66.1, 1.0, 60.0, 60.0).warnings)
    }

    /** CA : course 5 h (plafond 90 g/h) à 110 g/h ⇒ alerte avec 90 ; 99 g/h (90 + 10 %) ⇒ pas d'alerte. */
    @Test
    fun `running 5 h at 110 g per hour warns with 90`() {
        val evaluation = evaluate(110.0, 5.0, 90.0, 90.0)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluation.warnings)
        assertEquals(110.0, evaluation.perHour.carbsGrams, 1e-9)
        assertEquals(90.0, evaluation.carbsSoftCapGramsPerHour, 1e-9)
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(99.0, 5.0, 90.0, 90.0).warnings)
    }

    /** CA : séance enregistrée avant (sans plafond de séance) ⇒ seuil 120 g/h, sans marge, comme en v6. */
    @Test
    fun `targets without a session cap keep the 120 g per hour threshold`() {
        val under = evaluate(120.0, 1.0, 60.0, null)
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in under.warnings)
        assertEquals(120.0, under.carbsSoftCapGramsPerHour, 0.0)
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(100.0, 1.0, 60.0, null).warnings)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(121.0, 1.0, 60.0, null).warnings)
    }

    /** Un plafond de séance au-dessus de 120 g/h est ramené à 120 g/h (plafond du ravito). */
    @Test
    fun `session cap above 120 is bounded by the composition cap`() {
        val evaluation = evaluate(130.0, 1.0, 120.0, 150.0)
        assertEquals(120.0, evaluation.carbsSoftCapGramsPerHour, 0.0)
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluation.warnings)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in evaluate(133.0, 1.0, 120.0, 150.0).warnings)
    }

    /** Le plafond de séance ne change ni la jauge ni les autres contrôles. */
    @Test
    fun `session cap changes nothing but the carbs alert`() {
        val with = evaluate(100.0, 1.0, 60.0, 60.0)
        val without = evaluate(100.0, 1.0, 60.0, null)
        assertEquals(without.gauges, with.gauges)
        assertEquals(
            without.warnings,
            with.warnings.filterNot { it == WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP }
        )
    }

    /**
     * La proposition automatique n'est pas bridée par le plafond de séance : même plan avec ou sans lui ; si elle
     * dépasse le seuil (favori unique de 70 g pour une cible de 60 g/h sur 1 h), la même alerte s'affiche.
     */
    @Test
    fun `automatic proposal is unchanged and carries the alert when it exceeds the threshold`() {
        val bar = FuelItem("bar", 70.0)
        val with = composer.proposePlan(
            listOf(bar),
            CompositionTargets(1.0, 60.0, sessionCarbsSoftCapGramsPerHour = 60.0)
        )
        val without = composer.proposePlan(listOf(bar), CompositionTargets(1.0, 60.0))
        val proposal = (with as EngineResult.Success).value
        assertEquals((without as EngineResult.Success).value.lines, proposal.lines)
        assertEquals(without.value.issues, proposal.issues)
        assertEquals(70.0, proposal.evaluation.perHour.carbsGrams, 1e-9)
        assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in proposal.evaluation.warnings)
        assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in without.value.evaluation.warnings)

        // Grille : pour toute cible et tout favori, les lignes proposées ne dépendent pas du plafond de séance.
        for (target in listOf(0.0, 30.0, 60.0, 90.0, 120.0)) {
            for (grams in listOf(20.0, 25.0, 40.0, 70.0)) {
                for (hours in listOf(1.0, 2.5, 5.0)) {
                    val favorites = listOf(FuelItem("x", grams), FuelItem("drink", 30.0, 300.0, 500.0))
                    val a = composer.proposePlan(favorites, CompositionTargets(hours, target))
                    val b = composer.proposePlan(
                        favorites,
                        CompositionTargets(hours, target, sessionCarbsSoftCapGramsPerHour = 60.0)
                    )
                    assertEquals(
                        (a as EngineResult.Success).value.lines,
                        (b as EngineResult.Success).value.lines,
                        "target=$target grams=$grams hours=$hours"
                    )
                }
            }
        }
    }

    @Test
    fun `invalid session cap is rejected`() {
        for (cap in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val result = composer.evaluate(
                emptyList(),
                CompositionTargets(1.0, 60.0, sessionCarbsSoftCapGramsPerHour = cap)
            )
            assertTrue(result is EngineResult.Invalid, "$cap")
            assertTrue(InputError.TARGET_CARBS_OUT_OF_RANGE in (result as EngineResult.Invalid).errors, "$cap")
        }
    }
}

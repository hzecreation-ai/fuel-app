package app.fuel.feature.session

import app.fuel.R
import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
import app.fuel.engine.session.AdviceWarning
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.CarbSnackAdvice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Chaque code du moteur a un texte français complet, non vide et distinct des autres codes de son énumération. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EngineStringsTest {
    private val resources = RuntimeEnvironment.getApplication().resources

    private fun checkTexts(name: String, texts: List<Pair<String, String>>) {
        texts.forEach { (code, text) ->
            assertFalse("$name.$code sans texte", text.isBlank())
            // Tous les arguments de format sont fournis (pas de « %1$s » ni de « %s » restant).
            assertFalse("$name.$code : $text", Regex("""%(\d\$)?[sd]""").containsMatchIn(text))
        }
        assertEquals("$name : textes en double", texts.size, texts.map { it.second }.toSet().size)
    }

    @Test
    fun `every step, warning, assumption and error has a complete French text`() {
        // Ticket 119 : « Arrêts possibles » cite l'intervalle et la fenêtre des arrêts (`StepId.label`).
        checkTexts("StepId", StepId.entries.map { it.name to it.label(resources) })
        checkTexts("WarningCode", WarningCode.entries.map { it.name to it.text(resources) })
        checkTexts("AssumptionCode", AssumptionCode.entries.map { it.name to it.text(resources) })
        checkTexts("InputError", InputError.entries.map { it.name to it.text(resources) })
    }

    /** Ticket 084-c : conseils avant / après de la natation, chiffres lus dans le résultat et les règles du sport. */
    @Test
    fun `advice texts are complete and read their numbers from the engine`() {
        val rules = SportRules.defaultFor(Sport.SWIMMING)
        val snack = CarbSnackAdvice(30.0, 60.0, 60.0)
        checkTexts("BeforeAdvice", BeforeAdvice.entries.map { it.name to it.text(resources, snack) })
        checkTexts("AfterAdvice", AfterAdvice.entries.map { it.name to it.text(resources) })
        checkTexts("AdviceWarning", AdviceWarning.entries.map { it.name to it.text(resources, rules) })
        assertEquals(
            "Avant : une collation de 30 à 60 g de glucides dans les 60 min avant.",
            BeforeAdvice.CARB_SNACK.text(resources, snack)
        )
        assertEquals(
            "Au-delà de 2 h sans ravitaillement, prévois un accompagnateur.",
            AdviceWarning.ESCORT_WITHOUT_FEED_SUPPORT.text(resources, rules)
        )
    }

    @Test
    fun `numbers in texts come from the engine parameters`() {
        assertEquals(
            "Vitesse sur le parcours non connue : 8\u00A0km-effort par heure par défaut.",
            AssumptionCode.DEFAULT_EFFORT_SPEED.text(resources)
        )
        assertEquals(
            "La FTP du profil doit être comprise entre 50 et 600\u00A0W (Réglages, Profil sportif).",
            InputError.FTP_OUT_OF_RANGE.text(resources)
        )
        assertTrue(InputError.TEMPERATURE_OUT_OF_RANGE.text(resources).contains("-20 et 50\u00A0°C"))
        // Ticket 084-b : bornes et perte par défaut de la table de l'eau.
        assertTrue(InputError.WATER_TEMPERATURE_OUT_OF_RANGE.text(resources).contains("0 et 40\u00A0°C"))
        assertTrue(AssumptionCode.DEFAULT_WATER_TEMPERATURE.text(resources).contains("300\u00A0mL/h"))
        assertTrue(InputError.TOO_MANY_INTAKES.text(resources).contains("600"))
        // Un paramètre modifié est affiché tel quel.
        val custom = EngineParameters(
            perceivedEffort = EngineParameters.DEFAULT.perceivedEffort.copy(defaultEffortSpeedKmPerHour = 7.5)
        )
        assertTrue(AssumptionCode.DEFAULT_EFFORT_SPEED.text(resources, custom).contains("7,5\u00A0km-effort"))
    }

    /**
     * Ticket 112 : les erreurs de l'échéancier citent les bornes des réglages **effectifs** passés par l'écran des
     * horaires (`ScheduleUiState.scheduleParameters`) ; sans eux, les règles communes (5–120 min, 600 prises).
     */
    @Test
    fun `schedule error texts quote the effective schedule parameters`() {
        val effective = ScheduleParameters(
            minIntervalMinutes = 7.5,
            maxIntervalMinutes = 60.0,
            maxIntakes = 42,
            hydrationRhythmChoicesMinutes = listOf(10.0, 30.0)
        )
        assertEquals(listOf("5", "120"), InputError.INTERVAL_OUT_OF_RANGE.formatArgs())
        assertEquals(listOf("7,5", "60"), InputError.INTERVAL_OUT_OF_RANGE.formatArgs(schedule = effective))
        assertEquals(listOf("42"), InputError.TOO_MANY_INTAKES.formatArgs(schedule = effective))
        assertEquals(listOf("10, 30"), InputError.HYDRATION_RHYTHM_OUT_OF_RANGE.formatArgs(schedule = effective))
        assertTrue(InputError.TOO_MANY_INTAKES.text(resources, EngineParameters.DEFAULT, effective).contains("42"))
    }

    /** Textes de méthode : valeurs citées en clair, à garder égales aux paramètres du moteur (R12). */
    @Test
    fun `method texts quote the engine default values`() {
        val p = EngineParameters.DEFAULT
        val power = resources.getString(R.string.method_power)
        assertTrue(power.contains("${p.cycling.softCapGramsPerHour.toInt()}\u00A0g/h"))
        val perceived = resources.getString(R.string.method_perceived)
        assertTrue(perceived.contains("${p.perceivedEffort.softCapGramsPerHour.toInt()}\u00A0g/h"))
        assertTrue(perceived.contains("${p.perceivedEffort.elevationGainMetersPerEffortKm.toInt()}\u00A0m de D+"))
        val hydration = resources.getString(R.string.method_hydration)
        assertTrue(hydration.contains("${(p.hydration.allowedBodyMassLossFraction * 100).toInt()}\u00A0% du poids"))
        // BUG-101 : milliers séparés par U+00A0, comme le formateur commun.
        assertTrue(hydration.contains("${SessionFormat.number(p.hydration.maxWaterMlPerHour)}\u00A0mL/h"))
        assertTrue(hydration.contains("${SessionFormat.number(p.hydration.maxSodiumMgPerHour)}\u00A0mg/h"))
    }

    @Test
    fun `every unit formats a value, shares in percent and durations in hours and minutes`() {
        StepUnit.entries.filter { it != StepUnit.HOURS }.forEach { unit ->
            val text = SessionFormat.step(resources, CalcStep(StepId.BODY_MASS, 1.5, unit))
            assertTrue("$unit : $text", text.startsWith("1,5") || text.startsWith("2"))
        }
        assertEquals(
            "1\u00A0h\u00A025",
            SessionFormat.step(resources, CalcStep(StepId.DURATION, 85.0 / 60, StepUnit.HOURS))
        )
        assertEquals("60\u00A0%", SessionFormat.step(resources, CalcStep(StepId.CARB_SHARE, 0.6, StepUnit.RATIO)))
        assertEquals(
            "44\u00A0%",
            SessionFormat.step(resources, CalcStep(StepId.REPLACEMENT_FACTOR, 0.44, StepUnit.RATIO))
        )
        assertEquals("0,7", SessionFormat.step(resources, CalcStep(StepId.INTENSITY_FACTOR, 0.7, StepUnit.RATIO)))
        assertEquals(
            "12\u00A0%",
            SessionFormat.step(resources, CalcStep(StepId.EXPECTED_BODY_MASS_LOSS, 12.4, StepUnit.PERCENT))
        )
        assertEquals("45\u00A0min", SessionFormat.duration(resources, 45.0))
    }
}

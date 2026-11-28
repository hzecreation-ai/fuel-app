package app.fuel.feature.session

import app.fuel.R
import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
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
        checkTexts("StepId", StepId.entries.map { it.name to resources.getString(it.labelRes()) })
        checkTexts("WarningCode", WarningCode.entries.map { it.name to it.text(resources) })
        checkTexts("AssumptionCode", AssumptionCode.entries.map { it.name to it.text(resources) })
        checkTexts("InputError", InputError.entries.map { it.name to it.text(resources) })
    }

    @Test
    fun `numbers in texts come from the engine parameters`() {
        assertEquals(
            "Vitesse sur le parcours non connue : 8 km-effort par heure par défaut.",
            AssumptionCode.DEFAULT_EFFORT_SPEED.text(resources)
        )
        assertEquals(
            "La FTP du profil doit être comprise entre 50 et 600 W (Réglages, Profil sportif).",
            InputError.FTP_OUT_OF_RANGE.text(resources)
        )
        assertTrue(InputError.TEMPERATURE_OUT_OF_RANGE.text(resources).contains("-20 et 50 °C"))
        assertTrue(InputError.TOO_MANY_INTAKES.text(resources).contains("600"))
        // Un paramètre modifié est affiché tel quel.
        val custom = EngineParameters(
            perceivedEffort = EngineParameters.DEFAULT.perceivedEffort.copy(defaultEffortSpeedKmPerHour = 7.5)
        )
        assertTrue(AssumptionCode.DEFAULT_EFFORT_SPEED.text(resources, custom).contains("7,5 km-effort"))
    }

    /** Textes de méthode : valeurs citées en clair, à garder égales aux paramètres du moteur (R12). */
    @Test
    fun `method texts quote the engine default values`() {
        val p = EngineParameters.DEFAULT
        val power = resources.getString(R.string.method_power)
        assertTrue(power.contains("${p.cycling.softCapGramsPerHour.toInt()} g/h"))
        val perceived = resources.getString(R.string.method_perceived)
        assertTrue(perceived.contains("${p.perceivedEffort.softCapGramsPerHour.toInt()} g/h"))
        assertTrue(perceived.contains("${p.perceivedEffort.elevationGainMetersPerEffortKm.toInt()} m de D+"))
        val hydration = resources.getString(R.string.method_hydration)
        assertTrue(hydration.contains("${(p.hydration.allowedBodyMassLossFraction * 100).toInt()} % du poids"))
        assertTrue(
            hydration.contains(
                "${p.hydration.maxWaterMlPerHour.toInt().let {
                    "%,d".format(it).replace(',', ' ')
                }} mL/h"
            )
        )
        assertTrue(
            hydration.contains(
                "${p.hydration.maxSodiumMgPerHour.toInt().let {
                    "%,d".format(it).replace(',', ' ')
                }} mg/h"
            )
        )
    }

    @Test
    fun `every unit formats a value, shares in percent and durations in hours and minutes`() {
        StepUnit.entries.filter { it != StepUnit.HOURS }.forEach { unit ->
            val text = SessionFormat.step(resources, CalcStep(StepId.BODY_MASS, 1.5, unit))
            assertTrue("$unit : $text", text.startsWith("1,5") || text.startsWith("2"))
        }
        assertEquals("1 h 25", SessionFormat.step(resources, CalcStep(StepId.DURATION, 85.0 / 60, StepUnit.HOURS)))
        assertEquals("60 %", SessionFormat.step(resources, CalcStep(StepId.CARB_SHARE, 0.6, StepUnit.RATIO)))
        assertEquals("44 %", SessionFormat.step(resources, CalcStep(StepId.REPLACEMENT_FACTOR, 0.44, StepUnit.RATIO)))
        assertEquals("0,7", SessionFormat.step(resources, CalcStep(StepId.INTENSITY_FACTOR, 0.7, StepUnit.RATIO)))
        assertEquals(
            "12 %",
            SessionFormat.step(resources, CalcStep(StepId.EXPECTED_BODY_MASS_LOSS, 12.4, StepUnit.PERCENT))
        )
        assertEquals("45 min", SessionFormat.duration(resources, 45.0))
    }
}

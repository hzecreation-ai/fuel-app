package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.CalcDetailsSnapshot
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toInput
import app.fuel.domain.toSessionEntity
import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.WarningCode
import app.fuel.engine.session.CarbMethod
import app.fuel.engine.session.SessionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests QA du ticket 010 : parcours de la consigne, grille de sécurité, saisie, instantané. */
class SessionQaTest {
    private val calculator = SessionCalculator()

    private fun success(request: SessionRequest): SessionCalculation =
        (calculator.calculate(request) as SessionOutcome.Success).calculation

    private val cycling = UserProfile(mainSport = Sport.CYCLING, ftpW = 210)

    // ---- Parcours de la consigne QA ------------------------------------------------------------------------

    @Test
    fun `QA-S01 running tempo 2 h uses the method without power and stays within guardrails`() {
        val result = success(SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, 120.0, level = IntensityLevel.TEMPO))
        assertEquals(120.0, result.durationMinutes, 0.0)
        assertNull(result.carbs.step(StepId.NORMALIZED_POWER))
        assertTrue(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE in result.assumptions)
        val carbs = result.carbs.values
        assertTrue(carbs.targetGramsPerHour in 1.0..90.0)
        assertEquals(carbs.targetGramsPerHour * 2.0, carbs.totalGrams, 1e-9)
    }

    @Test
    fun `QA-S02 trail 22 km and 2000 m without duration - 42 km-effort at 8 km per h gives 5 h 15`() {
        val result = success(
            SessionRequest(
                Sport.TRAIL,
                IntensityMode.LEVEL,
                level = IntensityLevel.EASY,
                distanceKm = 22.0,
                elevationGainM = 2000.0
            )
        )
        assertEquals(315.0, result.durationMinutes, 1e-9)
        assertEquals(42.0, result.carbs.step(StepId.EFFORT_DISTANCE)!!, 1e-9)
        assertTrue(AssumptionCode.DURATION_ESTIMATED_FROM_COURSE in result.assumptions)
        // Eau et sodium sur la durée estimée.
        assertEquals(result.hydration.values.waterMlPerHour * 5.25, result.hydration.values.waterTotalMl, 1e-6)
        assertEquals(result.carbs.values.targetGramsPerHour * 5.25, result.carbs.values.totalGrams, 1e-6)
        // Instantané : durée estimée arrondie, parcours conservé, recalcul identique.
        val entity = result.toSessionEntity(0L, WeatherSource.NONE)
        assertEquals(315, entity.durationMin)
        assertEquals(22.0, entity.distanceKm!!, 0.0)
        assertEquals(2000.0, entity.elevationGainM!!, 0.0)
        val again = success(PersistenceJson.decodeFromString(SessionRequest.serializer(), entity.inputsJson))
        assertEquals(entity.targetCarbsGph, again.carbs.values.targetGramsPerHour, 0.0)
        assertEquals(entity.targetSodiumMgph, again.hydration.values.sodiumMgPerHour, 0.0)
    }

    @Test
    fun `QA-S03 trail with an entered duration - the duration takes precedence`() {
        val result = success(
            SessionRequest(Sport.TRAIL, IntensityMode.RPE, 180.0, rpe = 6, distanceKm = 22.0, elevationGainM = 2000.0)
        )
        assertEquals(180.0, result.durationMinutes, 0.0)
        assertTrue(AssumptionCode.ENTERED_DURATION_TAKES_PRECEDENCE in result.assumptions)
    }

    @Test
    fun `QA-S04 33 degrees and 80 percent - heat warning, water and sodium within guardrails`() {
        val result = success(
            SessionRequest(
                Sport.CYCLING,
                IntensityMode.IF,
                85.0,
                ftpWatts = 210.0,
                intensityFactor = 0.70,
                temperatureCelsius = 33.0,
                relativeHumidityPercent = 80.0
            )
        )
        assertTrue(WarningCode.HEAT_STRESS in result.warnings)
        assertEquals(33.0, result.hydration.conditions.temperatureCelsius, 0.0)
        assertEquals(80.0, result.hydration.conditions.relativeHumidityPercent, 0.0)
        assertTrue(result.hydration.values.waterMlPerHour in 300.0..1200.0)
        assertTrue(result.hydration.values.sodiumMgPerHour in 200.0..1500.0)
        assertFalse(AssumptionCode.DEFAULT_TEMPERATURE in result.assumptions)
    }

    @Test
    fun `QA-S05 cycling without FTP falls back to perceived effort modes only`() {
        val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = null)
        val form = SessionForm.initial(
            profile,
            java.time.Instant.parse("2026-11-25T08:00:00Z"),
            java.time.ZoneOffset.UTC
        )
        assertEquals(IntensityMode.LEVEL, form.intensityMode)
        val request = form.copy(durationHoursText = "1").toRequest(profile)!!
        assertNull(request.ftpWatts)
        assertEquals(CarbMethod.PERCEIVED, SessionEngine().carbMethod(request.toInput()))
        assertNull(success(request).carbs.step(StepId.NORMALIZED_POWER))
    }

    // ---- Grille de sécurité ---------------------------------------------------------------------------------

    @Test
    fun `QA-G01 grid - every successful result is finite, capped and within water and sodium guardrails`() {
        val durations = listOf(1.0, 30.0, 85.0, 240.0, 600.0, 1440.0)
        val temperatures = listOf(null, -20.0, 0.0, 20.0, 33.0, 40.0, 50.0)
        val humidities = listOf(null, 0.0, 80.0, 100.0)
        val intensities = buildList {
            listOf(0.3, 0.7, 1.0, 1.5).forEach {
                add(SessionRequest(Sport.CYCLING, IntensityMode.IF, ftpWatts = 210.0, intensityFactor = it))
            }
            add(
                SessionRequest(
                    Sport.CYCLING,
                    IntensityMode.POWER_VI,
                    ftpWatts = 600.0,
                    averagePowerWatts = 500.0,
                    variabilityIndex = 1.2
                )
            )
            (1..10).forEach { rpe ->
                Sport.entries.forEach { add(SessionRequest(it, IntensityMode.RPE, rpe = rpe)) }
            }
            IntensityLevel.entries.forEach { add(SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, level = it)) }
        }
        var checked = 0
        for (base in intensities) {
            for (d in durations) {
                for (t in temperatures) {
                    for (h in humidities) {
                        for (sweat in SweatProfile.entries) {
                            val request = base.copy(
                                durationMinutes = d,
                                temperatureCelsius = t,
                                relativeHumidityPercent = h,
                                sweatProfile = sweat,
                                bodyMassKg = 70.0
                            )
                            val outcome = calculator.calculate(request)
                            if (outcome !is SessionOutcome.Success) continue
                            val c = outcome.calculation
                            val cap = if (c.carbMethod == CarbMethod.POWER) 120.0 else 90.0
                            val values = listOf(
                                c.carbs.values.targetGramsPerHour,
                                c.carbs.values.totalGrams,
                                c.hydration.values.waterMlPerHour,
                                c.hydration.values.waterTotalMl,
                                c.hydration.values.sodiumMgPerHour,
                                c.hydration.values.sodiumTotalMg
                            )
                            assertTrue("$request -> $values", values.all { it.isFinite() && it >= 0.0 })
                            assertTrue("$request", c.carbs.values.targetGramsPerHour <= cap + 1e-9)
                            val water = c.hydration.values.waterMlPerHour
                            assertTrue("$request", water <= 1200.0 + 1e-9)
                            // Sous 300 mL/h seulement si l'eau est limitée par la perte de sueur (hyponatrémie).
                            assertTrue(
                                "$request",
                                water >= 300.0 - 1e-9 || WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in c.warnings
                            )
                            val sodium = c.hydration.values.sodiumMgPerHour
                            assertTrue("$request", sodium <= 1500.0 + 1e-9)
                            // Plancher de sodium abaissé seulement quand l'eau elle-même est sous son plancher.
                            assertTrue("$request", sodium >= 200.0 - 1e-9 || water < 300.0)
                            assertEquals(c.carbs.values.capped, WarningCode.CAPPED_AT_SOFT_CAP in c.warnings)
                            if (t != null && t >= 30.0) assertTrue("$request", WarningCode.HEAT_STRESS in c.warnings)
                            checked++
                        }
                    }
                }
            }
        }
        assertTrue("checked=$checked", checked > 10_000)
    }

    // ---- Erreurs --------------------------------------------------------------------------------------------

    @Test
    fun `QA-E01 hydration-only errors are reported when carbs are valid`() {
        val outcome = calculator.calculate(
            SessionRequest(Sport.RUNNING, IntensityMode.RPE, 60.0, rpe = 5, relativeHumidityPercent = 150.0)
        )
        assertEquals(listOf(InputError.HUMIDITY_OUT_OF_RANGE), (outcome as SessionOutcome.Invalid).errors)
    }

    /**
     * BUG-013 : le ticket annonce « erreurs des deux calculs fusionnées », mais une erreur glucides
     * interrompt le calcul avant l'hydratation : l'erreur de température n'apparaît qu'au second essai.
     */
    @Test
    fun `QA-E02 carb and hydration errors are reported together`() {
        val outcome = calculator.calculate(
            SessionRequest(
                Sport.CYCLING,
                IntensityMode.IF,
                85.0,
                ftpWatts = 210.0,
                intensityFactor = 2.0,
                temperatureCelsius = 60.0
            )
        ) as SessionOutcome.Invalid
        assertTrue(outcome.errors.toString(), InputError.INTENSITY_FACTOR_OUT_OF_RANGE in outcome.errors)
        assertTrue(outcome.errors.toString(), InputError.TEMPERATURE_OUT_OF_RANGE in outcome.errors)
    }

    // ---- Saisie ---------------------------------------------------------------------------------------------

    @Test
    fun `QA-F01 time formats accepted and refused`() {
        listOf("7:30", "07:30", "7h30", "07H30", "7.30", " 23:59 ").forEach {
            assertNotNull(it, SessionForm.parseTime(it))
        }
        // Modifié après la revue du ticket 010 (R7) : « 7h » (heure ronde) est accepté.
        assertEquals(java.time.LocalTime.of(7, 0), SessionForm.parseTime("7h"))
        // « 24:00 », « 7:5 » sont refusés (message « Heure illisible (ex. 07:30). »).
        listOf("24:00", "7:5", "7:60", "", "abc", "7").forEach { assertNull(it, SessionForm.parseTime(it)) }
    }

    @Test
    fun `QA-F02 unreadable numbers never reach the engine`() {
        val base =
            SessionForm(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.IF,
                startTimeText = "08:00",
                durationHoursText = "1"
            )
        listOf("NaN", "Infinity", "1e3", "0,7,1", "-0,7", "0.", ",7", "0,7 W").forEach { text ->
            val form = base.copy(intensityFactorText = text)
            assertEquals(text, FieldIssue.INVALID, form.fieldIssues()[SessionField.INTENSITY_FACTOR])
            assertNull(text, form.toRequest(cycling))
        }
        assertEquals(
            FieldIssue.INVALID,
            base.copy(intensityFactorText = "0,7", durationHoursText = "1,5").fieldIssues()[SessionField.DURATION]
        )
        assertEquals(
            FieldIssue.INVALID,
            base.copy(intensityFactorText = "0,7", humidityText = "-5").fieldIssues()[SessionField.HUMIDITY]
        )
        assertNull(
            base.copy(intensityFactorText = "0,7", temperatureText = "-5").fieldIssues()[SessionField.TEMPERATURE]
        )
    }

    @Test
    fun `QA-F03 zero duration and very long duration are refused by the engine with their field`() {
        val base = SessionForm(sport = Sport.RUNNING, startTimeText = "08:00")
        val zero = calculator.calculate(
            base.copy(durationHoursText = "0", durationMinutesText = "0").toRequest(cycling)!!
        )
        assertEquals(SessionField.DURATION, SessionForm.fieldOf((zero as SessionOutcome.Invalid).errors.first()))
        val long = calculator.calculate(base.copy(durationHoursText = "9999").toRequest(cycling)!!)
        assertTrue(InputError.DURATION_TOO_LONG in (long as SessionOutcome.Invalid).errors)
    }

    @Test
    fun `QA-F04 trail elevation without distance is ignored and the duration is required`() {
        val form = SessionForm(sport = Sport.TRAIL, startTimeText = "08:00", elevationText = "2000")
        assertEquals(FieldIssue.REQUIRED, form.fieldIssues()[SessionField.DURATION])
        val request = form.copy(durationHoursText = "2").toRequest(UserProfile(mainSport = Sport.TRAIL))!!
        assertNull(request.elevationGainM)
        assertNull(request.distanceKm)
    }

    @Test
    fun `QA-F05 RPE is an integer from the slider and is stored as such`() {
        val form =
            SessionForm(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.RPE,
                rpe = 7,
                startTimeText = "08:00",
                durationHoursText = "2"
            )
        val request = form.toRequest(cycling)!!
        assertEquals(7, request.rpe)
        assertNull(request.ftpWatts)
        val entity = success(request).toSessionEntity(0L, WeatherSource.NONE)
        assertEquals(7.0, entity.intensityValue1!!, 0.0)
        assertTrue(entity.inputsJson, entity.inputsJson.contains("\"rpe\":7,"))
    }

    // ---- Affichage et instantané ---------------------------------------------------------------------------

    @Test
    fun `QA-D01 display rounding - French separators, no decimals on main values`() {
        assertEquals("35", SessionFormat.number(35.06))
        assertEquals("50", SessionFormat.number(49.67))
        assertEquals("0,7", SessionFormat.number(0.70, 2))
        assertEquals("1 234,5", SessionFormat.number(1234.5, 1))
    }

    @Test
    fun `QA-P01 snapshot JSON contains defaults and engine parameters are complete`() {
        val result = success(SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, 60.0, level = IntensityLevel.EASY))
        val entity = result.toSessionEntity(0L, WeatherSource.NONE)
        // encodeDefaults : les champs nuls / par défaut sont écrits.
        assertTrue(entity.inputsJson, entity.inputsJson.contains("\"temperatureCelsius\":null"))
        assertTrue(entity.inputsJson.contains("\"level\":\"EASY\""))
        val params = PersistenceJson.decodeFromString(EngineParameters.serializer(), entity.paramsJson)
        assertEquals(EngineParameters.DEFAULT, params)
        val details = PersistenceJson.decodeFromString(CalcDetailsSnapshot.serializer(), entity.calcDetailsJson)
        assertEquals(20.0, details.temperatureCelsius, 0.0)
        assertTrue(details.assumptions.contains(AssumptionCode.DEFAULT_TEMPERATURE.name))
        assertNull(entity.tempC)
    }
}

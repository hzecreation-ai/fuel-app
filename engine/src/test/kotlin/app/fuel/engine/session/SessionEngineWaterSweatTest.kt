package app.fuel.engine.session

import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.SweatSource
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterSweatBand
import app.fuel.engine.WaterSweatParameters
import app.fuel.engine.WaterVenue
import app.fuel.engine.hydration.WaterSweatConditions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Sudation dans l'eau (ticket 084-b, CA3 et CA5 ; décisions D2, D3 de l'architecte, Q6 et Q12 du PO), par
 * `SessionEngine` avec une règle de test `sweatSource = WATER` posée sur `Sport.SWIMMING` (seul sport d'eau, ticket
 * 084-c ; jusqu'au 084-b, sur la course) et `SessionInput.water` renseigné.
 */
class SessionEngineWaterSweatTest {
    private val waterRules = SportRules(sweatSource = SweatSource.WATER)

    private fun parameters(rules: SportRules = waterRules) =
        EngineParameters.DEFAULT.copy(sportRules = EngineParameters.DEFAULT.sportRules + (Sport.SWIMMING to rules))

    private fun swim(temperature: Double? = null, wetsuit: Boolean = false, minutes: Double = 60.0) = SessionInput(
        Sport.SWIMMING,
        SessionIntensity.Perceived.Rpe(5),
        minutes,
        water = WaterConditions(WaterVenue.OPEN_WATER, temperature, wetsuit)
    )

    private fun calculate(input: SessionInput, rules: SportRules = waterRules) =
        SessionEngine(parameters(rules)).calculate(input)

    private fun success(input: SessionInput, rules: SportRules = waterRules): SessionResult {
        val result = calculate(input, rules)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    private fun sweat(temperature: Double?, wetsuit: Boolean = false) =
        success(swim(temperature, wetsuit)).hydration.values.sweatRateMlPerHour

    @Test
    fun `the water table applies at its bounds`() {
        val expected = listOf(
            0.0 to 200.0,
            17.9 to 200.0,
            18.0 to 300.0,
            21.0 to 300.0,
            24.0 to 300.0,
            24.1 to 500.0,
            28.0 to 500.0,
            28.1 to 800.0,
            40.0 to 800.0
        )
        expected.forEach { (temperature, rate) -> assertEquals(rate, sweat(temperature), "$temperature °C") }
    }

    @Test
    fun `a wetsuit in water of 22 degrees or more raises the loss to at least 500 mL per hour`() {
        val expected = listOf(
            17.0 to 200.0,
            21.9 to 300.0,
            22.0 to 500.0,
            24.0 to 500.0,
            26.0 to 500.0,
            28.0 to 500.0,
            28.1 to 800.0,
            35.0 to 800.0
        )
        expected.forEach { (temperature, rate) ->
            assertEquals(rate, sweat(temperature, wetsuit = true), "$temperature °C, combinaison")
        }
        // Étape de la combinaison seulement quand elle agit.
        val warm = success(swim(22.0, wetsuit = true)).hydration
        assertEquals(300.0, warm.step(StepId.WATER_SWEAT_RATE))
        assertEquals(500.0, warm.step(StepId.WETSUIT_SWEAT_FLOOR))
        assertNull(success(swim(21.9, wetsuit = true)).hydration.step(StepId.WETSUIT_SWEAT_FLOOR))
        assertNull(success(swim(26.0, wetsuit = false)).hydration.step(StepId.WETSUIT_SWEAT_FLOOR))
    }

    @Test
    fun `without a water temperature, the 18 to 24 degrees line applies, wetsuit or not, with an assumption`() {
        for (wetsuit in listOf(false, true)) {
            val hydration = success(swim(null, wetsuit)).hydration
            assertEquals(300.0, hydration.values.sweatRateMlPerHour, "combinaison $wetsuit")
            assertTrue(AssumptionCode.DEFAULT_WATER_TEMPERATURE in hydration.assumptions)
            assertNull(hydration.step(StepId.WATER_TEMPERATURE))
            assertNull(hydration.step(StepId.WETSUIT_SWEAT_FLOOR))
            assertEquals(WaterSweatConditions(null, wetsuit), hydration.conditions.water)
        }
        // Aucune condition d'eau : refusé par le contrôle du catalogue (ticket 084-c, lieu obligatoire en natation).
        assertEquals(
            EngineResult.Invalid(listOf(InputError.WATER_VENUE_INVALID)),
            calculate(swim().copy(water = null))
        )
        // Température saisie : pas d'hypothèse.
        assertTrue(AssumptionCode.DEFAULT_WATER_TEMPERATURE !in success(swim(20.0)).hydration.assumptions)
    }

    @Test
    fun `steps of the water sweat loss replace the air, profile, intensity and weight factors`() {
        val hydration = success(swim(23.0, wetsuit = true)).hydration
        assertEquals(
            listOf(
                StepId.DURATION,
                StepId.WATER_TEMPERATURE,
                StepId.WATER_SWEAT_RATE,
                StepId.WETSUIT_SWEAT_FLOOR,
                StepId.BODY_MASS,
                StepId.SWEAT_RATE,
                StepId.ALLOWED_FLUID_DEFICIT,
                StepId.WATER_NEEDED_PER_HOUR,
                StepId.WATER_FLOOR,
                StepId.WATER_CEILING,
                StepId.WATER_TARGET_PER_HOUR,
                StepId.WATER_TOTAL,
                StepId.EXPECTED_BODY_MASS_LOSS,
                StepId.SWEAT_SODIUM_CONCENTRATION,
                StepId.SODIUM_NEEDED_PER_HOUR,
                StepId.SODIUM_FLOOR,
                StepId.SODIUM_TARGET_PER_HOUR,
                StepId.SODIUM_TOTAL
            ),
            hydration.steps.map { it.id }
        )
        assertEquals(23.0, hydration.step(StepId.WATER_TEMPERATURE))
        assertEquals(500.0, hydration.step(StepId.SWEAT_RATE))
        assertEquals(
            listOf(
                AssumptionCode.HYDRATION_ESTIMATE,
                AssumptionCode.DEFAULT_SWEAT_SALTINESS,
                AssumptionCode.REFERENCE_BODY_MASS
            ),
            hydration.assumptions
        )
    }

    /**
     * CA5 (Q6) : ni la température ni l'humidité de l'air (moyennes ou pic), ni le profil, ni l'intensité, ni le poids :
     * même perte sudorale ; pas d'avertissement chaleur de l'air, et l'air n'est pas contrôlé.
     */
    @Test
    fun `the water sweat loss never reads the air, the sweat profile, the intensity or the weight`() {
        val plain = success(swim(26.0)).hydration
        val loaded = swim(26.0).copy(
            intensity = SessionIntensity.Perceived.Rpe(10),
            air = AirConditions(
                temperatureCelsius = 38.0,
                relativeHumidityPercent = 95.0,
                peakTemperatureCelsius = 45.0,
                peakRelativeHumidityPercent = 100.0
            ),
            athlete = Athlete(sweatProfile = SweatProfile.HEAVY, bodyMassKg = 120.0)
        )
        val hydration = success(loaded).hydration

        assertEquals(500.0, plain.values.sweatRateMlPerHour)
        assertEquals(plain.values.sweatRateMlPerHour, hydration.values.sweatRateMlPerHour)
        assertTrue(WarningCode.HEAT_STRESS !in hydration.warnings)
        assertTrue(WarningCode.TEMPERATURE_OUTSIDE_TABLE !in hydration.warnings)
        val airSteps = listOf(
            StepId.TEMPERATURE,
            StepId.RELATIVE_HUMIDITY,
            StepId.BASE_SWEAT_RATE,
            StepId.TEMPERATURE_SWEAT_FACTOR,
            StepId.HUMIDITY_SWEAT_FACTOR,
            StepId.INTENSITY_INDEX,
            StepId.INTENSITY_SWEAT_FACTOR,
            StepId.BODY_MASS_SWEAT_FACTOR
        )
        airSteps.forEach { assertNull(hydration.step(it), "$it") }
        listOf(
            AssumptionCode.DEFAULT_TEMPERATURE,
            AssumptionCode.DEFAULT_HUMIDITY,
            AssumptionCode.DEFAULT_SWEAT_PROFILE
        )
            .forEach { assertTrue(it !in plain.assumptions, "$it") }
        // Conditions : défauts des paramètres pour l'air, profil saisi, eau retenue.
        assertEquals(20.0, hydration.conditions.temperatureCelsius)
        assertEquals(50.0, hydration.conditions.relativeHumidityPercent)
        assertEquals(SweatProfile.HEAVY, hydration.conditions.sweatProfile)
        assertEquals(WaterSweatConditions(26.0, false), hydration.conditions.water)
        // L'air hors bornes n'est pas contrôlé : il n'est pas lu.
        val absurdAir = swim(26.0).copy(air = AirConditions(99.0, 150.0))
        assertEquals(plain.values, success(absurdAir).hydration.values)
    }

    @Test
    fun `the weight still sets the tolerated deficit and the salinity still sets the sodium`() {
        val light = success(swim(26.0, minutes = 180.0).copy(athlete = Athlete(bodyMassKg = 50.0))).hydration
        val heavy = success(swim(26.0, minutes = 180.0).copy(athlete = Athlete(bodyMassKg = 100.0))).hydration
        assertEquals(light.values.sweatRateMlPerHour, heavy.values.sweatRateMlPerHour)
        assertEquals(1_000.0, light.step(StepId.ALLOWED_FLUID_DEFICIT))
        assertEquals(2_000.0, heavy.step(StepId.ALLOWED_FLUID_DEFICIT))
        // Ticket 084-c : hypothèse propre à l'eau (le poids n'entre pas dans la perte sudorale).
        assertTrue(AssumptionCode.BODY_MASS_USED_IN_WATER in light.assumptions)
        assertTrue(AssumptionCode.BODY_MASS_USED !in light.assumptions)

        val salty = success(swim(20.0).copy(athlete = Athlete(sweatSaltiness = SweatSaltiness.HIGH))).hydration
        val mild = success(swim(20.0).copy(athlete = Athlete(sweatSaltiness = SweatSaltiness.LOW))).hydration
        assertEquals(salty.values.waterMlPerHour, mild.values.waterMlPerHour)
        assertTrue(salty.values.sodiumMgPerHour > mild.values.sodiumMgPerHour)
        // Reste de la chaîne inchangé : jamais plus de 80 % de la perte estimée.
        assertEquals(0.8 * 300.0, salty.values.waterMlPerHour, 1e-9)
        assertTrue(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS in salty.warnings)
    }

    @Test
    fun `the sport water cap still applies to the water sweat loss`() {
        val rules = waterRules.copy(maxWaterMlPerHour = 400.0)
        val hydration = success(swim(30.0, minutes = 360.0), rules).hydration
        assertEquals(800.0, hydration.values.sweatRateMlPerHour)
        assertEquals(400.0, hydration.values.waterMlPerHour)
    }

    @Test
    fun `a custom water table and wetsuit rule are read from the parameters`() {
        val table = WaterSweatParameters(
            bands = listOf(WaterSweatBand(100.0, upToCelsius = 20.0, upToInclusive = false), WaterSweatBand(700.0)),
            withoutTemperatureMlPerHour = 150.0,
            wetsuitFromCelsius = 15.0,
            wetsuitMinSweatRateMlPerHour = 400.0
        )
        val custom = parameters().let { it.copy(hydration = it.hydration.copy(waterSweat = table)) }
        fun rate(input: SessionInput) =
            (SessionEngine(custom).calculate(input) as EngineResult.Success).value.hydration.values.sweatRateMlPerHour
        assertEquals(100.0, rate(swim(19.9)))
        assertEquals(700.0, rate(swim(20.0)))
        assertEquals(150.0, rate(swim(null)))
        assertEquals(400.0, rate(swim(15.0, wetsuit = true)))
        assertEquals(100.0, rate(swim(14.9, wetsuit = true)))
    }

    // --- Erreur d'entrée (CA3) ----------------------------------------------------------------------------------

    @Test
    fun `a water temperature outside 0 to 40 degrees is an input error`() {
        listOf(-0.1, 40.1, Double.NaN, Double.POSITIVE_INFINITY).forEach { temperature ->
            assertEquals(
                EngineResult.Invalid(listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE)),
                calculate(swim(temperature)),
                "$temperature"
            )
        }
        // Contrôlée dès qu'elle est fournie, même pour une règle `AIR` (garde-fou de saisie).
        assertEquals(
            EngineResult.Invalid(listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE)),
            calculate(swim(45.0), SportRules())
        )
    }

    @Test
    fun `errors are merged in order and without duplicates (BUG-013)`() {
        val invalid = swim(50.0).copy(
            intensity = SessionIntensity.Perceived.Rpe(11),
            athlete = Athlete(bodyMassKg = 10.0)
        )
        assertEquals(
            EngineResult.Invalid(
                listOf(
                    InputError.RPE_OUT_OF_RANGE,
                    InputError.BODY_MASS_OUT_OF_RANGE,
                    InputError.WATER_TEMPERATURE_OUT_OF_RANGE
                )
            ),
            calculate(invalid)
        )
        // Glucides acceptés, eau refusée : seulement les erreurs de l'eau.
        assertEquals(
            EngineResult.Invalid(listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE)),
            calculate(swim(-5.0).copy(durationMinutes = 120.0))
        )
    }

    /** Une règle `AIR` posée sur la natation ne lit pas les conditions d'eau (mais contrôle leur température). */
    @Test
    fun `the air rule ignores the water conditions`() {
        val withWater = swim(30.0, wetsuit = true).copy(air = AirConditions(25.0, 60.0))
        val engine = SessionEngine(parameters(SportRules()))
        val with = (engine.calculate(withWater) as EngineResult.Success).value
        val plain = (
            engine.calculate(
                withWater.copy(water = WaterConditions(WaterVenue.OPEN_WATER))
            ) as EngineResult.Success
            ).value
        assertEquals(plain, with)
        assertNull(with.hydration.conditions.water)
    }

    /**
     * Ticket 084-c (note de la revue du 084-b) : pour un sport à terre, les conditions d'eau sont refusées
     * (`WATER_CONDITIONS_NOT_ALLOWED`, en dernier) et jamais lues : pas d'erreur sur leur température.
     */
    @Test
    fun `water conditions on land are refused and never read`() {
        val land = SessionInput(
            Sport.RUNNING,
            SessionIntensity.Perceived.Rpe(5),
            90.0,
            water = WaterConditions(WaterVenue.POOL, 99.0, wetsuit = true)
        )
        val engine = SessionEngine(EngineParameters.DEFAULT)
        assertEquals(EngineResult.Invalid(listOf(InputError.WATER_CONDITIONS_NOT_ALLOWED)), engine.calculate(land))
        assertEquals(
            EngineResult.Invalid(listOf(InputError.RPE_OUT_OF_RANGE, InputError.WATER_CONDITIONS_NOT_ALLOWED)),
            engine.calculate(land.copy(intensity = SessionIntensity.Perceived.Rpe(0)))
        )
    }
}

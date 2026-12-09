package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.IntakesDuringEffort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-f (CA1 à CA5, CA8) : modèle d'écran du résultat d'une séance de natation, à partir du seul résultat du
 * moteur (`EngineParameters.DEFAULT`). Le sport est lu dans le catalogue (`waterVenues`), jamais nommé.
 */
class SwimmingResultModelTest {
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private fun swim(
        minutes: Double,
        venue: WaterVenue,
        feedSupport: Boolean = false,
        waterTemperature: Double? = null,
        wetsuit: Boolean = false,
        trainedGut: Boolean = false,
        level: IntensityLevel = IntensityLevel.TEMPO
    ): SessionCalculation = calculate(
        SessionRequest(
            sport = waterSport,
            intensityMode = IntensityMode.LEVEL,
            durationMinutes = minutes,
            level = level,
            bodyMassKg = 70.0,
            waterVenue = venue,
            waterTemperatureCelsius = waterTemperature,
            wetsuit = wetsuit,
            feedSupport = feedSupport,
            trainedGut = trainedGut
        )
    )

    private fun calculate(request: SessionRequest): SessionCalculation =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation

    private fun rows(calculation: SessionCalculation, nutrient: Nutrient): List<DetailRow> =
        ResultScreenModel.detailSections(calculation).single { it.nutrient == nutrient }
            .let { ResultScreenModel.detailRows(it, calculation) }

    private fun ids(rows: List<DetailRow>): List<StepId> = rows.filterIsInstance<DetailRow.Engine>().map { it.step.id }

    private val expectedAfter = listOf(
        AdviceRow.After(AfterAdvice.DRINK_TO_THIRST),
        AdviceRow.Recovery,
        AdviceRow.After(AfterAdvice.USUAL_MEAL)
    )

    @Test
    fun `pool 60 min - nothing during, pool reason, zero line, meal and glass before, three lines after`() {
        val pool = swim(60.0, WaterVenue.POOL)

        assertTrue(ResultScreenModel.nothingDuring(pool))
        assertEquals(NothingDuringReason.NO_FEED_POSSIBLE, ResultScreenModel.nothingDuringReason(pool))
        assertTrue(ResultScreenModel.showsZeroTargets(pool))
        assertTrue(ResultScreenModel.showsAdvice(pool))
        assertEquals(
            listOf(AdviceRow.Before(BeforeAdvice.CARB_MEAL), AdviceRow.Before(BeforeAdvice.WATER_GLASS)),
            ResultScreenModel.beforeRows(pool)
        )
        assertEquals(expectedAfter, ResultScreenModel.afterRows(pool))
        assertTrue(pool.advice.warnings.isEmpty())
        assertNull(ResultScreenModel.cappedCaption(pool))
    }

    @Test
    fun `pool 2 h - the snack is prescribed and there is never an escort message`() {
        val pool = swim(120.0, WaterVenue.POOL)

        assertEquals(NothingDuringReason.NO_FEED_POSSIBLE, ResultScreenModel.nothingDuringReason(pool))
        assertEquals(AdviceRow.Before(BeforeAdvice.CARB_SNACK), ResultScreenModel.beforeRows(pool).last())
        assertTrue(pool.advice.warnings.isEmpty())
        // CA5 du 084 : aucune eau ni sodium pendant, quelle que soit la durée.
        assertEquals(0.0, pool.hydration.values.waterMlPerHour, 0.0)
        assertEquals(0.0, pool.hydration.values.sodiumMgPerHour, 0.0)
    }

    @Test
    fun `open water 3 h without feed support - no feed reason, escort warning, no zero line`() {
        val open = swim(180.0, WaterVenue.OPEN_WATER)

        assertEquals(NothingDuringReason.NO_FEED_SUPPORT, ResultScreenModel.nothingDuringReason(open))
        assertFalse(ResultScreenModel.showsZeroTargets(open))
        assertEquals(1, open.advice.warnings.size)
        assertEquals(expectedAfter, ResultScreenModel.afterRows(open))
    }

    @Test
    fun `open water 1 h 15 with feed support - too short for intakes, snack before`() {
        val short = swim(75.0, WaterVenue.OPEN_WATER, feedSupport = true)

        assertEquals(NothingDuringReason.SHORT_SESSION, ResultScreenModel.nothingDuringReason(short))
        assertEquals(AdviceRow.Before(BeforeAdvice.CARB_SNACK), ResultScreenModel.beforeRows(short).last())
        assertTrue(short.advice.warnings.isEmpty())
    }

    @Test
    fun `the snack line is never shown without its quantities (review of 084-f)`() {
        val pool = swim(120.0, WaterVenue.POOL)
        val broken = pool.copy(advice = pool.advice.copy(snack = null))

        assertTrue(BeforeAdvice.CARB_SNACK in broken.advice.before)
        assertFalse(AdviceRow.Before(BeforeAdvice.CARB_SNACK) in ResultScreenModel.beforeRows(broken))
        assertEquals(pool.advice.before.size - 1, ResultScreenModel.beforeRows(broken).size)
    }

    @Test
    fun `a session without intakes never offers the ravito and is edit only once saved`() {
        val pool = swim(60.0, WaterVenue.POOL)

        assertEquals(ResultPrimaryAction.EditOnly, ResultScreenModel.primaryAction(SaveStatus.SAVED, true, pool))
        assertEquals(ResultPrimaryAction.EditOnly, ResultScreenModel.primaryAction(SaveStatus.SAVED, false, pool))
        assertEquals(ResultPrimaryAction.Save, ResultScreenModel.primaryAction(SaveStatus.NEW, true, pool))
        assertEquals(ResultPrimaryAction.Save, ResultScreenModel.primaryAction(SaveStatus.CHANGED, true, pool))
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
        assertEquals(ResultPrimaryAction.Compose, ResultScreenModel.primaryAction(SaveStatus.SAVED, true, fed))
    }

    @Test
    fun `open water 3 h with feed support, untrained gut - capped at the swimming cap, origin named`() {
        // Seuil sur 3 h : 70 g/h dans la matrice du ressenti, ramenés au plafond de la natation.
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true, level = IntensityLevel.THRESHOLD)

        assertEquals(IntakesDuringEffort.Allowed, fed.intakesDuring)
        assertFalse(ResultScreenModel.showsZeroTargets(fed))
        assertEquals(60.0, ResultScreenModel.cappedCaption(fed)!!, 0.0)
        assertEquals(DetailNote.CarbCapOrigin(CapOrigin.SPORT, 150.0), ResultScreenModel.carbCapOrigin(fed))
        val softCap = rows(fed, Nutrient.CARBS).filterIsInstance<DetailRow.Engine>().single {
            it.step.id ==
                StepId.SOFT_CAP
        }
        assertEquals(DetailNote.CarbCapOrigin(CapOrigin.SPORT, 150.0), softCap.note)
        assertEquals(CappedTextVariant.SWIMMING, fed.cappedTextVariant())
        // Collation avant (à partir de 75 min, avec ou sans ravitaillement), mêmes conseils après.
        assertEquals(AdviceRow.Before(BeforeAdvice.CARB_SNACK), ResultScreenModel.beforeRows(fed).last())
        assertEquals(expectedAfter, ResultScreenModel.afterRows(fed))
    }

    @Test
    fun `open water 3 h with feed support, trained gut - 90 g cap from the trained gut, beyond 2 h 30 only`() {
        val trained = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true, trainedGut = true)
        assertEquals(90.0, trained.carbs.step(StepId.SOFT_CAP)!!, 0.0)
        assertEquals(
            DetailNote.CarbCapOrigin(CapOrigin.SPORT_TRAINED_GUT, 150.0),
            ResultScreenModel.carbCapOrigin(trained)
        )

        val atLimit = swim(150.0, WaterVenue.OPEN_WATER, feedSupport = true, trainedGut = true)
        assertEquals(60.0, atLimit.carbs.step(StepId.SOFT_CAP)!!, 0.0)
        assertEquals(
            DetailNote.CarbCapOrigin(CapOrigin.SPORT_TRAINED_GUT_WITHOUT_EFFECT, 150.0),
            ResultScreenModel.carbCapOrigin(atLimit)
        )
    }

    @Test
    fun `the method cap is named when it is lower than the sport cap`() {
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
        // Règles hypothétiques (aucune règle livrée ne le fait) : plafond du sport au-dessus du plafond retenu.
        val higherSportCap = fed.copy(
            rules = fed.rules.copy(carbSoftCapGramsPerHour = 100.0, trainedGutCarbSoftCapGramsPerHour = 100.0)
        )

        assertEquals(CapOrigin.METHOD, ResultScreenModel.carbCapOrigin(higherSportCap)!!.origin)
    }

    @Test
    fun `sweat in water - one estimated sweat line naming the water, never air, profile, intensity or weight`() {
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true, waterTemperature = 22.0)
        val water = rows(fed, Nutrient.WATER)

        val forbidden = setOf(
            StepId.TEMPERATURE,
            StepId.RELATIVE_HUMIDITY,
            StepId.BASE_SWEAT_RATE,
            StepId.TEMPERATURE_SWEAT_FACTOR,
            StepId.HUMIDITY_SWEAT_FACTOR,
            StepId.INTENSITY_SWEAT_FACTOR,
            StepId.INTENSITY_INDEX,
            StepId.BODY_MASS,
            StepId.BODY_MASS_SWEAT_FACTOR,
            StepId.WATER_TEMPERATURE,
            StepId.WATER_SWEAT_RATE,
            StepId.WETSUIT_SWEAT_FLOOR
        )
        assertTrue(ids(water).none { it in forbidden })
        val sweat = water.filterIsInstance<DetailRow.Engine>().single { it.step.id == StepId.SWEAT_RATE }
        assertEquals(DetailNote.WaterSweat(22.0, false), sweat.note)
        assertFalse(ResultScreenModel.showsAirConditions(fed))
        assertEquals(
            // Méthode des glucides propre au sport d'eau à plafond (défaut 4 de la revue du 084-f).
            listOf(MethodText.PERCEIVED_WATER_SPORT_CAP, MethodText.HYDRATION_WATER, MethodText.DISCLAIMER),
            ResultScreenModel.methodTexts(fed)
        )
    }

    @Test
    fun `the 400 mL swimming water cap is named after the water maximum, applied only when it sets the water`() {
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true, waterTemperature = 22.0)
        val water = rows(fed, Nutrient.WATER)
        val ceiling = water.indexOfFirst { it is DetailRow.Engine && it.step.id == StepId.WATER_CEILING }
        assertEquals(DetailRow.SportWaterCap(400.0, applied = false), water[ceiling + 1])

        // Eau à 30 °C sur 4 h : 0,8 L/h de sueur, eau nécessaire 450 mL/h, ramenée au plafond de la natation.
        val warm = swim(240.0, WaterVenue.OPEN_WATER, feedSupport = true, waterTemperature = 30.0)
        assertEquals(400.0, warm.hydration.values.waterMlPerHour, 1e-9)
        assertTrue(rows(warm, Nutrient.WATER).contains(DetailRow.SportWaterCap(400.0, applied = true)))
    }

    @Test
    fun `without intakes the detail keeps only the duration, the estimated sweat loss and the expected weight loss`() {
        val pool = swim(60.0, WaterVenue.POOL)

        assertEquals(listOf(Nutrient.WATER), ResultScreenModel.detailSections(pool).map { it.nutrient })
        val water = rows(pool, Nutrient.WATER)
        assertEquals(listOf(StepId.DURATION, StepId.SWEAT_RATE, StepId.EXPECTED_BODY_MASS_LOSS), ids(water))
        assertEquals(DetailNote.WaterSweat(null, false), (water[1] as DetailRow.Engine).note)
        assertNull(ResultScreenModel.carbCapOrigin(pool))
        // Sans prise : l'estimation de la perte dans l'eau, sans la phrase sur l'eau conseillée.
        assertEquals(
            listOf(MethodText.NOTHING_DURING, MethodText.SWEAT_IN_WATER, MethodText.DISCLAIMER),
            ResultScreenModel.methodTexts(pool)
        )
        // Combinaison en eau chaude sans prise : la ligne de la combinaison est regroupée elle aussi.
        val warm = swim(150.0, WaterVenue.OPEN_WATER, waterTemperature = 26.0, wetsuit = true)
        assertEquals(
            listOf(StepId.DURATION, StepId.SWEAT_RATE, StepId.EXPECTED_BODY_MASS_LOSS),
            ids(rows(warm, Nutrient.WATER))
        )
    }

    @Test
    fun `cycling, running and trail keep their result and detail unchanged`() {
        val requests = listOf(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 150.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = 20.0,
                relativeHumidityPercent = 50.0
            ),
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.IF,
                durationMinutes = 240.0,
                ftpWatts = 250.0,
                intensityFactor = 0.8,
                trainedGut = true
            ),
            SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 180.0, rpe = 8),
            SessionRequest(Sport.TRAIL, IntensityMode.LEVEL, durationMinutes = 300.0, level = IntensityLevel.RACE)
        )
        requests.map(::calculate).forEach { calculation ->
            val name = calculation.request.sport.name
            assertFalse(name, ResultScreenModel.nothingDuring(calculation))
            assertFalse(name, ResultScreenModel.showsAdvice(calculation))
            assertNull(name, ResultScreenModel.carbCapOrigin(calculation))
            assertNull(name, ResultScreenModel.cappedCaption(calculation))
            assertTrue(name, ResultScreenModel.showsAirConditions(calculation))
            assertEquals(
                name,
                ResultScreenModel.detailSections(calculation.carbs.steps, calculation.hydration.steps),
                ResultScreenModel.detailSections(calculation)
            )
            ResultScreenModel.detailSections(calculation).forEach { section ->
                assertEquals(
                    name,
                    ResultScreenModel.detailRows(section, calculation.request.blocksAveragePowerWatts),
                    ResultScreenModel.detailRows(section, calculation)
                )
            }
            SaveStatus.entries.forEach { status ->
                listOf(true, false).forEach { canCompose ->
                    assertEquals(
                        name,
                        ResultScreenModel.primaryAction(status, canCompose),
                        ResultScreenModel.primaryAction(status, canCompose, calculation)
                    )
                }
            }
            assertEquals(MethodText.HYDRATION_AIR, ResultScreenModel.methodTexts(calculation)[1])
        }
    }
}

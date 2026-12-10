package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionOutcome
import app.fuel.domain.ftpNeeded
import app.fuel.domain.storedRequest
import app.fuel.domain.toPrefill
import app.fuel.domain.toSessionEntity
import app.fuel.engine.AssumptionCode
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 098 : séance vélo d'Intervals.icu sans FTP au profil, convertie en niveau ressenti avec les seuils du vélo
 * (< 0,60 / 0,75 / 0,85 / 0,95). De bout en bout : réponse Intervals.icu factice (`MockEngine`, aucune vraie clé),
 * pré-remplissage du formulaire puis calcul. Cas du porteur : « Endurance + Strides 60min », IF 0,76.
 */
class CyclingWithoutFtpLevelTest {
    // Mercredi 2 décembre 2026, 9 h à Paris.
    private val clock = Clock.fixed(Instant.parse("2026-12-02T08:00:00Z"), ZoneId.of("Europe/Paris"))
    private val withFtp = UserProfile(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0)
    private val withoutFtp = withFtp.copy(ftpW = null)

    private val weekJson = """
        [
          {"id": 98000001, "name": "Endurance 60min", "category": "WORKOUT", "type": "VirtualRide",
           "start_date_local": "2026-12-03T18:00:00", "moving_time": 3600, "icu_intensity": 76.0, "icu_ftp": 210},
          {"id": 98000002, "name": "Endurance 2h", "category": "WORKOUT", "type": "Ride",
           "start_date_local": "2026-12-04T10:00:00", "moving_time": 7200, "icu_intensity": 76.0, "icu_ftp": 210},
          {"id": 98000003, "name": "Footing 60min", "category": "WORKOUT", "type": "Run",
           "start_date_local": "2026-12-05T10:00:00", "moving_time": 3600, "icu_intensity": 76.0}
        ]
    """.trimIndent()

    private val workouts: List<PlannedWorkout> = runBlocking {
        val intervals = MockIntervals(clock) { json(weekJson) }
        intervals.connect()
        (intervals.source.week() as NetworkResult.Success).value
    }

    private fun workout(id: String) = workouts.single { it.id == id }

    private fun form(workout: PlannedWorkout, profile: UserProfile): SessionForm =
        SessionForm.initial(profile, clock.instant(), clock.zone)
            .prefilled(workout.toPrefill(profile, clock.zone), profile, clock.instant(), clock.zone)

    private fun calculate(form: SessionForm, profile: UserProfile): SessionCalculation {
        val outcome = SessionCalculator().calculate(requireNotNull(form.toRequest(profile)))
        return (outcome as SessionOutcome.Success).calculation
    }

    @Test
    fun `reference ride without FTP is prefilled as tempo and gives 20 g per hour (CA3, CA8)`() {
        val ride = workout("98000001")
        assertTrue(ride.ftpNeeded(withoutFtp))
        val form = form(ride, withoutFtp)
        assertEquals(IntensityMode.LEVEL, form.intensityMode)
        assertEquals(IntensityLevel.TEMPO, form.level)

        val calc = calculate(form, withoutFtp)
        assertEquals(20.0, calc.carbs.values.targetGramsPerHour, 0.0)
        assertEquals(5.0, calc.carbs.step(StepId.INTENSITY_INDEX)!!, 0.0)
        // Le détail indique toujours une estimation sans capteur.
        assertTrue(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE in calc.assumptions)
    }

    @Test
    fun `same ride with FTP 210 W is unchanged (CA3)`() {
        val form = form(workout("98000001"), withFtp)
        assertEquals(IntensityMode.IF, form.intensityMode)
        assertEquals(28.0, calculate(form, withFtp).carbs.values.targetGramsPerHour, 1.0)
    }

    @Test
    fun `running at IF 0,76 stays easy (CA2)`() {
        val form = form(workout("98000003"), withoutFtp)
        assertEquals(IntensityLevel.EASY, form.level)
        assertEquals(15.0, calculate(form, withoutFtp).carbs.values.targetGramsPerHour, 0.0)
    }

    @Test
    fun `water and sodium use index 5 and stay under the ceiling (CA6)`() {
        val form = form(workout("98000002"), withoutFtp).withManualTemperature("25")
        assertEquals(120, form.toRequest(withoutFtp)!!.durationMinutes!!.toInt())
        val hydration = calculate(form, withoutFtp).hydration
        assertEquals(25.0, hydration.step(StepId.TEMPERATURE)!!, 0.0)
        assertEquals(5.0, hydration.step(StepId.INTENSITY_INDEX)!!, 0.0)
        assertEquals(1.0, hydration.step(StepId.INTENSITY_SWEAT_FACTOR)!!, 1e-9)
        val sweatRate = hydration.step(StepId.SWEAT_RATE)!!
        assertTrue(hydration.values.waterMlPerHour <= 0.8 * sweatRate + 1e-9)
    }

    @Test
    fun `a session saved before the change keeps its level and target (CA5)`() {
        // Séance enregistrée avant le ticket 098 : IF 0,76 pré-rempli en « Facile » (ancien seuil < 0,80).
        val before = form(workout("98000001"), withoutFtp).copy(level = IntensityLevel.EASY)
        val saved = calculate(before, withoutFtp).toSessionEntity(
            plannedStartAt = clock.millis(),
            weatherSource = WeatherSource.NONE
        )
        assertEquals(ENGINE_VERSION, saved.engineVersion)
        assertEquals(12, ENGINE_VERSION) // tickets 119, 085-c, 123 et 124 : version du moteur seule (cible vélo inchangée)
        assertEquals(IntensityLevel.EASY, saved.intensityLevel)
        assertEquals(15.0, saved.targetCarbsGph, 0.0)

        // Rouvrir la séance relit l'instantané : ni le niveau ni la cible ne changent.
        val reopened = saved.storedRequest()
        assertEquals(IntensityLevel.EASY, reopened.level)
        val recalculated = (SessionCalculator().calculate(reopened) as SessionOutcome.Success).calculation
        assertEquals(15.0, recalculated.carbs.values.targetGramsPerHour, 0.0)
    }
}

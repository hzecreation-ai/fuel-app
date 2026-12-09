package app.fuel.network.intervals

import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-h (CA1 à CA3, CA5) : séances de natation Intervals.icu lues par le client (`MockEngine`). Fixture
 * `events_swim.json` **construite** d'après le schéma OpenAPI `Event` (anonymisée, aucune vraie clé) : une séance
 * `Swim`, une `OpenWaterSwim`, un type inconnu. Chaque événement porte `icu_ftp` et `joules` pour vérifier qu'aucune
 * puissance ni FTP n'est reprise pour la natation.
 */
class SwimmingEventsTest {
    private val today = LocalDate.parse("2026-12-09")

    private suspend fun week(): List<PlannedWorkout> {
        val body = requireNotNull(javaClass.getResource("/intervals/events_swim.json")).readText()
        val client = IntervalsClient(
            HttpClientFactory.create(
                MockEngine { respond(body, headers = headersOf(HttpHeaders.ContentType, "application/json")) },
                HttpClientFactory.REQUEST_TIMEOUT_MS
            )
        )
        val result = client.plannedWorkouts("0", "testkey123456", today, today.plusDays(6))
        return (result as NetworkResult.Success).value
    }

    @Test
    fun `Swim is a pool swim with its duration and no power`() = runTest {
        val swim = week().single { it.id == "83000001" }

        assertEquals(Sport.SWIMMING, swim.sport)
        assertEquals(WaterVenue.POOL, swim.waterVenue)
        assertEquals("Swim", swim.typeLabel)
        assertEquals(LocalDateTime.parse("2026-12-10T12:15:00"), swim.start)
        assertEquals(45, swim.durationMinutes)
        assertEquals(IntensityLevel.EASY, swim.level)
        assertNoPower(swim)
        assertTrue(swim.missing.isEmpty())
    }

    @Test
    fun `OpenWaterSwim is an open water swim with its duration and no power`() = runTest {
        val swim = week().single { it.id == "83000002" }

        assertEquals(Sport.SWIMMING, swim.sport)
        assertEquals(WaterVenue.OPEN_WATER, swim.waterVenue)
        assertEquals(90, swim.durationMinutes)
        assertEquals(IntensityLevel.TEMPO, swim.level)
        assertNoPower(swim)
        assertTrue(swim.missing.isEmpty())
    }

    @Test
    fun `an unknown type keeps the sport to complete and no water venue`() = runTest {
        val other = week().single { it.id == "83000003" }

        assertNull(other.sport)
        assertNull(other.waterVenue)
        assertEquals("NordicSki", other.typeLabel)
        assertEquals(setOf(MissingField.SPORT), other.missing)
        // Comportement d'avant le 084-h : la FTP d'un type inconnu reste lue.
        assertEquals(250, other.ftpWatts)
    }

    @Test
    fun `land sports carry no water venue`() {
        Sport.entries.filter { it.waterVenues.isEmpty() }.flatMap { IntervalsSportTypes.typesOf(it) }.forEach { type ->
            val workout = PlannedWorkoutMapper.map(EventDto(id = 1, type = type, movingTime = 3_600.0, icuFtp = 250.0))
            assertNull(type, workout.waterVenue)
            assertEquals(type, 250, workout.ftpWatts)
        }
    }

    // --- Revue + QA du 084-h ---

    @Test
    fun `a swim without duration nor intensity stays a pool swim to complete`() {
        val swim = PlannedWorkoutMapper.map(EventDto(id = 2, type = "Swim", icuFtp = 250.0))

        assertEquals(Sport.SWIMMING, swim.sport)
        assertEquals(WaterVenue.POOL, swim.waterVenue)
        assertEquals(setOf(MissingField.DURATION, MissingField.INTENSITY), swim.missing)
        assertNull(swim.level)
        assertNull(swim.ftpWatts)
    }

    @Test
    fun `swim steps in distance at a pace target are kept, without watts`() {
        val doc = HttpClientFactory.json.parseToJsonElement(
            """{"steps": [
                 {"distance": 400, "warmup": true, "pace": {"start": 70, "end": 80, "units": "%pace"}},
                 {"reps": 4, "steps": [{"distance": 100, "pace": {"value": 95, "units": "%pace"}}]}
               ]}"""
        )
        val swim = PlannedWorkoutMapper.map(
            EventDto(id = 3, type = "OpenWaterSwim", movingTime = 3_600.0, icuFtp = 250.0, workoutDoc = doc)
        )

        assertEquals(WaterVenue.OPEN_WATER, swim.waterVenue)
        assertNull(swim.ftpWatts)
        assertNull(swim.blocksPowerFraction)
        val warmup = swim.steps.first() as WorkoutStep.Single
        assertEquals(400.0, warmup.distanceMeters!!, 0.0)
        assertEquals(TargetKind.PACE, warmup.target!!.kind)
        val repeat = swim.steps[1] as WorkoutStep.Repeat
        assertEquals(4, repeat.reps)
        assertEquals(TargetKind.PACE, (repeat.steps.single() as WorkoutStep.Single).target!!.kind)
    }

    private fun assertNoPower(workout: PlannedWorkout) {
        assertNull(workout.intensityFactor)
        assertNull(workout.ftpWatts)
        assertNull(workout.plannedWorkJoules)
        assertNull(workout.blocksPowerFraction)
    }
}

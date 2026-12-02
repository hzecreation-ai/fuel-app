package app.fuel.network.intervals

import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.time.LocalDate
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Ticket 096 : puissance moyenne déduite des blocs du `workout_doc` (fraction de la FTP) et conditions de validité.
 * Fixture `events_blocks_power.json` : réponse **construite** d'après le format `workout_doc` décrit par Intervals.icu
 * (étapes, `reps`, `ramp`, cibles `%ftp` / `w` / `%lthr`, champs annexes `_power`, `zoneTimes` ignorés), dont la
 * séance de référence du porteur « Endurance + Strides 60min » (FTP 210 W, IF 0,76, sans `joules`).
 */
class WorkoutAveragePowerTest {
    private fun json(text: String): JsonElement = HttpClientFactory.json.parseToJsonElement(text)

    private fun fraction(doc: String, moving: Double = 3600.0, intensity: Double = 0.76, ftp: Double? = 210.0) =
        WorkoutAveragePower.fraction(json(doc), ftp, moving, intensity)

    private fun fixtureWorkouts(): List<PlannedWorkout> = kotlinx.coroutines.runBlocking {
        val body = requireNotNull(javaClass.getResource("/intervals/events_blocks_power.json")).readText()
        val client = IntervalsClient(
            HttpClientFactory.create(
                MockEngine { respond(body, headers = headersOf(HttpHeaders.ContentType, "application/json")) }
            )
        )
        val day = LocalDate.parse("2026-12-03")
        val result = client.plannedWorkouts(IntervalsCredentials("0", "testkey-096-not-real"), day, day.plusDays(6))
        (result as NetworkResult.Success).value
    }

    @Test
    fun `reference workout of the owner gives about 145 W at FTP 210 (CA1, CA2)`() {
        val workout = fixtureWorkouts().single { it.id == "83000001" }
        // (600 × 60 + 1 200 × 75 + 4 × (30 × 120 + 60 × 55) + 840 × 75 + 600 × 55) / 3 600 = 69,33 % FTP.
        val fraction = workout.blocksPowerFraction!!
        assertEquals(249_600.0 / 3_600.0 / 100.0, fraction, 1e-9)
        assertEquals(145.6, 210 * fraction, 0.1)
        assertNull(workout.plannedWorkJoules)
        // CA5 : l'IF reste celui d'Intervals.icu.
        assertEquals(0.76, workout.intensityFactor!!, 1e-9)
    }

    @Test
    fun `joules from Intervals stay available and take precedence downstream (CA4)`() {
        val workout = fixtureWorkouts().single { it.id == "83000002" }
        assertEquals(540_000.0, workout.plannedWorkJoules!!, 0.0)
        assertNotNull(workout.blocksPowerFraction)
    }

    @Test
    fun `targets in watts are converted with the Intervals FTP (CA6)`() {
        val workout = fixtureWorkouts().single { it.id == "83000003" }
        // (900 × 120 + 3 600 × 150 + 900 × 120) / 5 400 = 140 W = 0,70 × 200 W.
        assertEquals(0.70, workout.blocksPowerFraction!!, 1e-9)
    }

    @Test
    fun `heart rate targets fall back to the current calculation (CA3, CA6)`() {
        assertNull(fixtureWorkouts().single { it.id == "83000004" }.blocksPowerFraction)
    }

    @Test
    fun `ramp counts its mean, range its middle`() {
        val doc = """{"steps":[
            {"duration":1800,"ramp":true,"power":{"start":50,"end":90,"units":"%ftp"}},
            {"duration":1800,"power":{"start":60,"end":80,"units":"%ftp"}}
        ]}"""
        assertEquals(0.70, fraction(doc, intensity = 0.75)!!, 1e-9)
    }

    @Test
    fun `nested repeats are multiplied (CA6)`() {
        // 2 × (3 × (60 s à 120 % + 60 s à 60 %) + 240 s à 50 %) = 2 × 600 s ; + 2 400 s à 70 %.
        val doc = """{"steps":[
            {"reps":2,"steps":[
                {"reps":3,"steps":[
                    {"duration":60,"power":{"value":120,"units":"%ftp"}},
                    {"duration":60,"power":{"value":60,"units":"%ftp"}}
                ]},
                {"duration":240,"power":{"value":50,"units":"%ftp"}}
            ]},
            {"duration":2400,"power":{"value":70,"units":"%ftp"}}
        ]}"""
        val expected = (2 * (3 * (60 * 120.0 + 60 * 60.0) + 240 * 50.0) + 2400 * 70.0) / 3600.0 / 100.0
        assertEquals(expected, fraction(doc, intensity = 0.80)!!, 1e-9)
    }

    @Test
    fun `power without units is read as percent of FTP, like the mini chart`() {
        assertEquals(0.70, fraction("""{"steps":[{"duration":3600,"power":{"value":70}}]}""", intensity = 0.72)!!, 1e-9)
    }

    @Test
    fun `steady workout gives a VI of exactly 1, accepted`() {
        assertEquals(0.76, fraction("""{"steps":[{"duration":3600,"power":{"value":76,"units":"%ftp"}}]}""")!!, 1e-9)
    }

    @Test
    fun `less than 90 percent of the time in power targets falls back (CA3)`() {
        // 3 000 s en puissance sur 3 600 s (83 %) : le reste au cardio.
        val doc = """{"steps":[
            {"duration":3000,"power":{"value":70,"units":"%ftp"}},
            {"duration":600,"hr":{"value":80,"units":"%lthr"}}
        ]}"""
        assertNull(fraction(doc))
        // 3 300 s sur 3 600 s (91,7 %) : accepté, moyenne des seuls blocs en puissance.
        val ok = """{"steps":[
            {"duration":3300,"power":{"value":70,"units":"%ftp"}},
            {"duration":300}
        ]}"""
        assertEquals(0.70, fraction(ok)!!, 1e-9)
    }

    @Test
    fun `power zones are too imprecise and fall back (CA6)`() {
        assertNull(fraction("""{"steps":[{"duration":3600,"power":{"value":2,"units":"power_zone"}}]}"""))
    }

    @Test
    fun `a free ride block falls back (CA3)`() {
        val doc = """{"steps":[
            {"duration":3500,"power":{"value":70,"units":"%ftp"}},
            {"duration":100,"freeride":true}
        ]}"""
        assertNull(fraction(doc))
    }

    @Test
    fun `a block given in distance falls back`() {
        val doc = """{"steps":[
            {"duration":3400,"power":{"value":70,"units":"%ftp"}},
            {"distance":2000,"power":{"value":70,"units":"%ftp"}}
        ]}"""
        assertNull(fraction(doc))
    }

    @Test
    fun `blocks more than 5 percent away from the planned duration fall back (CA3)`() {
        val doc = """{"steps":[{"duration":3600,"power":{"value":70,"units":"%ftp"}}]}"""
        assertNotNull(fraction(doc, moving = 3600.0 / 1.05 + 1, intensity = 0.72))
        assertNull(fraction(doc, moving = 3400.0, intensity = 0.72))
        assertNull(fraction(doc, moving = 3800.0, intensity = 0.72))
    }

    @Test
    fun `implied VI outside 1,0 to 1,3 falls back (CA3)`() {
        val doc = """{"steps":[{"duration":3600,"power":{"value":70,"units":"%ftp"}}]}"""
        assertNull(fraction(doc, intensity = 0.69)) // VI 0,99
        assertNotNull(fraction(doc, intensity = 0.91)) // VI 1,30
        assertNull(fraction(doc, intensity = 0.92)) // VI 1,31
    }

    @Test
    fun `watts without FTP are not power targets`() {
        assertNull(fraction("""{"steps":[{"duration":3600,"power":{"value":150,"units":"w"}}]}""", ftp = null))
    }

    @Test
    fun `missing or unreadable document, missing duration or IF give null without error`() {
        assertNull(WorkoutAveragePower.fraction(null, 210.0, 3600.0, 0.76))
        assertNull(fraction("""{}"""))
        assertNull(fraction("""{"steps":"oops"}"""))
        assertNull(fraction("""[1,2]"""))
        val doc = json("""{"steps":[{"duration":3600,"power":{"value":70}}]}""")
        assertNull(WorkoutAveragePower.fraction(doc, 210.0, null, 0.76))
        assertNull(WorkoutAveragePower.fraction(doc, 210.0, 3600.0, null))
    }

    @Test
    fun `non cycling workouts get no fraction`() {
        val event = EventDto(
            id = 1,
            type = "Run",
            movingTime = 3600.0,
            icuIntensity = 76.0,
            workoutDoc = json("""{"steps":[{"duration":3600,"power":{"value":70}}]}""")
        )
        assertNull(PlannedWorkoutMapper.map(event).blocksPowerFraction)
    }
}

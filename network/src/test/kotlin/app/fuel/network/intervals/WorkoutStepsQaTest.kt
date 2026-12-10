package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA du ticket 082 (§76 de `docs/tests.md`) : lecture robuste de `description` et de `workout_doc` structuré (champs
 * absents, formats inattendus, documents énormes ou trop imbriqués) ; un événement n'est jamais perdu à cause du détail.
 */
class WorkoutStepsQaTest {
    private fun json(text: String): JsonElement = HttpClientFactory.json.parseToJsonElement(text)

    private fun event(extra: String) = PlannedWorkoutMapper.map(
        HttpClientFactory.json.decodeFromString(
            EventDto.serializer(),
            """{"id":7,"name":"S","category":"WORKOUT","type":"Ride","start_date_local":"2026-12-04T10:00:00",
               "moving_time":3600$extra}"""
        )
    )

    @Test
    fun `absent or null description and workout_doc give no description and no steps`() {
        val absent = event("")
        assertNull(absent.description)
        assertTrue(absent.steps.isEmpty())
        val nulls = event(""","description":null,"workout_doc":null""")
        assertNull(nulls.description)
        assertTrue(nulls.steps.isEmpty())
    }

    @Test
    fun `a very long description is kept whole, line breaks included`() {
        val long = (1..400).joinToString("\n") { "Ligne $it : 3 × 10 min au seuil, récupération 5 min." }
        val workout = event(""","description":"$long"""")
        assertEquals(400, workout.description!!.lines().size)
    }

    @Test
    fun `reps out of range are bounded, zero or negative reps count once`() {
        val steps = WorkoutSteps.steps(
            json(
                """{"steps":[
                  {"reps":100000,"steps":[{"duration":10}]},
                  {"reps":0,"steps":[{"duration":10}]},
                  {"reps":-3,"steps":[{"duration":10}]},
                  {"reps":2.6,"steps":[{"duration":10}]}
                ]}"""
            ),
            null
        )
        assertEquals(listOf(50, 1, 1, 3), steps.map { (it as WorkoutStep.Repeat).reps })
    }

    @Test
    fun `too deep nesting is cut, huge documents are capped at 200 steps`() {
        var nested = """{"duration":10}"""
        repeat(10) { nested = """{"reps":2,"steps":[$nested]}""" }
        val deep = WorkoutSteps.steps(json("""{"steps":[$nested]}"""), null)
        assertTrue(deep.isEmpty())

        val many = (1..5000).joinToString(",") { """{"duration":10}""" }
        val capped = WorkoutSteps.steps(json("""{"steps":[$many]}"""), null)
        assertEquals(200, capped.size)
    }

    @Test
    fun `negative, zero or missing durations are ignored, a target without value is no target`() {
        val steps = WorkoutSteps.steps(
            json(
                """{"steps":[
                  {"duration":-60},{"duration":0},{"distance":-5},
                  {"duration":60,"power":{"units":"%ftp"}},
                  {"duration":60,"power":{"start":80,"units":"%FTP"}}
                ]}"""
            ),
            null
        )
        assertEquals(2, steps.size)
        assertNull((steps[0] as WorkoutStep.Single).target)
        val ranged = (steps[1] as WorkoutStep.Single).target!!
        assertEquals("%ftp", ranged.units)
        assertEquals(80.0, ranged.end, 1e-9)
    }

    @Test
    fun `steps object instead of array gives no steps and keeps the event`() {
        val workout = event(""","workout_doc":{"steps":{"duration":60}},"description":"ok"""")
        assertTrue(workout.steps.isEmpty())
        assertEquals("ok", workout.description)
    }
}

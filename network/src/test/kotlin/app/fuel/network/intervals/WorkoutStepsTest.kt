package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 082 : structure des étapes (`workout_doc`) gardée pour le détail d'une séance Intervals.icu (répétitions,
 * sous-étapes, textes, cibles d'origine) et description de l'événement. Documents construits d'après le format décrit
 * sur le forum officiel (`steps[]`, `reps`, `text`, `warmup`, `cooldown`, `power`/`hr`/`pace`).
 */
class WorkoutStepsTest {
    private fun json(text: String): JsonElement = HttpClientFactory.json.parseToJsonElement(text)

    private val doc = """{"steps":[
        {"duration":900,"warmup":true,"ramp":true,"power":{"start":50,"end":75,"units":"%ftp"}},
        {"reps":8,"text":"8x","steps":[
            {"duration":15,"text":"Effort","power":{"value":106,"units":"%ftp"}},
            {"duration":225,"text":"Récupération","power":{"value":65,"units":"%ftp"}}
        ]},
        {"duration":480,"text":"Endurance","hr":{"value":2,"units":"hr_zone"}},
        {"distance":1000,"pace":{"start":90,"end":95,"units":"%pace"}},
        {"duration":300,"cooldown":true,"freeride":true}
    ]}"""

    @Test
    fun `repeats keep their structure, texts and kinds`() {
        val steps = WorkoutSteps.steps(json(doc), ftpWatts = 250.0)

        assertEquals(5, steps.size)
        val warmup = steps[0] as WorkoutStep.Single
        assertEquals(StepKind.WARMUP, warmup.kind)
        assertNull(warmup.label)
        assertTrue(warmup.ramp)
        assertEquals(StepTarget(TargetKind.POWER, 50.0, 75.0, "%ftp"), warmup.target)
        assertEquals(62.5, warmup.percent!!, 1e-9)

        val repeat = steps[1] as WorkoutStep.Repeat
        assertEquals(8, repeat.reps)
        assertEquals("8x", repeat.label)
        assertEquals(listOf("Effort", "Récupération"), repeat.steps.map { (it as WorkoutStep.Single).label })
        assertEquals(15.0, (repeat.steps[0] as WorkoutStep.Single).durationSec!!, 1e-9)

        val endurance = steps[2] as WorkoutStep.Single
        assertEquals(StepTarget(TargetKind.HEART_RATE, 2.0, 2.0, "hr_zone"), endurance.target)

        val distance = steps[3] as WorkoutStep.Single
        assertNull(distance.durationSec)
        assertEquals(1000.0, distance.distanceMeters!!, 1e-9)
        assertEquals(TargetKind.PACE, distance.target!!.kind)

        val cooldown = steps[4] as WorkoutStep.Single
        assertEquals(StepKind.COOLDOWN, cooldown.kind)
        assertTrue(cooldown.freeride)
        assertNull(cooldown.target)
    }

    @Test
    fun `total duration counts repetitions and ignores distance steps`() {
        val steps = WorkoutSteps.steps(json(doc), ftpWatts = 250.0)
        assertEquals(900.0 + 8 * 240.0 + 480.0 + 300.0, WorkoutSteps.totalSeconds(steps), 1e-9)
    }

    @Test
    fun `watts are converted for the zone but the target keeps its unit`() {
        val steps = WorkoutSteps.steps(json("""{"steps":[{"duration":60,"power":{"value":300,"units":"w"}}]}"""), 250.0)
        val step = steps.single() as WorkoutStep.Single
        assertEquals(StepTarget(TargetKind.POWER, 300.0, 300.0, "w"), step.target)
        assertEquals(120.0, step.percent!!, 1e-9)
    }

    @Test
    fun `missing, empty or unreadable documents give no steps without error`() {
        assertEquals(emptyList<WorkoutStep>(), WorkoutSteps.steps(null, null))
        assertEquals(emptyList<WorkoutStep>(), WorkoutSteps.steps(json("""{}"""), null))
        assertEquals(emptyList<WorkoutStep>(), WorkoutSteps.steps(json("""{"steps":"oops"}"""), null))
        assertEquals(emptyList<WorkoutStep>(), WorkoutSteps.steps(json("""[1]"""), null))
        // Étape sans durée ni distance ignorée ; répétition sans sous-étape valide ignorée.
        assertEquals(
            emptyList<WorkoutStep>(),
            WorkoutSteps.steps(json("""{"steps":[{"text":"x"},{"reps":3,"steps":[{"text":"y"}]}]}"""), null)
        )
    }

    @Test
    fun `event description and structured steps are mapped`() {
        val event = HttpClientFactory.json.decodeFromString(
            EventDto.serializer(),
            """{"id":1,"name":"Endurance + Strides","category":"WORKOUT","type":"Ride",
                "start_date_local":"2026-12-04","moving_time":3600,"icu_ftp":250,
                "description":"  Endurance en zone 2 avec 8 lignes droites.  ",
                "workout_doc":$doc}"""
        )
        val workout = PlannedWorkoutMapper.map(event)
        assertEquals("Endurance en zone 2 avec 8 lignes droites.", workout.description)
        assertEquals(5, workout.steps.size)
        // Le mini-graphique garde ses segments à plat (8 répétitions dépliées).
        assertEquals(1 + 16 + 3, workout.segments.size)
    }

    @Test
    fun `blank description is dropped`() {
        val event = HttpClientFactory.json.decodeFromString(EventDto.serializer(), """{"id":1,"description":"   "}""")
        assertNull(PlannedWorkoutMapper.map(event).description)
    }
}

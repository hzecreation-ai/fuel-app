package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 026 : conversion des étapes `workout_doc` en segments du mini-graphique. */
class WorkoutProfileTest {
    private fun json(text: String): JsonElement = HttpClientFactory.json.parseToJsonElement(text)

    private fun segments(doc: String, ftp: Double? = 250.0, speed: Double? = null) =
        WorkoutProfile.segments(json(doc), ftp, speed)

    @Test
    fun `repeats are unfolded in order`() {
        val result = segments(
            """{"steps":[
                {"duration":600,"power":{"value":60,"units":"%ftp"}},
                {"reps":3,"text":"3x","steps":[
                    {"duration":300,"power":{"value":110,"units":"%ftp"}},
                    {"duration":120,"power":{"value":50,"units":"%ftp"}}
                ]}
            ]}"""
        )
        assertEquals(7, result.size)
        assertEquals(listOf(600.0, 300.0, 120.0, 300.0, 120.0, 300.0, 120.0), result.map { it.durationSec })
        assertEquals(listOf(60.0, 110.0, 50.0, 110.0, 50.0, 110.0, 50.0), result.map { it.startPercent })
        assertEquals(1860.0, result.sumOf { it.durationSec }, 1e-9)
    }

    @Test
    fun `ramps keep start and end, ranges without ramp are flat at their middle`() {
        val result = segments(
            """{"steps":[
                {"duration":600,"ramp":true,"warmup":true,"power":{"start":50,"end":75,"units":"%ftp"}},
                {"duration":900,"power":{"start":75,"end":85,"units":"%ftp"}}
            ]}"""
        )
        assertEquals(WorkoutSegment(600.0, 50.0, 75.0), result[0])
        assertTrue(result[0].isRamp)
        assertEquals(WorkoutSegment(900.0, 80.0, 80.0), result[1])
        assertEquals(80.0, result[1].meanPercent!!, 1e-9)
    }

    @Test
    fun `no steps, empty or unreadable document give an empty profile without error`() {
        assertEquals(emptyList<WorkoutSegment>(), WorkoutProfile.segments(null as JsonElement?, 250.0, null))
        assertEquals(emptyList<WorkoutSegment>(), segments("""{}"""))
        assertEquals(emptyList<WorkoutSegment>(), segments("""{"steps":[]}"""))
        assertEquals(emptyList<WorkoutSegment>(), segments("""{"steps":"oops"}"""))
        assertEquals(emptyList<WorkoutSegment>(), segments("""[1,2]"""))
        assertNull(WorkoutProfile.dominantZone(emptyList()))
        assertNull(WorkoutProfile.peakZone(emptyList()))
    }

    @Test
    fun `watts, zones, heart rate and pace are converted to percent of threshold`() {
        val result = segments(
            """{"steps":[
                {"duration":60,"power":{"value":200,"units":"w"}},
                {"duration":60,"power":{"value":4,"units":"power_zone"}},
                {"duration":60,"hr":{"value":90,"units":"%lthr"}},
                {"duration":60,"hr":{"value":2,"units":"hr_zone"}},
                {"duration":60,"pace":{"value":95,"units":"%pace"}},
                {"duration":60,"power":{"value":90}}
            ]}"""
        )
        assertEquals(listOf(80.0, 98.0, 83.0, 65.0, 95.0, 90.0), result.map { it.startPercent })
    }

    @Test
    fun `free ride, missing target and watts without FTP are neutral`() {
        val result = segments(
            """{"steps":[
                {"duration":600,"freeride":true},
                {"duration":300},
                {"duration":300,"power":{"value":200,"units":"w"}}
            ]}""",
            ftp = null
        )
        assertEquals(3, result.size)
        assertTrue(result.all { it.startPercent == null && it.meanPercent == null })
    }

    @Test
    fun `distance steps use the session speed, steps without length are skipped`() {
        val result = segments(
            """{"steps":[{"distance":1000,"pace":{"value":100,"units":"%pace"}},{"text":"note"}]}""",
            speed = 4.0
        )
        assertEquals(listOf(WorkoutSegment(250.0, 100.0, 100.0)), result)
    }

    @Test
    fun `absurd repeats are bounded`() {
        val result = segments("""{"steps":[{"reps":100000,"steps":[{"duration":10,"power":{"value":100}}]}]}""")
        assertEquals(50, result.size)
    }

    @Test
    fun `nested repeats without valid step stay bounded`() {
        // 4 niveaux × 50 répétitions × 20 étapes sans durée : sans budget, ~10¹¹ tours.
        val empty = (1..20).joinToString(",") { """{"duration":0}""" }
        var doc = """{"reps":50,"steps":[$empty]}"""
        repeat(3) { doc = """{"reps":50,"steps":[$doc,$empty]}""" }
        val started = System.nanoTime()
        assertTrue(segments("""{"steps":[$doc]}""").isEmpty())
        assertTrue((System.nanoTime() - started) < 2_000_000_000L)
    }

    @Test
    fun `zones, dominant and peak`() {
        assertEquals(1, WorkoutProfile.zoneOf(50.0))
        assertEquals(2, WorkoutProfile.zoneOf(55.0))
        assertEquals(4, WorkoutProfile.zoneOf(100.0))
        assertEquals(7, WorkoutProfile.zoneOf(200.0))
        val profile = listOf(
            WorkoutSegment(3000.0, 65.0, 65.0),
            WorkoutSegment(60.0, 130.0, 130.0),
            WorkoutSegment(600.0, 50.0, 75.0)
        )
        assertEquals(2, WorkoutProfile.dominantZone(profile))
        assertEquals(6, WorkoutProfile.peakZone(profile))
    }

    @Test
    fun `the event mapper reads workout_doc and keeps events whose doc is odd`() {
        val event = HttpClientFactory.json.decodeFromString(
            EventDto.serializer(),
            """{"id":1,"type":"Ride","moving_time":900,"icu_ftp":200,
                "workout_doc":{"steps":[{"duration":900,"power":{"value":150,"units":"w"}}]}}"""
        )
        assertEquals(listOf(WorkoutSegment(900.0, 75.0, 75.0)), PlannedWorkoutMapper.map(event).segments)
        val odd = HttpClientFactory.json.decodeFromString(
            EventDto.serializer(),
            """{"id":2,"type":"Ride","workout_doc":{"steps":[{"duration":"long"}]}}"""
        )
        assertEquals(emptyList<WorkoutSegment>(), PlannedWorkoutMapper.map(odd).segments)
    }
}

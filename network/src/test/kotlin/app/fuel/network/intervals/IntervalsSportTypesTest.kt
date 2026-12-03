package app.fuel.network.intervals

import app.fuel.engine.Sport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Table des types Intervals.icu → sport (ticket 083) : mêmes correspondances qu'avant le catalogue. */
class IntervalsSportTypesTest {
    @Test
    fun `known types map to their sport`() {
        val expected = mapOf(
            "Ride" to Sport.CYCLING,
            "VirtualRide" to Sport.CYCLING,
            "GravelRide" to Sport.CYCLING,
            "MountainBikeRide" to Sport.CYCLING,
            "EBikeRide" to Sport.CYCLING,
            "TrackRide" to Sport.CYCLING,
            "Run" to Sport.RUNNING,
            "VirtualRun" to Sport.RUNNING,
            "TrailRun" to Sport.TRAIL
        )

        assertEquals(expected, expected.keys.associateWith { IntervalsSportTypes.sportOf(it) })
    }

    @Test
    fun `unknown, missing or differently cased types give no sport`() {
        listOf("Swim", "NordicSki", "Workout", "ride", "", null).forEach {
            assertNull(it, IntervalsSportTypes.sportOf(it))
        }
    }

    @Test
    fun `a type belongs to one sport only`() {
        val all = Sport.entries.flatMap { IntervalsSportTypes.typesOf(it) }
        assertEquals(all.size, all.toSet().size)
    }
}

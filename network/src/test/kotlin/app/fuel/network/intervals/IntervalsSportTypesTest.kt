package app.fuel.network.intervals

import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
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
        // « Swim » est reconnu depuis le ticket 084-h (natation) ; sa casse différente reste inconnue.
        listOf("swim", "NordicSki", "Workout", "ride", "", null).forEach {
            assertNull(it, IntervalsSportTypes.sportOf(it))
        }
    }

    @Test
    fun `a type belongs to one sport only`() {
        val all = Sport.entries.flatMap { IntervalsSportTypes.typesOf(it) }
        assertEquals(all.size, all.toSet().size)
    }

    // --- Ticket 084-h : natation ---

    @Test
    fun `swimming types are Swim and OpenWaterSwim`() {
        assertEquals(setOf("Swim", "OpenWaterSwim"), IntervalsSportTypes.typesOf(Sport.SWIMMING))
        assertEquals(Sport.SWIMMING, IntervalsSportTypes.sportOf("Swim"))
        assertEquals(Sport.SWIMMING, IntervalsSportTypes.sportOf("OpenWaterSwim"))
    }

    @Test
    fun `each water venue has its own type and back`() {
        assertEquals("Swim", IntervalsSportTypes.typeOf(WaterVenue.POOL))
        assertEquals("OpenWaterSwim", IntervalsSportTypes.typeOf(WaterVenue.OPEN_WATER))
        WaterVenue.entries.forEach {
            assertEquals(it, IntervalsSportTypes.waterVenueOf(IntervalsSportTypes.typeOf(it)))
        }
    }

    @Test
    fun `the types of a water sport are exactly those of its venues`() {
        Sport.entries.filter { it.waterVenues.isNotEmpty() }.forEach { sport ->
            assertEquals(sport.waterVenues.map(IntervalsSportTypes::typeOf).toSet(), IntervalsSportTypes.typesOf(sport))
        }
    }

    @Test
    fun `land, unknown or differently cased types give no water venue`() {
        val land = Sport.entries.filter { it.waterVenues.isEmpty() }.flatMap { IntervalsSportTypes.typesOf(it) }
        (land + listOf("swim", "OpenWater", "NordicSki", "", null)).forEach {
            assertNull(it, IntervalsSportTypes.waterVenueOf(it))
        }
    }
}

package app.fuel.engine

import app.fuel.engine.perceived.PerceivedEffortCarbCalculator
import app.fuel.engine.perceived.PerceivedEffortInput
import app.fuel.engine.perceived.PerceivedIntensity
import app.fuel.engine.perceived.TrailCourse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Catalogue des sports (ticket 083) : caractéristiques fidèles aux règles d'avant le catalogue ; natation (084-c). */
class SportTest {
    @Test
    fun `stored names never change and a new sport comes last`() {
        // Room, DataStore et l'export stockent le nom : un renommage casserait les données existantes. L'ordre sert au
        // tri de l'export : la natation (ticket 084-c) est la dernière constante.
        assertEquals(listOf("CYCLING", "RUNNING", "TRAIL", "SWIMMING"), Sport.entries.map { it.name })
    }

    @Test
    fun `power method is for cycling only`() {
        assertEquals(listOf(Sport.CYCLING), Sport.entries.filter { it.supportsPower })
    }

    @Test
    fun `course estimate is for trail only`() {
        assertEquals(listOf(Sport.TRAIL), Sport.entries.filter { it.supportsCourseEstimate })
    }

    @Test
    fun `bottle on the bike, flask on foot, no container in the water`() {
        assertEquals(
            mapOf(
                Sport.CYCLING to DrinkContainer.BOTTLE,
                Sport.RUNNING to DrinkContainer.FLASK,
                Sport.TRAIL to DrinkContainer.FLASK,
                Sport.SWIMMING to null
            ),
            Sport.entries.associateWith { it.container }
        )
    }

    /** Ticket 084-c (CA1, D1) : piscine et eau libre pour la natation seulement ; ravitaillement en eau libre seulement. */
    @Test
    fun `water venues are those of swimming only`() {
        assertEquals(
            mapOf(
                Sport.CYCLING to emptySet(),
                Sport.RUNNING to emptySet(),
                Sport.TRAIL to emptySet(),
                Sport.SWIMMING to setOf(WaterVenue.POOL, WaterVenue.OPEN_WATER)
            ),
            Sport.entries.associateWith { it.waterVenues }
        )
        assertFalse(WaterVenue.POOL.feedSupportPossible)
        assertTrue(WaterVenue.OPEN_WATER.feedSupportPossible)
    }

    /** Ticket 084-c (CA1, D5, D8) : rappels pendant l'effort à terre, jamais dans l'eau (lecteur : 084-g). */
    @Test
    fun `reminders during the effort on land only`() {
        assertEquals(
            listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL),
            Sport.entries.filter { it.remindersDuringEffort }
        )
    }

    @Test
    fun `a course is accepted exactly where the catalogue allows it`() {
        val calculator = PerceivedEffortCarbCalculator()
        Sport.entries.forEach { sport ->
            val result = calculator.calculate(
                PerceivedEffortInput(sport, PerceivedIntensity.Rpe(5), course = TrailCourse(20.0, 800.0))
            )
            assertEquals(sport.supportsCourseEstimate, result is EngineResult.Success, "sport $sport")
        }
    }
}

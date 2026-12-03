package app.fuel.engine

import app.fuel.engine.perceived.PerceivedEffortCarbCalculator
import app.fuel.engine.perceived.PerceivedEffortInput
import app.fuel.engine.perceived.PerceivedIntensity
import app.fuel.engine.perceived.TrailCourse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Catalogue des sports (ticket 083) : caractéristiques fidèles aux règles d'avant le catalogue. */
class SportTest {
    @Test
    fun `stored names never change`() {
        // Room, DataStore et l'export stockent le nom : un renommage casserait les données existantes.
        assertEquals(listOf("CYCLING", "RUNNING", "TRAIL"), Sport.entries.map { it.name })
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
    fun `bottle on the bike, flask on foot`() {
        assertEquals(
            mapOf(
                Sport.CYCLING to DrinkContainer.BOTTLE,
                Sport.RUNNING to DrinkContainer.FLASK,
                Sport.TRAIL to DrinkContainer.FLASK
            ),
            Sport.entries.associateWith { it.container }
        )
    }

    @Test
    fun `every current sport allows fueling during the effort`() {
        assertTrue(Sport.entries.all { it.canFuelDuringEffort })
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

package app.fuel.network.intervals

import app.fuel.engine.Sport
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QA ticket 083 : la table des types Intervals.icu passe par le catalogue ; ce que le mappeur garde d'une séance
 * reste celui d'avant (`sport == CYCLING` remplacé par `supportsPower`) : IF et travail prévu pour le vélo seulement,
 * distance pour tout sport sans puissance, y compris un type inconnu (« Sport » à compléter).
 */
class SportMappingQaTest {
    private data class Kept(val sport: Sport?, val intensity: Boolean, val joules: Boolean, val distanceKm: Double?)

    private fun kept(type: String?): Kept {
        val workout = PlannedWorkoutMapper.map(
            EventDto(
                id = 1,
                name = "Séance",
                category = "WORKOUT",
                type = type,
                startDateLocal = "2026-12-03T09:00:00",
                movingTime = 3_600.0,
                icuIntensity = 72.0,
                joules = 500_000.0,
                distance = 10_000.0
            )
        )
        return Kept(
            workout.sport,
            workout.intensityFactor != null,
            workout.plannedWorkJoules != null,
            workout.distanceKm
        )
    }

    @Test
    fun `fields kept per sport are unchanged`() {
        assertEquals(Kept(Sport.CYCLING, intensity = true, joules = true, distanceKm = null), kept("Ride"))
        assertEquals(Kept(Sport.CYCLING, intensity = true, joules = true, distanceKm = null), kept("VirtualRide"))
        assertEquals(Kept(Sport.RUNNING, intensity = false, joules = false, distanceKm = 10.0), kept("Run"))
        assertEquals(Kept(Sport.TRAIL, intensity = false, joules = false, distanceKm = 10.0), kept("TrailRun"))
        // Natation reconnue depuis le 084-h (même règle : sans puissance) ; un type inconnu garde le repli.
        assertEquals(Kept(Sport.SWIMMING, intensity = false, joules = false, distanceKm = 10.0), kept("Swim"))
        assertEquals(Kept(null, intensity = false, joules = false, distanceKm = 10.0), kept("NordicSki"))
        assertEquals(Kept(null, intensity = false, joules = false, distanceKm = 10.0), kept(null))
    }

    @Test
    fun `each declared type maps back to its own sport`() {
        Sport.entries.forEach { sport ->
            IntervalsSportTypes.typesOf(sport).forEach { assertEquals(sport, IntervalsSportTypes.sportOf(it)) }
        }
    }
}

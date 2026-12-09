package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionOutcome
import app.fuel.domain.toPrefill
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA du ticket 098 (tests.md §89) : tableau d'effet en g/h de la proposition du PO recalculé de bout en bout (réponse
 * Intervals.icu factice → pré-remplissage → calcul), avec FTP 210 W et sans FTP au profil ; affirmations de
 * `engine/SOURCES.md` (CAL-2, « Vélo sans capteur importé d'Intervals.icu ») vérifiées sur une grille plus large.
 */
class CyclingWithoutFtpLevelQaTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-02T08:00:00Z"), ZoneId.of("Europe/Paris"))
    private val withFtp = UserProfile(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0)
    private val withoutFtp = withFtp.copy(ftpW = null)

    private fun workouts(events: List<String>): List<PlannedWorkout> = runBlocking {
        val intervals = MockIntervals(clock) { json(events.joinToString(prefix = "[", postfix = "]")) }
        intervals.connect()
        (intervals.source.week() as NetworkResult.Success).value
    }

    private fun event(id: Int, type: String, minutes: Int, intensity: String) =
        """{"id": $id, "name": "S$id", "category": "WORKOUT", "type": "$type",
           "start_date_local": "2026-12-03T18:00:00", "moving_time": ${minutes * 60}, $intensity}"""

    private fun target(workout: PlannedWorkout, profile: UserProfile): Pair<SessionForm, Double> {
        val form = SessionForm.initial(profile, clock.instant(), clock.zone)
            .prefilled(workout.toPrefill(profile, clock.zone), profile, clock.instant(), clock.zone)
        val outcome = SessionCalculator().calculate(requireNotNull(form.toRequest(profile)))
        return form to (outcome as SessionOutcome.Success).calculation.carbs.values.targetGramsPerHour
    }

    @Test
    fun `PO effect table is reproduced end to end (CA3, CA4)`() {
        // IF -> (niveau sans FTP, [avec FTP 1 h, 2 h, 3 h], [sans FTP 1 h, 2 h, 3 h]) : tableau du § 1 de la fiche.
        val table = linkedMapOf(
            0.60 to Triple(IntensityLevel.EASY, listOf(17, 34, 43), listOf(15, 35, 45)),
            0.70 to Triple(IntensityLevel.EASY, listOf(24, 48, 60), listOf(15, 35, 45)),
            0.76 to Triple(IntensityLevel.TEMPO, listOf(28, 57, 71), listOf(20, 45, 55)),
            0.85 to Triple(IntensityLevel.THRESHOLD, listOf(36, 72, 90), listOf(30, 50, 70)),
            0.95 to Triple(IntensityLevel.RACE, listOf(44, 80, 90), listOf(30, 60, 80))
        )
        var id = 1
        val events = table.keys.flatMap { ifValue ->
            listOf(60, 120, 180).map { minutes ->
                event(id++, "Ride", minutes, "\"icu_intensity\": ${(ifValue * 100).roundToInt()}")
            }
        }
        val list = workouts(events)
        var index = 0
        for ((ifValue, row) in table) {
            for (hour in 0..2) {
                val workout = list[index++]
                val (formWith, gWith) = target(workout, withFtp)
                val (formWithout, gWithout) = target(workout, withoutFtp)
                val label = "IF $ifValue, ${hour + 1} h"
                assertEquals(label, IntensityMode.IF, formWith.intensityMode)
                assertEquals(label, IntensityMode.LEVEL, formWithout.intensityMode)
                assertEquals(label, row.first, formWithout.level)
                assertEquals("$label avec FTP", row.second[hour].toDouble(), gWith, 0.5)
                assertEquals("$label sans FTP", row.third[hour].toDouble(), gWithout, 0.0)
            }
        }
    }

    /** Cible avec et sans FTP (g/h) sur la grille IF 0,50 à 1,10 (pas 0,01) × 1 h à 6 h (pas 30 min), vélo. */
    private fun grid(): List<Triple<Double, Int, Pair<Double, Double>>> {
        val ifs = (50..110).map { it / 100.0 }
        val durations = (2..12).map { it * 30 }
        val cases = ifs.flatMap { ifValue -> durations.map { ifValue to it } }
        val events = cases.mapIndexed { i, (ifValue, minutes) ->
            event(i + 1, "Ride", minutes, "\"icu_intensity\": ${(ifValue * 100).roundToInt()}")
        }
        val byId = workouts(events).associateBy { it.id }
        return cases.mapIndexed { i, (ifValue, minutes) ->
            val workout = byId.getValue("${i + 1}")
            Triple(ifValue, minutes, target(workout, withFtp).second to target(workout, withoutFtp).second)
        }
    }

    @Test
    fun `up to 3 h without FTP exceeds the FTP target by 2 g per hour at most, displayed values`() {
        val rows = grid().filter { it.second <= 180 }
        val excess = rows.filter { (_, _, g) -> g.second.roundToInt() > g.first.roundToInt() + 2 }
        assertTrue("écarts > 2 g/h (valeurs affichées) : $excess", excess.isEmpty())
        // Écart brut maximal : IF 0,60 à 3 h, 45 contre 42,5 (43 affiché).
        assertEquals(2.475, rows.maxOf { (_, _, g) -> g.second - g.first }, 1e-6)
        assertTrue(rows.maxOf { it.third.second } <= 80.0)
    }

    @Test
    fun `beyond 3 h the cycling thresholds give up to 6 g per hour more than with FTP at IF 0,60 to 0,62 (BUG-177)`() {
        // Constat QA : « ne dépasse jamais celle avec FTP de plus de 2 g/h » (SOURCES.md) ne vaut que jusqu'à 3 h.
        // Au-delà, IF 0,60–0,62 (« Facile » depuis 098) : jusqu'à 60 contre 53,9 g/h à 6 h. IF 0,50–0,54
        // (« Très facile », inchangé par 098) dépassait déjà : jusqu'à 45 contre 35,9 g/h à 6 h.
        val excess = grid().filter { (_, _, g) -> g.second > g.first + 2.0 + 1e-9 }
        val newBy098 = excess.filter { it.first >= 0.55 }
        assertEquals(setOf(0.60, 0.61, 0.62), newBy098.map { it.first }.toSet())
        assertTrue(newBy098.all { it.second >= 180 })
        assertEquals(6.135, newBy098.maxOf { (_, _, g) -> g.second - g.first }, 1e-6)
        assertEquals(setOf(0.50, 0.51, 0.52, 0.53, 0.54), (excess - newBy098.toSet()).map { it.first }.toSet())
        // Toujours loin des plafonds (90 g/h au-delà de 2 h 30, intestin non entraîné).
        assertTrue(excess.all { it.third.second <= 60.0 })
    }

    @Test
    fun `boundary IF read as fraction, as percent or deduced from the load stays on the right side`() {
        val events = listOf(
            // icu_intensity en fraction (≤ 3) : 0,75 ⇒ Tempo ; 0,6 ⇒ Facile.
            event(1, "Ride", 60, "\"icu_intensity\": 0.75"),
            event(2, "GravelRide", 60, "\"icu_intensity\": 0.6"),
            // En pourcentage : 85 ⇒ Seuil, 94,99 ⇒ Seuil, 95 ⇒ Course.
            event(3, "MountainBikeRide", 60, "\"icu_intensity\": 85.0"),
            event(4, "TrackRide", 60, "\"icu_intensity\": 94.99"),
            event(5, "EBikeRide", 60, "\"icu_intensity\": 95.0"),
            // Déduit de la charge en 1 h : TSS 36 ⇒ IF 0,60 ; TSS 56,25 ⇒ 0,75 ; TSS 90,25 ⇒ 0,95.
            event(6, "Ride", 60, "\"icu_training_load\": 36"),
            event(7, "Ride", 60, "\"icu_training_load\": 56.25"),
            event(8, "Ride", 60, "\"icu_training_load\": 90.25"),
            // Course et trail au même IF : seuils de la course.
            event(9, "TrailRun", 60, "\"icu_intensity\": 76.0"),
            event(10, "VirtualRun", 60, "\"icu_intensity\": 64.0"),
            // Type inconnu : seuils de la course, sport à compléter.
            event(11, "NordicSki", 60, "\"icu_intensity\": 76.0"),
            // Natation (084-h) : sans puissance, seuils de la course.
            event(12, "Swim", 60, "\"icu_intensity\": 76.0")
        )
        val levels = workouts(events).associate { it.id to it.level }
        assertEquals(IntensityLevel.TEMPO, levels["1"])
        assertEquals(IntensityLevel.EASY, levels["2"])
        assertEquals(IntensityLevel.THRESHOLD, levels["3"])
        assertEquals(IntensityLevel.THRESHOLD, levels["4"])
        assertEquals(IntensityLevel.RACE, levels["5"])
        assertEquals(IntensityLevel.EASY, levels["6"])
        assertEquals(IntensityLevel.TEMPO, levels["7"])
        assertEquals(IntensityLevel.RACE, levels["8"])
        assertEquals(IntensityLevel.EASY, levels["9"])
        assertEquals(IntensityLevel.VERY_EASY, levels["10"])
        assertEquals(IntensityLevel.EASY, levels["11"])
        assertEquals(IntensityLevel.EASY, levels["12"])
    }
}

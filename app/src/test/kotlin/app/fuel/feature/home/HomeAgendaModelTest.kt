package app.fuel.feature.home

import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.components.CalendarDisc
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 082 : « Mes séances » (onglets Liste et Calendrier), modèle pur. CA2 (filtre par jour, jour vide), CA3
 * (disques du calendrier, point « plusieurs séances »), CA5 (sans doublon, heure inconnue en fin de journée, couleur du
 * disque = état de la ligne), CA10 (séance à planifier), chargement par mois (semaine + mois, sans doublon).
 */
class HomeAgendaModelTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")

    /** Mercredi 2 décembre 2026. */
    private val today: LocalDate = LocalDate.of(2026, 12, 2)

    private fun ms(date: LocalDate, hour: Int): Long = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun app(
        id: Long,
        date: LocalDate,
        hour: Int,
        status: SessionStatus = SessionStatus.PLANNED,
        ready: Boolean = false,
        externalId: String? = null,
        sport: Sport = Sport.CYCLING
    ) = plannedFixture(id).let {
        it.copy(
            session = it.session.copy(
                plannedStartAt = ms(date, hour),
                status = status,
                sport = sport,
                origin = if (externalId != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
                originExternalId = externalId
            ),
            hasPlan = ready,
            hasSchedule = ready
        )
    }

    private fun workout(id: String, start: LocalDateTime?, sport: Sport? = Sport.RUNNING) = PlannedWorkout(
        id = id, name = "Séance $id", category = "WORKOUT", typeLabel = null, sport = sport,
        start = start, durationMinutes = 60, intensityFactor = null, level = null, ftpWatts = null,
        plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
        missing = emptySet()
    )

    private fun intervals(id: String, start: LocalDateTime?, saved: Long? = null, done: Boolean = false) =
        UpcomingItem(workout(id, start), savedSessionId = saved, needsInput = false, done = done)

    private fun ids(rows: List<WeekRow>) = rows.map { row ->
        when (row) {
            is WeekRow.App -> "app${row.planned.session.id}"
            is WeekRow.Done -> "done${row.session.id}"
            is WeekRow.Intervals -> row.item.workout.id
        }
    }

    @Test
    fun `CA5 rows of the range without duplicate, known times first, unknown time at the end of the day`() {
        val rows = HomeAgendaModel.rows(
            sessions = listOf(
                app(1, today, 18, externalId = "e1"),
                app(2, today.minusDays(1), 10, status = SessionStatus.DONE),
                app(3, today, 9, status = SessionStatus.DRAFT)
            ),
            items = listOf(
                // Déjà enregistrée (séance 1) : montrée une seule fois, par la séance de l'appli.
                intervals("e1", today.atTime(18, 0), saved = 1),
                // Minuit pile = heure inconnue (BUG-115) : en fin de journée.
                intervals("midnight", today.atStartOfDay()),
                intervals("morning", today.atTime(7, 0)),
                intervals("morning", today.atTime(7, 0))
            ),
            zone = zone
        )
        // Brouillon jamais montré ; terminée la veille en première ; puis aujourd'hui 7 h, 18 h, heure inconnue.
        assertEquals(listOf("done2", "morning", "app1", "midnight"), ids(rows))
    }

    @Test
    fun `CA2 the list keeps only the selected day, an empty day has no row`() {
        val rows = HomeAgendaModel.rows(
            listOf(app(1, today, 9), app(2, today.plusDays(3), 9)),
            listOf(intervals("x", today.plusDays(3).atTime(12, 0))),
            zone
        )
        assertEquals(listOf("app1"), ids(HomeAgendaModel.rowsOn(today, rows)))
        assertEquals(listOf("app2", "x"), ids(HomeAgendaModel.rowsOn(today.plusDays(3), rows)))
        assertTrue(HomeAgendaModel.rowsOn(today.plusDays(1), rows).isEmpty())
    }

    @Test
    fun `CA5 the disc colour matches the state of the row`() {
        fun disc(row: WeekRow) = HomeAgendaModel.disc(row, today)
        val rows = HomeAgendaModel.rows(
            listOf(
                app(1, today, 9),
                app(2, today, 10, ready = true),
                app(3, today.minusDays(1), 9),
                app(4, today.minusDays(2), 9, status = SessionStatus.DONE)
            ),
            listOf(
                intervals("plan", today.atTime(11, 0)),
                intervals("past", today.minusDays(1).atTime(11, 0)),
                intervals("done", today.minusDays(3).atTime(11, 0), saved = 99, done = true)
            ),
            zone
        ).associateBy { ids(listOf(it)).single() }
        assertEquals(CalendarDisc.ToCompose, disc(rows.getValue("app1")))
        assertEquals(CalendarDisc.Ready, disc(rows.getValue("app2")))
        assertEquals(CalendarDisc.NotStarted, disc(rows.getValue("app3")))
        assertEquals(CalendarDisc.Done, disc(rows.getValue("done4")))
        assertEquals(CalendarDisc.ToPlan, disc(rows.getValue("plan")))
        assertEquals(CalendarDisc.NotStarted, disc(rows.getValue("past")))
        assertEquals(CalendarDisc.Done, disc(rows.getValue("done")))
    }

    @Test
    fun `CA10 only a session not planned yet, on a day not past, is to plan`() {
        val rows = HomeAgendaModel.rows(
            emptyList(),
            listOf(
                intervals("today", today.atTime(11, 0)),
                intervals("past", today.minusDays(1).atTime(11, 0)),
                intervals("saved", today.atTime(12, 0), saved = 5)
            ),
            zone
        ).filterIsInstance<WeekRow.Intervals>().associateBy { it.item.workout.id }
        assertTrue(HomeAgendaModel.toPlan(rows.getValue("today"), today))
        assertFalse(HomeAgendaModel.toPlan(rows.getValue("past"), today))
        assertFalse(HomeAgendaModel.toPlan(rows.getValue("saved"), today))
    }

    @Test
    fun `CA3 calendar days of the month, retained session, dot when several`() {
        val rows = HomeAgendaModel.rows(
            listOf(
                app(1, today, 9, status = SessionStatus.DONE, sport = Sport.TRAIL),
                app(2, today, 18),
                app(3, LocalDate.of(2026, 11, 30), 9)
            ),
            listOf(intervals("dec4", LocalDate.of(2026, 12, 4).atTime(22, 45))),
            zone
        )
        val days = HomeAgendaModel.calendarDays(YearMonth.of(2026, 12), rows, today)
        // Le 30 novembre n'est pas dans le mois affiché.
        assertEquals(setOf(today, LocalDate.of(2026, 12, 4)), days.keys)
        // Aujourd'hui : terminée puis à composer ⇒ la séance qui reste à faire est retenue, point « plusieurs ».
        val wednesday = days.getValue(today)
        assertEquals(2, wednesday.count)
        assertEquals(CalendarDisc.ToCompose, wednesday.disc)
        assertEquals(Sport.CYCLING, wednesday.sport)
        val friday = days.getValue(LocalDate.of(2026, 12, 4))
        assertEquals(CalendarDisc.ToPlan, friday.disc)
        assertEquals(Sport.RUNNING, friday.sport)
    }

    @Test
    fun `a day whose sessions are all done shows the last done one`() {
        val rows = HomeAgendaModel.rows(
            listOf(
                app(1, today.minusDays(1), 8, status = SessionStatus.DONE, sport = Sport.TRAIL),
                app(2, today.minusDays(1), 18, status = SessionStatus.DONE, sport = Sport.RUNNING)
            ),
            emptyList(),
            zone
        )
        val kept = HomeAgendaModel.retained(rows, today) as WeekRow.Done
        assertEquals(2L, kept.session.id)
    }

    @Test
    fun `week strip counts the sessions of the week of the selected day`() {
        val saturday = LocalDate.of(2026, 12, 5)
        val rows = HomeAgendaModel.rows(listOf(app(1, saturday, 9), app(2, saturday, 18)), emptyList(), zone)
        val days = HomeAgendaModel.weekDays(saturday, rows)
        assertEquals(LocalDate.of(2026, 11, 30), days.first().date)
        assertEquals(2, days.single { it.date == saturday }.sessionCount)
    }

    @Test
    fun `visible months cover the week of the selected day and its month`() {
        assertEquals(
            setOf(YearMonth.of(2026, 11), YearMonth.of(2026, 12)),
            HomeAgendaModel.visibleMonths(today)
        )
        assertEquals(setOf(YearMonth.of(2026, 12)), HomeAgendaModel.visibleMonths(LocalDate.of(2026, 12, 16)))
    }

    @Test
    fun `week list wins on its days, months complete the other days, without duplicate`() {
        val week = listOf(workout("a", today.atTime(9, 0)))
        val month = listOf(
            // Version plus ancienne de « a », déplacée depuis : la semaine fait foi.
            workout("a", today.plusDays(1).atTime(9, 0)),
            workout("old", today.minusDays(10).atTime(9, 0)),
            // Séance de la semaine qui n'est plus dans la semaine (supprimée) : écartée.
            workout("gone", today.plusDays(2).atTime(9, 0))
        )
        val merged = HomeAgendaModel.mergeWorkouts(week, today..today.plusDays(6), listOf(month))
        assertEquals(listOf("a", "old"), merged.map { it.id })
        assertEquals(today.atTime(9, 0), merged.first().start)
        // Semaine jamais reçue : les mois seuls.
        assertEquals(3, HomeAgendaModel.mergeWorkouts(null, today..today.plusDays(6), listOf(month)).size)
    }
}

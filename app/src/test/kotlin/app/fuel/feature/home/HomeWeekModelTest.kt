package app.fuel.feature.home

import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.components.WeekStripDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ticket 064 : liste « Cette semaine » et bande des 7 jours de l'accueil (CA1, CA2), modèle pur. */
class HomeWeekModelTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")

    /** Mercredi 2 décembre 2026. */
    private val today: LocalDate = LocalDate.of(2026, 12, 2)

    private fun ms(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun app(id: Long, date: LocalDate, hour: Int) = plannedFixture(id).let {
        it.copy(session = it.session.copy(plannedStartAt = ms(date, hour)))
    }

    private fun intervals(id: String, start: LocalDateTime?, saved: Long? = null, defaulted: Boolean = false) =
        UpcomingItem(
            PlannedWorkout(
                id = id, name = "Séance $id", category = "WORKOUT", typeLabel = null, sport = Sport.CYCLING,
                start = start, durationMinutes = 60, intensityFactor = null, level = null, ftpWatts = null,
                plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
                missing = emptySet(), startTimeDefaulted = defaulted
            ),
            savedSessionId = saved,
            needsInput = false
        )

    private fun ids(rows: List<WeekRow>) = rows.map { row ->
        when (row) {
            is WeekRow.App -> "app${row.planned.session.id}"
            is WeekRow.Intervals -> row.item.workout.id
            is WeekRow.Done -> "done${row.session.id}"
        }
    }

    @Test
    fun `CA1 the strip shows the current week from Monday to Sunday`() {
        val week = HomeWeekModel.weekOf(today)
        assertEquals(7, week.size)
        assertEquals(LocalDate.of(2026, 11, 30), week.first())
        assertEquals(DayOfWeek.MONDAY, week.first().dayOfWeek)
        assertEquals(LocalDate.of(2026, 12, 6), week.last())
        // Un lundi et un dimanche restent dans leur propre semaine.
        assertEquals(LocalDate.of(2026, 11, 30), HomeWeekModel.weekOf(LocalDate.of(2026, 11, 30)).first())
        assertEquals(LocalDate.of(2026, 11, 30), HomeWeekModel.weekOf(LocalDate.of(2026, 12, 6)).first())
    }

    @Test
    fun `CA1 each day counts its sessions, hero included, outside the week ignored`() {
        val rows = HomeWeekModel.rows(
            planned = listOf(app(1, today, 18), app(2, today.plusDays(2), 9), app(3, today.plusDays(9), 9)),
            upcoming = listOf(intervals("a", today.plusDays(2).atTime(17, 0))),
            hero = null,
            zone = zone
        )
        val days = HomeWeekModel.days(today, rows, heroDate = today.plusDays(1))

        assertEquals(
            listOf(0, 0, 1, 1, 2, 0, 0),
            days.map(WeekStripDay::sessionCount)
        )
        assertEquals(HomeWeekModel.weekOf(today), days.map(WeekStripDay::date))
    }

    @Test
    fun `the hero session is not repeated, an Intervals icu session saved in the app shows once`() {
        val hero = app(1, today, 18)
        val other = app(2, today.plusDays(1), 9)
        val rows = HomeWeekModel.rows(
            planned = listOf(hero, other),
            upcoming = listOf(
                // Enregistrée : représentée par la séance 2 de l'appli.
                intervals("saved", today.plusDays(1).atTime(9, 0), saved = 2),
                // Liée à la séance du héros : pas répétée non plus.
                intervals("hero", today.atTime(18, 0), saved = 1),
                // Enregistrée mais hors de la liste de l'appli (terminée, au-delà des 5) : gardée.
                intervals("elsewhere", today.plusDays(3).atTime(7, 0), saved = 99),
                intervals("free", today.plusDays(2).atTime(7, 0))
            ),
            hero = HeroSubject.App(hero),
            zone = zone
        )

        assertEquals(listOf("app2", "free", "elsewhere"), ids(rows))
    }

    @Test
    fun `an Intervals icu hero is not repeated`() {
        val heroItem = intervals("h", today.atTime(18, 0))
        val rows = HomeWeekModel.rows(emptyList(), listOf(heroItem), HeroSubject.Intervals(heroItem), zone)
        assertEquals(emptyList<String>(), ids(rows))
        assertEquals(today, HomeWeekModel.heroDate(HeroSubject.Intervals(heroItem), zone))
    }

    @Test
    fun `rows go by day, known time before unknown time, app first at equal time, undated last`() {
        val rows = HomeWeekModel.rows(
            planned = listOf(app(5, today.plusDays(1), 9), app(4, today, 7)),
            upcoming = listOf(
                intervals("undated", null),
                intervals("noTime", today.atTime(9, 0), defaulted = true),
                intervals("midnight", today.atTime(0, 0)),
                intervals("late", today.atTime(20, 0)),
                intervals("sameTime", today.plusDays(1).atTime(9, 0))
            ),
            hero = null,
            zone = zone
        )

        assertEquals(listOf("app4", "late", "noTime", "midnight", "app5", "sameTime", "undated"), ids(rows))
        val noTime = rows.first { it is WeekRow.Intervals && it.item.workout.id == "noTime" }
        assertNull(noTime.time)
        assertEquals(LocalTime.of(7, 0), rows.first().time)
    }

    @Test
    fun `the first row of a day is the scroll target`() {
        val rows = HomeWeekModel.rows(
            listOf(app(1, today, 7), app(2, today.plusDays(2), 7), app(3, today.plusDays(2), 9)),
            emptyList(),
            null,
            zone
        )
        assertEquals(1, HomeWeekModel.firstRowOf(today.plusDays(2), rows))
        assertNull(HomeWeekModel.firstRowOf(today.plusDays(1), rows))
    }
}

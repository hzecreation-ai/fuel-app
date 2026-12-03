package app.fuel.feature.home

import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.UpcomingError
import app.fuel.testing.LiveFixtures
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA ticket 063 : cas limites de `HomeHeadlineModel` non couverts par les tests du développeur (décisions D1 à D3). */
class HomeHeadlineModelQaTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")

    /** Mardi 1er décembre 2026. */
    private val today: LocalDate = LocalDate.of(2026, 12, 1)

    private fun ms(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun app(id: Long, start: Long, durationMin: Int = 120, sport: Sport = Sport.CYCLING) =
        plannedFixture(id).let {
            it.copy(session = it.session.copy(plannedStartAt = start, durationMin = durationMin, sport = sport))
        }

    private fun intervals(id: String, start: LocalDateTime?, durationMin: Int? = 60, saved: Long? = null) =
        UpcomingItem(
            PlannedWorkout(
                id = id,
                name = id,
                category = "WORKOUT",
                typeLabel = null,
                sport = Sport.RUNNING,
                start = start,
                durationMinutes = durationMin,
                intensityFactor = null,
                level = null,
                ftpWatts = null,
                plannedWorkJoules = null,
                distanceKm = null,
                trainingLoad = null,
                carbsPerHour = null,
                missing = emptySet(),
                startTimeDefaulted = false
            ),
            savedSessionId = saved,
            needsInput = false
        )

    private fun state(
        planned: List<PlannedSession> = emptyList(),
        upcoming: UpcomingUi = UpcomingUi(),
        active: app.fuel.data.db.entity.SessionEntity? = null,
        nowMs: Long = ms(today, 11, 18)
    ) = HomeHeadlineModel.state(planned, upcoming, active, nowMs, zone)

    @Test
    fun `at exactly midnight tomorrow becomes today`() {
        val planned = listOf(app(1, ms(today.plusDays(1), 8, 30)))
        val before = state(planned, nowMs = ms(today.plusDays(1), 0, 0) - 1)
        val at = state(planned, nowMs = ms(today.plusDays(1), 0, 0))

        assertEquals(HeadlineDay.Tomorrow, (before.headline as Headline.Planned).day)
        assertEquals(HeadlineDay.Today, (at.headline as Headline.Planned).day)
    }

    @Test
    fun `from J+7 the title gives the date, capitalized, same format as DayHeader`() {
        val result = state(listOf(app(1, ms(today.plusDays(7), 8, 30))))
        val day = (result.headline as Headline.Planned).day

        assertEquals(HeadlineDay.Date(LocalDate.of(2026, 12, 8)), day)
        assertEquals("Mardi 8 déc.", HomeHeadlineModel.dayName(day, capitalized = true))
        assertEquals("mardi 8 déc.", HomeHeadlineModel.dayName(day, capitalized = false))
        assertTrue((result.timing as HeroTiming.Countdown).let(HomeHeadlineModel::countdownInDays))
    }

    @Test
    fun `a session starting this very minute is shown as due, not late`() {
        val result = state(listOf(app(1, ms(today, 11, 18))), nowMs = ms(today, 11, 18))

        assertEquals(HeroTiming.Late(0), result.timing)
    }

    @Test
    fun `offline or in error, the last Intervals list still feeds the hero`() {
        val upcoming = UpcomingUi(
            available = true,
            connected = true,
            loaded = true,
            error = UpcomingError.entries.first(),
            items = listOf(intervals("a", today.atTime(14, 0)))
        )

        assertTrue(state(upcoming = upcoming).subject is HeroSubject.Intervals)
    }

    @Test
    fun `no loading title when an app session is a candidate or when Intervals is not connected`() {
        val loading = UpcomingUi(available = true, connected = true, loading = true, loaded = false)
        val appSession = listOf(app(1, ms(today, 18)))

        assertTrue(state(appSession, loading).headline is Headline.Planned)
        assertEquals(Headline.Empty, state(upcoming = loading.copy(connected = false)).headline)
        // Rafraîchissement d'une liste déjà reçue : pas de variante « chargement ».
        assertEquals(Headline.Empty, state(upcoming = loading.copy(loaded = true)).headline)
    }

    @Test
    fun `a paused session wins over an Intervals session due now, without others line`() {
        val active = LiveFixtures.session(status = SessionStatus.PAUSED, pausedAt = 0L)
        val result = state(
            planned = listOf(app(2, ms(today, 18))),
            upcoming = UpcomingUi(loaded = true, items = listOf(intervals("a", today.atTime(11, 0)))),
            active = active
        )

        assertTrue(result.subject is HeroSubject.Live)
        assertEquals(0, result.othersCount)
    }

    @Test
    fun `others mix app and Intervals sessions of the same day, a saved Intervals session counts once`() {
        val result = state(
            planned = listOf(app(1, ms(today, 14)), app(2, ms(today, 18))),
            upcoming = UpcomingUi(
                loaded = true,
                items = listOf(
                    intervals("linked", today.atTime(18, 0), saved = 2),
                    intervals("free", today.atTime(20, 0)),
                    intervals("tomorrow", today.plusDays(1).atTime(8, 0))
                )
            )
        )

        assertEquals(1L, (result.subject as HeroSubject.App).planned.session.id)
        assertEquals(2, result.othersCount)
        assertEquals(HeadlineDay.Today, result.othersDay)
    }

    @Test
    fun `an app session completed or in progress elsewhere is not a planned candidate`() {
        val done = app(1, ms(today, 18)).let { it.copy(session = it.session.copy(status = SessionStatus.DONE)) }

        assertEquals(Headline.Empty, state(listOf(done)).headline)
    }

    @Test
    fun `a session crossing midnight stays in the hero until midnight only (past day never in the hero)`() {
        val late = listOf(app(1, ms(today, 23, 0), durationMin = 180))

        assertTrue(state(late, nowMs = ms(today, 23, 59)).subject is HeroSubject.App)
        assertEquals(Headline.Empty, state(late, nowMs = ms(today.plusDays(1), 0, 1)).headline)
    }

    @Test
    fun `the day of a session at 00 30 the night after the autumn clock change is right`() {
        // 25 octobre 2026 : 02:59 → 02:00 ; la séance du 26 à 00:30 reste « Demain » le 25 au soir.
        val planned = listOf(app(1, ms(LocalDate.of(2026, 10, 26), 0, 30)))

        val result = state(planned, nowMs = ms(LocalDate.of(2026, 10, 25), 23, 45))
        assertEquals(HeadlineDay.Tomorrow, (result.headline as Headline.Planned).day)
        assertEquals(HeroTiming.Countdown(45, 1), result.timing)
    }
}

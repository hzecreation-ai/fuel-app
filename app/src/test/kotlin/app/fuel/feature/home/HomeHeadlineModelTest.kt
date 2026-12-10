package app.fuel.feature.home

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionStatus
import app.fuel.engine.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.HeadlineVerb
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 063 : choix de la séance du bloc héros et titre en phrase (CA1, décisions du PO D1 à D3, R1 à R6). */
class HomeHeadlineModelTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")

    /** Mardi 1er décembre 2026. */
    private val today: LocalDate = LocalDate.of(2026, 12, 1)

    private fun ms(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun now(hour: Int, minute: Int = 0, date: LocalDate = today) = ms(date, hour, minute)

    private fun app(
        id: Long,
        start: Long,
        durationMin: Int = 150,
        sport: Sport = Sport.CYCLING,
        status: SessionStatus = SessionStatus.PLANNED
    ) = plannedFixture(id).copy(
        session = plannedFixture(id).session.copy(
            plannedStartAt = start,
            durationMin = durationMin,
            sport = sport,
            status = status
        )
    )

    private fun intervals(
        id: String,
        start: LocalDateTime?,
        durationMin: Int? = 90,
        sport: Sport? = Sport.CYCLING,
        saved: Long? = null,
        done: Boolean = false,
        defaultedTime: Boolean = false
    ) = UpcomingItem(
        PlannedWorkout(
            id = id,
            name = "Séance $id",
            category = "WORKOUT",
            typeLabel = null,
            sport = sport,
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
            startTimeDefaulted = defaultedTime
        ),
        savedSessionId = saved,
        needsInput = false,
        done = done
    )

    private fun upcoming(vararg items: UpcomingItem) =
        UpcomingUi(available = true, connected = true, loaded = true, items = items.toList())

    private fun state(
        planned: List<PlannedSession> = emptyList(),
        upcoming: UpcomingUi = UpcomingUi(),
        active: SessionEntity? = null,
        nowMs: Long = now(11, 18)
    ) = HomeHeadlineModel.state(planned, upcoming, active, nowMs, zone)

    private fun planned(state: HomeHeadlineState) = state.headline as Headline.Planned

    @Test
    fun `tomorrow at 08 30, cycling 2 h 30 with a countdown`() {
        val result = state(listOf(app(1, ms(today.plusDays(1), 8, 30))))

        assertEquals(
            Headline.Planned(HeadlineDay.Tomorrow, LocalTime.of(8, 30), HeadlineVerb.RIDE, 150),
            result.headline
        )
        assertEquals(HeroTiming.Countdown(minutes = 21 * 60 + 12, days = 1), result.timing)
        assertEquals(1L, (result.subject as HeroSubject.App).planned.session.id)
        assertEquals(0, result.othersCount)
    }

    @Test
    fun `today, weekday from J+2 to J+6, date from J+7`() {
        assertEquals(HeadlineDay.Today, planned(state(listOf(app(1, ms(today, 18))))).day)
        assertEquals(
            HeadlineDay.Weekday(DayOfWeek.THURSDAY),
            planned(state(listOf(app(1, ms(today.plusDays(2), 9))))).day
        )
        assertEquals(
            HeadlineDay.Weekday(DayOfWeek.MONDAY),
            planned(state(listOf(app(1, ms(today.plusDays(6), 9))))).day
        )
        assertEquals(
            HeadlineDay.Date(today.plusDays(7)),
            planned(state(listOf(app(1, ms(today.plusDays(7), 9))))).day
        )
    }

    @Test
    fun `day names are capitalized at the head of the title and lowercase in a sentence`() {
        val saturday = HeadlineDay.Weekday(DayOfWeek.SATURDAY)
        assertEquals("Samedi", HomeHeadlineModel.dayName(saturday, capitalized = true))
        assertEquals("samedi", HomeHeadlineModel.dayName(saturday, capitalized = false))
        val date = HeadlineDay.Date(LocalDate.of(2026, 12, 14))
        assertEquals("Lundi 14 déc.", HomeHeadlineModel.dayName(date, capitalized = true))
        assertEquals("lundi 14 déc.", HomeHeadlineModel.dayName(date, capitalized = false))
        assertNull(HomeHeadlineModel.dayName(HeadlineDay.Today, capitalized = true))
        assertEquals("08:30", HomeHeadlineModel.time(LocalTime.of(8, 30)))
        assertEquals("1:12", HomeHeadlineModel.clock(72))
    }

    @Test
    fun `verb by sport, unknown sport trains (R5)`() {
        assertEquals(HeadlineVerb.RIDE, HeadlineVerb.of(Sport.CYCLING))
        assertEquals(HeadlineVerb.RUN, HeadlineVerb.of(Sport.RUNNING))
        assertEquals(HeadlineVerb.TRAIL, HeadlineVerb.of(Sport.TRAIL))
        assertEquals(HeadlineVerb.TRAIN, HeadlineVerb.of(null))

        val trail = state(listOf(app(1, ms(today, 14), durationMin = 180, sport = Sport.TRAIL)))
        assertEquals(HeadlineVerb.TRAIL, planned(trail).verb)
        val unknown = state(upcoming = upcoming(intervals("a", today.atTime(15, 0), sport = null)))
        assertEquals(HeadlineVerb.TRAIN, planned(unknown).verb)
    }

    @Test
    fun `nothing planned gives the empty variant`() {
        assertEquals(HomeHeadlineState(Headline.Empty), state())
    }

    @Test
    fun `loading only when no app session is a candidate and the first Intervals list is on its way`() {
        val loading = UpcomingUi(available = true, connected = true, loading = true)
        assertEquals(Headline.Loading, state(upcoming = loading).headline)
        // Une séance de l'appli est déjà candidate : pas de chargement.
        assertTrue(state(listOf(app(1, ms(today, 18))), upcoming = loading).headline is Headline.Planned)
        // Rafraîchissement d'une liste déjà reçue : pas de chargement.
        assertEquals(Headline.Empty, state(upcoming = loading.copy(loaded = true)).headline)
    }

    @Test
    fun `a session in progress wins over a session planned earlier today (R1)`() {
        val running = plannedFixture(9).session.copy(
            status = SessionStatus.RUNNING,
            startedAt = now(10),
            pausedTotalMs = 6 * 60_000L
        )
        val result = state(listOf(app(1, ms(today, 9))), active = running, nowMs = now(11, 18))

        assertEquals(Headline.Live(paused = false, verb = HeadlineVerb.RIDE, elapsedMin = 72), result.headline)
        assertEquals(HeroSubject.Live(running), result.subject)
        assertEquals(0, result.othersCount)
    }

    @Test
    fun `a paused session counts time without pauses`() {
        val paused = plannedFixture(9).session.copy(
            status = SessionStatus.PAUSED,
            startedAt = now(10),
            pausedAt = now(11, 0),
            pausedTotalMs = 0
        )
        val result = state(active = paused, nowMs = now(11, 30))

        assertEquals(Headline.Live(paused = true, verb = HeadlineVerb.RIDE, elapsedMin = 60), result.headline)
    }

    @Test
    fun `at equal start an app session wins over Intervals, a saved Intervals session is never a duplicate (R2)`() {
        val start = today.plusDays(1).atTime(8, 30)
        val result = state(
            listOf(app(5, ms(today.plusDays(1), 8, 30))),
            upcoming(intervals("a", start), intervals("b", today.atTime(18, 0), saved = 5))
        )

        assertEquals(5L, (result.subject as HeroSubject.App).planned.session.id)
        // « b » est la séance 5 déjà enregistrée : pas comptée comme autre séance, pas au héros.
        assertEquals(1, result.othersCount)

        val twoApps = state(listOf(app(7, ms(today, 18)), app(3, ms(today, 18))))
        assertEquals(3L, (twoApps.subject as HeroSubject.App).planned.session.id)
    }

    @Test
    fun `a closer Intervals session takes the hero, a done or undated one never does`() {
        val result = state(
            listOf(app(1, ms(today.plusDays(1), 8, 30))),
            upcoming(
                intervals("done", today.atTime(14, 0), done = true),
                intervals("undated", null),
                intervals("close", today.atTime(17, 0))
            )
        )

        assertEquals("close", (result.subject as HeroSubject.Intervals).item.workout.id)
        assertEquals(Headline.Planned(HeadlineDay.Today, LocalTime.of(17, 0), HeadlineVerb.RIDE, 90), result.headline)
    }

    @Test
    fun `Intervals session without time or duration`() {
        val result = state(
            upcoming = upcoming(
                intervals("a", today.plusDays(1).atTime(9, 0), durationMin = null, defaultedTime = true)
            )
        )

        assertEquals(Headline.Planned(HeadlineDay.Tomorrow, null, HeadlineVerb.RIDE, null), result.headline)
    }

    @Test
    fun `an Intervals session without duration ends 60 min after its start`() {
        val item = intervals("a", today.atTime(10, 0), durationMin = null)
        assertTrue(state(upcoming = upcoming(item), nowMs = now(10, 59)).subject is HeroSubject.Intervals)
        assertEquals(Headline.Empty, state(upcoming = upcoming(item), nowMs = now(11, 0)).headline)
    }

    @Test
    fun `late session of the day stays in the hero until its planned end (R3)`() {
        val planned = listOf(app(1, ms(today, 8, 30), durationMin = 120))

        val late = state(planned, nowMs = now(9, 0))
        assertEquals(HeadlineDay.Today, planned(late).day)
        assertEquals(HeroTiming.Late(30), late.timing)

        assertEquals(Headline.Empty, state(planned, nowMs = now(10, 31)).headline)
        val next = state(planned + app(2, ms(today, 18)), nowMs = now(10, 31))
        assertEquals(2L, (next.subject as HeroSubject.App).planned.session.id)
    }

    @Test
    fun `a not started session of a past day is never in the hero`() {
        val yesterday = app(1, ms(today.minusDays(1), 23, 30), durationMin = 120)

        assertEquals(Headline.Empty, state(listOf(yesterday), nowMs = now(0, 30)).headline)
    }

    @Test
    fun `two sessions tomorrow show the earliest and one other (R4)`() {
        val result = state(
            listOf(
                app(1, ms(today.plusDays(1), 17)),
                app(2, ms(today.plusDays(1), 8, 30)),
                app(3, ms(today.plusDays(2), 8))
            )
        )

        assertEquals(2L, (result.subject as HeroSubject.App).planned.session.id)
        assertEquals(1, result.othersCount)
        assertEquals(HeadlineDay.Tomorrow, result.othersDay)
    }

    @Test
    fun `sessions whose end has passed are not counted as others`() {
        val result = state(
            listOf(app(1, ms(today, 7), durationMin = 60), app(2, ms(today, 18)), app(3, ms(today, 20))),
            nowMs = now(11, 18)
        )

        assertEquals(2L, (result.subject as HeroSubject.App).planned.session.id)
        assertEquals(1, result.othersCount)
        assertEquals(HeadlineDay.Today, result.othersDay)
    }

    @Test
    fun `tomorrow becomes today after midnight (R6)`() {
        val planned = listOf(app(1, ms(today.plusDays(1), 8, 30)))

        assertEquals(HeadlineDay.Tomorrow, planned(state(planned, nowMs = now(23, 59))).day)
        assertEquals(HeadlineDay.Today, planned(state(planned, nowMs = now(0, 1, today.plusDays(1)))).day)
    }

    @Test
    fun `days stay right on the night of the clock change (R6)`() {
        // Passage à l'heure d'été la nuit du 28 au 29 mars 2026 (journée de 23 h) : jours calendaires, pas 24 h.
        val saturday = LocalDate.of(2026, 3, 28)
        val sunday = saturday.plusDays(1)
        val monday = sunday.plusDays(1)
        val planned = listOf(app(1, ms(monday, 0, 30)))

        // Samedi 23:50 → lundi 00:30 : moins de 48 h (journée de 23 h), mais bien J+2.
        val result = state(planned, nowMs = ms(saturday, 23, 50))
        assertEquals(HeadlineDay.Weekday(DayOfWeek.MONDAY), planned(result).day)
        assertEquals(HeadlineDay.Tomorrow, planned(state(planned, nowMs = ms(sunday, 0, 10))).day)
        // Passage à l'heure d'hiver (journée de 25 h) le 25 octobre 2026.
        val longDay = LocalDate.of(2026, 10, 25)
        val after = listOf(app(1, ms(longDay.plusDays(1), 0, 10)))
        assertEquals(HeadlineDay.Tomorrow, planned(state(after, nowMs = ms(longDay, 0, 5))).day)
        assertEquals(HeadlineDay.Today, planned(state(after, nowMs = ms(longDay.plusDays(1), 0, 5))).day)
    }

    @Test
    fun `countdown rounds up to the minute, lateness rounds down`() {
        assertEquals(HeroTiming.Countdown(1, 0), HomeHeadlineModel.timing(startMs = 30_000, nowMs = 0, days = 0))
        assertEquals(HeroTiming.Late(0), HomeHeadlineModel.timing(startMs = 0, nowMs = 59_000, days = 0))
        assertEquals(HeroTiming.Late(1), HomeHeadlineModel.timing(startMs = 0, nowMs = 61_000, days = 0))
        assertTrue(HomeHeadlineModel.countdownInDays(HeroTiming.Countdown(3_000, 2)))
        assertTrue(!HomeHeadlineModel.countdownInDays(HeroTiming.Countdown(1_400, 1)))
    }

    @Test
    fun `sessions not in PLANNED status are not candidates`() {
        val draft = app(1, ms(today, 18), status = SessionStatus.DRAFT)

        assertEquals(Headline.Empty, state(listOf(draft)).headline)
    }
}

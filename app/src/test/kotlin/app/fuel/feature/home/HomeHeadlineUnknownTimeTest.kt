package app.fuel.feature.home

import app.fuel.engine.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.HeadlineVerb
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-115 (décision du PO du 02/12/2026, E1 et E2) : séance Intervals.icu à heure inconnue au bloc héros. Fuseau
 * `Europe/Paris`, séance non enregistrée, course à pied, 1 h 30, sauf mention contraire.
 */
class HomeHeadlineUnknownTimeTest {
    private val zone: ZoneId = ZoneId.of("Europe/Paris")

    /** Mardi 1er décembre 2026. */
    private val today: LocalDate = LocalDate.of(2026, 12, 1)

    private fun ms(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun intervals(
        id: String,
        start: LocalDateTime,
        defaulted: Boolean,
        durationMin: Int? = 90,
        sport: Sport = Sport.RUNNING
    ) = UpcomingItem(
        PlannedWorkout(
            id = id, name = "Séance $id", category = "WORKOUT", typeLabel = null, sport = sport, start = start,
            durationMinutes = durationMin, intensityFactor = null, level = null, ftpWatts = null,
            plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
            missing = emptySet(), startTimeDefaulted = defaulted
        ),
        savedSessionId = null,
        needsInput = false
    )

    /** Date seule : départ par défaut du mapper à 09:00 (BUG-033). */
    private fun noTime(id: String = "n", date: LocalDate = today, durationMin: Int? = 90) =
        intervals(id, date.atTime(9, 0), defaulted = true, durationMin = durationMin)

    private fun app(id: Long, start: Long, durationMin: Int) = plannedFixture(id).let {
        it.copy(session = it.session.copy(plannedStartAt = start, durationMin = durationMin, sport = Sport.RUNNING))
    }

    private fun upcoming(vararg items: UpcomingItem) =
        UpcomingUi(available = true, connected = true, loaded = true, items = items.toList())

    private fun state(nowMs: Long, planned: List<PlannedSession> = emptyList(), vararg items: UpcomingItem) =
        HomeHeadlineModel.state(planned, upcoming(*items), null, nowMs, zone)

    private fun assertTodayAllDay(item: UpcomingItem, nowMs: Long) {
        val result = state(nowMs, emptyList(), item)
        assertEquals(
            "à ${java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalTime()}",
            Headline.Planned(HeadlineDay.Today, time = null, verb = HeadlineVerb.RUN, durationMin = 90),
            result.headline
        )
        assertEquals(HeroTiming.Day(0), result.timing)
        assertEquals(item, (result.subject as HeroSubject.Intervals).item)
    }

    @Test
    fun `CA1 a session without time stays all day, titled today, subtitle in days only`() {
        val item = noTime()
        listOf(7 to 0, 9 to 30, 10 to 30, 23 to 59).forEach { (h, m) -> assertTodayAllDay(item, ms(today, h, m)) }
        // Le lendemain à 00:01 : plus au héros.
        assertEquals(Headline.Empty, state(ms(today.plusDays(1), 0, 1), emptyList(), item).headline)
    }

    @Test
    fun `CA2 a session at midnight exactly is a session without time on the home screen`() {
        val item = intervals("m", today.atTime(0, 0), defaulted = false)
        assertTrue(HomeHeadlineModel.timeUnknown(item.workout))
        listOf(1 to 45, 7 to 0, 9 to 30, 10 to 30, 23 to 59).forEach { (h, m) ->
            assertTodayAllDay(item, ms(today, h, m))
        }
        assertEquals(Headline.Empty, state(ms(today.plusDays(1), 0, 1), emptyList(), item).headline)
    }

    @Test
    fun `CA3 tomorrow without time says demain, in three days says dans 3 jours`() {
        val tomorrow = state(ms(today, 20), emptyList(), noTime(date = today.plusDays(1)))
        assertEquals(HeadlineDay.Tomorrow, (tomorrow.headline as Headline.Planned).day)
        assertNull((tomorrow.headline as Headline.Planned).time)
        assertEquals(HeroTiming.Day(1), tomorrow.timing)

        val later = state(ms(today, 20), emptyList(), noTime(date = today.plusDays(3)))
        assertEquals(HeroTiming.Day(3), later.timing)
    }

    @Test
    fun `CA4 a known time from the app goes first, the session without time takes over once it is over`() {
        val evening = app(1, ms(today, 18), durationMin = 60)
        val item = noTime()

        val morning = state(ms(today, 10), listOf(evening), item)
        assertEquals(1L, (morning.subject as HeroSubject.App).planned.session.id)
        assertEquals(1, morning.othersCount)
        assertEquals(HeadlineDay.Today, morning.othersDay)

        val after = state(ms(today, 19, 1), listOf(evening), item)
        assertEquals(item, (after.subject as HeroSubject.Intervals).item)
        assertEquals(0, after.othersCount)
    }

    @Test
    fun `CA5 a known time from Intervals icu goes first too`() {
        val known = intervals("k", today.atTime(18, 0), defaulted = false, durationMin = 60)
        val item = noTime()

        val morning = state(ms(today, 10), emptyList(), item, known)
        assertEquals(known, (morning.subject as HeroSubject.Intervals).item)
        assertEquals(1, morning.othersCount)

        val after = state(ms(today, 19, 1), emptyList(), item, known)
        assertEquals(item, (after.subject as HeroSubject.Intervals).item)
        assertEquals(0, after.othersCount)
    }

    @Test
    fun `CA6 the calendar day comes first, before a known time tomorrow`() {
        val item = noTime()
        val tomorrowMorning = intervals("t", today.plusDays(1).atTime(8, 0), defaulted = false)

        val result = state(ms(today, 22), emptyList(), item, tomorrowMorning)
        assertEquals(item, (result.subject as HeroSubject.Intervals).item)
        assertEquals(HeroTiming.Day(0), result.timing)
    }

    @Test
    fun `CA7 known times keep their countdown, delay and end`() {
        val known = intervals("k", today.atTime(8, 30), defaulted = false, durationMin = 90)
        assertFalse(HomeHeadlineModel.timeUnknown(known.workout))
        assertEquals(HeroTiming.Late(30), state(ms(today, 9), emptyList(), known).timing)
        assertEquals(Headline.Empty, state(ms(today, 10, 1), emptyList(), known).headline)
        // 00:30 et 00:01 restent des heures connues.
        listOf(30, 1).forEach { minute ->
            val nearMidnight = intervals("n$minute", today.plusDays(1).atTime(0, minute), defaulted = false)
            assertFalse(HomeHeadlineModel.timeUnknown(nearMidnight.workout))
            assertTrue(state(ms(today, 22), emptyList(), nearMidnight).timing is HeroTiming.Countdown)
        }
        // Une séance de l'appli à 00:00 garde son heure (E1).
        val appMidnight = app(2, ms(today.plusDays(1), 0), durationMin = 60)
        val result = state(ms(today, 22), listOf(appMidnight))
        assertEquals(HeroTiming.Countdown(minutes = 120, days = 1), result.timing)
        assertEquals(java.time.LocalTime.MIDNIGHT, (result.headline as Headline.Planned).time)
    }

    @Test
    fun `CA8 unknown duration and unknown time stay until midnight, without duration`() {
        val item = noTime(durationMin = null)
        listOf(10 to 30, 23 to 59).forEach { (h, m) ->
            val result = state(ms(today, h, m), emptyList(), item)
            assertEquals(
                Headline.Planned(HeadlineDay.Today, time = null, verb = HeadlineVerb.RUN, durationMin = null),
                result.headline
            )
            assertEquals(HeroTiming.Day(0), result.timing)
        }
    }

    @Test
    fun `the end of the day follows daylight saving time`() {
        // Nuit du 25 octobre 2026 (retour à l'heure d'hiver) : la séance du 25 reste candidate jusqu'au 26 à 00:00.
        val day = LocalDate.of(2026, 10, 25)
        val item = noTime(date = day)
        assertEquals(HeroTiming.Day(0), state(ms(day, 23, 59), emptyList(), item).timing)
        assertEquals(Headline.Empty, state(ms(day.plusDays(1), 0, 0), emptyList(), item).headline)
    }
}

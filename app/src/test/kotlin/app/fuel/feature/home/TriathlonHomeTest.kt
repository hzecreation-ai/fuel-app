package app.fuel.feature.home

import app.fuel.R
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.engine.Sport
import app.fuel.ui.HeadlineVerb
import app.fuel.ui.headlineVerb
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * BUG-212 : un triathlon prévu (`MULTISPORT`, `session.sport` = vélo) s'annonce « tu fais un triathlon de 2 h 45 » à
 * l'accueil et son jour du calendrier prend l'icône du triathlon, jamais « tu roules » ni l'icône du vélo.
 */
@RunWith(RobolectricTestRunner::class)
class TriathlonHomeTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val today = LocalDate.of(2026, 12, 2)

    private fun ms(date: LocalDate, hour: Int): Long = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun triathlon(id: Long, date: LocalDate, format: SessionFormat = SessionFormat.MULTISPORT) =
        plannedFixture(id).let {
            it.copy(
                session = it.session.copy(
                    plannedStartAt = ms(date, 8),
                    durationMin = 165,
                    sport = Sport.CYCLING,
                    status = SessionStatus.PLANNED,
                    format = format
                )
            )
        }

    @Test
    fun `the headline of a planned triathlon says you do a triathlon, never you ride`() {
        val state = HomeHeadlineModel.state(
            listOf(triathlon(1, today.plusDays(1))),
            UpcomingUi(),
            active = null,
            nowMs = ms(today, 7),
            zone = zone
        )
        val headline = state.headline as Headline.Planned
        assertEquals(HeadlineVerb.TRIATHLON, headline.verb)
        assertEquals(165, headline.durationMin)
        val app = RuntimeEnvironment.getApplication()
        assertEquals("tu fais un triathlon de 2 h 45.", app.getString(R.string.home_headline_triathlon, "2 h 45"))
        // Une séance simple de vélo garde son verbe.
        assertEquals(HeadlineVerb.RIDE, triathlon(2, today, SessionFormat.SINGLE).session.headlineVerb())
    }

    @Test
    fun `the calendar day of a triathlon is marked triathlon, a cycling day is not`() {
        val rows = HomeAgendaModel.rows(
            listOf(triathlon(1, today.plusDays(1)), triathlon(2, today.plusDays(2), SessionFormat.SINGLE)),
            emptyList(),
            zone
        )
        val days = HomeAgendaModel.calendarDays(YearMonth.of(2026, 12), rows, today)
        assertTrue(days.getValue(today.plusDays(1)).triathlon)
        assertFalse(days.getValue(today.plusDays(2)).triathlon)
    }
}

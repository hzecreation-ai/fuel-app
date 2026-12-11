package app.fuel.reminders

import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TriathlonLiveFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 085-e : rappels d'un triathlon, sans base ni ressources : réglages lus dans le résultat de chaque segment
 * (jamais `scheduleFor(session.sport)`), aucun rappel en natation, T1 ni T2, heures sur l'axe global décalées de l'écart
 * réel / prévu, numérotation sur toute la séance.
 */
class TriathlonRemindersTest {
    private val formats = ReminderFormats(
        intakeText = "%1\$s g glucides · prise %2\$d/%3\$d",
        intakeTextNoCarbs = "Prise %1\$d/%2\$d",
        drinkText = "Hydratation · %1\$s"
    )
    private val wording = ReminderWording(drink = "boire", containerToFinish = null, sips = "Boire ~%1\$s mL")
    private val calculation = TriathlonLiveFixtures.calculation()
    private val t0 = 1_700_000_000_000L
    private val session = calculation.toSessionEntity(0L, WeatherSource.NONE)
        .copy(id = 1, status = SessionStatus.RUNNING, startedAt = t0)
    private val segments = calculation.toSegments(emptyMap()).map { it.copy(sessionId = 1) }

    /** Segments avec « Je pars à vélo » à [bikeMin] et « Je pars courir » à [runMin] (minutes de séance). */
    private fun pressed(bikeMin: Int, runMin: Int?) = segments.map {
        when (it.position) {
            0 -> it.copy(startedAt = t0)
            2 -> it.copy(startedAt = t0 + bikeMin * 60_000L)
            4 -> it.copy(startedAt = runMin?.let { run -> t0 + run * 60_000L })
            else -> it
        }
    }

    private fun legs(settings: Map<Int, ScheduleParameters>) = listOf(
        TriathlonLegReminders(2, Sport.CYCLING, settings.getValue(2), 20.0, null),
        TriathlonLegReminders(4, Sport.RUNNING, settings.getValue(4), 20.0, null)
    )

    @Test
    fun `settings of each segment come from the engine, never scheduleFor of the session sport`() {
        val settings = LiveReminders.triathlonSettings(session)!!
        val bike = settings.getValue(MultisportLeg.BIKE.position)
        val run = settings.getValue(MultisportLeg.RUN.position)
        assertEquals(15.0, bike.noCarbFirstMinutes, 1e-9)
        assertEquals(0.0, bike.noCarbLastMinutes, 1e-9)
        assertEquals(10.0, run.noCarbFirstMinutes, 1e-9)
        assertEquals(15.0, run.noCarbLastMinutes, 1e-9)
        // Contre-épreuve : le vélo d'une séance simple garde 10 / 15 ; le triathlon ne le lit pas.
        val single = EngineParameters.DEFAULT.scheduleFor(session.sport)
        assertEquals(10.0, single.noCarbFirstMinutes, 1e-9)
        assertNotEquals(single, bike)
    }

    @Test
    fun `unreadable input or single session - no settings`() {
        assertNull(LiveReminders.triathlonSettings(session.copy(inputsJson = "{oops")))
        assertNull(LiveReminders.triathlonSettings(LiveFixtures.session()))
    }

    @Test
    fun `no reminder in the swim, T1 or T2, even for an intake stored there`() {
        val timeline = SegmentTimeline.of(session, pressed(36, 113))!!
        val rows = listOf(
            LiveFixtures.intake(1, 10).copy(segmentPosition = 0),
            LiveFixtures.intake(2, 33).copy(segmentPosition = 1),
            LiveFixtures.intake(3, 56).copy(segmentPosition = 2),
            LiveFixtures.intake(4, 112).copy(segmentPosition = 3),
            LiveFixtures.intake(5, 128).copy(segmentPosition = 4)
        )
        val reminders = LiveReminders.buildTriathlon(
            rows,
            timeline,
            legs(LiveReminders.triathlonSettings(session)!!),
            sipsEnabled = true,
            wordingOf = { wording },
            formats = formats
        )
        assertEquals(listOf("i3", "i5"), reminders.map { it.key })
        assertEquals(listOf(56 * 60, 128 * 60), reminders.map { it.offsetSec })
        // Numérotées sur les prises des segments avec rappels.
        assertEquals(listOf("25 g glucides · prise 1/2", "25 g glucides · prise 2/2"), reminders.map { it.text })
    }

    @Test
    fun `reminders follow the shift of their segment`() {
        val timeline = SegmentTimeline.of(session, pressed(41, 118))!!
        val rows = listOf(
            LiveFixtures.intake(3, 56).copy(segmentPosition = 2),
            LiveFixtures.intake(5, 128).copy(segmentPosition = 4, status = IntakeStatus.PENDING)
        )
        val reminders = LiveReminders.buildTriathlon(
            rows,
            timeline,
            legs(LiveReminders.triathlonSettings(session)!!),
            sipsEnabled = false,
            wordingOf = { wording },
            formats = formats
        )
        assertEquals(listOf(61 * 60, 133 * 60), reminders.map { it.offsetSec })
        assertTrue(reminders.all { it.intakeId != null })
    }

    @Test
    fun `Je pars courir early - no reminder of the bike after the press, run reminders shifted`() {
        // Vélo à 36 min, « Je pars courir » à 90 : la prise du vélo à 96 min n'a plus de rappel.
        val timeline = SegmentTimeline.of(session, pressed(36, 90))!!
        val rows = listOf(
            LiveFixtures.intake(3, 56).copy(segmentPosition = 2),
            LiveFixtures.intake(4, 96).copy(segmentPosition = 2),
            LiveFixtures.intake(5, 128).copy(segmentPosition = 4)
        )
        val reminders = LiveReminders.buildTriathlon(
            rows,
            timeline,
            legs(LiveReminders.triathlonSettings(session)!!),
            sipsEnabled = true,
            wordingOf = { wording },
            formats = formats
        )
        assertEquals(listOf("i3", "i5"), reminders.filter { it.intakeId != null }.map { it.key })
        assertEquals((128 - 23) * 60, reminders.first { it.key == "i5" }.offsetSec)
        assertTrue(reminders.filter { it.key.startsWith("h2.") }.all { it.offsetSec <= 90 * 60 })
    }

    @Test
    fun `the session-level reader gives nothing for a triathlon`() {
        val frozen = LiveReminders.frozen(session, UserProfile(sipRemindersEnabled = true))
        assertNull(frozen.intakeIntervalMin)
        assertNull(frozen.hydrationRhythmMin)
        assertEquals(true, frozen.sipRemindersEnabled)
    }
}

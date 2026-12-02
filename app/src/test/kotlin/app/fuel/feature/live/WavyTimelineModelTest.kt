package app.fuel.feature.live

import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures.intake
import app.fuel.testing.LiveFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frise ondulée de la séance en cours (ticket 068). Séance de 2 h, prises toutes les 20 min. */
class WavyTimelineModelTest {
    private val min = 60_000L

    private fun plan(vararg statuses: IntakeStatus) =
        statuses.mapIndexed { i, status -> intake(i + 1L, 20 * (i + 1), status) }

    @Test
    fun `one pearl per planned intake, in schedule order (CA1)`() {
        val intakes = plan(*Array(6) { IntakeStatus.PENDING }).reversed()

        val state = WavyTimelineModel.of(session(startedAt = 0), intakes, 10 * min)

        assertEquals(6, state.total)
        assertEquals(listOf(1f / 6, 2f / 6, 3f / 6, 4f / 6, 5f / 6, 1f), state.pearls.map { it.position })
        assertEquals(0, WavyTimelineModel.of(session(startedAt = 0), emptyList(), 0).total)
    }

    @Test
    fun `pearl kinds - done, skipped or missed, current, upcoming`() {
        val intakes = plan(
            IntakeStatus.TAKEN,
            IntakeStatus.SKIPPED,
            IntakeStatus.MISSED,
            IntakeStatus.TAKEN,
            IntakeStatus.PENDING,
            IntakeStatus.PENDING
        )

        val state = WavyTimelineModel.of(session(startedAt = 0), intakes, 90 * min)

        assertEquals(
            listOf(
                PearlKind.DONE,
                PearlKind.SKIPPED,
                PearlKind.SKIPPED,
                PearlKind.DONE,
                PearlKind.CURRENT,
                PearlKind.UPCOMING
            ),
            state.pearls.map { it.kind }
        )
        assertEquals(2, state.done)
        // Prochaine : la prise courante, à 1:40 de course.
        assertEquals(100 * 60, state.nextOffsetSec)
        assertEquals("1:40", WavyTimelineModel.formatNext(state.nextOffsetSec!!))
    }

    @Test
    fun `notified intakes without answer are all current`() {
        val intakes = plan(IntakeStatus.FIRED, IntakeStatus.FIRED, IntakeStatus.PENDING)

        val kinds = WavyTimelineModel.of(session(startedAt = 0), intakes, 45 * min).pearls.map { it.kind }

        assertEquals(listOf(PearlKind.CURRENT, PearlKind.CURRENT, PearlKind.UPCOMING), kinds)
    }

    @Test
    fun `no next intake once all are answered`() {
        val state = WavyTimelineModel.of(
            session(startedAt = 0),
            plan(IntakeStatus.TAKEN, IntakeStatus.SKIPPED),
            50 * min
        )

        assertNull(state.nextOffsetSec)
        assertEquals(1, state.done)
    }

    @Test
    fun `the wave follows session time, frozen in pause, bounded at the planned end (CA2)`() {
        val intakes = plan(IntakeStatus.PENDING)
        assertEquals(0.25f, WavyTimelineModel.of(session(startedAt = 0), intakes, 30 * min).elapsed)
        assertEquals(1f, WavyTimelineModel.of(session(startedAt = 0), intakes, 200 * min).elapsed)
        val paused = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 60 * min)
        assertEquals(0.5f, WavyTimelineModel.of(paused, intakes, 90 * min).elapsed)
        // Mode « prête » : pas démarrée, onde vide.
        val ready = session(status = SessionStatus.PLANNED, startedAt = null)
        assertEquals(0f, WavyTimelineModel.of(ready, intakes, 90 * min).elapsed)
    }

    @Test
    fun `state changes at most once per thousandth of the session, so no redraw every second (CA5)`() {
        val running = session(startedAt = 0)
        val intakes = plan(IntakeStatus.TAKEN, IntakeStatus.PENDING)
        // 2 h ÷ 1 000 = 7,2 s : d'une seconde à l'autre dans le même pas, l'état est identique (pas de redessin).
        val step = 7_200L
        val first = WavyTimelineModel.of(running, intakes, 3 * step)
        assertEquals(first, WavyTimelineModel.of(running, intakes, 3 * step + 1_000))
        assertEquals(first, WavyTimelineModel.of(running, intakes, 3 * step + 7_000))
        assertNotEquals(first, WavyTimelineModel.of(running, intakes, 4 * step))
    }

    @Test
    fun `six intakes over 2 h stay pearls, 64 intakes over 16 h become ticks (BUG-130)`() {
        // Piste de 308 dp (360 dp − 2 × 16 dp de marge − 2 × 10 dp de retrait), seuil de 12 dp entre deux perles.
        val track = 308f
        val gap = 12f
        val short = WavyTimelineModel.of(session(startedAt = 0), plan(*Array(6) { IntakeStatus.PENDING }), 30 * min)
        assertEquals(6, short.total)
        assertFalse(WavyTimelineModel.usesTicks(short.pearls, track, gap))
        val ultraIntakes = (1..64).map { intake(it.toLong(), 15 * it) }
        val ultra = WavyTimelineModel.of(session(startedAt = 0, durationMin = 16 * 60), ultraIntakes, 30 * min)
        assertEquals(64, ultra.total)
        assertTrue(WavyTimelineModel.usesTicks(ultra.pearls, track, gap))
        // Seuil : dès que deux perles voisines sont à moins de 12 dp ; une seule perle n'en fait jamais.
        val close = listOf(Pearl(0.5f, PearlKind.DONE), Pearl(0.5f + 11f / track, PearlKind.UPCOMING))
        assertTrue(WavyTimelineModel.usesTicks(close, track, gap))
        assertFalse(WavyTimelineModel.usesTicks(close.take(1), track, gap))
    }

    @Test
    fun `positions are bounded and a zero duration does not divide by zero`() {
        assertEquals(1f, WavyTimelineModel.fraction(150.0, 120.0))
        assertEquals(0f, WavyTimelineModel.fraction(-5.0, 120.0))
        assertEquals(0f, WavyTimelineModel.fraction(10.0, 0.0))
        assertEquals(0.123f, WavyTimelineModel.quantize(0.12399f))
    }
}

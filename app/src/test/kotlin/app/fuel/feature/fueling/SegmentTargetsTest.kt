package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.MultisportCalculation
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportDetailsSnapshot
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.MultisportRequest
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 085-d2 (architecte du 085-d § 5) : cibles d'un triathlon enregistré, segment par segment, avec la règle des
 * cibles d'une séance simple (calcul refait / cibles enregistrées / glucides seuls).
 */
class SegmentTargetsTest {
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")

    private fun calculation(preset: TriathlonPreset): MultisportCalculation {
        val request = TriathlonForm().withFormat(preset, hasFtp = false).toRequest(host, UserProfile())!!
        return (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
    }

    private fun saved(calculation: MultisportCalculation): SessionEntity =
        calculation.toSessionEntity(0L, WeatherSource.NONE).copy(id = 1)

    private fun snapshot(session: SessionEntity): MultisportDetailsSnapshot =
        PersistenceJson.decodeFromString(MultisportDetailsSnapshot.serializer(), session.calcDetailsJson)

    private fun withSnapshot(session: SessionEntity, snapshot: MultisportDetailsSnapshot): SessionEntity = session.copy(
        calcDetailsJson = PersistenceJson.encodeToString(MultisportDetailsSnapshot.serializer(), snapshot)
    )

    @Test
    fun `recalculated - bike and run only, each with the engine targets of its segment`() {
        val c = calculation(TriathlonPreset.STANDARD)
        val targets = SegmentTargets.of(saved(c), c.toSegments(emptyMap()))

        assertEquals(listOf(MultisportLeg.BIKE, MultisportLeg.RUN), targets.keys.toList())
        listOf(MultisportLeg.BIKE, MultisportLeg.RUN).forEach { leg ->
            val expected = c.segment(leg)!!.compositionTargets()
            val actual = targets.getValue(leg)
            assertEquals(TargetsSource.RECALCULATED, actual.source)
            assertEquals(expected.durationHours, actual.targets.durationHours, 1e-9)
            assertEquals(expected.carbsGramsPerHour, actual.targets.carbsGramsPerHour, 1e-9)
            assertEquals(
                expected.hydration!!.values.waterMlPerHour,
                actual.targets.hydration!!.values.waterMlPerHour,
                1e-9
            )
            assertEquals(expected.sessionCarbsSoftCapGramsPerHour, actual.targets.sessionCarbsSoftCapGramsPerHour)
        }
        // Les cibles du vélo et de la course diffèrent (plafond de la course, rattrapage de la natation).
        assertTrue(
            targets.getValue(MultisportLeg.BIKE).targets.carbsGramsPerHour !=
                targets.getValue(MultisportLeg.RUN).targets.carbsGramsPerHour
        )
    }

    @Test
    fun `saved segment targets prevail when the recalculation differs`() {
        val c = calculation(TriathlonPreset.STANDARD)
        val session = saved(c)
        val snap = snapshot(session)
        val changed = withSnapshot(
            session,
            snap.copy(
                run = snap.run.copy(carbsGramsPerHour = snap.run.carbsGramsPerHour + 5.0, waterMlPerHour = 321.0)
            )
        )
        val targets = SegmentTargets.of(changed, c.toSegments(emptyMap()))

        val run = targets.getValue(MultisportLeg.RUN)
        assertEquals(TargetsSource.SAVED, run.source)
        assertEquals(snap.run.carbsGramsPerHour + 5.0, run.targets.carbsGramsPerHour, 1e-9)
        assertEquals(321.0, run.targets.hydration!!.values.waterMlPerHour, 1e-9)
        assertEquals(321.0 * run.targets.durationHours, run.targets.hydration!!.values.waterTotalMl, 1e-9)
        // L'autre segment, identique, reste recalculé.
        assertEquals(TargetsSource.RECALCULATED, targets.getValue(MultisportLeg.BIKE).source)
    }

    @Test
    fun `within the tolerances of SavedSessionIntakes the recalculation is kept`() {
        val c = calculation(TriathlonPreset.STANDARD)
        val session = saved(c)
        val snap = snapshot(session)
        val close = withSnapshot(
            session,
            snap.copy(bike = snap.bike.copy(carbsGramsPerHour = snap.bike.carbsGramsPerHour + 0.4))
        )
        assertEquals(
            TargetsSource.RECALCULATED,
            SegmentTargets.of(close, c.toSegments(emptyMap())).getValue(MultisportLeg.BIKE).source
        )
    }

    @Test
    fun `unreadable parameters - saved targets of each segment`() {
        val c = calculation(TriathlonPreset.STANDARD)
        val session = saved(c).copy(paramsJson = "{oops")
        val targets = SegmentTargets.of(session, c.toSegments(emptyMap()))
        assertEquals(TargetsSource.SAVED, targets.getValue(MultisportLeg.BIKE).source)
        assertEquals(TargetsSource.SAVED, targets.getValue(MultisportLeg.RUN).source)
        assertNull(targets.getValue(MultisportLeg.BIKE).targets.sessionCarbsSoftCapGramsPerHour)
    }

    @Test
    fun `engine refusal - saved carbs only, on the saved segment duration`() {
        val c = calculation(TriathlonPreset.STANDARD)
        val session = saved(c)
        val broken = c.request.copy(bike = c.request.bike.copy(durationMinutes = -5.0))
        val refused = session.copy(inputsJson = PersistenceJson.encodeToString(MultisportRequest.serializer(), broken))
        val segments = c.toSegments(emptyMap())
        val targets = SegmentTargets.of(refused, segments)

        val bike = targets.getValue(MultisportLeg.BIKE)
        assertEquals(TargetsSource.SAVED_CARBS_ONLY, bike.source)
        assertEquals(snapshot(session).bike.carbsGramsPerHour, bike.targets.carbsGramsPerHour, 1e-9)
        val bikeMinutes = segments.first { it.position == MultisportLeg.BIKE.position }.durationMin
        assertEquals(bikeMinutes / 60.0, bike.targets.durationHours, 1e-9)
        assertNull(bike.targets.hydration)
    }

    @Test
    fun `unreadable entry or single session - no target (read only)`() {
        val c = calculation(TriathlonPreset.STANDARD)
        assertTrue(SegmentTargets.of(saved(c).copy(inputsJson = "{oops"), c.toSegments(emptyMap())).isEmpty())

        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val single = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        assertTrue(SegmentTargets.of(single.toSessionEntity(0L, WeatherSource.NONE), emptyList()).isEmpty())
    }

    @Test
    fun `S - the run has no carbs but keeps the engine water and sodium, without a zero cap`() {
        val c = calculation(TriathlonPreset.SPRINT)
        val run = SegmentTargets.of(saved(c), c.toSegments(emptyMap())).getValue(MultisportLeg.RUN)
        val engineRun = c.segment(MultisportLeg.RUN)!!.result

        assertEquals(0.0, run.targets.carbsGramsPerHour, 0.0)
        assertEquals(engineRun.hydration.values.waterTotalMl, run.targets.hydration!!.values.waterTotalMl, 1e-9)
        assertTrue(run.targets.hydration!!.values.waterTotalMl > 0.0)
        // Un plafond nul refuserait le plan (`TARGET_CARBS_OUT_OF_RANGE`) : jamais transmis.
        assertTrue(run.targets.sessionCarbsSoftCapGramsPerHour.let { it == null || it > 0.0 })
    }
}

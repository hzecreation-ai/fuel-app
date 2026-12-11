package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.MultisportCalculation
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportConditions
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.MultisportRequest
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionRequest
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.engine.CyclingParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.MultisportParameters
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.CarbAdjustment
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.multisport.MultisportSegmentResult
import app.fuel.engine.multisport.MultisportWarning
import app.fuel.engine.session.BeforeAdvice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Règles d'affichage du résultat d'un triathlon (ticket 085-d1, maquette 085 § 2, revue de l'architecte § 2) : cartes
 * des segments, lignes d'explication, origine du plafond (BUG-211), mention « plafonné », report limité, plafond total.
 */
class TriathlonResultModelTest {
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")

    private fun preset(preset: TriathlonPreset, trainedGut: Boolean = false): MultisportCalculation {
        val profile = UserProfile(ftpW = 230, weightKg = 70.0, trainedGut = trainedGut)
        val request = TriathlonForm().withFormat(preset, hasFtp = true).toRequest(host, profile)!!
        return success(request)
    }

    private fun success(request: MultisportRequest, parameters: EngineParameters = EngineParameters.DEFAULT) =
        (MultisportCalculator(parameters).calculate(request) as MultisportOutcome.Success).calculation

    private fun MultisportCalculation.seg(leg: MultisportLeg) = segment(leg)!!

    @Test
    fun `M - catch-up on the bike, run without cap mention, nothing during swim`() {
        val c = preset(TriathlonPreset.STANDARD)
        assertEquals(TriathlonSegmentDisplay.SWIM, TriathlonResultModel.display(c.seg(MultisportLeg.SWIM)))
        assertEquals(TriathlonSegmentDisplay.FULL, TriathlonResultModel.display(c.seg(MultisportLeg.BIKE)))
        val bike = TriathlonResultModel.lines(c.seg(MultisportLeg.BIKE), c)
        val catchUp = bike.filterIsInstance<TriathlonSegmentLine.CatchUp>().single()
        assertEquals(c.result.catchUp.addedGrams, catchUp.grams, 1e-9)
        assertTrue(TriathlonSegmentLine.BikeWindow(15.0) in bike)
        val run = TriathlonResultModel.lines(c.seg(MultisportLeg.RUN), c)
        assertEquals(listOf(TriathlonSegmentLine.RunWindow(10.0, 15.0)), run)
        assertNull(TriathlonResultModel.cappedCaption(c.seg(MultisportLeg.RUN)))
        assertFalse(TriathlonResultModel.noCarbsAtAll(c))
        assertNull(TriathlonResultModel.surplus(c))
        // Fenêtres lues dans l'échéancier du segment, jamais dans `scheduleFor(session.sport)`.
        assertEquals(c.seg(MultisportLeg.BIKE).schedule.noCarbFirstMinutes, 15.0, 0.0)
    }

    @Test
    fun `XXL untrained - run capped by the triathlon run cap, origin TRI_RUN, never METHOD`() {
        val c = preset(TriathlonPreset.FULL)
        val run = c.seg(MultisportLeg.RUN)
        assertTrue(CarbAdjustment.RUN_CAP in run.adjustments)
        assertEquals(60.0, TriathlonResultModel.cappedCaption(run)!!, 1e-9)
        assertEquals(CapOrigin.TRI_RUN, TriathlonResultModel.capOrigin(run, c)!!.origin)
        assertTrue(TriathlonSegmentLine.RunCap(60.0, trained = false) in TriathlonResultModel.lines(run, c))
        // Une seule fois, jamais `CAPPED_AT_SOFT_CAP` en bloc.
        val warnings = TriathlonResultModel.warnings(c)
        assertFalse(WarningCode.CAPPED_AT_SOFT_CAP in warnings)
        assertEquals(warnings.distinct(), warnings)
    }

    @Test
    fun `trained gut - origin TRI_RUN_TRAINED`() {
        val c = preset(TriathlonPreset.FULL, trainedGut = true)
        val run = c.seg(MultisportLeg.RUN)
        assertEquals(CapOrigin.TRI_RUN_TRAINED, TriathlonResultModel.capOrigin(run, c)!!.origin)
        assertNull(TriathlonResultModel.cappedCaption(run))
    }

    @Test
    fun `S - short format on the bike, run without carbs shows its water and sodium (PO point 1)`() {
        val c = preset(TriathlonPreset.SPRINT)
        val bike = c.seg(MultisportLeg.BIKE)
        assertTrue(TriathlonSegmentLine.ShortFormat(150.0, 30.0, 60.0) in TriathlonResultModel.lines(bike, c))
        assertEquals(CapOrigin.TRI_SHORT_FORMAT, TriathlonResultModel.capOrigin(bike, c)!!.origin)
        val run = c.seg(MultisportLeg.RUN)
        assertTrue(run.result.hydration.values.waterTotalMl > 0.0)
        assertEquals(TriathlonSegmentDisplay.NO_CARBS, TriathlonResultModel.display(run))
        assertTrue(
            TriathlonSegmentLine.ShortSegment(MultisportLeg.RUN, 30.0, withWater = true) in
                TriathlonResultModel.lines(run, c)
        )
        // « Séance courte : un repas avant suffit » d'une séance simple : jamais pour un segment de triathlon.
        assertFalse(WarningCode.SHORT_SESSION_NO_INTAKE in TriathlonResultModel.warnings(c))
    }

    private val shortTri = MultisportRequest(
        swim = SessionRequest(Sport.SWIMMING, IntensityMode.LEVEL, durationMinutes = 10.0, level = IntensityLevel.RACE),
        t1Minutes = 2.0,
        bike = SessionRequest(Sport.CYCLING, IntensityMode.LEVEL, durationMinutes = 35.0, level = IntensityLevel.RACE),
        t2Minutes = 2.0,
        run = SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, durationMinutes = 20.0, level = IntensityLevel.RACE),
        conditions = MultisportConditions(bodyMassKg = 70.0)
    )

    @Test
    fun `75 min or less - no carbs at all, cards show the water (every such corpus case has water)`() {
        val c = success(shortTri)
        assertTrue(TriathlonResultModel.noCarbsAtAll(c))
        assertTrue(TriathlonResultModel.shortTotalWithWater(c))
        listOf(MultisportLeg.BIKE, MultisportLeg.RUN).forEach {
            assertEquals(it.name, TriathlonSegmentDisplay.NO_CARBS, TriathlonResultModel.display(c.seg(it)))
        }
    }

    /** Segment du S dont l'eau et le sodium sont mis à 0 (cas que les paramètres livrés ne produisent pas). */
    private fun MultisportSegmentResult.dry(): MultisportSegmentResult {
        val values = result.hydration.values
        val hydration = result.hydration.copy(
            values = values.copy(waterMlPerHour = 0.0, waterTotalMl = 0.0, sodiumMgPerHour = 0.0, sodiumTotalMg = 0.0)
        )
        return copy(result = result.copy(hydration = hydration))
    }

    @Test
    fun `NOTHING only when water and sodium are both 0, with the nothing to take text`() {
        val c = preset(TriathlonPreset.SPRINT)
        val dry = c.seg(MultisportLeg.RUN).dry()
        assertEquals(TriathlonSegmentDisplay.NOTHING, TriathlonResultModel.display(dry))
        assertTrue(
            TriathlonSegmentLine.ShortSegment(MultisportLeg.RUN, 30.0, withWater = false) in
                TriathlonResultModel.lines(dry, c)
        )
        val waterOnly = dry.copy(
            result = dry.result.copy(
                hydration = dry.result.hydration.copy(
                    values = dry.result.hydration.values.copy(sodiumMgPerHour = 10.0, sodiumTotalMg = 5.0)
                )
            )
        )
        assertEquals(TriathlonSegmentDisplay.NO_CARBS, TriathlonResultModel.display(waterOnly))
    }

    @Test
    fun `the water of the cards adds up to the water of the whole triathlon, to the rounding`() {
        val calculations = TriathlonPreset.entries.map { preset(it) } + success(shortTri)
        calculations.forEach { c ->
            val shown = c.result.segments.filter {
                TriathlonResultModel.display(it) == TriathlonSegmentDisplay.NO_CARBS ||
                    TriathlonResultModel.display(it) == TriathlonSegmentDisplay.FULL
            }
            // Les cartes sans chiffre (natation, rien à prendre) n'ont pas d'eau.
            c.result.segments.filterNot { it in shown }.forEach {
                assertEquals(0.0, it.result.hydration.values.waterTotalMl, 0.0)
            }
            val cards = shown.sumOf { Math.round(it.result.hydration.values.waterTotalMl) }
            val total = Math.round(c.result.totals.waterMl)
            assertTrue("${c.request} : $cards / $total", kotlin.math.abs(cards - total) <= shown.size)
        }
    }

    @Test
    fun `the snack before a triathlon is at the latest 15 min before the start, advice once`() {
        val c = preset(TriathlonPreset.STANDARD)
        val advice = TriathlonResultModel.adviceCalculation(c)
        assertEquals(15.0, advice.advice.snack!!.latestMinutesBefore!!, 0.0)
        assertTrue(BeforeAdvice.CARB_SNACK in advice.advice.before)
        assertEquals(c.result.totalDurationMinutes, advice.durationMinutes, 0.0)
        assertEquals(c.result.recovery, advice.carbs.recovery)
    }

    @Test
    fun `swim catch-up limited beyond 10 g - surplus block with the engine figures`() {
        val request = MultisportRequest(
            swim = SessionRequest(
                Sport.SWIMMING,
                IntensityMode.LEVEL,
                durationMinutes = 90.0,
                level = IntensityLevel.RACE
            ),
            t1Minutes = 5.0,
            bike = SessionRequest(
                Sport.CYCLING,
                IntensityMode.IF,
                durationMinutes = 300.0,
                ftpWatts = 230.0,
                intensityFactor = 1.0
            ),
            t2Minutes = 3.0,
            run = SessionRequest(
                Sport.RUNNING,
                IntensityMode.LEVEL,
                durationMinutes = 200.0,
                level = IntensityLevel.RACE
            ),
            conditions = MultisportConditions(bodyMassKg = 70.0)
        )
        val c = success(request)
        assertTrue(MultisportWarning.CATCH_UP_SURPLUS_DROPPED in c.result.warnings)
        val surplus = assertNotNullAnd(TriathlonResultModel.surplus(c))
        assertEquals(c.result.catchUp.addedGrams, surplus.addedGrams, 1e-9)
        assertEquals(c.result.catchUp.deficitGrams, surplus.deficitGrams, 1e-9)
        assertEquals(c.result.catchUp.droppedGrams, surplus.droppedGrams, 1e-9)
        assertEquals(c.result.bike.result.carbs.step(StepId.SOFT_CAP)!!, surplus.bikeCapGramsPerHour, 1e-9)
    }

    private fun <T> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    @Test
    fun `with TOTAL_CAP no capped mention is shown and the detail says applied (lowered parameters)`() {
        val parameters = EngineParameters.DEFAULT.copy(
            cycling = CyclingParameters(softCapGramsPerHour = 40.0),
            multisport = MultisportParameters(runCarbCapGramsPerHour = 120.0, trainedGutRunCarbCapGramsPerHour = 120.0)
        )
        val request = MultisportRequest(
            swim = SessionRequest(
                Sport.SWIMMING,
                IntensityMode.LEVEL,
                durationMinutes = 10.0,
                level = IntensityLevel.VERY_EASY
            ),
            t1Minutes = 2.0,
            bike = SessionRequest(
                Sport.CYCLING,
                IntensityMode.LEVEL,
                durationMinutes = 240.0,
                level = IntensityLevel.RACE
            ),
            t2Minutes = 2.0,
            run = SessionRequest(
                Sport.RUNNING,
                IntensityMode.LEVEL,
                durationMinutes = 240.0,
                level = IntensityLevel.RACE
            ),
            conditions = MultisportConditions(bodyMassKg = 70.0)
        )
        val c = success(request, parameters)
        assertTrue(TriathlonResultModel.totalCapApplied(c))
        val capped = listOf(MultisportLeg.BIKE, MultisportLeg.RUN).map { c.seg(it) }
            .filter { CarbAdjustment.TOTAL_CAP in it.adjustments }
        assertTrue("au moins un segment réduit par le plafond total", capped.isNotEmpty())
        capped.forEach { assertNull(it.leg.name, TriathlonResultModel.cappedCaption(it)) }
    }

    @Test
    fun `with the shipped parameters the total cap is never reached`() {
        TriathlonPreset.entries.forEach { assertFalse(it.name, TriathlonResultModel.totalCapApplied(preset(it))) }
    }

    @Test
    fun `segment times follow each other without gap from the start to the end`() {
        val c = preset(TriathlonPreset.STANDARD)
        val ranges = TriathlonResultModel.legStarts(c)
        assertEquals(MultisportLeg.entries, ranges.map { it.first })
        assertEquals(0.0, ranges.first().second.start, 0.0)
        ranges.zipWithNext().forEach { (a, b) -> assertEquals(a.second.endInclusive, b.second.start, 1e-9) }
        assertEquals(165.0, ranges.last().second.endInclusive, 1e-9)
    }

    private fun inAir(preset: TriathlonPreset, temperature: String, humidity: String): MultisportCalculation {
        val profile = UserProfile(ftpW = 230, weightKg = 70.0)
        val air = host.copy(temperatureText = temperature, humidityText = humidity)
        return success(TriathlonForm().withFormat(preset, hasFtp = true).toRequest(air, profile)!!)
    }

    /** Ticket 123 : perte de poids cumulée, lue au niveau du triathlon, affichée une fois et en premier. */
    @Test
    fun `XXL in the heat - cumulative loss warning shown once, first, from the triathlon level`() {
        val c = inAir(TriathlonPreset.FULL, "30", "60")
        assertEquals(listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET), c.result.hydrationWarnings)
        // Jamais sur un segment : seul le niveau du triathlon le porte.
        listOf(MultisportLeg.SWIM, MultisportLeg.BIKE, MultisportLeg.RUN).forEach { leg ->
            assertFalse(leg.name, WarningCode.EXPECTED_LOSS_ABOVE_TARGET in c.legCalculation(leg).warnings)
        }
        val warnings = TriathlonResultModel.warnings(c)
        assertEquals(WarningCode.EXPECTED_LOSS_ABOVE_TARGET, warnings.first())
        assertEquals(1, warnings.count { it == WarningCode.EXPECTED_LOSS_ABOVE_TARGET })
        assertTrue("chaleur du vélo gardée", WarningCode.HEAT_STRESS in warnings)
        assertEquals(warnings.distinct(), warnings)
    }

    @Test
    fun `M in the cool - no cumulative loss warning`() {
        val c = inAir(TriathlonPreset.STANDARD, "10", "60")
        assertEquals(emptyList<WarningCode>(), c.result.hydrationWarnings)
        assertFalse(WarningCode.EXPECTED_LOSS_ABOVE_TARGET in TriathlonResultModel.warnings(c))
    }

    /** Ticket 085-d2 : « Composer le ravito » une fois enregistré, seulement avec des glucides à prendre. */
    @Test
    fun `primary action - compose once saved with carbs, edit only without, save before`() {
        val m = preset(TriathlonPreset.STANDARD)
        assertTrue(TriathlonResultModel.canCompose(m))
        assertEquals(ResultPrimaryAction.Save, TriathlonResultModel.primaryAction(SaveStatus.NEW, true, m))
        assertEquals(ResultPrimaryAction.Save, TriathlonResultModel.primaryAction(SaveStatus.CHANGED, true, m))
        assertEquals(ResultPrimaryAction.Compose, TriathlonResultModel.primaryAction(SaveStatus.SAVED, true, m))
        assertEquals(ResultPrimaryAction.EditOnly, TriathlonResultModel.primaryAction(SaveStatus.SAVED, false, m))

        val short = success(shortTri)
        assertFalse(TriathlonResultModel.canCompose(short))
        assertEquals(ResultPrimaryAction.EditOnly, TriathlonResultModel.primaryAction(SaveStatus.SAVED, true, short))
    }
}

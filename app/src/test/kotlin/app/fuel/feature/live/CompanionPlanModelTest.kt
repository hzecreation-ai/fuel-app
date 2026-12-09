package app.fuel.feature.live

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakePortion
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
import app.fuel.domain.CompanionItem
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.CompanionStop
import app.fuel.domain.StopState
import app.fuel.testing.LiveFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-g (CA5 bis, CA6, CA9) : arrêts d'une séance sans rappel (contenu par mode, heures d'horloge) et état de
 * chaque arrêt à l'heure : « Maintenant » pendant 5 min puis avance seule, « heure passée » jamais « pris ».
 */
class CompanionPlanModelTest {
    private val min = 60_000L
    private val drink = ProductSnapshot("Boisson 60 g/L", ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0)
    private val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0)
    private val compote = ProductSnapshot("compote", ProductType.FOOD, carbsG = 20.0)

    private fun intake(id: Long, offsetMin: Int, water: Double, carbs: Double, portions: List<IntakePortion>) =
        ScheduledIntakeEntity(
            id = id,
            sessionId = 1,
            plannedOffsetSec = offsetMin * 60,
            kind = IntakeKind.EAT,
            label = "Prise $id",
            carbsG = carbs,
            waterMl = water,
            sodiumMg = 0.0,
            portionsJson = Stock.encode(portions)
        )

    private fun item(id: Long, productId: Long, snapshot: ProductSnapshot) = SessionItemEntity(
        id = id,
        sessionId = 1,
        productId = productId,
        productSnapshotJson = snapshot.toJson(),
        quantity = 1.0
    )

    // Natation 3 h : arrêts à 60, 90, 120, 150 min.
    private val intakes = listOf(
        intake(1, 60, water = 180.0, carbs = 35.8, portions = listOf(IntakePortion(10, 0.36), IntakePortion(11, 1.0))),
        intake(2, 90, water = 180.0, carbs = 10.8, portions = listOf(IntakePortion(10, 0.36))),
        intake(3, 120, water = 0.0, carbs = 45.0, portions = listOf(IntakePortion(11, 1.0), IntakePortion(12, 1.0))),
        intake(4, 150, water = 0.0, carbs = 0.0, portions = emptyList())
    )

    private fun details(status: SessionStatus = SessionStatus.RUNNING, startedAt: Long? = 0L, pausedTotalMs: Long = 0) =
        SessionDetails(
            LiveFixtures.session(
                status = status,
                startedAt = startedAt,
                pausedTotalMs = pausedTotalMs,
                durationMin = 180
            )
                .copy(plannedStartAt = 8 * 60 * min),
            items = listOf(item(1, 10, drink), item(2, 11, gel), item(3, 12, compote)),
            intakes = intakes.reversed(),
            feedback = null
        )

    @Test
    fun `stops are ordered and split into drink handed, gels and other products by name`() {
        val stops = CompanionPlanModel.stops(details())

        assertEquals(listOf(3600, 5400, 7200, 9000), stops.map { it.offsetSec })
        assertEquals(180.0, stops[0].drinkMl, 1e-9)
        assertEquals(1.0, stops[0].gels, 1e-9)
        assertTrue(stops[0].others.isEmpty())
        // La boisson n'est jamais comptée en « autre produit ».
        assertEquals(0.0, stops[1].gels, 1e-9)
        assertTrue(stops[1].others.isEmpty())
        assertEquals(listOf(CompanionItem("compote", 1.0)), stops[2].others)
        // Prise sans produit connu : décrite par son libellé.
        assertFalse(stops[3].described)
        assertEquals("Prise 4", stops[3].label)
    }

    @Test
    fun `totals add carbs and handed drink`() {
        val (carbs, drinkMl) = CompanionPlanModel.totals(CompanionPlanModel.stops(details()))
        assertEquals(91.6, carbs, 1e-9)
        assertEquals(360.0, drinkMl, 1e-9)
    }

    @Test
    fun `planned times come from the planned start, real times from the real start shifted by pauses`() {
        val planned = details(status = SessionStatus.PLANNED, startedAt = null).session
        assertFalse(CompanionPlanModel.realTimes(planned))
        assertEquals(8 * 60 * min + 60 * min, CompanionPlanModel.wallMs(planned, 3600))
        assertEquals(8 * 60 * min + 180 * min, CompanionPlanModel.endMs(planned))

        val started = details(startedAt = 1_000 * min, pausedTotalMs = 4 * min).session
        assertTrue(CompanionPlanModel.realTimes(started))
        assertEquals(1_000 * min, CompanionPlanModel.departureMs(started))
        assertEquals(1_000 * min + 4 * min + 60 * min, CompanionPlanModel.wallMs(started, 3600))
    }

    @Test
    fun `before the start the first stop is next and the others later`() {
        val details = details(status = SessionStatus.PLANNED, startedAt = null)
        val states = CompanionPlanModel.states(details.session, CompanionPlanModel.stops(details), nowMs = 0L)
        assertEquals(listOf(StopState.NEXT, StopState.LATER, StopState.LATER, StopState.LATER), states)
    }

    @Test
    fun `now lasts five minutes from the stop time, then the next stop moves up on its own`() {
        val details = details()
        val stops = CompanionPlanModel.stops(details)
        val at = { minutes: Long -> CompanionPlanModel.states(details.session, stops, minutes * min) }

        assertEquals(listOf(StopState.NEXT, StopState.LATER, StopState.LATER, StopState.LATER), at(59))
        assertEquals(listOf(StopState.NOW, StopState.LATER, StopState.LATER, StopState.LATER), at(60))
        assertEquals(StopState.NOW, at(64)[0])
        assertEquals(listOf(StopState.PASSED, StopState.NEXT, StopState.LATER, StopState.LATER), at(65))
        assertEquals(1, CompanionPlanModel.current(at(65)))
        // Après le dernier arrêt + 5 min : plus de prise prévue.
        assertEquals(List(4) { StopState.PASSED }, at(155))
        assertNull(CompanionPlanModel.current(at(155)))
    }

    @Test
    fun `a pause freezes the session time, so no stop passes during it`() {
        val running = details().session
        val paused = running.copy(status = SessionStatus.PAUSED, pausedAt = 50 * min)
        val stops = CompanionPlanModel.stops(details())
        assertEquals(StopState.NEXT, CompanionPlanModel.states(paused, stops, 200 * min)[0])
        assertEquals(10 * min, CompanionPlanModel.untilMs(paused, stops[0], 200 * min))
    }

    @Test
    fun `BUG-206 - the total is the sum of the lines as shown, one decimal when not whole`() {
        // Capture de la QA : 1 gel (25 g) + 125 mL de boisson à 60 g/L = 32,5 g par arrêt, 4 arrêts.
        val stops = (1..4).map { stop(it.toLong(), carbs = 32.5, drink = 125.0) }
        assertEquals(32.5, CompanionPlanModel.shownCarbs(32.5), 1e-9)
        assertEquals(130.0 to 500.0, CompanionPlanModel.totals(stops))
        // « 32,5 g » élargit la colonne des glucides : la carte empile ses lignes ; des glucides entiers, non.
        assertTrue(CompanionPlanModel.hasDecimalCarbs(stops))
        assertFalse(CompanionPlanModel.hasDecimalCarbs(List(2) { stop(it.toLong(), carbs = 45.0, drink = 0.0) }))
        // BUG-210 : une boisson tendue empile aussi les lignes ; sans boisson (ou moins de 0,5 mL affiché), non.
        assertTrue(CompanionPlanModel.hasDrink(List(2) { stop(it.toLong(), carbs = 55.0, drink = 250.0) }))
        assertFalse(CompanionPlanModel.hasDrink(List(2) { stop(it.toLong(), carbs = 45.0, drink = 0.0) }))
        assertFalse(CompanionPlanModel.hasDrink(List(2) { stop(it.toLong(), carbs = 45.0, drink = 0.4) }))

        // Valeurs dont l'arrondi de la somme exacte différerait des lignes : 3 × 10,04 g s'affichent 10 g chacun, et
        // le total 30 g (et non 30,1 g) ; la boisson suit la même règle en mL entiers.
        val odd = (1..3).map { stop(it.toLong(), carbs = 10.04, drink = 100.4) }
        val shown = odd.sumOf { CompanionPlanModel.shownCarbs(it.carbsG) }
        assertEquals(30.0, shown, 1e-9)
        assertEquals(shown to 300.0, CompanionPlanModel.totals(odd))
        assertEquals(36.0, CompanionPlanModel.shownCarbs(35.96), 1e-9)
        assertEquals(32.5, CompanionPlanModel.shownCarbs(32.46), 1e-9)
    }

    @Test
    fun `BUG-207 - a passed stop is drawn as passed, never skipped, and nothing is counted as done`() {
        val details = details()
        val stops = CompanionPlanModel.stops(details)
        val states = CompanionPlanModel.states(details.session, stops, 92 * min)
        val timeline = WavyTimelineModel.silent(details.session, stops, states, 92 * min)

        assertEquals(
            listOf(PearlKind.PASSED, PearlKind.CURRENT, PearlKind.UPCOMING, PearlKind.UPCOMING),
            timeline.pearls.map { it.kind }
        )
        assertTrue(timeline.pearls.none { it.kind == PearlKind.SKIPPED || it.kind == PearlKind.DONE })
        assertEquals(0, timeline.done)
        assertEquals(StopState.NOW, states[1])
    }

    private fun stop(id: Long, carbs: Double, drink: Double) = CompanionStop(
        intakeId = id,
        offsetSec = id.toInt() * 1800,
        drinkMl = drink,
        gels = 1.0,
        others = emptyList(),
        carbsG = carbs,
        sodiumMg = 0.0,
        label = "Prise $id"
    )
}

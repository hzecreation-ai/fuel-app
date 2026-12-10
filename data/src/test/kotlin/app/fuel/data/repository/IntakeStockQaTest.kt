package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakePortion
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA ticket 049 (CA4) : cas du décompte non couverts par les tests du développeur — Pris / Annuler / Pris, actions
 * concurrentes (téléphone + montre + notification), séance terminée puis corrigée en historique, prise de 2 unités
 * sur un stock de 1, stock corrigé à la main pendant qu'une prise est « Pris ».
 */
@RunWith(RobolectricTestRunner::class)
class IntakeStockQaTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { NOW })
        products = ProductRepository(db.productDao(), clock = { NOW })
    }

    @After
    fun tearDown() = db.close()

    private fun product(stock: Double?, type: ProductType = ProductType.GEL): Long = runBlocking {
        products.add(ProductEntity(name = "P$stock$type", type = type, carbsG = 25.0, stock = stock))
    }

    private fun stockOf(id: Long): Double? = runBlocking { products.get(id)!!.stock }

    private fun portions(intakeId: Long): List<IntakePortion> =
        runBlocking { Stock.decode(db.sessionDao().getIntake(intakeId)!!.portionsJson) }

    private fun session(status: SessionStatus, vararg parts: List<Pair<Long, Double>>): Pair<Long, List<Long>> =
        runBlocking {
            val id = sessions.create(
                TestData.session().copy(status = status, startedAt = NOW),
                intakes = parts.mapIndexed { i, p ->
                    PlannedIntake(
                        null,
                        TestData.intake(offsetSec = 1200 * (i + 1), carbsG = 25.0)
                            .copy(portionsJson = Stock.encode(Stock.portionsOf(p)))
                    )
                }
            )
            id to sessions.getDetails(id)!!.orderedIntakes().map { it.id }
        }

    private fun set(intakeId: Long, status: IntakeStatus) = runBlocking {
        sessions.setIntakeStatus(intakeId, status, actedAt = if (status == IntakeStatus.TAKEN) NOW else null)
    }

    @Test
    fun `taken then undo then taken again counts once each time`() {
        val gel = product(stock = 10.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))

        set(intakes[0], IntakeStatus.TAKEN)
        assertEquals(9.0, stockOf(gel)!!, 0.0)
        set(intakes[0], IntakeStatus.FIRED) // « Annuler » d'une prise notifiée
        assertEquals(10.0, stockOf(gel)!!, 0.0)
        assertEquals(listOf(IntakePortion(gel, 1.0, deducted = null)), portions(intakes[0]))
        set(intakes[0], IntakeStatus.TAKEN)
        assertEquals(9.0, stockOf(gel)!!, 0.0)
        set(intakes[0], IntakeStatus.PENDING)
        set(intakes[0], IntakeStatus.TAKEN)
        set(intakes[0], IntakeStatus.TAKEN)
        assertEquals(9.0, stockOf(gel)!!, 0.0)
        assertEquals(listOf(IntakePortion(gel, 1.0, deducted = 1.0)), portions(intakes[0]))
    }

    @Test
    fun `phone, watch and notification acting at the same time count the intake once`() {
        val gel = product(stock = 50.0)
        val bar = product(stock = 50.0, type = ProductType.BAR)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0, bar to 0.5), listOf(gel to 2.0))

        repeat(5) {
            runBlocking(Dispatchers.Default) {
                (1..12).map { n ->
                    async {
                        sessions.setIntakeStatus(intakes[n % 2], IntakeStatus.TAKEN, NOW)
                    }
                }.awaitAll()
            }
            assertEquals(47.0, stockOf(gel)!!, 0.0)
            assertEquals(49.5, stockOf(bar)!!, 0.0)
            // Annulations concurrentes : chaque prise ne rend qu'une fois.
            runBlocking(Dispatchers.Default) {
                (1..12).map { n -> async { sessions.setIntakeStatus(intakes[n % 2], IntakeStatus.PENDING, null) } }
                    .awaitAll()
            }
            assertEquals(50.0, stockOf(gel)!!, 0.0)
            assertEquals(50.0, stockOf(bar)!!, 0.0)
        }
    }

    @Test
    fun `taken and skipped racing leave a stock that matches the final status`() {
        val gel = product(stock = 20.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))

        repeat(20) {
            runBlocking(Dispatchers.Default) {
                (1..10).map { n ->
                    async {
                        sessions.setIntakeStatus(
                            intakes[0],
                            if (n % 2 == 0) IntakeStatus.TAKEN else IntakeStatus.SKIPPED,
                            NOW
                        )
                    }
                }.awaitAll()
            }
            val final = runBlocking { db.sessionDao().getIntake(intakes[0])!!.status }
            val expected = if (final == IntakeStatus.TAKEN) 19.0 else 20.0
            assertEquals("statut final $final", expected, stockOf(gel)!!, 0.0)
        }
    }

    @Test
    fun `a session ended then corrected in the history keeps the stock exact`() {
        val gel = product(stock = 10.0)
        val (sessionId, intakes) = session(
            SessionStatus.RUNNING,
            listOf(gel to 1.0),
            listOf(gel to 1.0),
            listOf(gel to 1.0)
        )
        set(intakes[0], IntakeStatus.TAKEN)
        set(intakes[1], IntakeStatus.SKIPPED)
        // Fin de séance : la 3e passe MISSED, sans toucher au stock.
        runBlocking {
            sessions.updateStatus(sessionId, SessionStatus.DONE)
            sessions.markMissed(sessionId)
        }
        assertEquals(9.0, stockOf(gel)!!, 0.0)

        runBlocking {
            // « Non prise » sur la prise faite pendant la séance : rendue.
            sessions.correctIntake(sessionId, intakes[0], taken = false)
            assertEquals(10.0, stockOf(gel)!!, 0.0)
            // MISSED → Pris.
            sessions.correctIntake(sessionId, intakes[2], taken = true)
            assertEquals(9.0, stockOf(gel)!!, 0.0)
            // Correction répétée : ignorée.
            sessions.correctIntake(sessionId, intakes[2], taken = true)
            assertEquals(9.0, stockOf(gel)!!, 0.0)
            // « Tout marquer pris » : seulement les deux restantes.
            assertEquals(2, sessions.markAllTaken(sessionId))
            assertEquals(7.0, stockOf(gel)!!, 0.0)
        }
        // Tout repasser en « non prise » : chaque prise rend exactement ce qu'elle a retiré, stock de départ.
        runBlocking { intakes.forEach { sessions.correctIntake(sessionId, it, taken = false) } }
        assertEquals(10.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a stock of 1 and an intake of 2 units goes to 0 and gives back 1`() {
        val gel = product(stock = 1.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 2.0), listOf(gel to 1.0))

        set(intakes[0], IntakeStatus.TAKEN)
        assertEquals(0.0, stockOf(gel)!!, 0.0)
        assertEquals(listOf(IntakePortion(gel, 2.0, deducted = 1.0)), portions(intakes[0]))
        // Une autre prise sur un stock épuisé : rien n'est retiré, rien ne sera rendu.
        set(intakes[1], IntakeStatus.TAKEN)
        assertEquals(0.0, stockOf(gel)!!, 0.0)
        assertEquals(listOf(IntakePortion(gel, 1.0, deducted = 0.0)), portions(intakes[1]))
        set(intakes[1], IntakeStatus.SKIPPED)
        assertEquals(0.0, stockOf(gel)!!, 0.0)

        set(intakes[0], IntakeStatus.PENDING)
        assertEquals(1.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a purchase added while an intake is taken is kept when the intake is undone`() {
        val gel = product(stock = 3.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))

        set(intakes[0], IntakeStatus.TAKEN)
        runBlocking { products.setStock(gel, 12.0) } // achat de 10 saisi à la main
        set(intakes[0], IntakeStatus.SKIPPED)
        assertEquals(13.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a stock no longer tracked is not given back nor tracked again by an undo`() {
        val gel = product(stock = 3.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))

        set(intakes[0], IntakeStatus.TAKEN)
        runBlocking { products.setStock(gel, null) }
        set(intakes[0], IntakeStatus.PENDING)
        assertNull(stockOf(gel))
        assertEquals(listOf(IntakePortion(gel, 1.0, deducted = null)), portions(intakes[0]))
    }

    @Test
    fun `thirds of a unit taken and undone come back to the exact stock`() {
        // Décision du porteur (30/11) : une boisson n'a plus de stock ; les fractions d'unité restent possibles (« Autre »).
        val bottle = product(stock = 3.0, type = ProductType.OTHER)
        val third = 1.0 / 3.0
        val (_, intakes) = session(
            SessionStatus.RUNNING,
            listOf(bottle to third),
            listOf(bottle to third),
            listOf(bottle to third)
        )
        intakes.forEach { set(it, IntakeStatus.TAKEN) }
        assertEquals(2.0, stockOf(bottle)!!, 0.0)
        intakes.forEach { set(it, IntakeStatus.SKIPPED) }
        assertEquals(3.0, stockOf(bottle)!!, 0.0)
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}

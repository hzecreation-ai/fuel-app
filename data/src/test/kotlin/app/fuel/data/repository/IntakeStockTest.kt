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
import app.fuel.data.model.StockChange
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 049, CA4 : décompte du stock lié aux changements de statut des prises (séance en cours, notification ou
 * montre, fiche de l'historique), dans la transaction du changement de statut ; idempotent, plancher à 0.
 */
@RunWith(RobolectricTestRunner::class)
class IntakeStockTest {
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

    private suspend fun product(name: String, stock: Double?, type: ProductType = ProductType.GEL): Long =
        products.add(ProductEntity(name = name, type = type, carbsG = 25.0, stock = stock))

    private suspend fun stockOf(id: Long): Double? = products.get(id)!!.stock

    /** Séance [status] avec une prise par liste de parts ; retourne les identifiants des prises. */
    private suspend fun session(
        status: SessionStatus,
        vararg portions: List<Pair<Long, Double>>
    ): Pair<Long, List<Long>> {
        val id = sessions.create(
            TestData.session().copy(status = status, startedAt = NOW),
            intakes = portions.mapIndexed { i, parts ->
                PlannedIntake(
                    null,
                    TestData.intake(offsetSec = 1200 * (i + 1), carbsG = 25.0)
                        .copy(portionsJson = Stock.encode(Stock.portionsOf(parts)))
                )
            }
        )
        return id to sessions.getDetails(id)!!.orderedIntakes().map { it.id }
    }

    @Test
    fun `taken removes the quantity, repeating it does not count twice`() = runTest {
        val gel = product("Gel", stock = 10.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 2.0))

        assertTrue(sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN))
        assertEquals(8.0, stockOf(gel)!!, 0.0)
        // Même action répétée (notification + montre, double appui) : ignorée.
        assertFalse(sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN))
        assertEquals(8.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `undo or skipped after taken gives the stock back, once`() = runTest {
        val gel = product("Gel", stock = 10.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0), listOf(gel to 1.0))

        sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN)
        // « Annuler » : la prise redevient en attente.
        sessions.setIntakeStatus(intakes[0], IntakeStatus.PENDING, actedAt = null)
        assertEquals(10.0, stockOf(gel)!!, 0.0)
        sessions.setIntakeStatus(intakes[0], IntakeStatus.PENDING, actedAt = null)
        assertEquals(10.0, stockOf(gel)!!, 0.0)

        sessions.setIntakeStatus(intakes[1], IntakeStatus.TAKEN)
        sessions.setIntakeStatus(intakes[1], IntakeStatus.SKIPPED)
        assertEquals(10.0, stockOf(gel)!!, 0.0)
        // Sauté puis Pris puis de nouveau Pris : un seul décompte.
        sessions.setIntakeStatus(intakes[1], IntakeStatus.TAKEN)
        sessions.setIntakeStatus(intakes[1], IntakeStatus.TAKEN)
        assertEquals(9.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a mixed intake counts each product`() = runTest {
        val gel = product("Gel", stock = 6.0)
        val bar = product("Barre", stock = 4.0)
        val tablet = product("Pastille", stock = 20.0, type = ProductType.SALT_TABLET)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0, bar to 0.5, tablet to 2.0))

        sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN)

        assertEquals(5.0, stockOf(gel)!!, 0.0)
        assertEquals(3.5, stockOf(bar)!!, 0.0)
        assertEquals(18.0, stockOf(tablet)!!, 0.0)
        sessions.setIntakeStatus(intakes[0], IntakeStatus.SKIPPED)
        assertEquals(listOf(6.0, 4.0, 20.0), listOf(stockOf(gel), stockOf(bar), stockOf(tablet)))
    }

    @Test
    fun `stock never goes below 0 and undo gives back only what was removed`() = runTest {
        val gel = product("Gel", stock = 1.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 3.0))

        sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN)
        assertEquals(0.0, stockOf(gel)!!, 0.0)
        val portion = Stock.decode(db.sessionDao().getIntake(intakes[0])!!.portionsJson).single()
        assertEquals(IntakePortion(gel, 3.0, deducted = 1.0), portion)

        sessions.setIntakeStatus(intakes[0], IntakeStatus.PENDING, actedAt = null)
        assertEquals(1.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a product without stock is not counted, even if a stock is set before the undo`() = runTest {
        val gel = product("Gel", stock = null)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))

        sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN)
        assertNull(stockOf(gel))
        products.setStock(gel, 5.0)
        sessions.setIntakeStatus(intakes[0], IntakeStatus.SKIPPED)
        assertEquals(5.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a generic product and an intake without portions are never counted`() = runTest {
        val generic = db.productDao().getAll().first { it.isBuiltIn }
        val (sessionId, intakes) = session(SessionStatus.RUNNING, listOf(generic.id to 1.0))
        // Prise « Pris » sans élément ni portions, écrite par le DAO (ticket 089 : `addManualIntake` supprimé).
        val manual = db.sessionDao().insertIntakes(
            listOf(
                TestData.intake(offsetSec = 60, carbsG = 30.0, status = IntakeStatus.TAKEN).copy(sessionId = sessionId)
            )
        ).single()

        sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN)
        sessions.setIntakeStatus(manual, IntakeStatus.SKIPPED)

        assertNull(db.productDao().getById(generic.id)!!.stock)
    }

    @Test
    fun `history corrections and mark all taken count the stock, in both directions`() = runTest {
        val gel = product("Gel", stock = 10.0)
        val (sessionId, intakes) = session(
            SessionStatus.DONE,
            listOf(gel to 1.0),
            listOf(gel to 1.0),
            listOf(gel to 2.0)
        )
        sessions.markMissed(sessionId)

        assertTrue(sessions.correctIntake(sessionId, intakes[0], taken = true))
        assertEquals(9.0, stockOf(gel)!!, 0.0)
        assertTrue(sessions.correctIntake(sessionId, intakes[0], taken = false))
        assertEquals(10.0, stockOf(gel)!!, 0.0)

        sessions.correctIntake(sessionId, intakes[1], taken = true)
        // « Tout marquer pris » : seules les prises pas encore prises sont décomptées.
        assertEquals(2, sessions.markAllTaken(sessionId))
        assertEquals(6.0, stockOf(gel)!!, 0.0)
        assertEquals(0, sessions.markAllTaken(sessionId))
        assertEquals(6.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a correction refused during the session does not touch the stock`() = runTest {
        val gel = product("Gel", stock = 10.0)
        val (sessionId, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))

        assertFalse(sessions.correctIntake(sessionId, intakes[0], taken = true))
        assertEquals(0, sessions.markAllTaken(sessionId))
        assertEquals(10.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a stock corrected by hand is kept by the editor update and only written by setStock`() = runTest {
        val gel = product("Gel", stock = 10.0)
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))
        val opened = products.get(gel)!!
        sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN)

        // L'éditeur ouvert avant la prise enregistre un autre champ : le décompte n'est pas écrasé.
        assertTrue(products.update(opened.copy(name = "Gel citron", stockAlertThreshold = 3.0)))
        assertEquals(9.0, stockOf(gel)!!, 0.0)
        assertEquals(3.0, products.get(gel)!!.stockAlertThreshold!!, 0.0)

        assertTrue(products.setStock(gel, 24.0))
        assertEquals(24.0, stockOf(gel)!!, 0.0)
    }

    @Test
    fun `a drink never has a stock and is never counted, even in a mixed intake (owner decision)`() = runTest {
        val gel = product("Gel", stock = 10.0)
        val drink = product("Boisson", stock = 4.0, type = ProductType.DRINK)
        // Créée sans stock, et le stock ne s'écrit pas à la main.
        assertNull(stockOf(drink))
        assertFalse(products.setStock(drink, 4.0))
        // Même une ligne qui en aurait un (ancienne donnée) n'est pas décomptée.
        db.openHelper.writableDatabase.execSQL("UPDATE product SET stock = 4.0 WHERE id = $drink")
        val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0, drink to 0.5))

        sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN)
        assertEquals(9.0, stockOf(gel)!!, 0.0)
        assertEquals(4.0, stockOf(drink)!!, 0.0)
        sessions.setIntakeStatus(intakes[0], IntakeStatus.SKIPPED)
        assertEquals(10.0, stockOf(gel)!!, 0.0)
        assertEquals(4.0, stockOf(drink)!!, 0.0)
    }

    @Test
    fun `the editor adds the buttons variation to the stock in database, in the same transaction (BUG-078)`() =
        runTest {
            val gel = product("Gel", stock = 5.0)
            val (_, intakes) = session(SessionStatus.RUNNING, listOf(gel to 1.0))
            val opened = products.get(gel)!!
            sessions.setIntakeStatus(intakes[0], IntakeStatus.TAKEN) // 4 en base

            assertTrue(products.update(opened.copy(name = "Gel citron"), StockChange.Add(10.0)))
            assertEquals(14.0, stockOf(gel)!!, 0.0)
            assertEquals("Gel citron", products.get(gel)!!.name)
            // Variation bornée à 0..10 000 ; une valeur tapée est écrite telle quelle.
            products.update(opened, StockChange.Add(-100.0))
            assertEquals(0.0, stockOf(gel)!!, 0.0)
            products.update(opened, StockChange.Add(20_000.0))
            assertEquals(Stock.MAX, stockOf(gel)!!, 0.0)
            products.update(opened, StockChange.Set(7.0))
            assertEquals(7.0, stockOf(gel)!!, 0.0)
            products.update(opened, StockChange.None)
            assertEquals(7.0, stockOf(gel)!!, 0.0)
            // Produit non modifiable (générique) : rien n'est écrit, ni produit ni stock.
            val generic = db.productDao().getAll().first { it.isBuiltIn }
            assertFalse(products.update(generic, StockChange.Add(3.0)))
            assertNull(db.productDao().getById(generic.id)!!.stock)
        }

    @Test
    fun `a product changed into a drink loses its stock and threshold`() = runTest {
        val id = products.add(
            ProductEntity(name = "Iso", type = ProductType.OTHER, carbsG = 30.0, stock = 6.0, stockAlertThreshold = 2.0)
        )
        assertTrue(products.update(products.get(id)!!.copy(type = ProductType.DRINK, volumeMl = 500.0)))
        val drink = products.get(id)!!
        assertNull(drink.stock)
        assertNull(drink.stockAlertThreshold)
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}

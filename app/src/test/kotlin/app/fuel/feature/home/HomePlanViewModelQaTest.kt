package app.fuel.feature.home

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * QA ticket 031, CA1 : `HomeViewModel.planned` sur une base Room en mémoire (plan relu de la base : regroupement,
 * produit supprimé, plan vidé, séance passée, aucune séance).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomePlanViewModelQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    // 29/11/2026 15:00 à Paris.
    private val now = Instant.parse("2026-11-29T14:00:00Z")
    private val clock = Clock.fixed(now, ZoneId.of("Europe/Paris"))
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val scope = CoroutineScope(Dispatchers.Default)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(500) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition jamais remplie : $what")
    }

    private fun session(startAt: Instant) = SessionEntity(
        sport = Sport.CYCLING,
        plannedStartAt = startAt.toEpochMilli(),
        durationMin = 120,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = SessionStatus.PLANNED,
        origin = SessionOrigin.MANUAL,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 60.0,
        targetCarbsTotalG = 120.0,
        targetWaterMlph = 500.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private fun home(): HomeViewModel {
        val vm = HomeViewModel(sessions, PlanTemplateRepository(db.planTemplateDao()), clock)
        scope.launch { vm.planned.collect {} }
        return vm
    }

    private fun product(name: String, type: ProductType, volumeMl: Double? = null, icon: ProductIcon? = null) =
        runBlocking {
            val id = products.add(
                ProductEntity(name = name, type = type, carbsG = 30.0, volumeMl = volumeMl, icon = icon)
            )
            products.get(id)!!
        }

    private fun planned(product: ProductEntity, quantity: Double) =
        PlannedItem(product.id, ProductSnapshot.of(product), quantity)

    @Test
    fun `the same product saved on several lines is shown once with the summed quantity`() {
        val gel = product("Gel cola", ProductType.GEL, icon = ProductIcon.FLASK)
        val drink = product("Iso 500", ProductType.DRINK, volumeMl = 500.0)
        val id = runBlocking {
            sessions.create(
                session(now.plusSeconds(86_400)),
                items = listOf(planned(gel, 2.0), planned(drink, 1.0), planned(gel, 1.0), planned(drink, 0.5))
            )
        }
        val vm = home()
        waitFor("plan chargé") { vm.planned.value.singleOrNull()?.plan?.isNotEmpty() == true }

        val card = vm.planned.value.single()
        assertEquals(id, card.session.id)
        assertTrue(card.hasPlan)
        assertEquals(listOf("Gel cola", "Iso 500"), card.plan.map { it.snapshot.name })
        assertEquals(PlanQuantity.Units(3.0), card.plan[0].badge)
        assertEquals(ProductIcon.FLASK, card.plan[0].snapshot.displayIcon)
        assertEquals(PlanQuantity.Millilitres(750), card.plan[1].badge)
    }

    @Test
    fun `a product deleted after the plan keeps its icon on the card`() {
        val gel = product("Gel fraise", ProductType.GEL, icon = ProductIcon.CANDY)
        runBlocking {
            sessions.create(session(now.plusSeconds(3_600)), items = listOf(planned(gel, 2.0)))
            products.delete(gel.id)
        }
        val vm = home()
        waitFor("plan chargé") { vm.planned.value.singleOrNull()?.plan?.isNotEmpty() == true }

        val item = vm.planned.value.single().plan.single()
        assertEquals("Gel fraise", item.snapshot.name)
        assertEquals(ProductIcon.CANDY, item.snapshot.displayIcon)
        assertEquals(PlanQuantity.Units(2.0), item.badge)
    }

    @Test
    fun `an emptied plan goes back to no plan, and a new plan refreshes the icons`() {
        val gel = product("Gel", ProductType.GEL)
        val tablet = product("Sel", ProductType.SALT_TABLET)
        val id = runBlocking { sessions.create(session(now.plusSeconds(7_200)), items = listOf(planned(gel, 1.0))) }
        val vm = home()
        waitFor("plan chargé") { vm.planned.value.singleOrNull()?.hasPlan == true }

        runBlocking { sessions.replacePlan(id, emptyList(), emptyList()) }
        waitFor("plan vidé") { vm.planned.value.singleOrNull()?.hasPlan == false }
        assertTrue(vm.planned.value.single().plan.isEmpty())

        runBlocking { sessions.replacePlan(id, listOf(planned(tablet, 2.0)), emptyList()) }
        waitFor("nouveau plan") { vm.planned.value.singleOrNull()?.plan?.map { it.snapshot.name } == listOf("Sel") }
    }

    @Test
    fun `a session earlier today is still listed with its plan, yesterday's is not`() {
        val gel = product("Gel", ProductType.GEL)
        runBlocking {
            // 08:00 aujourd'hui (passée), hier 18:00.
            sessions.create(session(Instant.parse("2026-11-29T07:00:00Z")), items = listOf(planned(gel, 2.0)))
            sessions.create(session(Instant.parse("2026-11-28T17:00:00Z")), items = listOf(planned(gel, 1.0)))
        }
        val vm = home()
        waitFor("séance du jour") { vm.planned.value.singleOrNull()?.plan?.isNotEmpty() == true }

        val card = vm.planned.value.single()
        assertEquals(Instant.parse("2026-11-29T07:00:00Z").toEpochMilli(), card.session.plannedStartAt)
        assertEquals(PlanQuantity.Units(2.0), card.plan.single().badge)
    }

    @Test
    fun `without any planned session the list is empty`() {
        runBlocking {
            sessions.create(session(now.plusSeconds(3_600)).copy(status = SessionStatus.DONE))
        }
        val vm = home()
        // Laisse le flux s'établir.
        repeat(20) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        assertTrue(vm.planned.value.isEmpty())
        assertFalse(vm.planned.value.any { it.hasPlan })
    }
}

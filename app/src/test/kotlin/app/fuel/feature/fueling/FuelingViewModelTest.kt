package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateItemEntity
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.ProposalIssue
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Composer le ravito sur une vraie séance enregistrée (base Room en mémoire) — ticket 013. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var templates: PlanTemplateRepository
    private val profiles = inMemoryProfileRepository()
    private var sessionId = 0L

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        templates = PlanTemplateRepository(db.planTemplateDao())
        // Vélo 2 h, RPE 5 : cibles glucides, eau et sodium calculées par le moteur.
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        sessionId = runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
    }

    @After
    fun tearDown() = db.close()

    private fun <T : Any> await(block: () -> T?): T = runBlocking {
        withTimeout(5_000) {
            var value = block()
            while (value == null) {
                delay(10)
                value = block()
            }
            value
        }
    }

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        FuelingViewModel(sessionId, sessions, products, profiles, templates, savedState)

    private fun ready(vm: FuelingViewModel): FuelingUiState =
        await { vm.state.value.takeIf { !it.loading && it.evaluation != null && it.library.isNotEmpty() } }

    private fun product(key: String): ProductEntity =
        runBlocking { products.products.first() }.first { it.builtInKey == key }

    private fun ownGel(): ProductEntity = runBlocking {
        val id = products.add(
            ProductEntity(name = "Gel perso", type = ProductType.GEL, carbsG = 25.0, sodiumMg = 100.0)
        )
        products.get(id)!!
    }

    @Test
    fun `a product changed after the plan was saved updates the plan of a planned session (BUG-031)`() {
        val gel = ownGel()
        runBlocking { sessions.replacePlan(sessionId, listOf(PlannedItem(gel, 2.0)), emptyList()) }
        val vm = viewModel()
        ready(vm)
        assertFalse(vm.state.value.savedPlanOutdated)

        runBlocking { products.update(gel.copy(sodiumMg = 300.0)) }
        await { vm.state.value.lines.singleOrNull()?.takeIf { it.snapshot.sodiumMg == 300.0 } }
        assertTrue(vm.state.value.savedPlanOutdated)
        assertTrue(vm.state.value.hasUnsavedChanges)
        // Jauge sodium recalculée : 2 × 300 mg.
        assertEquals(600.0, vm.state.value.evaluation!!.gauge(Nutrient.SODIUM)!!.plannedTotal, 1e-9)

        // « Mettre à jour le plan avec les nouvelles valeurs ».
        vm.savePlan()
        await { vm.state.value.takeIf { !it.saving && !it.savedPlanOutdated } }
        val item = runBlocking { sessions.details(sessionId).first() }!!.items.single()
        assertEquals(300.0, ProductSnapshot.fromJson(item.productSnapshotJson).sodiumMg!!, 0.0)
    }

    @Test
    fun `a finished session keeps the product values it was planned with (BUG-031)`() {
        val gel = ownGel()
        runBlocking {
            sessions.replacePlan(sessionId, listOf(PlannedItem(gel, 2.0)), emptyList())
            sessions.updateStatus(sessionId, SessionStatus.DONE)
            products.update(gel.copy(sodiumMg = 300.0))
        }
        val vm = viewModel()
        val state = await { vm.state.value.takeIf { !it.loading && it.library.any { p -> p.sodiumMg == 300.0 } } }
        assertEquals(100.0, state.lines.single().snapshot.sodiumMg!!, 0.0)
        assertFalse(state.savedPlanOutdated)
        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun `targets come from the saved session, with three gauges`() {
        val state = ready(viewModel())
        val targets = state.targets!!
        assertEquals(2.0, targets.durationHours, 1e-9)
        assertNotNull(targets.hydration)
        val evaluation = state.evaluation!!
        assertEquals(listOf(Nutrient.CARBS, Nutrient.WATER, Nutrient.SODIUM), evaluation.gauges.map { it.nutrient })
        assertTrue(evaluation.gauges.all { it.status == GaugeStatus.BELOW })
    }

    @Test
    fun `adding products updates the gauges live`() {
        val vm = viewModel()
        val state = ready(vm)
        val gel = state.library.first { it.type == ProductType.GEL }
        vm.addProduct(gel)
        vm.addProduct(gel)
        assertEquals(50.0, vm.state.value.evaluation!!.gauge(Nutrient.CARBS)!!.plannedTotal, 1e-9)
        val drink = state.library.first { it.type == ProductType.DRINK }
        vm.addProduct(drink)
        assertEquals(250.0, vm.state.value.evaluation!!.gauge(Nutrient.WATER)!!.plannedTotal, 1e-9)
        vm.adjust(PlanItem.keyOf(gel), increase = false)
        assertEquals(25.0 + 15.0, vm.state.value.evaluation!!.gauge(Nutrient.CARBS)!!.plannedTotal, 1e-9)
        assertTrue(vm.state.value.hasUnsavedChanges)
    }

    @Test
    fun `propose uses favorites, or explains why there is none`() {
        val vm = viewModel()
        ready(vm)
        vm.propose()
        // Aucun favori : message seul, pas de raison « vos favoris n'apportent pas de glucides » (revue M7).
        assertTrue(vm.state.value.issues.isEmpty())
        assertEquals(FuelingMessage.NO_FAVORITE, vm.state.value.message)

        runBlocking {
            products.setFavorite(product(app.fuel.data.db.BuiltInProducts.KEY_GEL_25G).id, true)
            products.setFavorite(product(app.fuel.data.db.BuiltInProducts.KEY_DRINK_500ML_60GPL).id, true)
        }
        await { vm.state.value.takeIf { s -> s.library.count { it.isFavorite } == 2 } }
        vm.propose()
        val state = vm.state.value
        assertTrue(state.lines.isNotEmpty())
        assertTrue(state.lines.all { it.productId != null })
        // Gloutonne, par unités entières : hors de ± 10 %, la raison est donnée (RAV-2 CA2).
        val carbs = state.evaluation!!.gauge(Nutrient.CARBS)!!
        assertTrue(carbs.plannedTotal > 0.0)
        if (carbs.status != GaugeStatus.IN_RANGE) assertTrue(ProposalIssue.CARB_TARGET_NOT_REACHED in state.issues)
    }

    @Test
    fun `homemade gel recipe follows the profile ratio immediately (PRO-2 CA2)`() {
        val vm = viewModel()
        ready(vm)
        val first = await { vm.state.value.gel }
        assertEquals(0.8, vm.state.value.gelRatio, 0.0)
        runBlocking { profiles.update { it.copy(gelRatioFructose = 0.5) } }
        val second = await { vm.state.value.gel?.takeIf { vm.state.value.gelRatio == 0.5 } }
        assertNotEquals(first.recipe.fructosePowderGrams, second.recipe.fructosePowderGrams)
        // 4 gels de 25 g à 1:0,5 : 100 g dont 1/3 de fructose.
        assertEquals(100.0 / 3.0, second.recipe.totalCarbsGrams / 3.0, 1e-6)

        vm.editGel { it.copy(countText = "abc") }
        assertNull(vm.state.value.gel)
        assertTrue(vm.state.value.gelFormatError)
        vm.editGel { it.copy(countText = "0") }
        assertTrue(vm.state.value.gelErrors.isNotEmpty())
    }

    @Test
    fun `saving the plan stores homemade gels without product and reloads it`() {
        val vm = viewModel()
        val state = ready(vm)
        vm.addProduct(state.library.first { it.type == ProductType.BAR })
        await { vm.state.value.gel }
        vm.addHomemadeGels("Gel maison 25 g")
        vm.editGel { it.copy(carbsPerGelText = "30", countText = "2") }
        vm.addHomemadeGels("Gel maison 30 g")
        assertEquals(listOf("p", "h1", "h2"), vm.state.value.lines.map { if (it.key.startsWith("p")) "p" else it.key })
        assertTrue(vm.state.value.planErrors.isEmpty())

        vm.savePlan()
        await { vm.state.value.message?.takeIf { it == FuelingMessage.PLAN_SAVED } }
        assertFalse(vm.state.value.hasUnsavedChanges)

        val items = runBlocking { sessions.details(sessionId).first() }!!.items
        assertEquals(3, items.size)
        val homemade = items.filter { it.productId == null }.map { ProductSnapshot.fromJson(it.productSnapshotJson) }
        assertEquals(setOf("Gel maison 25 g", "Gel maison 30 g"), homemade.map { it.name }.toSet())

        // Rechargement : le plan enregistré revient, sans modification en attente.
        val reloaded = ready(viewModel())
        assertEquals(3, reloaded.lines.size)
        assertEquals(1.0 * 40 + 4 * 25.0 + 2 * 30.0, reloaded.evaluation!!.totals.carbsGrams, 1e-6)
        assertFalse(reloaded.hasUnsavedChanges)
    }

    @Test
    fun `a template saves library products and can be applied again (RAV-2 CA3)`() {
        val vm = viewModel()
        val state = ready(vm)
        val gel = state.library.first { it.type == ProductType.GEL }
        repeat(3) { vm.addProduct(gel) }
        await { vm.state.value.gel }
        vm.addHomemadeGels("Gel maison 25 g")
        vm.saveTemplate("Sortie longue 2 h")
        val template = await { vm.state.value.templates.firstOrNull() }
        assertEquals("Sortie longue 2 h", template.template.name)
        assertEquals(listOf(gel.id to 3.0), template.items.map { it.productId to it.quantity })

        vm.remove(PlanItem.keyOf(gel))
        vm.applyTemplate(template)
        assertEquals(listOf(PlanItem.keyOf(gel) to 3.0), vm.state.value.lines.map { it.key to it.quantity })
    }

    @Test
    fun `the plan in progress survives process death`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        val state = ready(vm)
        vm.addProduct(state.library.first { it.type == ProductType.GEL })
        vm.editGel { it.copy(countText = "6") }

        val restored = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        val again = ready(viewModel(restored))
        assertEquals(1, again.lines.size)
        assertEquals("6", again.gelForm.countText)
        assertTrue(again.hasUnsavedChanges)
    }

    @Test
    fun `an unknown session is reported`() {
        sessionId = 999
        val vm = viewModel()
        assertTrue(await { vm.state.value.takeIf { !it.loading } }.notFound)
    }

    @Test
    fun `every proposal issue has a distinct French text`() {
        val app = RuntimeEnvironment.getApplication()
        val texts = ProposalIssue.entries.map { it.text(app.resources) }
        // Pas de reste de mise en forme (« %1$s », « %% ») ; « ± 10 % » est voulu.
        val leftover = Regex("%(\\d|%)")
        assertTrue(texts.toString(), texts.all { it.isNotBlank() && !leftover.containsMatchIn(it) })
        assertEquals(texts.size, texts.toSet().size)
        assertTrue(app.getString(R.string.proposal_issue_no_carb_favorite).contains("favori"))
        // M7 : le plafond vient du paramètre, pas d'un 120 écrit en dur.
        val custom = EngineParameters.DEFAULT.copy(
            composition = EngineParameters.DEFAULT.composition.copy(carbsSoftCapGramsPerHour = 110.0)
        )
        assertTrue(ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP.text(app.resources, custom).contains("110 g/h"))
    }

    @Test
    fun `an identical homemade recipe is grouped and its addition announced (I3)`() {
        val vm = viewModel()
        ready(vm)
        await { vm.state.value.gel }
        vm.addHomemadeGels("Gel maison 25 g")
        assertEquals(FuelingMessage.GELS_ADDED, vm.state.value.message)
        assertEquals(4, vm.state.value.messageCount)
        vm.onMessageShown()
        vm.addHomemadeGels("Gel maison 25 g")
        assertEquals(listOf("h1" to 8.0), vm.state.value.lines.map { it.key to it.quantity })
        assertEquals(200.0, vm.state.value.evaluation!!.totals.carbsGrams, 1e-6)
    }

    @Test
    fun `a plan refused by the engine cannot be saved, excesses need a confirmation (I2)`() {
        val vm = viewModel()
        val state = ready(vm)
        val drink = state.library.first { it.type == ProductType.DRINK }
        vm.addProduct(drink)
        assertTrue(vm.state.value.canSave)
        assertTrue(vm.state.value.excessWarnings.isEmpty())

        // 2 h : 12 bidons = 6 L, au-dessus du maximum d'eau ⇒ avertissement de dépassement.
        repeat(23) { vm.adjust(PlanItem.keyOf(drink), increase = true) }
        assertTrue(vm.state.value.excessWarnings.any { it.name.startsWith("PLANNED_WATER_ABOVE") })
        assertTrue(vm.state.value.canSave)

        // Quantité hors des garde-fous du moteur : plus d'évaluation, enregistrement impossible.
        vm.applyTemplate(
            PlanTemplateWithItems(
                PlanTemplateEntity(id = 1, name = "x", sport = Sport.CYCLING, durationMin = 120, createdAt = 0),
                listOf(PlanTemplateItemEntity(templateId = 1, productId = drink.id, quantity = 5_000.0))
            )
        )
        assertTrue(vm.state.value.planErrors.isNotEmpty())
        assertFalse(vm.state.value.canSave)
        vm.savePlan()
        assertFalse(vm.state.value.saving)
        assertTrue(runBlocking { sessions.details(sessionId).first() }!!.items.isEmpty())
    }

    @Test
    fun `applying a template reports skipped products and removed homemade gels (M3)`() {
        val vm = viewModel()
        val state = ready(vm)
        await { vm.state.value.gel }
        vm.addHomemadeGels("Gel maison 25 g")
        val gel = state.library.first { it.type == ProductType.GEL }
        vm.applyTemplate(
            PlanTemplateWithItems(
                PlanTemplateEntity(id = 1, name = "x", sport = Sport.CYCLING, durationMin = 120, createdAt = 0),
                listOf(
                    PlanTemplateItemEntity(templateId = 1, productId = gel.id, quantity = 3.0),
                    PlanTemplateItemEntity(templateId = 1, productId = 9_999, quantity = 1.0)
                )
            )
        )
        val after = vm.state.value
        assertEquals(FuelingMessage.TEMPLATE_APPLIED, after.message)
        assertEquals(1, after.messageSkipped)
        assertEquals(1, after.messageCount)
        assertEquals(listOf(PlanItem.keyOf(gel)), after.lines.map { it.key })
    }

    @Test
    fun `a proposal that drops homemade gels says so (M3)`() {
        val vm = viewModel()
        ready(vm)
        await { vm.state.value.gel }
        vm.editGel { it.copy(countText = "1", carbsPerGelText = "5") }
        vm.addHomemadeGels("Gel maison 5 g")
        runBlocking { products.setFavorite(product(app.fuel.data.db.BuiltInProducts.KEY_BAR_40G).id, true) }
        await { vm.state.value.takeIf { s -> s.library.any { it.isFavorite } } }
        vm.onMessageShown()
        vm.propose()
        val state = vm.state.value
        if (state.lines.none { it.productId == null }) {
            assertEquals(FuelingMessage.PROPOSAL_REMOVED_HOMEMADE, state.message)
            assertEquals(1, state.messageCount)
        } else {
            assertNull(state.message)
        }
    }

    @Test
    fun `stored targets win when the recalculation differs or parameters are unreadable (M1)`() {
        val session = runBlocking { sessions.details(sessionId).first() }!!.session
        // Cibles enregistrées différentes du calcul actuel (moteur qui aurait évolué).
        val changed = runBlocking {
            sessions.create(
                session.copy(id = 0, targetCarbsGph = 70.0, targetWaterMlph = 400.0, targetSodiumMgph = 300.0)
            )
        }
        val a = ready(FuelingViewModel(changed, sessions, products, profiles, templates, SavedStateHandle()))
        assertEquals(TargetsSource.SAVED, a.targetsSource)
        assertEquals(140.0, a.evaluation!!.gauge(Nutrient.CARBS)!!.targetTotal, 1e-6)
        assertEquals(800.0, a.evaluation!!.gauge(Nutrient.WATER)!!.targetTotal, 1e-6)
        assertEquals(600.0, a.evaluation!!.gauge(Nutrient.SODIUM)!!.targetTotal, 1e-6)

        // Paramètres illisibles : cibles enregistrées, même si le calcul par défaut les retrouverait.
        val unreadable = runBlocking { sessions.create(session.copy(id = 0, paramsJson = "{not json")) }
        val b = ready(FuelingViewModel(unreadable, sessions, products, profiles, templates, SavedStateHandle()))
        assertEquals(TargetsSource.SAVED, b.targetsSource)
        assertEquals(session.targetCarbsGph * 2, b.evaluation!!.gauge(Nutrient.CARBS)!!.targetTotal, 1e-6)

        assertEquals(TargetsSource.RECALCULATED, ready(viewModel()).targetsSource)
    }

    @Test
    fun `a session created from a template starts with the template plan`() {
        val gel = product(app.fuel.data.db.BuiltInProducts.KEY_GEL_25G)
        val templateId = runBlocking { templates.save("Sortie 2 h", Sport.CYCLING, 120, mapOf(gel.id to 4.0)) }
        val vm = FuelingViewModel(sessionId, sessions, products, profiles, templates, SavedStateHandle(), templateId)
        await { vm.state.value.lines.takeIf { it.isNotEmpty() } }
        assertEquals(listOf(PlanItem.keyOf(gel) to 4.0), vm.state.value.lines.map { it.key to it.quantity })
        assertTrue(vm.state.value.hasUnsavedChanges)
    }

    @Test
    fun `gauge decimals agree with the written status (M5)`() {
        // 89,6 g sur 100 g : « 90 g » se lirait « dans la cible » ⇒ une décimale.
        assertEquals(1, gaugeDecimals(89.6, 100.0, GaugeStatus.BELOW, 0.10))
        assertEquals(0, gaugeDecimals(85.0, 100.0, GaugeStatus.BELOW, 0.10))
        // 110,4 g au-dessus de 110 g : « 110 g » se lirait « dans la cible ».
        assertEquals(1, gaugeDecimals(110.4, 100.0, GaugeStatus.ABOVE, 0.10))
        assertEquals(0, gaugeDecimals(100.4, 100.0, GaugeStatus.IN_RANGE, 0.10))
        assertEquals(2, gaugeDecimals(89.996, 100.0, GaugeStatus.BELOW, 0.10))
    }
}

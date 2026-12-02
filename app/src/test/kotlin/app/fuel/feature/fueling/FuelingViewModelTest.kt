package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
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
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.ownCopiesOfModels
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var templates: PlanTemplateRepository
    private lateinit var ownModels: Map<String, ProductEntity>
    private var sessionId = 0L

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        templates = PlanTemplateRepository(db.planTemplateDao())
        ownModels = runBlocking { products.ownCopiesOfModels() }
        // Vélo 2 h, RPE 5 : cibles glucides, eau et sodium calculées par le moteur.
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        sessionId = runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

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
        viewModels.track(FuelingViewModel(sessionId, sessions, products, templates, savedState))

    private fun ready(vm: FuelingViewModel): FuelingUiState =
        await { vm.state.value.takeIf { !it.loading && it.evaluation != null && it.library.isNotEmpty() } }

    /** Produit de l'utilisateur copié du modèle [key] (ticket 029 : un modèle ne va pas dans un plan). */
    private fun product(key: String): ProductEntity = ownModels.getValue(key)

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
        // BUG-036 : lignes puis jauges sont publiées en deux temps, sur le fil de Room (Main de test non confiné) ;
        // on attend l'état complet, jauges recalculées comprises, pour ne pas lire l'état intermédiaire.
        await {
            vm.state.value.takeIf { s ->
                s.lines.singleOrNull()?.snapshot?.sodiumMg == 300.0 &&
                    s.evaluation?.gauge(Nutrient.SODIUM)?.plannedTotal?.let { kotlin.math.abs(it - 600.0) < 1e-9 } ==
                    true
            }
        }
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

    /**
     * Ticket 029, CA1 : un modèle ne s'ajoute pas au plan et n'est jamais proposé, même marqué favori par une
     * ancienne donnée (écrit directement en base, le dépôt le refuse désormais).
     */
    @Test
    fun `models are never added nor proposed`() {
        db.openHelper.writableDatabase.execSQL("UPDATE product SET isFavorite = 1 WHERE isBuiltIn = 1")
        val vm = viewModel()
        val state = await {
            vm.state.value.takeIf { s ->
                !s.loading && s.evaluation != null &&
                    s.library.any { it.isFavorite }
            }
        }
        val model = state.library.first { it.isBuiltIn && it.type == ProductType.GEL }
        assertTrue(state.ownProducts.none { it.isBuiltIn })
        vm.addProduct(model)
        assertTrue(vm.state.value.lines.isEmpty())

        // Seuls des modèles sont « favoris » : rien à proposer.
        vm.propose()
        assertEquals(FuelingMessage.NO_FAVORITE, vm.state.value.message)
        assertTrue(vm.state.value.lines.isEmpty())

        vm.onMessageShown()
        runBlocking { products.setFavorite(product(app.fuel.data.db.BuiltInProducts.KEY_BAR_40G).id, true) }
        await { vm.state.value.takeIf { s -> s.ownProducts.any { it.isFavorite } } }
        vm.propose()
        assertTrue(vm.state.value.lines.isNotEmpty())
        assertTrue(vm.state.value.lines.none { line -> state.library.any { it.isBuiltIn && it.id == line.productId } })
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
        val gel = state.ownProducts.first { it.type == ProductType.GEL }
        vm.addProduct(gel)
        vm.addProduct(gel)
        assertEquals(50.0, vm.state.value.evaluation!!.gauge(Nutrient.CARBS)!!.plannedTotal, 1e-9)
        val drink = state.ownProducts.first { it.type == ProductType.DRINK }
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
        // Aucun favori : message seul, pas de raison « tes favoris n'apportent pas de glucides » (revue M7).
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

    /**
     * Ticket 050 : la proposition ne dépasse pas le stock du moment ; un produit épuisé est écarté, un produit non
     * suivi est sans limite. Ticket 052 : aucun message « stock insuffisant » (les raisons masquées ou gardées sont
     * vérifiées dans le moteur, `ProposalStockTest`).
     */
    @Test
    fun `propose stays within the stock without any stock message (050, 052)`() {
        val (gel, bar) = runBlocking {
            val gel = products.add(
                ProductEntity(
                    name = "Gel compté",
                    type = ProductType.GEL,
                    carbsG = 40.0,
                    isFavorite = true,
                    stock = 1.0
                )
            )
            val bar = products.add(
                ProductEntity(name = "Barre libre", type = ProductType.BAR, carbsG = 20.0, isFavorite = true)
            )
            products.get(gel)!! to products.get(bar)!!
        }
        val vm = viewModel()
        await { vm.state.value.takeIf { s -> !s.loading && s.library.count { it.isFavorite } == 2 } }
        vm.propose()
        val withBar = vm.state.value
        assertEquals(1.0, withBar.lines.single { it.productId == gel.id }.quantity, 0.0)
        // La barre (stock non suivi) complète les glucides.
        assertTrue(withBar.lines.single { it.productId == bar.id }.quantity > 0.0)

        runBlocking {
            products.setFavorite(bar.id, false)
            products.update(gel, app.fuel.data.model.StockChange.Set(0.0))
        }
        await {
            vm.state.value.takeIf { s -> s.library.count { it.isFavorite } == 1 && s.library.any { it.stock == 0.0 } }
        }
        vm.propose()
        val soldOut = vm.state.value
        assertTrue(soldOut.lines.isEmpty())
        // Aucun texte de stock (ticket 052) : les jauges suffisent.
        val resources = RuntimeEnvironment.getApplication().resources
        soldOut.issues.map { it.text(resources) }.forEach { assertFalse(it, it.contains("stock", ignoreCase = true)) }
    }

    /**
     * Ticket 029, CA6 : un plan enregistré avec un gel de l'ancien outil « gels maison » (élément sans produit, type
     * `HOMEMADE_GEL`) se relit tel quel, sans planter ni modification en attente, et se réenregistre.
     */
    @Test
    fun `a saved plan with a legacy homemade gel is still read and saved again`() {
        val gel = ownGel()
        val legacy = ProductSnapshot(name = "Gel maison 25 g", type = ProductType.HOMEMADE_GEL, carbsG = 25.0)
        runBlocking {
            sessions.replacePlan(sessionId, listOf(PlannedItem(gel, 1.0), PlannedItem(null, legacy, 4.0)), emptyList())
        }
        val vm = viewModel()
        val state = ready(vm)
        assertEquals(2, state.lines.size)
        assertEquals(legacy, state.lines.single { it.productId == null }.snapshot)
        assertEquals(25.0 + 4 * 25.0, state.evaluation!!.totals.carbsGrams, 1e-6)
        assertTrue(state.planErrors.isEmpty())
        assertFalse(state.hasUnsavedChanges)

        vm.adjust(PlanItem.keyOf(gel), increase = true)
        vm.savePlan()
        await { vm.state.value.message?.takeIf { it == FuelingMessage.PLAN_SAVED } }
        val items = runBlocking { sessions.details(sessionId).first() }!!.items
        assertEquals(legacy, ProductSnapshot.fromJson(items.single { it.productId == null }.productSnapshotJson))
    }

    @Test
    fun `a template saves library products and can be applied again (RAV-2 CA3)`() {
        val vm = viewModel()
        val state = ready(vm)
        val gel = state.ownProducts.first { it.type == ProductType.GEL }
        repeat(3) { vm.addProduct(gel) }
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
        vm.addProduct(state.ownProducts.first { it.type == ProductType.GEL })

        val restored = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        val again = ready(viewModel(restored))
        assertEquals(1, again.lines.size)
        assertTrue(again.hasUnsavedChanges)
    }

    private fun favorites() {
        runBlocking {
            products.setFavorite(product(app.fuel.data.db.BuiltInProducts.KEY_GEL_25G).id, true)
            products.setFavorite(product(app.fuel.data.db.BuiltInProducts.KEY_DRINK_500ML_60GPL).id, true)
        }
    }

    private fun readyWithFavorites(vm: FuelingViewModel): FuelingUiState = await {
        vm.state.value.takeIf { s -> !s.loading && s.evaluation != null && s.library.count { it.isFavorite } == 2 }
    }

    /** Ticket 046, CA1 à CA4 : proposer, retoucher, réinitialiser ; rien en base avant « Enregistrer ». */
    @Test
    fun `propose then reset empties the plan without touching the saved session (046)`() {
        val gel = ownGel()
        runBlocking { sessions.replacePlan(sessionId, listOf(PlannedItem(gel, 2.0)), emptyList()) }
        favorites()
        val vm = viewModel()
        // Plan enregistré rouvert : « Réinitialiser » d'emblée (décision du porteur, 30/11).
        assertTrue(readyWithFavorites(vm).showReset)

        vm.propose()
        assertTrue(vm.state.value.lines.isNotEmpty())
        assertTrue(vm.state.value.showReset)
        // Retouche à la main : le bouton reste « Réinitialiser » (CA3).
        vm.addProduct(gel)
        vm.adjust(vm.state.value.lines.first().key, increase = true)
        assertTrue(vm.state.value.showReset)

        vm.reset()
        val state = vm.state.value
        assertTrue(state.lines.isEmpty())
        assertTrue(state.issues.isEmpty())
        assertFalse(state.showReset)
        // Jauges à zéro (CA2).
        assertEquals(0.0, state.evaluation!!.totals.carbsGrams, 0.0)
        Nutrient.entries.forEach { n -> state.evaluation!!.gauge(n)?.let { assertEquals(0.0, it.plannedTotal, 0.0) } }
        // Rien n'est écrit avant « Enregistrer » (CA4) ; le plan vide reste une modification à enregistrer.
        val items = runBlocking { sessions.details(sessionId).first() }!!.items
        assertEquals(listOf(2.0), items.map { it.quantity })
        assertTrue(state.hasUnsavedChanges)
        assertTrue(state.canSave)
    }

    @Test
    fun `emptying a proposed plan by hand brings back propose (046 CA3)`() {
        favorites()
        val vm = viewModel()
        assertFalse(readyWithFavorites(vm).showReset)
        vm.propose()
        assertTrue(vm.state.value.showReset)
        val keys = vm.state.value.lines.map { it.key }
        // Tant qu'il reste un produit, le bouton reste « Réinitialiser ».
        keys.dropLast(1).forEach { key ->
            vm.remove(key)
            assertTrue(vm.state.value.showReset)
        }
        vm.remove(keys.last())
        assertTrue(vm.state.value.lines.isEmpty())
        assertFalse(vm.state.value.showReset)
        // Un produit ajouté ensuite à la main suffit à remettre « Réinitialiser » (décision du porteur, 30/11).
        vm.addProduct(ownGel())
        assertTrue(vm.state.value.showReset)
    }

    @Test
    fun `any non empty plan shows reset, whatever its origin (046)`() {
        val vm = viewModel()
        val gel = ready(vm).ownProducts.first { it.type == ProductType.GEL }
        assertFalse(vm.state.value.showReset)
        // Ajout à la main.
        vm.addProduct(gel)
        assertTrue(vm.state.value.showReset)
        vm.saveTemplate("Modèle")
        val template = await { vm.state.value.templates.firstOrNull() }
        vm.reset()
        assertFalse(vm.state.value.showReset)

        // Modèle appliqué.
        vm.applyTemplate(template)
        assertEquals(listOf(PlanItem.keyOf(gel) to 1.0), vm.state.value.lines.map { it.key to it.quantity })
        assertTrue(vm.state.value.showReset)
        // Modèle sans produit retrouvé (produit supprimé) : plan vide, « Proposer un plan ».
        runBlocking { products.delete(gel.id) }
        await { vm.state.value.takeIf { s -> s.library.none { it.id == gel.id } } }
        vm.applyTemplate(template)
        assertTrue(vm.state.value.lines.isEmpty())
        assertFalse(vm.state.value.showReset)
    }

    /** Ticket 046 (porteur, 30/11) : plan déjà enregistré rouvert, par exemple depuis « Ravito » de l'accueil. */
    @Test
    fun `a saved plan reopened shows reset at once (046)`() {
        val gel = ownGel()
        runBlocking { sessions.replacePlan(sessionId, listOf(PlannedItem(gel, 2.0)), emptyList()) }
        val state = ready(viewModel())
        assertEquals(listOf(2.0), state.lines.map { it.quantity })
        assertFalse(state.hasUnsavedChanges)
        assertTrue(state.showReset)

        // Séance sans plan : « Proposer un plan ».
        sessionId = runBlocking { sessions.create(sessions.details(sessionId).first()!!.session.copy(id = 0)) }
        assertFalse(ready(viewModel()).showReset)
    }

    @Test
    fun `the reset button survives process death (046)`() {
        favorites()
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        readyWithFavorites(vm)
        vm.propose()
        val proposed = vm.state.value.lines

        val again = ready(viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })))
        assertEquals(proposed, again.lines)
        assertTrue(again.showReset)

        vm.reset()
        val third = ready(viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })))
        assertTrue(third.lines.isEmpty())
        assertFalse(third.showReset)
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
        // BUG-042 : l'écart d'eau s'explique par le pas d'une boisson, lu dans les paramètres.
        assertTrue(ProposalIssue.WATER_ABOVE_TARGET.text(app.resources).contains("250 mL"))
        val step = EngineParameters.DEFAULT.copy(
            composition = EngineParameters.DEFAULT.composition.copy(drinkStepMl = 200.0)
        )
        assertTrue(ProposalIssue.WATER_TARGET_NOT_REACHED.text(app.resources, step).contains("200 mL"))
        // BUG-071 : raison tutoyée, garde-fou des solides par heure lu dans les paramètres.
        val swap = ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS
        assertEquals(
            "Sodium sous la cible : remplacer ta boisson sucrée par ta boisson salée obligerait à prendre plus de 2 " +
                "gels ou barres par heure pour tes glucides. Ajoute à tes favoris une boisson sucrée et salée ou des " +
                "pastilles de sel.",
            swap.text(app.resources)
        )
        val solids = EngineParameters.DEFAULT.copy(
            composition = EngineParameters.DEFAULT.composition.copy(maxSolidsPerHourForDrinkSwap = 3.0)
        )
        assertTrue(swap.text(app.resources, solids).contains("plus de 3 gels"))
    }

    @Test
    fun `a plan refused by the engine cannot be saved, excesses need a confirmation (I2)`() {
        val vm = viewModel()
        val state = ready(vm)
        val drink = state.ownProducts.first { it.type == ProductType.DRINK }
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
    fun `applying a template reports skipped products (M3)`() {
        val vm = viewModel()
        val state = ready(vm)
        val gel = state.ownProducts.first { it.type == ProductType.GEL }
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
        assertEquals(listOf(PlanItem.keyOf(gel)), after.lines.map { it.key })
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
        val a = ready(viewModels.track(FuelingViewModel(changed, sessions, products, templates, SavedStateHandle())))
        assertEquals(TargetsSource.SAVED, a.targetsSource)
        assertEquals(140.0, a.evaluation!!.gauge(Nutrient.CARBS)!!.targetTotal, 1e-6)
        assertEquals(800.0, a.evaluation!!.gauge(Nutrient.WATER)!!.targetTotal, 1e-6)
        assertEquals(600.0, a.evaluation!!.gauge(Nutrient.SODIUM)!!.targetTotal, 1e-6)

        // Paramètres illisibles : cibles enregistrées, même si le calcul par défaut les retrouverait.
        val unreadable = runBlocking { sessions.create(session.copy(id = 0, paramsJson = "{not json")) }
        val b = ready(viewModels.track(FuelingViewModel(unreadable, sessions, products, templates, SavedStateHandle())))
        assertEquals(TargetsSource.SAVED, b.targetsSource)
        assertEquals(session.targetCarbsGph * 2, b.evaluation!!.gauge(Nutrient.CARBS)!!.targetTotal, 1e-6)

        assertEquals(TargetsSource.RECALCULATED, ready(viewModel()).targetsSource)
    }

    @Test
    fun `a session created from a template starts with the template plan`() {
        val gel = product(app.fuel.data.db.BuiltInProducts.KEY_GEL_25G)
        val templateId = runBlocking { templates.save("Sortie 2 h", Sport.CYCLING, 120, mapOf(gel.id to 4.0)) }
        val vm = viewModels.track(
            FuelingViewModel(sessionId, sessions, products, templates, SavedStateHandle(), templateId)
        )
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
        // BUG-042 : jauge sodium « dans la cible » dès 80 % ; 79,6 mg sur 100 se lirait « 80 mg ».
        assertEquals(0, gaugeDecimals(85.0, 100.0, GaugeStatus.IN_RANGE, 0.10, 0.20))
        assertEquals(1, gaugeDecimals(79.6, 100.0, GaugeStatus.BELOW, 0.10, 0.20))
        val app = RuntimeEnvironment.getApplication()
        assertEquals("Dans la cible (− 20 % / + 10 %)", app.getString(R.string.gauge_in_range_sodium, "20", "10"))
    }
}

package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.PlanItem
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.HomeViewModel
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.products.labelRes
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.TestClocks
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.ownCopiesOfModels
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Écran « Composer le ravito » et entrée depuis l'accueil (Compose sur Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelingScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private var sessionId = 0L
    private lateinit var ownModels: Map<String, ProductEntity>
    private val viewModels = ViewModelTracker()

    private fun viewModel() = viewModels.track(
        FuelingViewModel(
            sessionId,
            sessions,
            products,
            PlanTemplateRepository(db.planTemplateDao()),
            SavedStateHandle()
        )
    )

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        // Ticket 029 : produits de l'utilisateur (les modèles ne s'ajoutent pas à un plan).
        ownModels = runBlocking { products.ownCopiesOfModels() }
        val request = SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 90.0, rpe = 6)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        sessionId = runBlocking { sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE)) }
    }

    @After
    fun tearDown() {
        // Coroutines des ViewModels arrêtées avant de fermer la base (sinon erreur dans un test suivant).
        viewModels.stopAll()
        db.close()
    }

    @Test
    fun `gauges, adding a product and saving the plan`() {
        val viewModel = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        composeRule.setContent { FuelTheme { FuelingRoute(viewModel, onExit = {}) } }
        composeRule.waitFor {
            viewModel.state.value.evaluation != null &&
                viewModel.state.value.library.isNotEmpty()
        }

        // Jauge lue d'un seul tenant par TalkBack : « Glucides, 0 g sur … g, Sous la cible ».
        composeRule.onNode(hasContentDescription(text(R.string.gauge_carbs) + ", 0\u00A0g sur", substring = true))
            .assertExists()
        // Trois jauges (glucides, eau, sodium), toutes sous la cible avec un plan vide.
        composeRule.onAllNodes(hasContentDescription(text(R.string.gauge_below), substring = true)).assertCountEquals(3)
        composeRule.onNodeWithText(text(R.string.fueling_j_plan_empty)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            text(R.string.fueling_add_product, "Gel 25 g")
        ).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(
            text(R.string.fueling_increase, "Gel 25 g")
        ).performScrollTo().performClick()
        composeRule.waitFor { viewModel.state.value.lines.singleOrNull()?.quantity == 2.0 }

        composeRule.onNodeWithText(text(R.string.fueling_save)).performClick()
        composeRule.waitFor { !viewModel.state.value.hasUnsavedChanges }
        val item = runBlocking { sessions.details(sessionId).first() }!!.items.single()
        assertEquals(2.0, item.quantity, 0.0)

        // BUG-023 : le message est bien affiché (et consommé, sans être annulé).
        composeRule.waitFor {
            composeRule.onAllNodesWithText(text(R.string.fueling_saved)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.fueling_saved)).assertExists()
        assertNull(viewModel.state.value.message)
    }

    /** Ticket 029, CA1 et CA5 : sans produit à soi, pas de modèle à ajouter, mais « Créer mon premier produit ». */
    @Test
    fun `without own products the composition offers to create the first one from the models`() {
        runBlocking { ownModels.values.forEach { products.delete(it.id) } }
        val viewModel = viewModel()
        var created: Pair<ProductType, ProductEntity?>? = null
        composeRule.setContent {
            FuelTheme {
                FuelingRoute(viewModel, onExit = {}, onCreateProduct = { type, model -> created = type to model })
            }
        }
        composeRule.waitFor {
            viewModel.state.value.evaluation != null && viewModel.state.value.library.isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.fueling_no_own_product)).performScrollTo().assertIsDisplayed()
        // Aucun bouton « Ajouter » pour un modèle.
        assertTrue(
            composeRule.onAllNodes(hasContentDescription(text(R.string.fueling_add_product, "Gel 25 g")))
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithText(text(R.string.fueling_create_first_product)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_type_gel)).performScrollTo().performClick()
        assertEquals(ProductType.GEL, created!!.first)
        assertEquals("Gel 25 g", created!!.second!!.name)
        assertTrue(created!!.second!!.isBuiltIn)
    }

    /** Ticket 029, CA4 : un modèle resté dans un plan enregistré est signalé, sans planter. */
    @Test
    fun `a model left in a saved plan is flagged`() {
        val model = runBlocking { products.products.first() }.first { it.isBuiltIn && it.type == ProductType.GEL }
        runBlocking { sessions.replacePlan(sessionId, listOf(PlannedItem(model, 2.0)), emptyList()) }
        val viewModel = viewModel()
        composeRule.setContent { FuelTheme { FuelingRoute(viewModel, onExit = {}) } }
        composeRule.waitFor {
            viewModel.state.value.evaluation != null && viewModel.state.value.lines.isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.fueling_model_line_warning)).performScrollTo().assertIsDisplayed()
        assertEquals(setOf(PlanItem.keyOf(model)), viewModel.state.value.modelLineKeys)
    }

    @Test
    fun `two products with the same name are told apart by their values (ticket 027 CA1)`() {
        val salty = ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0, sodiumMg = 200.0)
        runBlocking {
            products.add(salty)
            products.add(salty.copy(sodiumMg = 50.0, caffeineMg = 75.0))
        }
        val viewModel = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        composeRule.setContent { FuelTheme { FuelingRoute(viewModel, onExit = {}) } }
        // BUG-175 : attendre aussi la fin du chargement de la séance ; sinon `load()` peut arriver après les ajouts et
        // remettre le plan enregistré (vide) à leur place.
        composeRule.waitFor {
            val state = viewModel.state.value
            state.evaluation != null && state.library.count { it.name == "Gel" } == 2
        }
        viewModel.state.value.library.filter { it.name == "Gel" }.forEach(viewModel::addProduct)

        val separator = text(R.string.products_summary_separator)
        val carbs = text(R.string.products_summary_carbs, "25")
        val first = carbs + separator + text(R.string.products_summary_sodium, "200")
        val second = carbs + separator + text(R.string.products_summary_sodium, "50") + separator +
            text(R.string.products_summary_caffeine, "75")
        // Lignes du plan : valeurs par unité ; liste « Ajouter un produit » : type puis mêmes valeurs.
        composeRule.onNodeWithText(first).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(second).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(ProductType.GEL.labelRes()) + separator + second).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `saving a plan above a limit asks for confirmation and lists the warnings (I2)`() {
        val viewModel = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        composeRule.setContent { FuelTheme { FuelingRoute(viewModel, onExit = {}) } }
        composeRule.waitFor {
            viewModel.state.value.evaluation != null && viewModel.state.value.library.isNotEmpty()
        }
        val drink = viewModel.state.value.ownProducts.first { it.type == ProductType.DRINK }
        composeRule.runOnIdle { repeat(20) { viewModel.addProduct(drink) } }
        composeRule.waitFor { viewModel.state.value.excessWarnings.isNotEmpty() }

        // Rappel près du bouton, visible sans défiler.
        composeRule.onNodeWithText(
            text(
                R.string.fueling_warnings_count,
                viewModel.state.value.let { s ->
                    (s.evaluation!!.warnings.size + s.evaluation!!.itemWarnings.size)
                }
            ),
            substring = true,
            useUnmergedTree = true
        ).assertExists()

        composeRule.onNodeWithText(text(R.string.fueling_save)).performClick()
        composeRule.onNodeWithText(text(R.string.fueling_excess_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_excess_cancel)).performClick()
        assertTrue(runBlocking { sessions.details(sessionId).first() }!!.items.isEmpty())

        composeRule.onNodeWithText(text(R.string.fueling_save)).performClick()
        composeRule.onNodeWithText(text(R.string.fueling_excess_confirm)).performClick()
        composeRule.waitFor { !viewModel.state.value.hasUnsavedChanges }
        assertEquals(1, runBlocking { sessions.details(sessionId).first() }!!.items.size)
    }

    /** Ticket 046 : « Proposer un plan » devient « Réinitialiser », qui vide le plan d'un appui, sans confirmation. */
    @Test
    fun `propose turns into reset, which empties the plan at once`() {
        runBlocking {
            products.setFavorite(ownModels.getValue(app.fuel.data.db.BuiltInProducts.KEY_GEL_25G).id, true)
        }
        val viewModel = viewModel()
        composeRule.setContent { FuelTheme { FuelingRoute(viewModel, onExit = {}) } }
        composeRule.waitFor {
            viewModel.state.value.evaluation != null && viewModel.state.value.library.any { it.isFavorite }
        }
        composeRule.onNodeWithText(text(R.string.fueling_propose)).performScrollTo().performClick()
        composeRule.waitFor { viewModel.state.value.lines.isNotEmpty() }
        composeRule.onAllNodesWithText(text(R.string.fueling_propose)).assertCountEquals(0)

        composeRule.onNodeWithText(text(R.string.fueling_reset)).performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitFor { viewModel.state.value.lines.isEmpty() }
        composeRule.onNodeWithText(text(R.string.fueling_propose)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.fueling_j_plan_empty)).performScrollTo().assertIsDisplayed()
        // Rien n'est écrit en base avant « Enregistrer » (CA4).
        assertTrue(runBlocking { sessions.details(sessionId).first() }!!.items.isEmpty())
    }

    @Test
    fun `home lists planned sessions with their plan state and templates`() {
        val session = runBlocking { sessions.details(sessionId).first() }!!.session
        var opened = 0L
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = listOf(PlannedSession(session, hasPlan = false)),
                    onCompose = { opened = it },
                    // Ticket 082 : la liste ne montre que le jour choisi (aujourd'hui) : celui de la séance.
                    today = java.time.Instant.ofEpochMilli(session.plannedStartAt)
                        .atZone(java.time.ZoneId.systemDefault())
                        .toLocalDate(),
                    clock = TestClocks.fixed()
                )
            }
        }
        // Ticket 064 : ligne de la liste « Cette semaine », pastille « À composer », l'appui ouvre le ravito.
        composeRule.onNodeWithText(text(R.string.home_sessions_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.home_week_to_compose), substring = true)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(sessionId, opened)
    }

    @Test
    fun `home view model tells which planned session already has a plan`() {
        // Pas de `runBlocking` sur le fil principal en attendant le flux : il bloquerait la boucle principale dont
        // Room / le StateFlow ont besoin (blocage constaté). On collecte en arrière-plan et on attend avec
        // `waitUntil`, qui laisse tourner la boucle principale.
        // Séance prévue demain (celle du `setUp` part en 1970, hors de « à venir »).
        val clock = TestClocks.fixed()
        val tomorrow = clock.millis() + 24 * 3_600_000L
        val upcoming = runBlocking {
            val base = sessions.details(sessionId).first()!!.session
            sessions.create(base.copy(id = 0, plannedStartAt = tomorrow))
        }
        val home = viewModels.track(
            HomeViewModel(sessions, PlanTemplateRepository(db.planTemplateDao()), clock = clock)
        )
        val collector = viewModels.launchInBackground { home.planned.collect {} }
        try {
            val gel = runBlocking { products.products.first() }.first { it.type == ProductType.GEL }
            composeRule.waitFor { home.planned.value.isNotEmpty() }
            assertEquals(listOf(false), home.planned.value.map { it.hasPlan })
            runBlocking { sessions.replacePlan(upcoming, listOf(PlannedItem(gel, 2.0)), emptyList()) }
            composeRule.waitFor { home.planned.value.any { it.hasPlan } }
        } finally {
            collector.cancel()
        }
    }
}

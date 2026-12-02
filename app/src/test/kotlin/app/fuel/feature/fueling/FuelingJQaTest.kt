package app.fuel.feature.fueling

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.ownCopiesOfModels
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 066 (Composer le ravito, direction J) : cas limites non couverts par `FuelingJScreenTest`. Petit
 * téléphone (360 × 640 dp), graphisme natif (mesure réelle de Google Sans Flex) ; plan chargé : nom de produit
 * très long, 4 500 mL de boisson (compteur le plus large), au-dessus de la cible, avertissements du moteur.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
class FuelingJQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: FuelDatabase
    private lateinit var viewModel: FuelingViewModel
    private val viewModels = ViewModelTracker()
    private val scale = mutableFloatStateOf(1f)
    private var exited = 0

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        val sessions = SessionRepository(db.sessionDao())
        val products = ProductRepository(db.productDao())
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val sessionId = runBlocking {
            products.ownCopiesOfModels()
            products.add(ProductEntity(name = LONG_NAME, type = ProductType.BAR, carbsG = 42.0, sodiumMg = 180.0))
            sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE))
        }
        viewModel = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun show() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.floatValue)) {
                FuelTheme { FuelingRoute(viewModel, onExit = { exited++ }) }
            }
        }
        composeRule.waitUntil(5_000) {
            viewModel.state.value.evaluation != null && viewModel.state.value.ownProducts.size >= 5
        }
    }

    /** Plan chargé : 9 bidons de 500 mL (4 500 mL), la barre au nom très long, un gel. */
    private fun loadedPlan() {
        val own = viewModel.state.value.ownProducts
        val drink = own.first { it.type == ProductType.DRINK }
        val bar = own.first { it.name == LONG_NAME }
        val gel = own.first { it.type == ProductType.GEL }
        composeRule.runOnIdle {
            repeat(9) { viewModel.addProduct(drink) }
            viewModel.addProduct(bar)
            viewModel.addProduct(gel)
        }
        composeRule.waitUntil(5_000) { viewModel.state.value.lines.size == 3 }
        composeRule.waitForIdle()
    }

    /** Défauts de mise en page de chaque texte (même méthode que `ThemeJTextOverflowQaTest`). */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
            }
        }
    }

    private fun assertTextsWhole(scales: List<Float>) {
        show()
        loadedPlan()
        val defects = scales.flatMap { s ->
            scale.floatValue = s
            composeRule.waitForIdle()
            textDefects().map { "${(s * 100).toInt()} % : $it" }
        }
        assertTrue("textes abîmés :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    /** QA-066-01 : à 100, 110 et 130 %, sur 360 dp, aucun texte coupé, tronqué ni débordant. */
    @Test
    fun `every text stays whole on 360 dp from 100 to 130 percent with a loaded plan`() =
        assertTextsWhole(listOf(1f, 1.1f, 1.3f))

    /** QA-066-01b : à 200 %, sur 360 dp, aucun texte coupé, tronqué ni débordant (CA5). */
    @Test
    @Ignore("BUG-120 : noms de produit coupés au milieu d'un mot dans la bibliothèque à 200 % ; à réactiver")
    fun `every text stays whole on 360 dp at 200 percent with a loaded plan`() = assertTextsWhole(listOf(2f))

    /** QA-066-02 : toutes les cibles cliquables font au moins 48 × 48 dp à 100 % (CA4). */
    @Test
    fun `every clickable target is at least 48 dp at 100 percent`() = assertTargets(listOf(1f))

    /** QA-066-02b : toutes les cibles cliquables font au moins 48 × 48 dp à 200 % (CA4). */
    @Test
    @Ignore("BUG-119 : « + » du compteur écrasé à 16 dp de large à 200 % (boisson en mL) ; à réactiver")
    fun `every clickable target is at least 48 dp at 200 percent`() = assertTargets(listOf(2f))

    private fun assertTargets(scales: List<Float>) {
        show()
        loadedPlan()
        val small = scales.flatMap { s ->
            scale.floatValue = s
            composeRule.waitForIdle()
            val min = 48 * composeRule.density.density
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().mapNotNull { node ->
                val label = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                    ?: "?"
                // Taille de mise en page (non rognée par le défilement).
                if (node.size.width + 0.5f < min || node.size.height + 0.5f < min) {
                    "${(s * 100).toInt()} % : $label ${node.size}"
                } else {
                    null
                }
            }
        }
        assertTrue("cibles < 48 dp :\n" + small.joinToString("\n"), small.isEmpty())
    }

    /** QA-066-03 : au-dessus de la cible, la jauge le dit (mot d'état et « … de trop ») ; sous, « Manque … » (CA1, CA3). */
    @Test
    fun `gauges above and below the target say it in words`() {
        show()
        loadedPlan()
        val water = viewModel.state.value.evaluation!!.gauge(app.fuel.engine.composition.Nutrient.WATER)!!
        assertEquals(app.fuel.engine.composition.GaugeStatus.ABOVE, water.status)
        composeRule.onNode(
            hasContentDescription(text(R.string.gauge_water) + ",", substring = true) and
                hasContentDescription(text(R.string.gauge_above), substring = true) and
                hasContentDescription(" de trop", substring = true)
        ).assertExists()
        val excessText = composeRule.onAllNodesWithText("mL de trop", substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("phrase « … mL de trop » affichée", excessText.isNotEmpty())
    }

    /**
     * QA-066-04 : jauges épinglées sur un petit téléphone (360 × 640 dp) à 100 % et 110 % : il reste au moins une
     * ligne du plan visible entre les jauges et le bouton géant (sinon l'épinglage gênerait la composition).
     */
    @Test
    fun `pinned gauges leave room for at least one plan line on a 640 dp phone`() {
        show()
        loadedPlan()
        val rows = mutableListOf<String>()
        listOf(1f, 1.1f).forEach { s ->
            scale.floatValue = s
            composeRule.waitForIdle()
            val sodium = composeRule.onNode(hasContentDescription(text(R.string.gauge_sodium) + ",", substring = true))
                .fetchSemanticsNode().boundsInRoot
            val reminderOrSave = composeRule.onAllNodesWithText(text(R.string.fueling_save)).fetchSemanticsNodes()
                .first().boundsInRoot
            val reminder = composeRule.onAllNodesWithText("le détail est sous le plan", substring = true)
                .fetchSemanticsNodes().firstOrNull()?.boundsInRoot
            val bottom = minOf(reminderOrSave.top, reminder?.top ?: Float.MAX_VALUE)
            val room = (bottom - sodium.bottom) / composeRule.density.density
            rows += "${(s * 100).toInt()} % : ${room.toInt()} dp"
            // Une ligne du plan (nom, 2 lignes de valeurs, compteur sous le nom) mesure environ 130 dp.
            assertTrue("place pour le plan à ${(s * 100).toInt()} % : ${room.toInt()} dp", room >= 130f)
        }
        println("QA-066-04 place visible pour le plan : $rows")
    }

    /** QA-066-05 : retour système avec un plan non enregistré ⇒ confirmation, l'écran ne se ferme pas (CA7). */
    @Test
    fun `system back with unsaved changes asks before leaving`() {
        show()
        loadedPlan()
        assertTrue(viewModel.state.value.hasUnsavedChanges)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithText(text(R.string.fueling_unsaved_title)).assertIsDisplayed()
        assertEquals(0, exited)
        composeRule.onNodeWithText(text(R.string.fueling_cancel)).assertIsDisplayed()
    }

    private companion object {
        const val LONG_NAME = "Barre énergétique amande abricot sans gluten format XXL"
    }
}

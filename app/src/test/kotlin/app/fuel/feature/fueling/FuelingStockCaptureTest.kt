package app.fuel.feature.fueling

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.composition.ProposalIssue
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 052 (`052-proposition-sans-message-stock-*.png`, autrefois `050-qa-motif-stock-*.png`) : 3
 * produits épuisés, aucun message « stock insuffisant » (les jauges suffisent), seules les raisons sans rapport avec
 * le stock restent ; en clair et en sombre, police 100 % et 200 %. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2000dp-xxhdpi")
class FuelingStockCaptureTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val viewModels = ViewModelTracker()
    private var db: FuelDatabase? = null

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db?.close()
    }

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `three sold out products give no stock message`() {
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext()).also { db = it }
        val sessions = SessionRepository(database.sessionDao())
        val products = ProductRepository(database.productDao())
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val sessionId = runBlocking {
            listOf(
                "Gel énergie citron vert" to ProductType.GEL,
                "Barre céréales abricot" to ProductType.BAR,
                "Pâte de fruits coing" to ProductType.FOOD
            ).forEach { (name, type) ->
                products.add(ProductEntity(name = name, type = type, carbsG = 25.0, isFavorite = true, stock = 0.0))
            }
            sessions.create(calculation.toSessionEntity(0L, WeatherSource.NONE))
        }
        val vm = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(database.planTemplateDao()),
                SavedStateHandle()
            )
        )
        val dark = mutableStateOf(false)
        val fontScale = mutableStateOf(1f)
        composeRule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, fontScale.value)
            ) {
                FuelTheme(darkTheme = dark.value) { FuelingRoute(vm, onExit = {}) }
            }
        }
        composeRule.waitFor {
            vm.state.value.evaluation != null && vm.state.value.library.count { it.isFavorite } == 3
        }
        vm.propose()
        composeRule.waitFor { ProposalIssue.NO_DRINK_FAVORITE in vm.state.value.issues }

        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.value = scale
            dark.value = false
            save("052-proposition-sans-message-stock-$label-clair.png")
            dark.value = true
            save("052-proposition-sans-message-stock-$label-sombre.png")
        }
    }
}

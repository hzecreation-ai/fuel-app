package app.fuel.feature.fueling

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 066 (`docs/captures/066-<moment>-<état>-<thème>-<police>.png`) : sortie vélo de 2 h, sur un
 * écran de 360 × 780 dp, plan vide, sous la cible, proposé, au-dessus (avec avertissement), puis plan défilé (jauges
 * épinglées) ; clair et sombre, police 100 % et 200 %. `FUEL_CAPTURES_TAG` (« avant » / « apres ») préfixe les
 * fichiers. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class FuelingJCaptureTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val tag: String = System.getenv("FUEL_CAPTURES_TAG") ?: "apres"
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
    fun `plan states in light and dark themes, 100 and 200 percent`() {
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext()).also { db = it }
        val sessions = SessionRepository(database.sessionDao())
        val products = ProductRepository(database.productDao())
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val sessionId = runBlocking {
            val own = products.ownCopiesOfModels()
            products.setFavorite(own.getValue(BuiltInProducts.KEY_GEL_25G).id, true)
            products.setFavorite(own.getValue(BuiltInProducts.KEY_DRINK_500ML_60GPL).id, true)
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
        val scale = mutableStateOf(1f)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.value)) {
                FuelTheme(darkTheme = dark.value) { FuelingRoute(vm, onExit = {}) }
            }
        }
        composeRule.waitFor {
            vm.state.value.evaluation != null && vm.state.value.library.count { it.isFavorite } == 2
        }

        fun all(state: String) {
            for (s in listOf(1f, 2f)) {
                scale.value = s
                for (d in listOf(false, true)) {
                    dark.value = d
                    save("066-$tag-$state-${if (d) "sombre" else "clair"}-${(s * 100).toInt()}.png")
                }
            }
            scale.value = 1f
        }

        all("vide")
        val gel = vm.state.value.ownProducts.first { it.type == ProductType.GEL }
        vm.addProduct(gel)
        all("sous")
        vm.reset()
        vm.propose()
        composeRule.waitFor { vm.state.value.lines.isNotEmpty() }
        all("propose")
        val drink = vm.state.value.ownProducts.first { it.type == ProductType.DRINK }
        repeat(16) { vm.addProduct(drink) }
        composeRule.waitFor { vm.state.value.excessWarnings.isNotEmpty() }
        all("dessus")
        composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.fueling_add_title))
            .performScrollTo()
        dark.value = true
        save("066-$tag-defile-sombre-100.png")
        // BUG-119 et BUG-120 : compteur d'une boisson et bibliothèque à 200 %.
        scale.value = 2f
        composeRule.onNodeWithContentDescription(
            RuntimeEnvironment.getApplication().getString(R.string.fueling_increase, drink.name)
        ).performScrollTo()
        save("066-$tag-compteur-sombre-200.png")
        composeRule.onNodeWithContentDescription(
            RuntimeEnvironment.getApplication().getString(R.string.fueling_add_product, drink.name)
        ).performScrollTo()
        save("066-$tag-bibliotheque-sombre-200.png")
    }
}

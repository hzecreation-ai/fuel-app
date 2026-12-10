package app.fuel.feature.fueling

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.TestScreens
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

/**
 * Captures de BUG-200 (`200-*.png`) pour l'avis du designer UX : « Composer le ravito » d'une sortie vélo de 2 h sur
 * un téléphone en paysage ([TestScreens.PHONE_LANDSCAPE], densité xxhdpi), haut de l'écran, plan proposé
 * (« Réinitialiser ») et bas de la liste des produits, en clair et en sombre, à 100 % et 200 % de police. Seule la
 * partie visible est capturée (c'est ce qu'on vérifie). Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = TestScreens.PHONE_LANDSCAPE + "-xxhdpi")
class FuelingLandscapeCaptureTest {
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
        // BUG-036 : coroutines arrêtées avant de fermer la base.
        viewModels.stopAll()
        db?.close()
    }

    private fun text(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun capture(prefix: String) {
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
        composeRule.setContent { FuelTheme(darkTheme = dark.value) { FuelingRoute(vm, onExit = {}) } }
        composeRule.waitFor {
            vm.state.value.evaluation != null && vm.state.value.library.count { it.isFavorite } == 2
        }

        fun both(name: String) {
            dark.value = false
            save("$prefix-$name-clair.png")
            dark.value = true
            save("$prefix-$name-sombre.png")
        }

        both("haut")
        vm.propose()
        composeRule.waitFor { vm.state.value.showReset }
        composeRule.onNode(hasText(text(R.string.fueling_reset)) and hasClickAction()).performScrollTo()
        both("plan")
        composeRule.onNodeWithText(text(R.string.fueling_add_title)).performScrollTo()
        both("produits")
    }

    @Test
    fun `landscape at 100 percent in light and dark themes`() = capture("200-paysage-100")

    @Test
    @Config(fontScale = 2.0f)
    fun `landscape at 200 percent in light and dark themes`() = capture("200-paysage-200")
}

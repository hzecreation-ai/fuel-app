package app.fuel.feature.live

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * Captures de BUG-155 et BUG-156 (`docs/captures/BUG-155-156-*.png`) : séance en cours à 0:09 (cumuls du tout
 * début), croix « Annuler la séance » et sa boîte de confirmation, à 360 dp, police à 100 % et à 200 %, thème clair
 * et sombre de l'appli (l'écran reste noir). Préfixe : `FUEL_CAPTURES_PREFIX` (« BUG-155-156-apres » par défaut).
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xxhdpi")
class LiveSessionCancelCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val prefix: String = System.getenv("FUEL_CAPTURES_PREFIX") ?: "BUG-155-156-apres"
    private val min = 60_000L

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    /** Vue de l'activité, puis la fenêtre de la boîte ouverte (s'il y en a une) par-dessus, au centre (comme 073). */
    private fun save(name: String) {
        val file = File(outDir, "$prefix-$name.png")
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        val dialog: Dialog? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        dialog?.window?.decorView?.let { dialogView ->
            canvas.drawARGB(SCRIM_ALPHA, 0, 0, 0)
            canvas.save()
            canvas.translate(
                ((view.width - dialogView.width) / 2).toFloat(),
                ((view.height - dialogView.height) / 2).toFloat()
            )
            dialogView.draw(canvas)
            canvas.restore()
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val bottles = (
        HydrationRhythm().plan(listOf(PlanLine(FuelItem("b", 30.0, 200.0, 500.0), 2.0)), 150.0, 10.0)
            as EngineResult.Success
        ).value

    private fun ui(status: SessionStatus = SessionStatus.RUNNING) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = 0,
            pausedAt = if (status == SessionStatus.PAUSED) 30 * min else null,
            durationMin = 150
        ).copy(originName = "Sortie longue des cols", targetCarbsGph = 80.0, targetSodiumMgph = 350.0),
        intakes = listOf(20, 40, 60, 80, 100).mapIndexed { index, offset ->
            LiveFixtures.intake(index + 1L, offset, IntakeStatus.PENDING, "Gel")
        },
        hydration = bottles
    )

    private fun all(scale: String, dark: Boolean) {
        val theme = if (dark) "sombre" else "clair"
        val state = androidx.compose.runtime.mutableStateOf(ui())
        val now = androidx.compose.runtime.mutableLongStateOf(9_000L)
        composeRule.setContent {
            FuelTheme(darkTheme = dark) { LiveSessionContent(state.value, now.longValue, LiveScreenActions()) }
        }
        save("debut-$theme-$scale")
        state.value = ui(SessionStatus.PAUSED)
        now.longValue = 32 * min
        save("pause-$theme-$scale")
        // Boîte de confirmation (après la correction seulement : la croix n'existait pas avant).
        composeRule.onAllNodesWithContentDescription(CANCEL).fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let {
            composeRule.onAllNodesWithContentDescription(CANCEL)[0].performClick()
            save("confirmation-$theme-$scale")
        }
    }

    @Test
    fun `cancel and first seconds at 100 percent, light app theme`() = all("100", dark = false)

    @Test
    fun `cancel and first seconds at 100 percent, dark app theme`() = all("100", dark = true)

    @Test
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
    fun `cancel and first seconds at 200 percent`() = all("200", dark = true)

    private companion object {
        const val CANCEL = "Annuler la séance"
        const val SCRIM_ALPHA = 0x99
    }
}

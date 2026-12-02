package app.fuel.feature.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.BackupSummary
import app.fuel.feature.home.windowRootViews
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.ZoneId
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 079 (`docs/captures/079-*.png`) : « Mes données » (repos, export en cours, messages, confirmations
 * d'import et de suppression), « À propos » et « Comment c'est calculé » ; en clair et en sombre, police à 100 % et
 * 200 %, 360 dp de large. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie ; `FUEL_CAPTURES_PREFIX` (« avant » ou
 * « apres ») préfixe les noms. N'utilise que des signatures publiques inchangées par le ticket. Les dialogues sont
 * des fenêtres à part, dessinées par-dessus l'écran.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp-xxhdpi")
class SettingsDataTextJCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val prefix: String = System.getenv("FUEL_CAPTURES_PREFIX") ?: "apres"
    private val dark = mutableStateOf(false)
    private val fontScale = mutableFloatStateOf(1f)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun save(name: String) {
        composeRule.waitForIdle()
        val root = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        root.draw(canvas)
        val rootPos = IntArray(2).also { root.getLocationOnScreen(it) }
        windowRootViews().filter { it !== root && it.isShown }.forEach { view: View ->
            canvas.drawColor(SCRIM)
            val pos = IntArray(2).also { view.getLocationOnScreen(it) }
            canvas.save()
            canvas.translate((pos[0] - rootPos[0]).toFloat(), (pos[1] - rootPos[1]).toFloat())
            view.draw(canvas)
            canvas.restore()
        }
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) { Surface { content() } }
            }
        }
    }

    private fun all(name: String) {
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            dark.value = false
            save("079-$prefix-$name-$label-clair.png")
            dark.value = true
            save("079-$prefix-$name-$label-sombre.png")
        }
    }

    private fun data(ui: DataSettingsUi, name: String) {
        show { DataSettingsContent(ui, zone = ZoneId.of("Europe/Paris")) }
        all(name)
    }

    private val summary = BackupSummary(exportedAt = 1_794_504_600_000L, products = 6, templates = 2, sessions = 23)

    @Test
    fun `my data`() = data(DataSettingsUi(), "mes-donnees")

    @Test
    fun `my data, export in progress`() = data(DataSettingsUi(busy = DataBusy.EXPORTING), "export-en-cours")

    @Test
    fun `my data, imported`() = data(DataSettingsUi(message = DataMessage.Imported(summary)), "import-termine")

    @Test
    fun `my data, file refused`() =
        data(DataSettingsUi(message = DataMessage.ImportRefused(BackupError.FUTURE_VERSION)), "import-refuse")

    @Test
    fun `import confirmation`() = data(DataSettingsUi(pendingImport = summary), "import-confirmation")

    @Test
    fun `wipe, first confirmation`() = data(DataSettingsUi(wipeStep = WipeStep.FIRST), "suppression-1")

    @Test
    fun `wipe, final confirmation`() = data(DataSettingsUi(wipeStep = WipeStep.FINAL), "suppression-2")

    @Test
    @Config(qualifiers = "w360dp-h8000dp-xxhdpi")
    fun `about`() {
        show { AboutScreen(onBack = {}, onOpenUrl = {}) }
        all("a-propos")
    }

    @Test
    @Config(qualifiers = "w360dp-h8000dp-xxhdpi")
    fun `method`() {
        show { MethodScreen(onBack = {}) }
        all("methode")
    }

    private companion object {
        const val SCRIM = 0x52000000
    }
}

package app.fuel.feature.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
 * Captures du ticket 017 (`docs/captures/017-*.png`) : écran « Mes données », confirmation d'import, double
 * confirmation de suppression, refus d'un fichier, en clair et en sombre, à 360 dp. Les dialogues sont des fenêtres
 * à part, dessinées par-dessus l'écran. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class DataSettingsCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun capture(ui: DataSettingsUi, dark: Boolean, name: String) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                Surface { DataSettingsContent(ui, zone = ZoneId.of("Europe/Paris")) }
            }
        }
        composeRule.waitForIdle()
        val root = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        root.draw(canvas)
        val rootPos = IntArray(2).also { root.getLocationOnScreen(it) }
        windowRootViews().filter { it !== root && it.isShown }.forEach { view: View ->
            // Voile du dialogue, comme à l'écran.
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

    private val summary = BackupSummary(exportedAt = 1_794_504_600_000L, products = 6, templates = 2, sessions = 23)

    @Test
    fun `my data screen light`() = capture(DataSettingsUi(), dark = false, name = "017-mes-donnees-clair.png")

    @Test
    fun `my data screen dark`() = capture(DataSettingsUi(), dark = true, name = "017-mes-donnees-sombre.png")

    @Test
    fun `export done`() =
        capture(DataSettingsUi(message = DataMessage.Exported), dark = false, name = "017-export-termine.png")

    @Test
    fun `import confirmation light`() =
        capture(DataSettingsUi(pendingImport = summary), dark = false, name = "017-import-confirmation-clair.png")

    @Test
    fun `import confirmation dark`() =
        capture(DataSettingsUi(pendingImport = summary), dark = true, name = "017-import-confirmation-sombre.png")

    @Test
    fun `future file refused`() = capture(
        DataSettingsUi(message = DataMessage.ImportRefused(BackupError.FUTURE_VERSION)),
        dark = false,
        name = "017-import-version-future.png"
    )

    @Test
    fun `invalid file refused dark`() = capture(
        DataSettingsUi(message = DataMessage.ImportRefused(BackupError.INVALID)),
        dark = true,
        name = "017-import-fichier-invalide-sombre.png"
    )

    @Test
    fun `imported`() = capture(
        DataSettingsUi(message = DataMessage.Imported(summary)),
        dark = false,
        name = "017-import-termine.png"
    )

    @Test
    fun `wipe first confirmation`() =
        capture(DataSettingsUi(wipeStep = WipeStep.FIRST), dark = false, name = "017-suppression-1-clair.png")

    @Test
    fun `wipe final confirmation light`() =
        capture(DataSettingsUi(wipeStep = WipeStep.FINAL), dark = false, name = "017-suppression-2-clair.png")

    @Test
    fun `wipe final confirmation dark`() =
        capture(DataSettingsUi(wipeStep = WipeStep.FINAL), dark = true, name = "017-suppression-2-sombre.png")

    private companion object {
        const val SCRIM = 0x52000000
    }
}

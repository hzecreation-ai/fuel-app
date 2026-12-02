package app.fuel.feature.settings

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.model.Sport
import app.fuel.feature.profile.ProfileForm
import app.fuel.feature.session.IntervalsError
import app.fuel.network.common.NetworkError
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
 * Captures du ticket 078 (`docs/captures/078-*.png`, non versionnées) : menu des réglages, profil, Intervals.icu
 * (connecté, test en cours, échec, non connecté), rappels (tout bon, alarmes refusées) et aide montre, en clair et en
 * sombre, police à 100 % et 200 %, sur 360 dp de large. Suffixe : `FUEL_CAPTURES_SUFFIX` (« avant », « apres »).
 * Aucune clé : le champ « Clé API » reste vide, l'identifiant athlète est inventé. Ignoré sans `FUEL_CAPTURES_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1800dp-xxhdpi")
class SettingsJCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX") ?: "apres"

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private enum class Variant(val tag: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("clair", false, 1f),
        DARK("sombre", true, 1f),
        LIGHT_200("clair-200", false, 2f),
        DARK_200("sombre-200", true, 2f)
    }

    private val allGood = ReminderDiagnostics(
        notifications = true,
        exactAlarms = true,
        batteryUnrestricted = true,
        samsung = true
    )

    /** Identifiant inventé (pas un vrai compte). */
    private val athlete = "i987654"

    private fun capture(scene: String, content: @Composable () -> Unit) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { content() } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            save("078-$scene-${variant.tag}-$suffix.png")
        }
    }

    /** Vue de l'activité, puis la fenêtre du dialogue ouvert (s'il y en a un) par-dessus, à sa place. */
    private fun save(name: String) {
        val file = File(outDir, name)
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

    private fun intervals(state: IntervalsSettingsState) = capture(sceneOf(state)) {
        IntervalsSettingsContent(state = state, onSave = { _, _ -> }, onTest = {}, onDisconnect = {}, onBack = {})
    }

    private fun sceneOf(state: IntervalsSettingsState): String = when {
        state.status is IntervalsStatus.Failed -> "intervals-echec"
        state.status == IntervalsStatus.Testing -> "intervals-test"
        state.connected -> "intervals-connecte"
        else -> "intervals-non-connecte"
    }

    @Test
    fun `settings menu`() = capture("menu") {
        SettingsScreen(
            onOpenProfile = {},
            onOpenAbout = {},
            values = SettingsMenuValues(intervalsConnected = true, reminders = ReminderHealth.Reduced)
        )
    }

    @Test
    fun profile() = capture("profil") {
        val form = ProfileForm(mainSport = Sport.CYCLING, otherSports = setOf(Sport.RUNNING), ftpText = "250")
        ProfileContent(state = ProfileUiState(form, form), onEdit = {}, onSave = {}, onBack = {})
    }

    @Test
    fun `intervals connected`() =
        intervals(IntervalsSettingsState(connected = true, athleteId = athlete, status = IntervalsStatus.Connected))

    @Test
    fun `intervals testing`() =
        intervals(IntervalsSettingsState(connected = true, athleteId = athlete, status = IntervalsStatus.Testing))

    @Test
    fun `intervals failed`() = intervals(
        IntervalsSettingsState(
            connected = true,
            athleteId = athlete,
            rejected = true,
            status = IntervalsStatus.Failed(IntervalsError.of(NetworkError.Unauthorized))
        )
    )

    @Test
    fun `intervals not connected`() = intervals(IntervalsSettingsState())

    @Test
    fun `reminders all good`() = capture("rappels-ok") {
        RemindersSettingsContent(diagnostics = allGood, testMessage = null, actions = RemindersSettingsActions())
    }

    @Test
    fun `reminders exact alarms refused`() = capture("rappels-alarmes-refusees") {
        RemindersSettingsContent(
            diagnostics = allGood.copy(exactAlarms = false, batteryUnrestricted = false, samsung = false),
            testMessage = "Rappel de test prévu vers 10:01 (fiabilité réduite : jusqu'à 10 min de retard).",
            actions = RemindersSettingsActions()
        )
    }

    @Test
    fun `watch help`() = capture("montre") { WatchHelpScreen(onBack = {}, onOpenNotificationSettings = {}) }

    private companion object {
        const val SCRIM_ALPHA = 128
    }
}

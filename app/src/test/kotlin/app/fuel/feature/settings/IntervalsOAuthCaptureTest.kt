package app.fuel.feature.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.secrets.IntervalsAuthMode
import app.fuel.repository.IntervalsAuthFailure
import app.fuel.repository.IntervalsAuthState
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

/**
 * Captures du ticket 054 (`docs/captures/054-*.png`, non versionnées) : Réglages › Intervals.icu en OAuth (non
 * connecté, sans identifiant client, connexion en cours, connecté, expirée, échec, clé de développement dépliée), en
 * clair et en sombre, police à 100 % et 200 %, sur 360 dp. Nom d'athlète inventé, aucun jeton. Ignoré sans
 * `FUEL_CAPTURES_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1800dp-xxhdpi")
class IntervalsOAuthCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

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

    private fun capture(scene: String, state: IntervalsSettingsState) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) {
                    Surface {
                        IntervalsSettingsContent(
                            state = state,
                            onSave = { _, _ -> },
                            onTest = {},
                            onDisconnect = {},
                            onBack = {},
                            onConnect = {}
                        )
                    }
                }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            val view = composeRule.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File(outDir, "054-$scene-${variant.tag}.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private val connected = IntervalsSettingsState(
        connected = true,
        mode = IntervalsAuthMode.OAUTH,
        athleteName = "Alex Martin",
        oauthConfigured = true,
        apiKeyEntry = false
    )

    @Test
    fun `not connected`() = capture("non-connecte", IntervalsSettingsState(oauthConfigured = true, apiKeyEntry = false))

    @Test
    fun `not configured, debug`() = capture("sans-identifiant", IntervalsSettingsState(oauthConfigured = false))

    @Test
    fun `waiting`() = capture(
        "en-cours",
        IntervalsSettingsState(oauthConfigured = true, apiKeyEntry = false, auth = IntervalsAuthState.Exchanging)
    )

    @Test
    fun `connected`() = capture("connecte", connected.copy(auth = IntervalsAuthState.Connected))

    @Test
    fun `expired`() = capture("expiree", connected.copy(expired = true))

    @Test
    fun `failed`() = capture(
        "echec",
        IntervalsSettingsState(
            oauthConfigured = true,
            apiKeyEntry = false,
            auth = IntervalsAuthState.Failed(IntervalsAuthFailure.INSUFFICIENT_SCOPE)
        )
    )

    @Test
    fun `release leftover key removed`() = capture(
        "cle-retiree",
        IntervalsSettingsState(oauthConfigured = true, apiKeyEntry = false, keyRemoved = true)
    )
}

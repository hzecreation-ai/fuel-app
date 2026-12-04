package app.fuel.feature.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.secrets.IntervalsAuthMode
import app.fuel.repository.IntervalsAuthFailure
import app.fuel.repository.IntervalsAuthState
import app.fuel.repository.IntervalsRevocation
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Écran Réglages › Intervals.icu en OAuth (ticket 054, CA1, CA4, CA6, CA9 à CA11, CA14, CA17), choix du navigateur et
 * garde-fou « jamais de WebView ».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h1800dp")
class IntervalsOAuthScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val calls = mutableListOf<String>()

    private fun show(state: IntervalsSettingsState) = composeRule.setContent {
        FuelTheme {
            IntervalsSettingsContent(
                state = state,
                onSave = { _, _ -> calls += "save" },
                onTest = { calls += "test" },
                onDisconnect = { calls += "disconnect" },
                onBack = {},
                onConnect = { calls += "connect" }
            )
        }
    }

    private fun assertShown(vararg ids: Int) =
        ids.forEach { composeRule.onNodeWithText(text(it), substring = true).performScrollTo() }

    @Test
    fun `not connected offers the connect button, at least 48 dp`() {
        show(IntervalsSettingsState(oauthConfigured = true))

        composeRule.onNode(hasText(text(R.string.intervals_oauth_connect)) and hasClickAction())
            .performScrollTo()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertShown(R.string.intervals_oauth_connect_help)
        assertEquals(listOf("connect"), calls)
    }

    @Test
    fun `without client id the button is disabled with a clear message (CA1)`() {
        show(IntervalsSettingsState(oauthConfigured = false))

        composeRule.onNode(hasText(text(R.string.intervals_oauth_connect)) and hasClickAction()).assertIsNotEnabled()
        assertShown(R.string.intervals_oauth_not_configured)
    }

    @Test
    fun `connected shows the athlete name without any id or key field`() {
        show(
            IntervalsSettingsState(
                connected = true,
                mode = IntervalsAuthMode.OAUTH,
                athleteName = "Alex Martin",
                athleteId = "i424242",
                oauthConfigured = true,
                apiKeyEntry = false
            )
        )

        composeRule.onNodeWithText(text(R.string.intervals_oauth_connected_named, "Alex Martin")).performScrollTo()
        composeRule.onNodeWithText("i424242", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.intervals_settings_key)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.intervals_dev_key_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.intervals_settings_test)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.intervals_settings_disconnect)).performScrollTo().performClick()
        // Confirmation avant de déconnecter.
        composeRule.onAllNodesWithText(text(R.string.intervals_settings_disconnect))[1].performClick()
        assertEquals(listOf("test", "disconnect"), calls)
    }

    @Test
    fun `expired connection shows the reconnect button (CA10)`() {
        show(
            IntervalsSettingsState(
                connected = true,
                mode = IntervalsAuthMode.OAUTH,
                expired = true,
                oauthConfigured = true
            )
        )

        assertShown(R.string.intervals_oauth_pill_expired, R.string.intervals_oauth_expired)
        composeRule.onNodeWithText(text(R.string.intervals_oauth_reconnect)).performScrollTo().performClick()
        assertEquals(listOf("connect"), calls)
    }

    @Test
    fun `each failure has its message (CA6)`() {
        val failures = IntervalsAuthFailure.entries
        failures.forEach { failure -> assertTrue(text(failure.messageRes()).isNotBlank()) }
        assertEquals(failures.size, failures.map { it.messageRes() }.toSet().size)
        show(
            IntervalsSettingsState(
                oauthConfigured = true,
                auth = IntervalsAuthState.Failed(IntervalsAuthFailure.CANCELLED)
            )
        )
        assertShown(R.string.intervals_oauth_cancelled)
    }

    @Test
    fun `waiting for the browser shows the connection in progress`() {
        show(IntervalsSettingsState(oauthConfigured = true, auth = IntervalsAuthState.Awaiting))

        assertShown(R.string.intervals_oauth_waiting)
    }

    @Test
    fun `failed revocation points to Intervals settings apps (CA11)`() {
        show(IntervalsSettingsState(oauthConfigured = true, revocation = IntervalsRevocation.FAILED))

        assertShown(R.string.intervals_oauth_revoke_failed)
        assertTrue(text(R.string.intervals_oauth_revoke_failed).contains("Réglages › Apps"))
    }

    @Test
    fun `debug key entry is folded with the full access warning (CA14)`() {
        show(IntervalsSettingsState(oauthConfigured = true, apiKeyEntry = true))

        composeRule.onNodeWithText(text(R.string.intervals_settings_key)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.intervals_dev_key_show)).performScrollTo().performClick()
        assertShown(R.string.intervals_dev_key_warning)
        composeRule.onNodeWithText(text(R.string.intervals_settings_key)).performScrollTo()
        assertTrue(text(R.string.intervals_dev_key_warning).contains("accès complet à ton compte Intervals.icu"))
    }

    @Test
    fun `release has no key entry at all, and says a leftover key was removed (CA14)`() {
        show(IntervalsSettingsState(oauthConfigured = true, apiKeyEntry = false, keyRemoved = true))

        composeRule.onNodeWithText(text(R.string.intervals_dev_key_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.intervals_dev_key_show)).assertDoesNotExist()
        assertShown(R.string.intervals_oauth_key_removed)
    }

    @Test
    fun `plan B hides the Intervals entry of the settings menu`() {
        assertTrue(SettingsMenu.groups(true).flatMap { it.entries }.contains(SettingsEntry.Intervals))
        assertFalse(SettingsMenu.groups(false).flatMap { it.entries }.contains(SettingsEntry.Intervals))
        assertEquals(SettingsMenu.groups.size, SettingsMenu.groups(false).size)
    }

    // --- CA4 : choix du navigateur ---

    private class FakeProbe(val customTabs: String?, val authTab: Boolean, val browser: Boolean) : BrowserProbe {
        override fun customTabsPackage() = customTabs

        override fun supportsAuthTab(packageName: String) = authTab

        override fun hasBrowser() = browser
    }

    @Test
    fun `browser choice goes from Auth Tab to Custom Tab, plain browser, then nothing`() {
        assertEquals(BrowserKind.AUTH_TAB, chooseBrowser(FakeProbe("com.android.chrome", true, true)))
        assertEquals(BrowserKind.CUSTOM_TAB, chooseBrowser(FakeProbe("org.mozilla.firefox", false, true)))
        assertEquals(BrowserKind.BROWSER, chooseBrowser(FakeProbe(null, true, true)))
        assertEquals(BrowserKind.NONE, chooseBrowser(FakeProbe(null, false, false)))
    }

    /**
     * BUG-193 : « clé » n'apparaît que dans les textes du mode clé API (debug), dans ceux qui disent qu'il n'y a plus
     * de clé, et dans `about_intervals` (mis à jour par le ticket 102).
     */
    @Test
    fun `the word key only appears in key mode texts (BUG-193)`() {
        val allowed = setOf(
            "about_intervals",
            "intervals_settings_athlete_help",
            "intervals_settings_key",
            "intervals_settings_connected",
            "intervals_settings_rejected",
            "intervals_settings_unauthorized",
            "intervals_settings_save_failed",
            "intervals_settings_ok",
            "intervals_settings_invalid",
            "intervals_settings_saved_untested",
            "intervals_settings_privacy",
            "intervals_settings_pill_rejected",
            "intervals_error_unauthorized",
            "intervals_error_invalid",
            "intervals_oauth_connect_help",
            "intervals_oauth_key_removed",
            "intervals_dev_key_title",
            "intervals_dev_key_show",
            "intervals_dev_key_hide",
            "intervals_dev_key_warning"
        )
        val pattern = Regex("""<string name="([a-z0-9_]+)"[^>]*>([^<]*)</string>""")
        val withKey = File("src/main/res/values").listFiles().orEmpty()
            .filter { it.extension == "xml" }
            .flatMap { file ->
                pattern.findAll(file.readText()).map { it.groupValues[1] to it.groupValues[2] }.toList()
            }
            .filter { (_, value) -> value.contains("clé", ignoreCase = true) }
            .map { it.first }
        assertTrue("textes « clé » hors du mode clé API : ${withKey - allowed}", (withKey - allowed).isEmpty())
        assertTrue("dossier des ressources introuvable", withKey.isNotEmpty())
    }

    @Test
    fun `no WebView anywhere in the shipped app (RFC 8252)`() {
        val offenders = File("src/main").walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .filter { file -> file.readText().let { it.contains("android.webkit.WebView") || it.contains("<WebView") } }
            .map { it.path }
            .toList()
        assertTrue("WebView interdite : $offenders", offenders.isEmpty())
        assertTrue("dossier du code introuvable", File("src/main/kotlin/app/fuel/IntervalsRedirectActivity.kt").isFile)
    }
}

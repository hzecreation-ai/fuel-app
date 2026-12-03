package app.fuel.feature.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.data.secrets.SecretStore
import app.fuel.engine.Sport
import app.fuel.feature.profile.ProfileForm
import app.fuel.feature.session.IntervalsError
import app.fuel.network.common.NetworkError
import app.fuel.reminders.ReminderScheduler
import app.fuel.testing.TestClocks
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Revue + QA du ticket 078 : écrans entiers à 200 % sur 360 dp (clair et sombre, rendu natif), cibles ≥ 48 dp,
 * menu relié au coffre (pastille après « Déconnecter »), boutons « Régler » vers les bons écrans système, identifiant
 * athlète pendant une modification (BUG-150).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsJQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    /** Identifiant inventé ; aucune vraie clé dans ces tests. */
    private val athlete = "i987654"

    private val refused = ReminderDiagnostics(
        notifications = false,
        exactAlarms = false,
        batteryUnrestricted = false,
        samsung = false
    )

    private class MemorySecretStore : SecretStore {
        val values = MutableStateFlow<Map<String, String>>(emptyMap())
        override val names = MutableStateFlow<Set<String>>(emptySet())
        override val wasReset = false

        override suspend fun get(name: String) = values.value[name]

        override suspend fun put(name: String, value: String) {
            values.value = values.value + (name to value)
            names.value = values.value.keys
        }

        override suspend fun remove(name: String) {
            values.value = values.value - name
            names.value = values.value.keys
        }

        override suspend fun clear() {
            values.value = emptyMap()
            names.value = emptySet()
        }
    }

    /** Toutes les scènes de l'écran, chacune vérifiée à 200 %. */
    private val scenes: List<Pair<String, @Composable () -> Unit>> = listOf(
        "menu" to {
            SettingsScreen(
                onOpenProfile = {},
                onOpenAbout = {},
                values = SettingsMenuValues(intervalsConnected = false, reminders = ReminderHealth.Blocked)
            )
        },
        "profil" to {
            val form = ProfileForm(mainSport = Sport.CYCLING, otherSports = setOf(Sport.RUNNING), ftpText = "9999")
            ProfileContent(state = ProfileUiState(form, form), onEdit = {}, onSave = {}, onBack = {})
        },
        "intervals refusé" to {
            IntervalsSettingsContent(
                state = IntervalsSettingsState(
                    connected = true,
                    athleteId = athlete,
                    rejected = true,
                    status = IntervalsStatus.Failed(IntervalsError.of(NetworkError.Unauthorized))
                ),
                onSave = { _, _ -> },
                onTest = {},
                onDisconnect = {},
                onBack = {}
            )
        },
        "intervals non testé" to {
            IntervalsSettingsContent(
                state = IntervalsSettingsState(
                    connected = true,
                    athleteId = "0",
                    wasReset = true,
                    status = IntervalsStatus.SavedUntested(IntervalsError.of(NetworkError.Timeout))
                ),
                onSave = { _, _ -> },
                onTest = {},
                onDisconnect = {},
                onBack = {}
            )
        },
        "rappels tout refusé" to {
            RemindersSettingsContent(
                diagnostics = refused,
                testMessage = "Rappel de test prévu vers 10:01 (fiabilité réduite : jusqu'à 10 min de retard).",
                actions = RemindersSettingsActions()
            )
        },
        "rappels samsung" to {
            RemindersSettingsContent(
                diagnostics = refused.copy(samsung = true),
                testMessage = null,
                actions = RemindersSettingsActions()
            )
        },
        "montre" to { WatchHelpScreen(onBack = {}, onOpenNotificationSettings = {}) }
    )

    @Test
    @Config(qualifiers = "w360dp-h4000dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `at 200 percent on 360 dp in light theme no text is cut and every target is 48 dp`() = scenesAt200(false)

    @Test
    @Config(qualifiers = "w360dp-h4000dp-night")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `at 200 percent on 360 dp in dark theme no text is cut and every target is 48 dp`() = scenesAt200(true)

    private fun scenesAt200(dark: Boolean) {
        var current by mutableIntStateOf(0)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme(darkTheme = dark) { Surface { scenes[current].second() } }
            }
        }
        val failures = mutableListOf<String>()
        scenes.indices.forEach { index ->
            current = index
            composeRule.waitForIdle()
            failures += cutTexts(scenes[index].first)
            failures += smallTargets(scenes[index].first)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun cutTexts(scene: String): List<String> = buildList {
        val nodes = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), true)
            .fetchSemanticsNodes()
        if (nodes.size < 3) add("$scene : trop peu de textes (${nodes.size})")
        nodes.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.forEach { layout ->
                val content = layout.layoutInput.text.text
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("$scene, ellipse : $content")
                if ((0 until layout.lineCount).any {
                        layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 1
                    }
                ) {
                    add("$scene, rogné en largeur : $content")
                }
                if (layout.hasVisualOverflow && layout.didOverflowHeight) add("$scene, rogné en hauteur : $content")
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    if (end in 1 until content.length && content[end - 1].isLetterOrDigit() &&
                        content[end].isLetterOrDigit()
                    ) {
                        add("$scene, mot coupé : « $content » après « ${content.substring(0, end).takeLast(12)} »")
                    }
                }
            }
        }
    }

    private fun smallTargets(scene: String): List<String> {
        val min = with(composeRule.density) { 48.dp.roundToPx() } - 1
        return composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .filter { it.size.height < min || it.size.width < min }
            .map { "$scene, cible ${it.size} : ${it.config.getOrNull(SemanticsProperties.Text)}" }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `menu pill follows the vault, disconnect empties it`() = runBlocking {
        val store = MemorySecretStore()
        val account = IntervalsAccountRepository(store)
        account.save(IntervalsCredentials(athlete, "testkey123456"))
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val scheduler = ReminderScheduler(RuntimeEnvironment.getApplication(), TestClocks.fixed()::millis)
        composeRule.setContent {
            FuelTheme {
                SettingsScreen(onOpenProfile = {
                }, onOpenAbout = {}, values = rememberSettingsMenuValues(account, scheduler))
            }
        }
        composeRule.onNodeWithText(text(R.string.settings_value_intervals_connected), useUnmergedTree = true)
            .assertExists()
        // Rien du compte (ni clé ni identifiant) dans le menu.
        composeRule.onAllNodes(
            SemanticsMatcher("affiche un secret") { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                    .any { it.text.contains(athlete) || it.text.contains("testkey") }
            },
            useUnmergedTree = true
        ).assertCountEquals(0)
        account.disconnect()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.settings_value_intervals_disconnected), useUnmergedTree = true)
            .assertExists()
        assertTrue("coffre vidé : ${store.values.value.keys}", store.values.value.isEmpty())
    }

    @Test
    @Config(qualifiers = "w411dp-h2000dp")
    fun `fix buttons open the right system screens`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val app = RuntimeEnvironment.getApplication()
        val scheduler = ReminderScheduler(app, TestClocks.fixed()::millis)
        composeRule.setContent {
            FuelTheme {
                RemindersSettingsRoute(
                    scheduler = scheduler,
                    scheduleTest = { 0L to ReminderScheduler.Mechanism.WINDOW },
                    onBack = {},
                    onOpenWatchHelp = {}
                )
            }
        }
        val started = { shadowOf(app).nextStartedActivity }
        composeRule.onNodeWithContentDescription(text(R.string.reminders_fix_for, text(R.string.reminders_perm_exact)))
            .performClick()
        val exact: Intent? = started()
        assertNotNull("alarmes exactes : aucun écran ouvert", exact)
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, exact!!.action)
        assertEquals("package:${app.packageName}", exact.dataString)
        composeRule.onNodeWithContentDescription(
            text(R.string.reminders_fix_for, text(R.string.reminders_perm_battery))
        ).performClick()
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, started()?.action)
        composeRule.onNodeWithText(text(R.string.reminders_open_app_settings)).performScrollTo().performClick()
        val details = started()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, details?.action)
        assertEquals("package:${app.packageName}", details?.dataString)
    }

    /**
     * BUG-150 (corrigé) : le champ « Identifiant athlète » ne contient jamais l'identifiant enregistré : il démarre
     * vide (rien à révéler en effaçant, rien à copier), l'identifiant actuel n'est montré que masqué en aide, et ce
     * que l'on tape le remplace entièrement. Champ laissé vide : l'identifiant enregistré est gardé.
     */
    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `editing the saved athlete id never shows most of it in clear`() {
        val saved = mutableListOf<String>()
        composeRule.setContent {
            FuelTheme {
                IntervalsSettingsContent(
                    state = IntervalsSettingsState(connected = true, athleteId = athlete),
                    onSave = { id, _ -> saved += id },
                    onTest = {},
                    onDisconnect = {},
                    onBack = {}
                )
            }
        }
        val revealing = SemanticsMatcher("affiche l'identifiant, même en partie") { node ->
            val shown = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text) +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.InputText)?.text)
            shown.any { it.contains("98765") }
        }
        composeRule.onAllNodes(revealing, useUnmergedTree = true).assertCountEquals(0)
        val field = hasSetTextAction() and hasText(text(R.string.intervals_settings_athlete))
        // Rien d'enregistré dans le champ : la saisie brute est vide.
        composeRule.onNode(
            field and SemanticsMatcher.expectValue(SemanticsProperties.InputText, AnnotatedString(""))
        ).assertExists()
        composeRule.onNodeWithText(
            text(R.string.intervals_settings_athlete_current, maskAthleteId(athlete)),
            substring = true,
            useUnmergedTree = true
        ).assertExists()

        // Clé seule remplacée, champ laissé vide : l'identifiant enregistré est gardé.
        val key = hasSetTextAction() and hasText(text(R.string.intervals_settings_key))
        composeRule.onNode(key).performTextReplacement("fake-key-for-test")
        composeRule.onNodeWithText(text(R.string.intervals_settings_save)).performScrollTo().performClick()
        // Nouvel identifiant tapé : il remplace entièrement l'ancien.
        composeRule.onNode(field).performTextReplacement("i42")
        composeRule.onNode(key).performTextReplacement("fake-key-for-test")
        composeRule.onNodeWithText(text(R.string.intervals_settings_save)).performScrollTo().performClick()
        assertEquals(listOf(athlete, "i42"), saved)
        composeRule.onAllNodes(revealing, useUnmergedTree = true).assertCountEquals(0)
    }
}

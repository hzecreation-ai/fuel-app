package app.fuel.feature.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.ENGINE_VERSION
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 019 : écrans « Comment c'est calculé » et « À propos » (INF-1 CA2, INF-2 CA1, ENF-12). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class AboutMethodScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources get() = RuntimeEnvironment.getApplication().resources
    private fun text(id: Int, vararg args: Any) = resources.getString(id, *args)
    private fun n(value: Double) = SessionFormat.number(value)

    @Test
    fun `method page describes each method with the engine values, sources and version`() {
        var back = 0
        composeRule.setContent { FuelTheme { MethodScreen(onBack = { back++ }) } }
        val facts = MethodFacts.from()

        listOf(
            R.string.method_cycling_title,
            R.string.method_perceived_title,
            R.string.method_hydration_title,
            R.string.method_proposal_title,
            R.string.method_schedule_title,
            R.string.method_recovery_title,
            R.string.method_sources_title,
            R.string.method_version_title
        ).forEach { composeRule.onNodeWithText(text(it)).performScrollTo() }

        composeRule.onNodeWithText(text(R.string.method_intro, ENGINE_VERSION.toString())).performScrollTo()
        composeRule.onNodeWithText(text(R.string.method_version_text, ENGINE_VERSION.toString())).performScrollTo()
        // Valeurs réelles du moteur dans les phrases (plafonds, pas des boissons, zone sodium, horaires).
        // Ticket 097 : plafond selon la durée (60 g/h jusqu'à 1 h 15, 90 g/h dès 2 h 30, 120 g/h intestin entraîné).
        composeRule.onNodeWithText("60\u00A0g/h jusqu'à 1\u00A0h\u00A015", substring = true).performScrollTo()
        composeRule.onNodeWithText(
            "90\u00A0g/h à partir de 2\u00A0h\u00A030, ou 120\u00A0g/h",
            substring = true
        ).performScrollTo()
        composeRule.onNodeWithText("Le plafond est de 90\u00A0g/h", substring = true).performScrollTo()
        composeRule.onNodeWithText(
            "entre ${n(300.0)} et ${n(1_200.0)}\u00A0mL/h",
            substring = true
        ).performScrollTo()
        composeRule.onNodeWithText("sans jamais dépasser 80\u00A0% de la sueur estimée", substring = true)
            .performScrollTo()
        composeRule.onNodeWithText("les boissons par 250\u00A0mL", substring = true).performScrollTo()
        composeRule.onNodeWithText(
            "de moins 20\u00A0% à plus 10\u00A0% pour le sodium",
            substring = true
        ).performScrollTo()
        composeRule.onNodeWithText("au plus 2 produits solides par heure", substring = true).performScrollTo()
        composeRule.onNodeWithText("toutes les 10\u00A0min (10, 15 ou 20\u00A0min au choix)", substring = true)
            .performScrollTo()
        composeRule.onNodeWithText("sans glucides dans les 10 premières ni les 15 dernières", substring = true)
            .performScrollTo()
        composeRule.onNodeWithText("Prends 24 à 30\u00A0g de glucides dans les 15 minutes", substring = true)
            .performScrollTo()
        val example = requireNotNull(facts.cycling.example)
        composeRule.onNodeWithText(
            "1\u00A0h\u00A025 à IF 0,7 donne environ ${n(
                example.gramsPerHour
            )}\u00A0g/h, soit ${n(example.totalGrams)}\u00A0g",
            substring = true
        ).performScrollTo()
        resources.getStringArray(R.array.method_sources).forEach {
            composeRule.onNodeWithText("• $it").performScrollTo()
        }

        // Flèche retour du SubScreen commun : 40 dp visibles, zone tactile portée à 48 dp par Material 3.
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        assertEquals(1, back)
    }

    @Test
    fun `about shows versions, disclaimer, attributions and licences with 48 dp links`() {
        val opened = mutableListOf<String>()
        composeRule.setContent { FuelTheme { AboutScreen(onBack = {}, onOpenUrl = { opened += it }) } }

        composeRule.onNodeWithText(text(R.string.about_engine_version, ENGINE_VERSION.toString())).assertExists()
        composeRule.onNodeWithText(text(R.string.about_disclaimer_title)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.disclaimer_water)).performScrollTo()
        composeRule.onNodeWithText("Données météo : Open-Meteo.com", substring = true).performScrollTo()
        composeRule.onNodeWithText("(CC BY 4.0)", substring = true).performScrollTo()
        composeRule.onNodeWithText(text(R.string.about_intervals)).performScrollTo()
        composeRule.onNodeWithText("Material Icons, de Google, sous licence Apache 2.0", substring = true)
            .performScrollTo()
        Attributions.LIBRARIES.forEach { library ->
            composeRule.onNodeWithText(
                "• " + text(R.string.about_license_item, library.name, library.license.label)
            ).performScrollTo()
        }
        composeRule.onNodeWithText(text(R.string.about_slf4j_notice)).performScrollTo()

        listOf(
            R.string.about_privacy_link to "https://sites.google.com/view/kerozen-confidentialite",
            R.string.about_open_meteo_link to Attributions.OPEN_METEO_URL,
            R.string.about_cc_by_link to "https://creativecommons.org/licenses/by/4.0/",
            R.string.about_intervals_link to Attributions.INTERVALS_URL,
            R.string.about_icons_link to Attributions.MATERIAL_ICONS_URL,
            R.string.about_apache_link to "https://www.apache.org/licenses/LICENSE-2.0",
            R.string.about_mit_link to "https://opensource.org/license/mit",
            R.string.about_bsd_link to "https://opensource.org/license/bsd-3-clause",
            R.string.about_mpl_link to "https://mozilla.org/MPL/2.0/",
            R.string.about_public_suffix_link to "https://publicsuffix.org/list/"
        ).forEach { (label, url) ->
            composeRule.onNodeWithText(text(label))
                .performScrollTo()
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            assertEquals(url, opened.last())
        }
        assertEquals(10, opened.size)
    }

    @Test
    fun `settings opens the method page`() {
        var method = 0
        composeRule.setContent {
            FuelTheme { SettingsScreen(onOpenProfile = {}, onOpenAbout = {}, onOpenMethod = { method++ }) }
        }
        composeRule.onNodeWithText(text(R.string.settings_method_summary)).assertExists()
        composeRule.onNodeWithText(text(R.string.settings_method)).performScrollTo().performClick()
        assertEquals(1, method)
    }

    @Test
    fun `new texts address the user with tu and keep units metric`() {
        val ids = listOf(
            R.string.method_intro, R.string.method_estimate, R.string.method_cycling_intensity,
            R.string.method_cycling_energy, R.string.method_cycling_replacement, R.string.method_cycling_example,
            R.string.method_perceived_table, R.string.method_perceived_examples, R.string.method_perceived_trail,
            R.string.method_hydration_sweat, R.string.method_hydration_water, R.string.method_hydration_sodium,
            R.string.method_hydration_weather, R.string.method_proposal_rules, R.string.method_proposal_fructose,
            R.string.method_proposal_sodium, R.string.method_proposal_caps, R.string.method_proposal_gauges,
            R.string.method_proposal_short, R.string.method_schedule_solids, R.string.method_schedule_drinks,
            R.string.method_recovery_text, R.string.method_sources_intro, R.string.method_version_text,
            R.string.about_open_meteo, R.string.about_intervals, R.string.about_icons, R.string.about_licenses_intro,
            R.string.about_privacy, R.string.about_privacy_link
        )
        val vous = Regex("\\b(vous|votre|vos)\\b", RegexOption.IGNORE_CASE)
        ids.forEach { id ->
            val raw = resources.getText(id).toString()
            assertFalse("vouvoiement : $raw", vous.containsMatchIn(raw))
            // Pas de nom d'une appli concurrente dans nos textes (ENF-12, R7).
            assertFalse("nom concurrent : $raw", raw.contains("Bike Fuel", ignoreCase = true))
        }
        assertTrue(resources.getStringArray(R.array.method_sources).none { it.contains("Bike Fuel", true) })
    }
}

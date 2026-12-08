package app.fuel.feature.settings

import android.content.ActivityNotFoundException
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.ProposalIssue
import app.fuel.engine.hydration.HydrationResult
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 019 : cas limites des pages « Comment c'est calculé » et « À propos » (téléphone sans navigateur,
 * police à 200 %, aucun nombre écrit en dur dans les phrases) et confrontation de deux phrases au moteur v6
 * (BUG-085).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class MethodAboutQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources get() = RuntimeEnvironment.getApplication().resources
    private fun text(id: Int, vararg args: Any) = resources.getString(id, *args)

    @Test
    fun `about without browser - every link click is swallowed, no crash`() {
        var attempts = 0
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) {
                attempts++
                throw ActivityNotFoundException("no browser")
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides noBrowser) { FuelTheme { AboutScreen(onBack = {}) } }
        }
        listOf(
            R.string.about_privacy_link,
            R.string.about_open_meteo_link,
            R.string.about_cc_by_link,
            R.string.about_intervals_link,
            R.string.about_icons_link,
            R.string.about_apache_link,
            R.string.about_mit_link,
            R.string.about_bsd_link,
            R.string.about_mpl_link,
            R.string.about_public_suffix_link
        ).forEach { composeRule.onNodeWithText(text(it)).performScrollTo().performClick() }
        composeRule.waitForIdle()
        assertEquals(10, attempts)
        // L'écran est toujours là après les échecs.
        composeRule.onNodeWithText(text(R.string.about_protobuf_notice)).performScrollTo()
    }

    @Test
    fun `about at 200 percent font - links stay at least 48 dp and the notice is reachable`() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme { AboutScreen(onBack = {}, onOpenUrl = {}) }
            }
        }
        listOf(
            R.string.about_privacy_link,
            R.string.about_open_meteo_link,
            R.string.about_intervals_link,
            R.string.about_mit_link
        ).forEach {
            composeRule.onNodeWithText(text(it)).performScrollTo().assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithText(text(R.string.about_protobuf_notice)).performScrollTo()
    }

    @Test
    fun `method page at 200 percent font scrolls to the last section`() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme { MethodScreen(onBack = {}) }
            }
        }
        composeRule.onNodeWithText(text(R.string.method_version_text, ENGINE_VERSION.toString())).performScrollTo()
    }

    @Test
    fun `method sentences contain no hard-coded number outside their placeholders`() {
        // Seules exceptions tolérées : l'échelle d'effort perçu (bornes de saisie), la définition du km-effort et les
        // durées d'exemple choisies par la page (les valeurs lues à ces durées viennent du moteur, MethodFacts).
        val allowed = listOf(
            "(de 1 à 10)",
            "plus 1\u00A0km",
            "pour 1\u00A0h",
            "pour 2\u00A0h",
            "pour 4\u00A0h",
            "2\u00A0h en tempo",
            "4\u00A0h au niveau course"
        )
        val ids = listOf(
            R.string.method_intro, R.string.method_estimate, R.string.method_cycling_intensity,
            R.string.method_cycling_energy, R.string.method_cycling_replacement, R.string.method_cycling_example,
            R.string.method_perceived_table, R.string.method_perceived_examples, R.string.method_perceived_trail,
            R.string.method_hydration_sweat, R.string.method_hydration_water, R.string.method_hydration_sodium,
            R.string.method_hydration_weather, R.string.method_proposal_rules, R.string.method_proposal_fructose,
            R.string.method_proposal_sodium, R.string.method_proposal_caps, R.string.method_proposal_gauges,
            R.string.method_proposal_short, R.string.method_schedule_solids, R.string.method_schedule_drinks,
            R.string.method_recovery_text, R.string.method_version_text
        )
        ids.forEach { id ->
            var raw = resources.getText(id).toString().replace(Regex("""%\d+\${'$'}s"""), "").replace("%%", "")
            allowed.forEach { raw = raw.replace(it, "") }
            assertTrue("nombre en dur : $raw", raw.none(Char::isDigit))
        }
    }

    // --- Confrontation au moteur v6 (BUG-085) -------------------------------------------------------------------

    /**
     * Eau et sodium d'une séance au niveau [level] (ticket 111, D1 : par `SessionEngine`, le calculateur d'eau étant
     * `internal` au moteur) : mêmes champs que l'ancienne `HydrationInput` (niveau, température, humidité 50 %,
     * profil, salinité moyenne, poids absent, pas de pic).
     */
    private fun hydration(minutes: Double, profile: SweatProfile, level: IntensityLevel, celsius: Double) = (
        SessionEngine().calculate(
            SessionInput(
                Sport.RUNNING,
                SessionIntensity.Perceived.Level(level),
                minutes,
                air = AirConditions(celsius, 50.0),
                athlete = Athlete(profile, SweatSaltiness.AVERAGE)
            )
        ) as EngineResult.Success
        ).value.hydration

    /**
     * La page dit : « si même 250 mL dépassent l'eau conseillée, aucune boisson n'est imposée » et « plafonds jamais
     * dépassés : … l'eau conseillée ». Le moteur compare en réalité le pas de 250 mL au **maximum conseillé**
     * (plafond `WATER_CEILING`), pas à l'eau conseillée : sur 45 min, sueur moyenne, facile, 20 °C, l'eau conseillée
     * est de 225 mL, le maximum de 360 mL, et la proposition impose bien une boisson de 250 mL.
     */
    @Test
    fun `engine v6 - a 250 mL drink is proposed although it exceeds the advised water (BUG-085)`() {
        val h = hydration(45.0, SweatProfile.MEDIUM, IntensityLevel.EASY, 20.0)
        val hours = 0.75
        val advisedWater = h.values.waterMlPerHour * hours
        val ceiling = h.step(StepId.WATER_CEILING)!! * hours
        assertEquals(225.0, advisedWater, 1e-6)
        assertEquals(360.0, ceiling, 1e-6)

        val water = FuelItem("water", carbsGrams = 0.0, waterMl = 750.0)
        val result = PlanComposer().proposePlan(listOf(water), CompositionTargets(hours, 0.0, h))
        val proposal = (result as EngineResult.Success).value
        assertEquals(250.0, proposal.evaluation.totals.waterMl, 1e-6)
        assertTrue(proposal.evaluation.totals.waterMl > advisedWater * 1.1)
        assertTrue(ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST !in proposal.issues)
    }

    /**
     * La page dit que le sodium « reste entre 200 et 1 500 mg/h ». Le plancher réel est
     * min(200, eau × sueur la plus salée) : par temps froid et effort très facile, avec une petite sueur, la cible
     * passe sous 200 mg/h (BUG-085, point 3).
     */
    @Test
    fun `engine v6 - sodium target can fall below the 200 mg per hour quoted by the page (BUG-085)`() {
        val h = hydration(60.0, SweatProfile.LIGHT, IntensityLevel.VERY_EASY, 0.0)
        assertTrue("sodium ${h.values.sodiumMgPerHour}", h.values.sodiumMgPerHour < 200.0)
    }

    /** Correction de BUG-085 : la page décrit les deux comportements ci-dessus fixés sur le moteur v6. */
    @Test
    fun `method page names the advised maximum and the sodium exception (BUG-085 fixed)`() {
        val short = text(R.string.method_proposal_short, "250")
        val caps = text(R.string.method_proposal_caps, "120", "1 500")
        listOf(short, caps).forEach {
            assertTrue(it, it.contains("le maximum d'eau conseillé"))
            assertTrue(it, !it.contains("l'eau conseillée"))
        }
        val sodium = text(R.string.method_hydration_sodium, "850", "200", "1 500")
        assertTrue(sodium, sodium.contains("entre 200 et 1 500\u00A0mg/h (moins si l'eau conseillée est très faible"))
        assertTrue(sodium, sodium.contains("jamais plus salé que la sueur la plus salée"))
    }

    /** Correction de BUG-086 : licences de Protocol Buffers et de la Public Suffix List présentes, avec leur avis. */
    @Test
    fun `about cites Protocol Buffers and the Public Suffix List (BUG-086 fixed)`() {
        val licenses = Attributions.LIBRARIES.associate { it.name to it.license }
        assertEquals(
            Attributions.License.BSD_3_CLAUSE,
            licenses.entries.single { it.key.startsWith("Protocol Buffers") }.value
        )
        assertEquals(
            Attributions.License.MPL_2_0,
            licenses.entries.single { it.key.startsWith("Public Suffix List") }.value
        )
        listOf("kotlinx-io", "atomicfu", "JetBrains annotations").forEach { name ->
            val cited = Attributions.LIBRARIES.any { name in it.name && it.license == Attributions.License.APACHE_2_0 }
            assertTrue(name, cited)
        }
        val notice = text(R.string.about_protobuf_notice)
        assertTrue(notice.startsWith("Copyright 2008 Google Inc. All rights reserved."))
        assertTrue(notice.contains("Redistributions in binary form must reproduce the above copyright notice"))

        composeRule.setContent { FuelTheme { AboutScreen(onBack = {}, onOpenUrl = {}) } }
        composeRule.onNodeWithText(text(R.string.about_public_suffix_source)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.about_bsd_notice_intro)).performScrollTo()
        composeRule.onNodeWithText(notice).performScrollTo()
    }
}

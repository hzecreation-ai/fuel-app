package app.fuel.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.WaterSweatBand
import app.fuel.engine.WaterSweatParameters
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-i : section « Natation » de la page « Comment c'est calculé ». Les valeurs viennent des règles du sport
 * (`rulesFor(SWIMMING)`), de l'échéancier effectif (`scheduleFor(SWIMMING)`) et de la table de sudation dans l'eau ;
 * changer un paramètre change le texte (CA1, CA3, CA4). Aucun texte sur le froid (084, CA10).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class MethodSwimmingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources get() = RuntimeEnvironment.getApplication().resources
    private val defaults = EngineParameters.DEFAULT
    private val swimming = MethodFacts.from().swimming

    private fun blocks(parameters: EngineParameters = defaults): List<MethodBlock> {
        val facts = MethodFacts.from(parameters)
        return swimmingMethodBlocks(resources, facts.swimming, facts.recovery)
    }

    private fun page(parameters: EngineParameters = defaults) = blocks(parameters).joinToString("\n") { it.text }

    private fun withSwimmingRules(transform: (SportRules) -> SportRules): EngineParameters = defaults.copy(
        sportRules =
            defaults.sportRules + (Sport.SWIMMING to transform(defaults.rulesFor(Sport.SWIMMING)))
    )

    // --- Valeurs lues dans le moteur (CA1, CA3) -------------------------------------------------------------------

    @Test
    fun `swimming facts are the engine v8 swimming rules`() = with(swimming) {
        assertEquals(90.0, minDurationForIntakesMinutes, 0.0)
        assertEquals(120.0, escortAfterMinutes!!, 0.0)
        assertEquals(60.0, carbCapGramsPerHour, 0.0)
        assertEquals(90.0, trainedGutCapGramsPerHour!!, 0.0)
        assertEquals(150.0, trainedGutAfterMinutes!!, 0.0)
        assertEquals(30.0, intervalMinutes, 0.0)
        assertEquals(20.0, minIntervalMinutes, 0.0)
        assertEquals(45.0, maxIntervalMinutes, 0.0)
        assertEquals(45.0, noCarbFirstMinutes, 0.0)
        assertEquals(15.0, noCarbLastMinutes, 0.0)
        assertEquals(60.0, firstIntakeMinutes!!, 0.0)
        assertTrue(waterAtStopsOnly)
        assertEquals(400.0, maxWaterMlPerHour!!, 0.0)
        assertEquals(0.8, maxReplacementOfSweat, 0.0)
        assertEquals(listOf(200.0, 300.0, 500.0, 800.0), sweatBands.map { it.mlPerHour })
        assertEquals(
            listOf(
                MethodFacts.BandBounds.BELOW,
                MethodFacts.BandBounds.FROM_TO,
                MethodFacts.BandBounds.ABOVE_UP_TO,
                MethodFacts.BandBounds.ABOVE
            ),
            sweatBands.map { it.bounds }
        )
        assertEquals(300.0, withoutTemperatureMlPerHour, 0.0)
        assertEquals(22.0, wetsuitFromCelsius, 0.0)
        assertEquals(500.0, wetsuitMinSweatMlPerHour, 0.0)
        assertEquals(28.0, warmWaterAboveCelsius, 0.0)
        assertEquals(24.0, wetsuitWarmWaterAboveCelsius, 0.0)
        assertEquals(0.0, beforeMealAndWaterFromMinutes!!, 0.0)
        assertEquals(MethodFacts.Snack(75.0, 30.0, 60.0, 60.0), snack)
        assertEquals(0.0, afterThirstAndMealFromMinutes!!, 0.0)
    }

    @Test
    fun `swimming facts go through rulesFor and scheduleFor, never through the common schedule (CA3)`() {
        val rules = defaults.rulesFor(Sport.SWIMMING)
        val schedule = defaults.scheduleFor(Sport.SWIMMING)
        with(swimming) {
            assertEquals(schedule.defaultIntervalMinutes, intervalMinutes, 0.0)
            assertEquals(schedule.minIntervalMinutes, minIntervalMinutes, 0.0)
            assertEquals(schedule.maxIntervalMinutes, maxIntervalMinutes, 0.0)
            assertEquals(schedule.noCarbFirstMinutes, noCarbFirstMinutes, 0.0)
            assertEquals(schedule.noCarbLastMinutes, noCarbLastMinutes, 0.0)
            assertEquals(rules.minDurationForIntakesMinutes, minDurationForIntakesMinutes, 0.0)
            assertEquals(rules.maxWaterMlPerHour, maxWaterMlPerHour)
            assertEquals(rules.escortWithoutFeedSupportAfterMinutes, escortAfterMinutes)
        }
        // Les règles communes de l'échéancier restent celles de la page (vélo, course, trail inchangés).
        val common = MethodFacts.from().schedule
        assertEquals(defaults.schedule.defaultIntervalMinutes, common.intervalMinutes, 0.0)
        assertTrue(swimming.intervalMinutes != common.intervalMinutes)
    }

    @Test
    fun `the first intake is where the engine scheduler puts it`() {
        // Intervalle 25 min, fenêtre de 45 min : créneaux 25, 50… ⇒ première prise à 50 min.
        val custom = withSwimmingRules { it.copy(intakeIntervalMinutes = 25.0) }
        assertEquals(50.0, MethodFacts.from(custom).swimming.firstIntakeMinutes!!, 0.0)
        // Sans fenêtre de début propre : fenêtre commune de 10 min ⇒ première prise au premier créneau.
        val noWindow = withSwimmingRules { it.copy(noCarbFirstMinutes = null) }
        assertEquals(30.0, MethodFacts.from(noWindow).swimming.firstIntakeMinutes!!, 0.0)
    }

    @Test
    fun `the carb cap is the lowest of the sport and method caps, as in the engine`() {
        val lowMethodCap = defaults.copy(
            perceivedEffort = defaults.perceivedEffort.copy(softCapGramsPerHour = 55.0)
        )
        with(MethodFacts.from(lowMethodCap).swimming) {
            assertEquals(55.0, carbCapGramsPerHour, 0.0)
            // « Intestin entraîné » ne relève plus rien : sa phrase disparaît.
            assertNull(trainedGutCapGramsPerHour)
        }
        val text = page(lowMethodCap)
        assertTrue(text, text.contains("plafonnés à 55 g/h"))
        assertFalse(text, text.contains("intestin entraîné » au profil"))
    }

    // --- Textes (CA1, CA2, CA4) -------------------------------------------------------------------------------

    @Test
    fun `default texts quote the engine values`() {
        val text = page()
        listOf(
            "si la séance dure plus de 1 h 30 (à 1 h 30 pile, rien n'est prévu pendant). Chaque prise",
            "En eau libre, au-delà de 2 h sans ravitaillement, l'appli te conseille de prévoir un accompagnateur.",
            "plafonnés à 60 g/h",
            "le plafond monte à 90 g/h, seulement au-delà de 2 h 30.",
            "toutes les 30 min, réglable de 20 à 45 min dans le plan",
            "Aucune prise avant 45 min de nage ni dans les 15 dernières minutes.",
            "la première prise tombe à 1 h de nage.",
            "L'eau et le sel suivent ces mêmes arrêts",
            "d'au plus 400 mL/h et ne dépasse jamais 80 % de ta perte de sueur estimée",
            "Moins de 18 °C : 200 mL/h",
            "De 18 à 24 °C : 300 mL/h",
            "Plus de 24 et jusqu'à 28 °C : 500 mL/h",
            "Plus de 28 °C : 800 mL/h",
            "à partir de 22 °C, la perte retenue est d'au moins 500 mL/h. Sans température saisie : " +
                "300 mL/h",
            "Au-delà de 28 °C, ou de 24 °C avec la combinaison",
            "Avant une séance de 1 h 15 ou plus : une collation de 30 à 60 g de glucides dans les " +
                "60 min avant.",
            "Après : 24 à 30 g de glucides dans les 15 min qui suivent.",
            // Ticket 119 : le statut cite le plafond par arrêt [P], et T7 a son paragraphe.
            "Choix de l'appli : le seuil de 1 h 30, le plafond de 60 g/h, celui de 60 g et 300 mL par arrêt, " +
                "la durée à partir de laquelle « intestin entraîné » joue, le rythme de 30 min",
            "Chaque arrêt se prend d'un coup, en faisant du surplace : au plus 60 g de glucides et 300 mL à " +
                "boire par arrêt. Quand la séance compte peu d'arrêts, la cible est réduite pour respecter cette " +
                "limite, même avec l'intestin entraîné.",
            "diététicien du sport",
            // Relecture du PO (09/12) : effet du tableau, table sans combinaison, intervalle, points qui changent.
            "qu'en course à pied et en trail (une séance facile reçoit donc peu), et plafonnés",
            "Ces valeurs valent sans combinaison. Avec la combinaison",
            "cet intervalle remplace celui de ton profil",
            "(horaires des prises, boissons en continu, estimation de la sueur, plafond des glucides)"
        ).forEach { assertTrue("absent : $it\n$text", text.contains(it)) }
        // Conseils avant / après : les mêmes textes que le résultat de la séance (084-f), toutes les séances.
        listOf(
            R.string.engine_advice_before_carb_meal,
            R.string.engine_advice_before_water_glass,
            R.string.engine_advice_after_drink_to_thirst,
            R.string.engine_advice_after_usual_meal
        ).forEach { id ->
            assertTrue(blocks().contains(MethodBlock.Bullet(resources.getString(id))))
        }
        // Le statut est un bloc à part (InfoBlock), le dernier de la section.
        assertTrue(blocks().last() is MethodBlock.Status)
    }

    @Test
    fun `changing a swimming parameter changes the text (CA4)`() {
        val custom = withSwimmingRules {
            it.copy(
                minDurationForIntakesMinutes = 100.0,
                carbSoftCapGramsPerHour = 50.0,
                trainedGutCarbSoftCapGramsPerHour = 80.0,
                trainedGutCarbSoftCapAfterMinutes = 180.0,
                intakeIntervalMinutes = 25.0,
                maxWaterMlPerHour = 350.0,
                escortWithoutFeedSupportAfterMinutes = 150.0,
                beforeCarbSnack = it.beforeCarbSnack!!.copy(fromMinutes = 90.0, maxCarbGrams = 50.0),
                maxCarbsPerIntakeGrams = 45.0,
                maxWaterPerIntakeMl = 250.0
            )
        }.let { p ->
            p.copy(
                hydration = p.hydration.copy(
                    waterSweat = WaterSweatParameters(
                        bands = listOf(WaterSweatBand(250.0, upToCelsius = 20.0), WaterSweatBand(600.0)),
                        withoutTemperatureMlPerHour = 250.0,
                        warmWaterAboveCelsius = 29.5
                    )
                )
            )
        }
        val text = page(custom)
        listOf(
            "dure plus de 1 h 40 (à",
            "au-delà de 2 h 30 sans ravitaillement",
            "plafonnés à 50 g/h",
            "le plafond monte à 80 g/h, seulement au-delà de 3 h.",
            "toutes les 25 min",
            "la première prise tombe à 50 min de nage.",
            "d'au plus 350 mL/h",
            "Jusqu'à 20 °C : 250 mL/h",
            "Plus de 20 °C : 600 mL/h",
            "Sans température saisie : 250 mL/h",
            "Au-delà de 29,5 °C",
            "Avant une séance de 1 h 30 ou plus : une collation de 30 à 50 g",
            "le seuil de 1 h 40, le plafond de 50 g/h, celui de 45 g et 250 mL par arrêt, la durée à partir de " +
                "laquelle « intestin entraîné » joue, le rythme de 25 min",
            "au plus 45 g de glucides et 250 mL à boire par arrêt"
        ).forEach { assertTrue("absent : $it\n$text", text.contains(it)) }
        assertFalse(text.contains("60 g/h"))
        assertFalse(text.contains("400 mL/h"))
    }

    @Test
    fun `a rule missing from the parameters removes its sentence`() {
        val bare = withSwimmingRules {
            it.copy(
                escortWithoutFeedSupportAfterMinutes = null,
                trainedGutCarbSoftCapAfterMinutes = null,
                maxWaterMlPerHour = null,
                beforeMealAndWaterFromMinutes = 60.0,
                beforeCarbSnack = null,
                afterThirstAndMealFromMinutes = null,
                continuousHydration = true,
                maxCarbsPerIntakeGrams = null,
                maxWaterPerIntakeMl = null
            )
        }
        val text = page(bare)
        assertFalse(text.contains("prévoir un accompagnateur"))
        assertTrue(text.contains("le plafond monte à 90 g/h."))
        assertTrue(text.contains("la boisson ne dépasse jamais 80 % de ta perte"))
        assertFalse(text.contains("collation de 30"))
        assertFalse(text.contains("L'eau et le sel suivent ces mêmes arrêts"))
        val before = resources.getString(R.string.engine_advice_before_carb_meal)
        assertTrue(text.contains("$before Seulement pour une séance de 1 h ou plus."))
        assertFalse(text.contains(resources.getString(R.string.engine_advice_after_usual_meal)))
        // Ticket 119 : sans plafond par arrêt, ni T7 ni sa mention dans le statut.
        assertFalse(text.contains("par arrêt"))
        assertTrue(text.contains("le plafond de 60 g/h, la durée à partir de laquelle"))
    }

    @Test
    fun `every band shape has its label`() {
        fun band(low: Double?, lowIn: Boolean, high: Double?, highIn: Boolean) =
            bandLabel(resources, MethodFacts.SweatBand(low, lowIn, high, highIn, 300.0))
        assertEquals("Toute température", band(null, false, null, false))
        assertEquals("Moins de 18 °C", band(null, false, 18.0, false))
        assertEquals("Jusqu'à 18 °C", band(null, false, 18.0, true))
        assertEquals("Plus de 28 °C", band(28.0, false, null, false))
        assertEquals("28 °C et plus", band(28.0, true, null, false))
        assertEquals("De 18 à 24 °C", band(18.0, true, 24.0, true))
        assertEquals("De 18 à moins de 24 °C", band(18.0, true, 24.0, false))
        assertEquals("Plus de 24 et jusqu'à 28 °C", band(24.0, false, 28.0, true))
        assertEquals("Plus de 24 et moins de 28,5 °C", band(24.0, false, 28.5, false))
        // Bornes déduites des paliers du moteur : un palier exclusif ouvre le suivant en « de » (incluse).
        val bands = MethodFacts.sweatBands(
            listOf(
                WaterSweatBand(200.0, 18.0, upToInclusive = false),
                WaterSweatBand(300.0, 24.0),
                WaterSweatBand(500.0)
            )
        )
        assertEquals(
            listOf(MethodFacts.BandBounds.BELOW, MethodFacts.BandBounds.FROM_TO, MethodFacts.BandBounds.ABOVE),
            bands.map { it.bounds }
        )
    }

    @Test
    fun `swimming texts address the user with tu, quote no hard-coded number and never talk about cold (CA10)`() {
        val vous = Regex("\\b(vous|votre|vos)\\b", RegexOption.IGNORE_CASE)
        val cold = Regex("froid|hypotherm|désorient|frisson|grelott", RegexOption.IGNORE_CASE)
        val ids = listOf(
            R.string.method_swimming_title, R.string.method_swimming_intro, R.string.method_swimming_pool,
            R.string.method_swimming_open_water, R.string.method_swimming_no_feed, R.string.method_swimming_escort,
            R.string.method_swimming_carbs, R.string.method_swimming_trained_gut,
            R.string.method_swimming_trained_gut_any_duration, R.string.method_swimming_carbs_sources,
            R.string.method_swimming_rhythm, R.string.method_swimming_first_intake,
            R.string.method_swimming_water_at_stops, R.string.method_swimming_water,
            R.string.method_swimming_water_no_cap, R.string.method_swimming_sweat, R.string.method_swimming_band_line,
            R.string.method_swimming_band_any, R.string.method_swimming_band_below, R.string.method_swimming_band_up_to,
            R.string.method_swimming_band_above, R.string.method_swimming_band_from,
            R.string.method_swimming_band_from_to, R.string.method_swimming_band_from_below,
            R.string.method_swimming_band_above_up_to, R.string.method_swimming_band_above_below,
            R.string.method_swimming_sweat_wetsuit, R.string.method_swimming_warm,
            R.string.method_swimming_advice_intro, R.string.method_swimming_advice_from,
            R.string.method_swimming_advice_snack, R.string.method_swimming_advice_recovery,
            R.string.method_swimming_status, R.string.method_swimming_status_without_intake_cap,
            R.string.method_swimming_per_intake
        )
        // Seules dates tolérées : les années des publications citées.
        val years = Regex("""\b(19|20)\d\d\b""")
        ids.forEach { id ->
            val raw = resources.getText(id).toString()
            assertFalse("vouvoiement : $raw", vous.containsMatchIn(raw))
            assertFalse("froid (CA10) : $raw", cold.containsMatchIn(raw))
            assertFalse("nom concurrent : $raw", raw.contains("Bike Fuel", ignoreCase = true))
            val bare = years.replace(raw.replace(Regex("""%\d+\${'$'}s"""), "").replace("%%", ""), "")
            assertTrue("nombre en dur : $raw", bare.none(Char::isDigit))
        }
        val sources = resources.getStringArray(R.array.method_swimming_sources).toList()
        assertEquals(4, sources.size)
        assertTrue(sources.none { cold.containsMatchIn(it) || it.contains("Bike Fuel", true) })
        assertTrue(blocks().none { cold.containsMatchIn(it.text) })
    }

    // --- Écran ----------------------------------------------------------------------------------------------------

    @Test
    fun `the swimming section is always shown, swimming being visible (ticket 084-j, end of D6)`() {
        composeRule.setContent { FuelTheme { MethodScreen(onBack = {}) } }
        composeRule.onNodeWithText(resources.getString(R.string.method_swimming_title)).performScrollTo()
        composeRule.onNodeWithText(resources.getString(R.string.method_swimming_pool)).performScrollTo()
        resources.getStringArray(R.array.method_swimming_sources).forEach {
            composeRule.onNodeWithText("• $it").performScrollTo()
        }
        composeRule.onNodeWithText(resources.getString(R.string.method_version_title)).performScrollTo()
    }

    @Test
    fun `the swimming section shows every block and its sources`() {
        composeRule.setContent { FuelTheme { MethodScreen(onBack = {}) } }
        composeRule.onNodeWithText(resources.getString(R.string.method_swimming_title)).performScrollTo()
        blocks().forEach { block ->
            val shown = if (block is MethodBlock.Bullet) "• ${block.text}" else block.text
            composeRule.onNodeWithText(shown).performScrollTo()
        }
        resources.getStringArray(R.array.method_swimming_sources).forEach {
            composeRule.onNodeWithText("• $it").performScrollTo()
        }
        // Les sections communes restent là.
        composeRule.onNodeWithText(resources.getString(R.string.method_recovery_title)).performScrollTo()
        composeRule.onNodeWithText(resources.getString(R.string.method_version_title)).performScrollTo()
    }

    @Test
    fun `the swimming section scrolls to its status at 200 percent font`() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme { MethodScreen(onBack = {}) }
            }
        }
        composeRule.onNodeWithText(blocks().last().text).performScrollTo()
        composeRule.onNodeWithText("• " + resources.getStringArray(R.array.method_swimming_sources).last())
            .performScrollTo()
    }
}

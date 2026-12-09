package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-f : écran du résultat et détail du calcul d'une séance de natation (CA1 à CA5), sur 360 × 780 dp. Tout
 * vient du résultat du moteur ; aucune température de l'air ni humidité n'est affichée pour un sport d'eau.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SwimmingResultScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources = RuntimeEnvironment.getApplication().resources
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private fun text(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)

    private fun swim(
        minutes: Double,
        venue: WaterVenue,
        feedSupport: Boolean = false,
        waterTemperature: Double? = null,
        wetsuit: Boolean = false,
        level: IntensityLevel = IntensityLevel.TEMPO
    ): SessionCalculation = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = waterSport,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = minutes,
                level = level,
                bodyMassKg = 70.0,
                waterVenue = venue,
                waterTemperatureCelsius = waterTemperature,
                wetsuit = wetsuit,
                feedSupport = feedSupport
            )
        ) as SessionOutcome.Success
        ).calculation

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme { Surface { content() } } }
    }

    private fun result(
        calculation: SessionCalculation,
        saveStatus: SaveStatus = SaveStatus.NEW,
        onCompose: (() -> Unit)? = null,
        onEdit: () -> Unit = {},
        source: ResultSource? = null
    ) = show {
        ResultContent(
            calculation,
            saveStatus,
            saving = false,
            onBack = {},
            onDetail = {},
            onSave = {},
            onCompose = onCompose,
            source = source,
            onEditParameters = onEdit
        )
    }

    private fun assertShown(value: String) = composeRule.onNodeWithText(value, substring = true).performScrollTo()

    private fun assertAbsent(value: String) =
        composeRule.onAllNodesWithText(value, substring = true, useUnmergedTree = true).assertCountEquals(0)

    /** Aucun mot de l'air ni du profil de sudation (notes des revues du 084-b et du 084-e). */
    private fun assertNoAirConditions() {
        listOf("humidité", "Météo", "météo inconnue", "transpiration moyenne", "Poids retenu").forEach(::assertAbsent)
    }

    @Test
    fun `pool 60 min - nothing to take, reason, zero line, advice, no gauge nor ravito (CA1, CA2)`() {
        val pool = swim(60.0, WaterVenue.POOL)
        result(pool, SaveStatus.SAVED, onCompose = {})

        composeRule.onNodeWithText(text(R.string.result_nothing_during)).assertIsDisplayed()
        assertShown(text(R.string.result_nothing_during_no_feed_possible))
        assertShown("0 g glucides")
        assertShown(text(R.string.result_advice_carb_meal_action))
        assertShown(text(R.string.result_advice_water_glass_action))
        assertShown(text(R.string.result_advice_drink_to_thirst_action))
        assertShown(text(R.string.result_advice_usual_meal_action))
        assertShown("24 à 30 g de glucides")
        assertAbsent(text(R.string.result_advice_carb_snack_action, "30", "60"))
        // Ni totem (« au total »), ni « Composer le ravito » ; « Modifier » seul une fois enregistrée.
        assertAbsent(text(R.string.result_j_total_caption))
        assertAbsent(text(R.string.home_compose))
        composeRule.onNodeWithText(text(R.string.result_j_edit)).assertIsEnabled()
        assertNoAirConditions()
    }

    @Test
    fun `a saved session without intakes offers Modifier only, which opens the form (CA1)`() {
        var edited = 0
        result(swim(60.0, WaterVenue.POOL), SaveStatus.SAVED, onCompose = {}, onEdit = { edited++ })

        // La pastille « Séance enregistrée » reste ; plus de bouton « Séance enregistrée » désactivé.
        composeRule.onAllNodesWithText(text(R.string.result_saved)).assertCountEquals(1)
        composeRule.onAllNodesWithText(text(R.string.result_j_edit)).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.result_j_edit)).performClick()
        assertEquals(1, edited)
    }

    @Test
    fun `open water 3 h without feed support - reason, escort, warm water, no zero line (CA1, CA2 bis, CA3)`() {
        val open = swim(180.0, WaterVenue.OPEN_WATER, waterTemperature = 27.0, wetsuit = true)
        result(open)

        assertShown(text(R.string.result_nothing_during_no_feed_support))
        assertShown(WarningCode.WARM_WATER.text(resources))
        assertShown("prévois un accompagnateur")
        assertShown("· " + text(R.string.result_feed_support_none))
        assertShown(text(R.string.result_advice_carb_snack_action, "30", "60"))
        assertAbsent("0 g glucides")
        assertAbsent(text(R.string.result_j_total_caption))
        assertNoAirConditions()
    }

    @Test
    fun `open water 2 h without feed support has no escort message (CA3)`() {
        result(swim(120.0, WaterVenue.OPEN_WATER))

        assertShown(text(R.string.result_nothing_during_no_feed_support))
        assertAbsent("prévois un accompagnateur")
    }

    @Test
    fun `open water 3 h with feed support - totem, capped caption, water line, advice (CA4)`() {
        val fed =
            swim(
                180.0,
                WaterVenue.OPEN_WATER,
                feedSupport = true,
                waterTemperature = 22.0,
                level = IntensityLevel.THRESHOLD
            )
        result(fed, SaveStatus.SAVED, onCompose = {})

        assertAbsent(text(R.string.result_nothing_during))
        assertShown(text(R.string.result_capped_caption, "60"))
        assertShown(text(R.string.result_feed_support_planned))
        // Bouton de la barre d'action fixe (hors de la zone qui défile).
        composeRule.onNodeWithText(text(R.string.home_compose)).assertIsDisplayed()
        assertShown(text(R.string.result_advice_carb_snack_action, "30", "60"))
        assertShown(text(R.string.result_advice_usual_meal_action))
        assertNoAirConditions()
    }

    @Test
    fun `a swimming session from Intervals shows its source line but never the air weather (084-e review)`() {
        val pool = swim(60.0, WaterVenue.POOL)
        val weather = mutableStateOf(WeatherSource.NONE)
        show {
            ResultContent(
                pool,
                SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                source = ResultSource("Bassin du matin", null, weather.value)
            )
        }
        listOf(WeatherSource.NONE, WeatherSource.AUTO).forEach { source ->
            weather.value = source
            composeRule.waitForIdle()
            assertShown(text(R.string.result_j_from_intervals, text(R.string.intervals_no_start)))
            assertNoAirConditions()
        }
    }

    @Test
    fun `detail of a session without intakes - duration, sweat estimated from the water, expected loss (CA5)`() {
        val pool = swim(60.0, WaterVenue.POOL)
        show { DetailContent(pool, onBack = {}) }

        assertShown(text(R.string.engine_step_duration))
        assertShown(text(R.string.engine_step_sweat_rate))
        assertShown("Estimation moyenne d'après l'eau")
        assertShown(text(R.string.engine_step_expected_body_mass_loss))
        assertShown(text(R.string.method_nothing_during))
        assertShown(text(R.string.method_sweat_in_water))
        // Sans prise, aucune eau conseillée : pas de phrase sur sa limite.
        assertAbsent("L'eau conseillée")
        listOf(
            R.string.engine_step_soft_cap,
            R.string.engine_step_water_floor,
            R.string.engine_step_water_target_per_hour,
            R.string.engine_step_temperature,
            R.string.engine_step_relative_humidity,
            R.string.engine_step_water_sweat_rate,
            R.string.method_hydration,
            R.string.method_perceived
        ).forEach { assertAbsent(text(it)) }
        assertNoAirConditions()
    }

    @Test
    fun `detail with feed support - cap and its origin, water cap, sweat from the water (CA4, CA5)`() {
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true, waterTemperature = 22.0)
        show { DetailContent(fed, onBack = {}) }

        assertShown("Plafond propre au sport")
        assertShown("« intestin entraîné » ne le relève qu'au-delà de")
        assertShown(text(R.string.detail_sport_water_cap))
        assertShown(text(R.string.detail_sport_water_cap_not_reached))
        assertShown("Estimation moyenne d'après l'eau")
        assertShown("Eau et sodium : dans l'eau")
        // Méthode des glucides propre à la natation, jamais le texte commun (90 g/h, trail).
        assertShown("Sans mesure de puissance")
        assertAbsent(text(R.string.method_perceived))
        assertAbsent(text(R.string.engine_step_temperature))
        assertAbsent(text(R.string.engine_step_relative_humidity))
        assertNoAirConditions()
        composeRule.onAllNodes(hasText(text(R.string.method_hydration))).assertCountEquals(0)
    }
}

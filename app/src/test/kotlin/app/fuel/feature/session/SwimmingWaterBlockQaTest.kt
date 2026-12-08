package app.fuel.feature.session

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionForm
import app.fuel.domain.StartDay
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.ui.theme.FuelTheme
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Revue + QA du 084-e : le bloc « Conditions de l'eau » forcé déplié par une erreur sur la température de l'eau doit
 * rester déplié quand le sportif corrige la valeur. Le ViewModel efface les erreurs du moteur à chaque saisie
 * (`NewSessionViewModel.edit`) : le test fait de même.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingWaterBlockQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    @Ignore("BUG-204 : le bloc se replie pendant la correction de la température de l'eau")
    @Test
    fun `correcting an out of range water temperature keeps the block unfolded (BUG-204)`() {
        // Bloc replié par le sportif après la saisie de 45, puis « Calculer » : erreur du moteur, bloc forcé déplié.
        val form = SessionForm(
            sport = waterSport,
            intensityMode = IntensityMode.LEVEL,
            startDay = StartDay.TOMORROW,
            startTimeText = "07:00",
            durationHoursText = "1",
            durationMinutesText = "0",
            waterVenue = WaterVenue.POOL,
            waterTemperatureText = "45"
        )
        val state = mutableStateOf(
            NewSessionUiState(
                profile = UserProfile(ftpW = 210),
                form = form,
                pristineForm = form,
                showErrors = true,
                engineErrors = listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE)
            )
        )
        composeRule.setContent {
            FuelTheme {
                SessionFormContent(
                    state = state.value,
                    // Comme `NewSessionViewModel.edit` : la saisie efface les erreurs du moteur.
                    onEdit = { change ->
                        state.value = state.value.copy(form = change(state.value.form!!), engineErrors = emptyList())
                    },
                    onSport = {},
                    onCalculate = {},
                    onBack = {}
                )
            }
        }
        val label = app.getString(R.string.session_water_temperature)
        composeRule.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextReplacement("4")
        composeRule.waitForIdle()
        // Attendu : le champ reste affiché pour finir la saisie (« 4 » → « 24 »).
        composeRule.onNode(hasText(label) and hasSetTextAction()).assertExists()
    }
}

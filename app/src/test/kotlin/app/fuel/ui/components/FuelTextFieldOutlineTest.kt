package app.fuel.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.fuel.ui.theme.FuelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `errorOutline` (ticket 075) : contour d'erreur seul, pour le second champ d'une même donnée ; la phrase et l'état
 * d'erreur restent sur le premier champ (pas d'annonce en double, pas d'icône sans phrase).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelTextFieldOutlineTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `outline only adds neither message, icon nor error state`() {
        composeRule.setContent {
            FuelTheme {
                Column {
                    FuelNumberField(value = "", onValueChange = {}, label = "Heures", error = "Champ obligatoire.")
                    FuelNumberField(
                        value = "30",
                        onValueChange = {},
                        label = "Minutes",
                        errorOutline = true,
                        modifier = Modifier.testTag("minutes")
                    )
                }
            }
        }
        composeRule.onNodeWithText("Heures").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNodeWithTag("minutes").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText("Champ obligatoire.").assertExists()
    }
}

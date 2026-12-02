package app.fuel.ui.components

import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ticket 073 : ligne d'un groupe connecté au contenu libre (cliquable, ≥ 56 dp, textes fusionnés). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SegmentedItemContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun `a content row is one button holding all its texts, at least 56 dp high`() {
        var clicks = 0
        composeRule.setContent {
            FuelTheme {
                Surface {
                    SegmentedGroup {
                        SegmentedItem(position = SegmentPosition.Single, onClick = { clicks++ }) {
                            Text("Gel citron")
                            Text("Gel · Modèle")
                        }
                    }
                }
            }
        }

        val row = composeRule.onNode(hasText("Gel citron") and hasText("Gel · Modèle") and isButton)
        val bounds = row.getBoundsInRoot()
        assertTrue(bounds.bottom - bounds.top >= 56.dp)
        row.performClick()
        assertTrue(clicks == 1)
    }
}

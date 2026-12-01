package app.fuel.testing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ticket 020 : l'audit d'accessibilité trouve bien les écarts qu'il doit trouver, et seulement eux. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccessibilityAuditRulesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var density: Density

    private fun violations(content: @androidx.compose.runtime.Composable () -> Unit): List<String> {
        composeRule.setContent {
            density = LocalDensity.current
            Column { content() }
        }
        return AccessibilityAudit.violations(composeRule, density).map { it.rule }
    }

    @Test
    fun `labelled Material buttons pass, the 40 dp icon button counts its 48 dp touch area`() {
        val found = violations {
            Button(onClick = {}) { Text("Enregistrer") }
            IconButton(onClick = {}) { Icon(painterResource(R.drawable.ic_add), contentDescription = "Ajouter") }
        }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun `an icon button without description has no label`() {
        val found = violations {
            IconButton(onClick = {}) { Icon(painterResource(R.drawable.ic_add), contentDescription = null) }
        }
        assertEquals(listOf("sans libellé"), found)
    }

    @Test
    fun `a 24 dp clickable box is too small and has no label`() {
        val found = violations { Box(Modifier.size(24.dp).clickable {}) }
        assertEquals(listOf("sans libellé", "cible < 48 dp"), found)
    }

    @Test
    fun `a described image without action passes, an image without description is not audited`() {
        val found = violations {
            Icon(painterResource(R.drawable.ic_add), contentDescription = "Ajout")
            Icon(painterResource(R.drawable.ic_add), contentDescription = null)
        }
        assertEquals(emptyList<String>(), found)
    }
}

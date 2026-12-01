package app.fuel.ui.components

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import app.fuel.ui.theme.FuelTheme

/**
 * Affiche plusieurs contenus successifs dans le même test (le contenu d'une activité ne se pose qu'une fois) :
 * thème clair ou sombre, puis contenu.
 */
internal class KitTestHost(private val rule: ComposeContentTestRule) {
    private var started = false
    private val dark = mutableStateOf(false)
    private val body = mutableStateOf<@Composable () -> Unit>({})

    fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        this.dark.value = dark
        body.value = content
        if (!started) {
            started = true
            rule.setContent { FuelTheme(darkTheme = this.dark.value) { Surface { body.value() } } }
        }
        rule.waitForIdle()
    }
}

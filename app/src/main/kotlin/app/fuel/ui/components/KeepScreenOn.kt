package app.fuel.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Écran maintenu allumé tant que l'appelant est affiché et [enabled] (ticket 084-g : carte accompagnateur et séance de
 * natation démarrée, maquette 084-a point 6) ; rétabli en sortie.
 */
@Composable
fun KeepScreenOn(enabled: Boolean = true) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        val previous = view.keepScreenOn
        if (enabled) view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
}

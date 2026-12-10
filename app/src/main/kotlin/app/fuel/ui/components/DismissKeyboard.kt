package app.fuel.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/**
 * BUG-055 : ferme le clavier (focus retiré du champ saisi). Ouvert, il masque la barre d'onglets : un appui sur
 * « Accueil » tombait sur le clavier.
 */
@Composable
fun rememberDismissKeyboard(): () -> Unit {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return remember(focusManager, keyboard) {
        {
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }
}

/**
 * BUG-055 : [onTap] sur un appui hors des éléments interactifs du conteneur (zone vide, texte, carte). Les champs,
 * boutons et autres éléments cliquables gardent leur appui : ils le consomment avant ce gestionnaire.
 */
fun Modifier.onTapOutside(onTap: () -> Unit): Modifier = pointerInput(onTap) { detectTapGestures(onTap = { onTap() }) }

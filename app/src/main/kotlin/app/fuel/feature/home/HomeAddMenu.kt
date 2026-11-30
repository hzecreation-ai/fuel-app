package app.fuel.feature.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.LocalFuelPalette

/** Élément du menu du bouton « + » de l'accueil (ticket 033, CA3) : libellé, icône et action. */
data class HomeAddItem(@StringRes val labelRes: Int, @DrawableRes val iconRes: Int, val onClick: () -> Unit)

/**
 * Éléments du menu « + » (CA3) : une liste, pour en ajouter d'autres plus tard sans refonte. Pour l'instant
 * « Séance » seulement, qui mène au même écran que le bouton « Nouvelle séance » de l'accueil (CA2).
 */
fun homeAddItems(onNewSession: () -> Unit): List<HomeAddItem> = listOf(
    HomeAddItem(R.string.home_add_session, R.drawable.ic_session, onNewSession)
)

/**
 * Bouton flottant « + » de l'accueil (CA1) et son menu ancré (CA2). Le menu se ferme au choix d'un élément, au
 * retour système ou à un appui hors du menu (comportement par défaut du `DropdownMenu` Material 3).
 */
@Composable
fun HomeAddButton(items: List<HomeAddItem>, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        FloatingActionButton(
            onClick = { expanded = true },
            containerColor = palette.primary,
            contentColor = palette.onPrimary
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.home_add))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.surface
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(stringResource(item.labelRes), style = MaterialTheme.typography.bodyLarge) },
                    leadingIcon = { Icon(painterResource(item.iconRes), contentDescription = null) },
                    onClick = {
                        expanded = false
                        item.onClick()
                    },
                    colors = MenuDefaults.itemColors(
                        textColor = palette.onSurface,
                        leadingIconColor = palette.primary
                    ),
                    modifier = Modifier.heightIn(min = MIN_ITEM_HEIGHT)
                )
            }
        }
    }
}

private val MIN_ITEM_HEIGHT = 48.dp

/** Durée de l'apparition ou de la disparition du « + » (ticket 038, CA2 : animation courte). */
internal const val ADD_BUTTON_ANIMATION_MS = 150

/**
 * Ticket 038, CA2 : le « + » n'est affiché que si « Nouvelle séance » est connu et hors de la zone affichée. Tant que
 * le bouton n'est pas encore placé (`null`), le « + » reste masqué : sur un accueil court, il n'apparaît jamais.
 */
internal fun isAddButtonShown(newSessionVisible: Boolean?): Boolean = newSessionVisible == false

/** Partie visible d'un élément (bornes déjà rognées par ses parents, dont la zone de défilement) : non vide. */
internal fun Rect.isPartlyShown(): Boolean = width > 0f && height > 0f

/**
 * « + » de l'accueil affiché ou masqué selon [shown] (ticket 038), par un fondu et une mise à l'échelle courts.
 * [shown] est lu ici seulement : un changement ne recompose que ce bouton, pas tout l'accueil.
 */
@Composable
fun ContextualHomeAddButton(shown: () -> Boolean, items: List<HomeAddItem>, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = shown(),
        enter = fadeIn(tween(ADD_BUTTON_ANIMATION_MS)) + scaleIn(tween(ADD_BUTTON_ANIMATION_MS)),
        exit = fadeOut(tween(ADD_BUTTON_ANIMATION_MS)) + scaleOut(tween(ADD_BUTTON_ANIMATION_MS)),
        modifier = modifier
    ) {
        HomeAddButton(items)
    }
}

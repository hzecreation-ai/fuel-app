package app.fuel.feature.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.LocalFuelPalette

/** Élément du menu du bouton « + » de l'accueil (ticket 033, CA3) : libellé, icône et action. */
data class HomeAddItem(@StringRes val labelRes: Int, @DrawableRes val iconRes: Int, val onClick: () -> Unit)

/**
 * Éléments du menu « + » (CA3) : une liste, pour en ajouter d'autres plus tard sans refonte. Pour l'instant
 * « Séance » seulement, qui mène au même écran que « Nouvelle séance » des accès rapides (CA2).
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

/** Marge basse de la liste de l'accueil : le bouton (56 dp) et ses marges (16 dp) ne masquent rien (CA1). */
internal val HOME_FAB_CLEARANCE = 88.dp

package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/**
 * Hauteur à réserver en fin de liste sous la barre flottante (ADR 009 J4) : fournie par `MainScaffold` aux 4 écrans
 * racines, 0 ailleurs. Chaque écran racine l'ajoute à la marge de fin de sa liste.
 */
val LocalBottomBarClearance = compositionLocalOf<Dp> { 0.dp }

/** Un onglet de la barre flottante : libellé (déjà traduit), icône décorative, état et action. */
data class FloatingNavTab(
    val label: String,
    @DrawableRes val iconRes: Int,
    val selected: Boolean,
    val onClick: () -> Unit
)

/**
 * Barre d'onglets flottante de la direction J (`docs/design/024-j-specs.md` §2, ticket 062) : onglets dans une pilule
 * (icône 24 dans un indicateur 56 × 32, libellé 12 sp ; onglet actif : indicateur plein et libellé gras, repérable
 * sans la couleur), et bouton « + » accolé ([addDescription], [onAdd]). Échelle de police plafonnée à 130 % : la
 * barre garde sa hauteur, les écrans redisent tout en clair. Chaque onglet est une cible ≥ 48 dp de rôle « onglet ».
 */
@Composable
fun FloatingNavBar(
    tabs: List<FloatingNavTab>,
    addDescription: String,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val capped = Density(density.density, density.fontScale.coerceAtMost(MAX_FONT_SCALE))
    CompositionLocalProvider(LocalDensity provides capped) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = FuelDimens.screenMargin)
        ) {
            NavPill(tabs, Modifier.weight(1f))
            Spacer(Modifier.width(FuelDimens.targetGap))
            AddButton(addDescription, onAdd)
        }
    }
}

@Composable
private fun NavPill(tabs: List<FloatingNavTab>, modifier: Modifier) {
    val palette = LocalFuelPalette.current
    Surface(
        shape = FuelShapes.outer,
        color = palette.surfaceContainerHigh,
        contentColor = palette.onSurface,
        shadowElevation = FuelDimens.floatingElevation,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = FuelDimens.floatingBarHeight)
                .selectableGroup()
        ) {
            tabs.forEach { tab -> NavTab(tab, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun NavTab(tab: FloatingNavTab, modifier: Modifier) {
    val palette = LocalFuelPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit, Alignment.CenterVertically),
        modifier = modifier
            .heightIn(min = FuelDimens.floatingBarHeight)
            .selectable(selected = tab.selected, role = Role.Tab, onClick = tab.onClick)
            .padding(vertical = FuelDimens.gridUnit)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = INDICATOR_WIDTH, height = INDICATOR_HEIGHT)
                .background(if (tab.selected) palette.primary else palette.surfaceContainerHigh, FuelShapes.full)
        ) {
            // Le libellé de l'onglet suffit : l'icône est décorative.
            Icon(
                painterResource(tab.iconRes),
                contentDescription = null,
                tint = if (tab.selected) palette.onPrimary else palette.onSurfaceVariant,
                modifier = Modifier.size(FuelDimens.icon)
            )
        }
        Text(
            tab.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (tab.selected) FontWeight.Bold else null,
            color = if (tab.selected) palette.onSurface else palette.onSurfaceVariant,
            textAlign = TextAlign.Center,
            // Un libellé trop large (police agrandie, écran étroit) rétrécit plutôt que d'être coupé.
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(
                minFontSize = MIN_LABEL_SIZE,
                maxFontSize = MaterialTheme.typography.labelSmall.fontSize
            )
        )
    }
}

@Composable
private fun AddButton(description: String, onAdd: () -> Unit) {
    val palette = LocalFuelPalette.current
    FloatingActionButton(
        onClick = onAdd,
        shape = FuelShapes.fab,
        containerColor = palette.primary,
        contentColor = palette.onPrimary,
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = FuelDimens.floatingElevation,
            pressedElevation = FuelDimens.floatingElevation,
            focusedElevation = FuelDimens.floatingElevation,
            hoveredElevation = FuelDimens.floatingElevation
        ),
        modifier = Modifier.size(width = FuelDimens.fabWidth, height = FuelDimens.fabHeight)
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = description)
    }
}

/** Échelle de police maximale dans la barre (§2 : « plafonnée à 130 % »). */
private const val MAX_FONT_SCALE = 1.3f

/** Taille minimale d'un libellé d'onglet rétréci pour tenir sur sa ligne. */
private val MIN_LABEL_SIZE = 10.sp

/** Indicateur de l'onglet (§2 : 56 × 32). */
private val INDICATOR_WIDTH = 56.dp
private val INDICATOR_HEIGHT = 32.dp

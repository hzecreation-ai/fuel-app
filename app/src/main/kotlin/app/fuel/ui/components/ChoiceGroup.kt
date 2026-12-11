package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/**
 * Une option d'un [ChoiceGroup] : sa valeur, son libellé (déjà traduit), une icône facultative. [description] précise
 * l'option quand son libellé seul est ambigu (« Sport : Tous », ticket 071) ; le libellé reste cherchable par texte.
 * [mark] : petite marque décorative devant le libellé (toujours suivie du mot), remplacée par la coche quand l'option
 * est choisie (lieu de nage « bassin » / « bouée », ticket 084-j, maquette 084-a § 1).
 */
@Immutable
data class ChoiceOption<T>(
    val value: T,
    val label: String,
    @DrawableRes val icon: Int? = null,
    val enabled: Boolean = true,
    val description: String? = null,
    @DrawableRes val mark: Int? = null
)

/** Sens de l'option choisie : tonal par défaut ; plein (citron en sombre) pour le choix principal d'un formulaire. */
enum class ChoiceGroupVariant {
    /** Conteneur tonal, libellé accentué et coche (jour, Frise / Liste, filtres). */
    Tonal,

    /** Couleur d'action pleine et coche (sport de la nouvelle séance). */
    Prominent
}

/** Disposition du groupe. */
enum class ChoiceGroupLayout {
    /** Options de même largeur, qui passent en plusieurs rangées si la place manque (grande police). */
    Wrap,

    /** Une seule rangée qui défile horizontalement (filtres de l'historique). */
    Scroll,

    /**
     * Tuiles à icône de même largeur, en rangées pleines (ticket 084-j, maquette 084-a § 1 : 4 sports sur une rangée,
     * 2 rangées de 2 à 200 %) : le libellé passe à la ligne entre deux mots
     * ([ChoiceGroupModel.tileColumns]). Le choix n'est marqué que par la couleur, sans coche (décision du porteur,
     * 09/12/2026).
     */
    Tiles
}

/** Valeurs propres au groupe de choix (`024-j-specs.md` §2 `ChoiceGroup`). */
object ChoiceGroupDefaults {
    /** Étiquette de test de la coche de l'option choisie (repère de structure, ADR 009 J5). */
    const val CHECK_TAG: String = "choice_check"
}

/**
 * Choix unique en groupe connecté (ticket 060, ADR 009 J3) : remplace boutons radio et puces de filtre. L'option
 * choisie est marquée par la couleur **et** une coche (couleur seule en [ChoiceGroupLayout.Tiles]) ; sémantique identique aux boutons radio (`selectableGroup`,
 * chaque option `selectable` de rôle `RadioButton`), donc `assertIsSelected` marche sur le libellé de l'option.
 *
 * Hauteur 48 dp (56 avec icône) ; coins extérieurs du groupe à 24 dp, intérieurs à 8, option choisie en pilule.
 *
 * [wide] (seulement en [ChoiceGroupLayout.Tiles]) : dernière option, en tuile pleine largeur de 64 dp sous les autres,
 * avec un sous-titre [wideSubtitle] à droite (dessous s'il ne tient pas) ; même groupe connecté, elle prend les coins
 * bas (« Triathlon » sous les 4 sports, ticket 085-d4, maquette 085-triathlon § 1.1).
 */
@Composable
fun <T> ChoiceGroup(
    options: List<ChoiceOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    variant: ChoiceGroupVariant = ChoiceGroupVariant.Tonal,
    layout: ChoiceGroupLayout = ChoiceGroupLayout.Wrap,
    wide: ChoiceOption<T>? = null,
    wideSubtitle: String? = null
) {
    val gap = Arrangement.spacedBy(FuelShapes.gapConnected)
    when (layout) {
        ChoiceGroupLayout.Wrap -> WrappingRows(modifier = modifier.selectableGroup()) {
            options.forEachIndexed { index, option ->
                ChoiceItem(
                    option = option,
                    selected = option.value == selected,
                    shape = optionShape(index, options.size, option.value == selected),
                    variant = variant,
                    onClick = { onSelect(option.value) }
                )
            }
        }

        ChoiceGroupLayout.Scroll -> Row(
            modifier = modifier
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalArrangement = gap
        ) {
            options.forEachIndexed { index, option ->
                ChoiceItem(
                    option = option,
                    selected = option.value == selected,
                    shape = optionShape(index, options.size, option.value == selected),
                    variant = variant,
                    onClick = { onSelect(option.value) },
                    centerText = false
                )
            }
        }

        ChoiceGroupLayout.Tiles -> TileGrid(modifier = modifier.selectableGroup(), hasWide = wide != null) {
            options.forEachIndexed { index, option ->
                ChoiceItem(
                    option = option,
                    selected = option.value == selected,
                    shape = optionShape(index, options.size, option.value == selected, openBottom = wide != null),
                    variant = variant,
                    onClick = { onSelect(option.value) },
                    tile = true
                )
            }
            wide?.let { option ->
                WideTile(
                    option = option,
                    subtitle = wideSubtitle,
                    selected = option.value == selected,
                    variant = variant,
                    onClick = { onSelect(option.value) }
                )
            }
        }
    }
}

/**
 * Rangées qui remplissent la largeur : les options gardent au moins leur largeur naturelle (libellé sur une ligne,
 * jamais de mot coupé), la place restante d'une rangée est partagée également, et une option qui ne tient plus passe
 * à la rangée suivante ([ChoiceGroupModel.rows]). Les options d'une rangée ont la même hauteur.
 */
@Composable
private fun WrappingRows(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = FuelShapes.gapConnected.roundToPx()
        val natural = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else natural.sum() + gap * natural.size
        val rows = ChoiceGroupModel.rows(natural, available, gap)
        var index = 0
        val placedRows = rows.map { size ->
            val range = index until index + size
            index += size
            val widths = ChoiceGroupModel.rowWidths(range.map { natural[it] }, available, gap)
            val height = range.mapIndexed { i, item -> measurables[item].maxIntrinsicHeight(widths[i]) }.max()
            range.mapIndexed { i, item -> measurables[item].measure(Constraints.fixed(widths[i], height)) }
        }
        val totalHeight =
            placedRows.sumOf { row -> row.maxOf { it.height } } + gap * (placedRows.size - 1).coerceAtLeast(0)
        layout(available, totalHeight) {
            var y = 0
            placedRows.forEach { row ->
                var x = 0
                row.forEach { placeable ->
                    placeable.placeRelative(x, y)
                    x += placeable.width + gap
                }
                y += row.maxOf { it.height } + gap
            }
        }
    }
}

/**
 * Grille de tuiles de même largeur ([ChoiceGroupLayout.Tiles]) : autant de colonnes que la plus longue largeur minimale
 * le permet ([ChoiceGroupModel.tileColumns], rangées pleines) ; les tuiles d'une rangée ont la même hauteur.
 */
@Composable
private fun TileGrid(modifier: Modifier = Modifier, hasWide: Boolean = false, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { all, constraints ->
        val gap = FuelShapes.gapConnected.roundToPx()
        // Tuile pleine largeur ([ChoiceGroup] `wide`) : dernière, hors du calcul des colonnes.
        val measurables = if (hasWide) all.dropLast(1) else all
        val minimal = measurables.map { it.minIntrinsicWidth(Constraints.Infinity) }
        val available = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            measurables.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap * measurables.size
        }
        val columns = ChoiceGroupModel.tileColumns(minimal, available, gap)
        val widths = ChoiceGroupModel.tileWidths(columns, available, gap)
        val tileRows = measurables.chunked(columns).map { row ->
            val height = row.mapIndexed { i, item -> item.maxIntrinsicHeight(widths[i]) }.max()
            row.mapIndexed { i, item -> item.measure(Constraints.fixed(widths[i], height)) }
        }
        val placedRows = if (hasWide) {
            tileRows + listOf(listOf(all.last().measure(Constraints(minWidth = available, maxWidth = available))))
        } else {
            tileRows
        }
        val totalHeight =
            placedRows.sumOf { row -> row.maxOf { it.height } } + gap * (placedRows.size - 1).coerceAtLeast(0)
        layout(available, totalHeight) {
            var y = 0
            placedRows.forEach { row ->
                var x = 0
                row.forEach { placeable ->
                    placeable.placeRelative(x, y)
                    x += placeable.width + gap
                }
                y += row.maxOf { it.height } + gap
            }
        }
    }
}

/**
 * Option choisie en pilule ; sinon extrémités du groupe arrondies, coins intérieurs serrés. [openBottom] : une tuile
 * pleine largeur suit et prend les coins bas du groupe.
 */
private fun optionShape(index: Int, count: Int, isSelected: Boolean, openBottom: Boolean = false): Shape {
    if (isSelected) return FuelShapes.outer
    val outer = FuelShapes.radiusOuter
    val inner = FuelShapes.radiusInner
    val start = if (index == 0) outer else inner
    val end = if (index == count - 1) outer else inner
    return RoundedCornerShape(
        topStart = start,
        bottomStart = if (openBottom) inner else start,
        topEnd = end,
        bottomEnd = if (openBottom) inner else end
    )
}

/** Hauteur de la tuile pleine largeur (maquette 085-triathlon § 1.1 : 328 × 64 dp). */
private val WideTileHeight = FuelDimens.fabHeight

/**
 * Tuile pleine largeur d'un groupe de tuiles : icône et libellé à gauche, sous-titre secondaire à droite, ou dessous
 * en grande police (aucun mot coupé). Même sémantique de bouton radio que les autres options.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> WideTile(
    option: ChoiceOption<T>,
    subtitle: String?,
    selected: Boolean,
    variant: ChoiceGroupVariant,
    onClick: () -> Unit
) {
    val palette = LocalFuelPalette.current
    val active = selected && option.enabled
    val (container: Color, content: Color) = when {
        !active -> palette.surfaceContainer to palette.onSurface
        variant == ChoiceGroupVariant.Prominent -> palette.primary to palette.onPrimary
        else -> palette.primaryContainer to palette.onContainerAccent
    }
    // Sous-titre secondaire au repos ; encre sur le citron une fois choisie (contraste AA).
    val secondary = if (active) content else palette.onSurfaceVariant
    val outer = FuelShapes.radiusOuter
    val inner = FuelShapes.radiusInner
    val shape = if (selected) {
        FuelShapes.outer
    } else {
        RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = WideTileHeight)
            .clip(shape)
            .background(container)
            .selectable(selected = selected, enabled = option.enabled, role = Role.RadioButton, onClick = onClick)
            .then(option.description?.let { Modifier.semantics { contentDescription = it } } ?: Modifier)
            .alpha(if (option.enabled) 1f else DISABLED_CONTENT_ALPHA)
            .padding(horizontal = FuelDimens.blockPadding, vertical = FuelDimens.gridUnit * 2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit * 3)
    ) {
        option.icon?.let {
            Icon(
                painterResource(it),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(FuelDimens.icon)
            )
        }
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(option.label, style = MaterialTheme.typography.labelLarge, color = content)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = secondary) }
        }
    }
}

@Composable
private fun <T> ChoiceItem(
    option: ChoiceOption<T>,
    selected: Boolean,
    shape: Shape,
    variant: ChoiceGroupVariant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Rangée qui défile : largeur non bornée, le libellé tient sur une ligne, pas besoin de le centrer.
    centerText: Boolean = true,
    // Tuile ([ChoiceGroupLayout.Tiles]) : marge horizontale réduite, pas de coche, libellé sur 2 lignes.
    tile: Boolean = false
) {
    val palette = LocalFuelPalette.current
    val active = selected && option.enabled
    val (container: Color, content: Color) = when {
        !active -> palette.surfaceContainer to palette.onSurface
        variant == ChoiceGroupVariant.Prominent -> palette.primary to palette.onPrimary
        else -> palette.primaryContainer to palette.onContainerAccent
    }
    val minHeight = if (option.icon != null) FuelDimens.buttonLarge else FuelDimens.buttonMedium
    val horizontalPadding = if (tile) FuelDimens.gridUnit * 2 else FuelDimens.blockPadding
    Column(
        modifier = modifier
            .heightIn(min = minHeight)
            .widthIn(min = FuelDimens.minTouchTarget)
            .clip(shape)
            .background(container)
            .selectable(selected = selected, enabled = option.enabled, role = Role.RadioButton, onClick = onClick)
            .then(option.description?.let { Modifier.semantics { contentDescription = it } } ?: Modifier)
            .alpha(if (option.enabled) 1f else DISABLED_CONTENT_ALPHA)
            .padding(horizontal = horizontalPadding, vertical = FuelDimens.gridUnit * 2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val check = @Composable {
            Icon(
                painterResource(R.drawable.ic_kit_check),
                contentDescription = null,
                tint = content,
                modifier = Modifier
                    .size(FuelDimens.iconInBadge)
                    .testTag(ChoiceGroupDefaults.CHECK_TAG)
            )
        }
        if (option.icon != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
            ) {
                Icon(
                    painterResource(option.icon),
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(FuelDimens.icon)
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
        ) {
            when {
                selected && !tile -> check()

                // Marque décorative : le mot qui suit porte le sens (ticket 084-j).
                !selected && option.mark != null -> Icon(
                    painterResource(option.mark),
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(FuelDimens.iconInBadge)
                )
            }
            Text(
                option.label,
                // Tuile : libellé de 14 sp de la maquette 084-a § 1 (4 tuiles de 79 dp sur 360 dp).
                style = if (tile) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                color = content,
                textAlign = if (centerText) TextAlign.Center else TextAlign.Start
            )
        }
    }
}

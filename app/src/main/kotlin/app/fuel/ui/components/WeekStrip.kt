package app.fuel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate

/** Dimensions propres à la bande de la semaine (`024-j-specs.md` §2 `WeekStrip`). */
object WeekStripDefaults {
    /** Cellule d'un jour à 100 % : 44 × 52 dp (elle grandit en hauteur avec la police, jusqu'à 130 %). */
    val cellWidth: Dp = 44.dp
    val cellHeight: Dp = 52.dp

    /** Point « séance prévue » sous le numéro. */
    val dotSize: Dp = 6.dp

    /** Contour du jour sélectionné. */
    val selectedBorder: Dp = 2.dp

    /** Échelle de police maximale dans la bande : la liste dessous redit tout en clair. */
    const val MAX_FONT_SCALE: Float = 1.3f
}

/**
 * Bande de la semaine (ticket 060, ADR 009 J3) : 7 jours connectés, lettre, numéro et point si séance. Aujourd'hui en
 * pilule citron, jour avec séance en tonal, jour vide en carte, jour [selected] entouré.
 *
 * Interactive si [onDayClick] est fourni (décision du porteur, ticket 064 : un appui sur un jour fait défiler
 * jusqu'à ses séances) : chaque jour qui a une séance devient un bouton dont la cible fait au moins 48 dp de large
 * et 52 de haut, même quand la cellule dessinée est plus étroite. Chaque jour est lu en entier (« mardi 2 décembre,
 * 1 séance »). Échelle de police plafonnée à 130 % dans le composant.
 */
@Composable
fun WeekStrip(
    days: List<WeekStripDay>,
    today: LocalDate,
    modifier: Modifier = Modifier,
    selected: LocalDate? = null,
    onDayClick: ((LocalDate) -> Unit)? = null
) {
    val density = LocalDensity.current
    val capped = Density(density.density, minOf(density.fontScale, WeekStripDefaults.MAX_FONT_SCALE))
    CompositionLocalProvider(LocalDensity provides capped) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FuelShapes.gapConnectedDays)
        ) {
            days.forEachIndexed { index, day ->
                BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    DayCell(
                        day = day,
                        state = WeekStripModel.state(day, today),
                        shape = dayShape(index, days.size, day.date == today),
                        cellWidth = maxWidth,
                        selected = day.date == selected,
                        today = day.date == today,
                        onClick = if (WeekStripModel.isClickable(day, interactive = onDayClick != null)) {
                            { onDayClick?.invoke(day.date) }
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }
}

/** Aujourd'hui : pilule ; sinon coins intérieurs, extrémités arrondies pour le premier et le dernier jour. */
private fun dayShape(index: Int, count: Int, isToday: Boolean): Shape {
    if (isToday) return FuelShapes.full
    val outer = FuelShapes.radiusOuter
    val inner = FuelShapes.radiusInner
    val start = if (index == 0) outer else inner
    val end = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
}

@Composable
private fun DayCell(
    day: WeekStripDay,
    state: WeekDayState,
    shape: Shape,
    cellWidth: Dp,
    selected: Boolean,
    today: Boolean,
    onClick: (() -> Unit)?
) {
    val palette = LocalFuelPalette.current
    val (container, letterColor, numberColor, dotColor) = when (state) {
        WeekDayState.Today -> DayColors(palette.primary, palette.onPrimary, palette.onPrimary, palette.onPrimary)

        WeekDayState.WithSession -> DayColors(
            palette.primaryContainer,
            palette.onContainerVariant,
            palette.onPrimaryContainer,
            palette.onContainerAccent
        )

        WeekDayState.Empty -> DayColors(palette.surface, palette.onSurfaceVariant, palette.onSurface, Color.Transparent)
    }
    val description = dayDescription(day, today)
    // La cible (bouton) fait au moins 48 dp de large, centrée sur la cellule dessinée.
    val targetWidth = if (onClick != null) max(cellWidth, FuelDimens.minTouchTarget) else cellWidth
    Box(
        modifier = Modifier
            .requiredWidth(targetWidth)
            .heightIn(min = WeekStripDefaults.cellHeight)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (selected) this.selected = true
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(cellWidth)
                .heightIn(min = WeekStripDefaults.cellHeight)
                .background(container, shape)
                .then(
                    if (selected) {
                        // BUG-106 : sur la pilule d'aujourd'hui (`primary`), un contour `onSurface` est presque de la
                        // même couleur (1,05:1 en clair) ; il prend alors la couleur du texte de la pilule
                        // (`onPrimary`, ≥ 13:1), comme le numéro et le point.
                        val ring = if (state == WeekDayState.Today) palette.onPrimary else palette.onSurface
                        Modifier.border(WeekStripDefaults.selectedBorder, ring, shape)
                    } else {
                        Modifier
                    }
                )
                .clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                WeekStripModel.letter(day.date),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = letterColor,
                maxLines = 1
            )
            Text(
                WeekStripModel.number(day.date),
                style = FuelTheme.textStyles.figureDay,
                color = numberColor,
                maxLines = 1
            )
            Spacer(
                Modifier
                    .padding(top = FuelDimens.gridUnit / 2)
                    .size(WeekStripDefaults.dotSize)
                    .background(if (day.sessionCount > 0) dotColor else Color.Transparent, CircleShape)
            )
        }
    }
}

private data class DayColors(val container: Color, val letter: Color, val number: Color, val dot: Color)

/** « aujourd'hui, mardi 2 décembre, 1 séance », « mercredi 3 décembre, aucune séance ». */
@Composable
private fun dayDescription(day: WeekStripDay, today: Boolean): String {
    val date = WeekStripModel.spokenDate(day.date)
    val text = if (day.sessionCount > 0) {
        pluralStringResource(R.plurals.kit_week_day_sessions, day.sessionCount, date, day.sessionCount)
    } else {
        stringResource(R.string.kit_week_day_no_session, date)
    }
    return if (today) stringResource(R.string.kit_week_today, text) else text
}

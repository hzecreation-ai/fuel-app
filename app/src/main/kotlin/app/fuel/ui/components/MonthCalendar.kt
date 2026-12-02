package app.fuel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate
import java.time.YearMonth

/** Dimensions du calendrier mensuel (ticket 082, `docs/design/082-accueil-calendrier.md`). */
object MonthCalendarDefaults {
    /** Case d'un jour : toute la case est la cible (7 × 48 = 336 dp sur un écran de 360 dp). */
    val cellHeight: Dp = 52.dp

    /** Disque d'un jour et icône du sport dedans. */
    val discSize: Dp = 34.dp
    val discIcon: Dp = 20.dp

    /** Point « plusieurs séances » en haut à droite du disque. */
    val moreDot: Dp = 7.dp

    /** Trait d'aujourd'hui sous le disque. */
    val todayMarkWidth: Dp = 14.dp
    val todayMarkHeight: Dp = 3.dp

    /** Cadre du jour choisi (seul élément encadré de la grille) : marge dans la case et épaisseur. */
    val selectedInset: Dp = 1.dp
    val selectedBorder: Dp = 2.dp

    /** Pastille de la légende. */
    val legendDot: Dp = 12.dp

    /** Échelle de police maximale dans la grille : la liste du jour redit tout en clair. */
    const val MAX_FONT_SCALE: Float = 1.3f
}

/** Couleurs (disque, icône ou numéro) d'un état, tirées de la palette. */
internal fun CalendarDisc.colors(palette: FuelPalette): Pair<Color, Color> = when (this) {
    CalendarDisc.None -> palette.surfaceContainer to palette.onSurface
    CalendarDisc.Ready -> palette.inTarget to palette.gaugeFillText
    CalendarDisc.ToCompose -> palette.tertiary to palette.onTertiary
    CalendarDisc.Done -> palette.done to palette.gaugeFillText
    CalendarDisc.ToPlan -> palette.toPlan to palette.onToPlan
    CalendarDisc.NotStarted -> palette.surfaceContainerHighest to palette.onSurfaceVariant
}

/**
 * Navigation d'une période (ticket 082) : « ‹ 30 nov. – 6 déc. › » ou « ‹ Décembre 2026 › ». Deux boutons ronds de
 * 48 dp lus [previousLabel] et [nextLabel] ; le titre passe à la ligne si la police est grande.
 */
@Composable
fun PeriodNavigator(
    title: String,
    previousLabel: String,
    nextLabel: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFuelPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        RoundIconButton(R.drawable.ic_kit_chevron_left, previousLabel, onPrevious)
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = FuelDimens.gridUnit)
                .semantics { heading() }
        )
        RoundIconButton(R.drawable.ic_kit_chevron_right, nextLabel, onNext)
    }
}

@Composable
private fun RoundIconButton(icon: Int, label: String, onClick: () -> Unit) {
    val palette = LocalFuelPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(FuelDimens.minTouchTarget)
            .background(palette.surfaceContainer, CircleShape)
            .clickable(role = Role.Button, onClickLabel = null, onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = palette.onSurface,
            modifier = Modifier.size(FuelDimens.icon)
        )
    }
}

/**
 * Calendrier d'un mois (ticket 082, nouveau composant du kit) : lettres L → D puis 4 à 6 rangées de cases contiguës de
 * 52 dp de haut, toute la case étant la cible (≥ 48 dp de large sur 360 dp). Dans chaque case, un disque de 34 dp :
 * numéro du jour sans séance, icône du sport sur un disque coloré selon [CalendarDay.disc] sinon, point en haut à
 * droite s'il y a plusieurs séances. **Un seul jour choisi** ([selected]) : seul élément encadré de la grille (case
 * tonale, contour 2 dp). Aujourd'hui : petit trait citron sous le disque (numéro citron s'il est sans séance), distinct
 * du cadre. Jours hors du mois : numéro estompé, sans cible. Chaque jour est lu en entier (« aujourd’hui, mercredi
 * 2 décembre, 2 séances, À composer »). Échelle de police plafonnée à 130 %.
 *
 * [bleed] : la grille déborde d'autant dans les marges de chaque côté (maquette : marges de 12 dp au lieu de 16, pour
 * 7 × 48 = 336 dp sur 360 dp).
 */
@Composable
fun MonthCalendar(
    month: YearMonth,
    days: Map<LocalDate, CalendarDay>,
    today: LocalDate,
    selected: LocalDate?,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    bleed: Dp = 0.dp
) {
    val palette = LocalFuelPalette.current
    val density = LocalDensity.current
    val capped = Density(density.density, minOf(density.fontScale, MonthCalendarDefaults.MAX_FONT_SCALE))
    CompositionLocalProvider(LocalDensity provides capped) {
        Column(modifier.fillMaxWidth().bleed(bleed)) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                MonthCalendarModel.letters().forEach { letter ->
                    Text(
                        letter,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            MonthCalendarModel.weeks(month).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (YearMonth.from(date) == month) {
                                CalendarDayCell(
                                    day = days[date] ?: CalendarDay(date, 0, CalendarDisc.None),
                                    isToday = date == today,
                                    isSelected = date == selected,
                                    onClick = { onDayClick(date) }
                                )
                            } else {
                                OutsideDay(date)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutsideDay(date: LocalDate) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MonthCalendarDefaults.cellHeight)
            .clearAndSetSemantics {}
    ) {
        Text(
            date.dayOfMonth.toString(),
            style = FuelTheme.textStyles.figureDay,
            color = LocalFuelPalette.current.onSurfaceVariant
        )
    }
}

@Composable
private fun CalendarDayCell(day: CalendarDay, isToday: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    val palette = LocalFuelPalette.current
    val (disc, content) = day.disc.colors(palette)
    val description = calendarDayDescription(day, isToday)
    val cellShape = RoundedCornerShape(FuelDimens.blockGap)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MonthCalendarDefaults.cellHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (isSelected) this.selected = true
            }
    ) {
        if (isSelected) {
            Box(
                Modifier
                    .matchParentSizeInset()
                    .background(palette.primaryContainer, cellShape)
                    .border(MonthCalendarDefaults.selectedBorder, palette.onSurface, cellShape)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clearAndSetSemantics {}
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(MonthCalendarDefaults.discSize)
                        .background(disc, CircleShape)
                ) {
                    if (day.icon != null && day.disc != CalendarDisc.None) {
                        Icon(
                            painterResource(day.icon),
                            contentDescription = null,
                            tint = content,
                            modifier = Modifier.size(MonthCalendarDefaults.discIcon)
                        )
                    } else {
                        Text(
                            day.date.dayOfMonth.toString(),
                            style = FuelTheme.textStyles.figureDay,
                            color = if (isToday) palette.accentText else content
                        )
                    }
                }
                if (day.hasMore) {
                    Spacer(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = FuelDimens.gridUnit / 2)
                            .size(MonthCalendarDefaults.moreDot)
                            .background(palette.onSurface, CircleShape)
                    )
                }
            }
            Spacer(
                Modifier
                    .padding(top = FuelDimens.gridUnit / 2)
                    .width(MonthCalendarDefaults.todayMarkWidth)
                    .height(MonthCalendarDefaults.todayMarkHeight)
                    .background(if (isToday) palette.accentText else Color.Transparent, CircleShape)
            )
        }
    }
}

/** Élargit l'élément de [amount] de chaque côté, au-delà de la largeur donnée par le parent (marges de l'écran). */
private fun Modifier.bleed(amount: Dp): Modifier = if (amount == 0.dp) {
    this
} else {
    layout { measurable, constraints ->
        val extra = amount.roundToPx() * 2
        val width = constraints.maxWidth + extra
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
    }
}

/** Cadre du jour choisi : remplit la case moins une petite marge (46 × 50 dans une case de 48 × 52). */
private fun Modifier.matchParentSizeInset(): Modifier = this
    .fillMaxWidth()
    .height(MonthCalendarDefaults.cellHeight)
    .padding(MonthCalendarDefaults.selectedInset)

/** « aujourd’hui, mercredi 2 décembre, 2 séances, À composer », « jeudi 3 décembre, aucune séance ». */
@Composable
private fun calendarDayDescription(day: CalendarDay, isToday: Boolean): String {
    val date = WeekStripModel.spokenDate(day.date)
    val base = if (day.sessionCount > 0) {
        pluralStringResource(R.plurals.kit_week_day_sessions, day.sessionCount, date, day.sessionCount)
    } else {
        stringResource(R.string.kit_week_day_no_session, date)
    }
    val withState = day.stateLabel?.takeIf { day.sessionCount > 0 }?.let { "$base, $it" } ?: base
    return if (isToday) stringResource(R.string.kit_week_today, withState) else withState
}

/** Une entrée de la légende du calendrier : disque de couleur (ou point) et mot. */
@Immutable
data class CalendarLegendEntry(val disc: CalendarDisc?, val label: String)

/**
 * Légende fixe sous la grille (ticket 082) : un disque par état et « Plusieurs séances » (point, [CalendarDisc] `null`).
 * Les entrées passent à la ligne quand la place manque (un élément par ligne en grande police).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarLegend(entries: List<CalendarLegendEntry>, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = modifier.fillMaxWidth()
    ) {
        entries.forEach { entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val color = entry.disc?.colors(palette)?.first ?: palette.onSurface
                val size = if (entry.disc == null) MonthCalendarDefaults.moreDot else MonthCalendarDefaults.legendDot
                Spacer(Modifier.size(size).background(color, CircleShape))
                Spacer(Modifier.width(FuelDimens.gridUnit * 2))
                Text(entry.label, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
            }
        }
    }
}

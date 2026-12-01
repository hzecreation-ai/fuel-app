package app.fuel.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.SessionFormat
import app.fuel.network.intervals.WorkoutProfile
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TILE_SHAPE = RoundedCornerShape(16.dp)
private val TILE_WIDTH = 120.dp
private val BADGE_SHAPE = RoundedCornerShape(50)
private val SPOKEN_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("H 'h' mm", Locale.FRANCE)

/** Vignettes affichées dans le bandeau de l'accueil avant « Tout voir » (ticket 026, CA1). */
internal const val MAX_STRIP_TILES = 3

/** Intensité pleine hauteur du mini-graphique (% du seuil) ; au-delà, la barre est plafonnée. */
private const val CHART_MAX_PERCENT = 150.0

/** Hauteur relative d'un segment sans cible et de la barre unie d'une séance sans étapes. */
private const val NEUTRAL_HEIGHT = 0.4f
private const val MIN_HEIGHT = 0.12f

/** Bandeau horizontal : 3 vignettes au plus puis « Tout voir » (ticket 026, CA1). */
@Composable
internal fun UpcomingStrip(
    items: List<UpcomingItem>,
    today: LocalDate,
    onOpen: (UpcomingItem) -> Unit,
    onSeeAll: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            // Vignettes de même hauteur, qu'elles aient des pastilles ou non.
            .height(IntrinsicSize.Max)
    ) {
        items.take(MAX_STRIP_TILES).forEach { item ->
            WorkoutTile(item, today, onClick = { onOpen(item) }, modifier = Modifier.fillMaxHeight())
        }
        SeeAllTile(onSeeAll, Modifier.fillMaxHeight())
    }
}

/** Pastille visible d'une vignette (ticket 026) : l'état reste aussi dit dans la description (CA4). */
internal sealed interface TileBadge {
    data object Saved : TileBadge

    /** Séance liée terminée (ticket 045) : remplace « Enregistrée », dans sa propre couleur. */
    data object Done : TileBadge
    data object NeedsInput : TileBadge
    data class Race(val letter: String) : TileBadge
}

/**
 * Pastilles d'une vignette, dans l'ordre d'affichage : course d'abord, puis l'état (terminée, sinon enregistrée,
 * prime sur « À compléter »).
 */
internal fun UpcomingItem.badges(): List<TileBadge> = buildList {
    workout.raceLetter()?.let { add(TileBadge.Race(it)) }
    when {
        savedSessionId != null && done -> add(TileBadge.Done)
        savedSessionId != null -> add(TileBadge.Saved)
        needsInput -> add(TileBadge.NeedsInput)
    }
}

@Composable
internal fun TileBadges(badges: List<TileBadge>) {
    if (badges.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        badges.forEach { TileBadgeChip(it) }
    }
}

@Composable
private fun TileBadgeChip(badge: TileBadge) {
    val palette = LocalFuelPalette.current
    val (label, background, content) = when (badge) {
        TileBadge.Saved -> Triple(
            stringResource(R.string.upcoming_badge_saved),
            palette.primaryContainer,
            palette.onPrimaryContainer
        )

        TileBadge.Done -> Triple(
            stringResource(R.string.upcoming_badge_done),
            palette.doneContainer,
            palette.done
        )

        TileBadge.NeedsInput -> Triple(
            stringResource(R.string.upcoming_badge_needs_input),
            palette.belowTargetContainer,
            palette.onSurface
        )

        is TileBadge.Race -> Triple(
            stringResource(R.string.upcoming_badge_race, badge.letter),
            // Neutre contrasté : l'ambre (tertiary) reste réservé au ravito.
            palette.onSurface,
            palette.surface
        )
    }
    Text(
        label,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.Medium,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .background(background, BADGE_SHAPE)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    )
}

/**
 * Vignette d'une séance : icône du sport, durée et mini-graphique des étapes, rien d'autre (pas de logo : l'origine
 * Intervals.icu est donnée par l'en-tête de la section). Un seul nœud cliquable lu d'un seul tenant (CA4).
 */
@Composable
internal fun WorkoutTile(item: UpcomingItem, today: LocalDate, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val workout = item.workout
    val sport = workout.sport?.let { stringResource(it.labelRes()) } ?: workout.typeLabel
        ?: stringResource(R.string.intervals_sport_unknown)
    val duration = workout.durationMinutes?.let { SessionFormat.duration(resources, it.toDouble()) }
    val name = workout.name ?: stringResource(R.string.intervals_unnamed)
    val day = DayHeader.of(workout.start?.toLocalDate(), today).text()
    val spoken = buildList {
        add(
            listOf(
                sport,
                duration ?: stringResource(R.string.intervals_no_duration),
                name,
                profileDescription(workout.segments)
            ).joinToString(", ") + "."
        )
        // Heure par défaut d'un événement sans heure signalée (R3 de BUG-033).
        val defaulted = if (workout.startTimeDefaulted) " " + stringResource(R.string.intervals_default_time) else ""
        add(workout.start?.let { "$day ${SPOKEN_TIME.format(it)}$defaulted." } ?: "$day.")
        workout.raceLetter()?.let { add(stringResource(R.string.upcoming_card_race, it)) }
        add(
            stringResource(
                when {
                    item.savedSessionId != null && item.done -> R.string.upcoming_card_done
                    item.savedSessionId != null -> R.string.upcoming_card_saved
                    item.needsInput -> R.string.upcoming_card_needs_input
                    else -> R.string.upcoming_card_calculate
                }
            )
        )
    }.joinToString(" ")
    TileFrame(spoken, onClick, modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(workout.sport.iconRes()),
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                duration ?: "–",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = palette.onSurface,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        TileBadges(item.badges())
        WorkoutChart(
            workout.segments,
            Modifier
                .fillMaxWidth()
                .height(36.dp)
        )
    }
}

/** Vignette « Tout voir » : ouvre la semaine (CA3). */
@Composable
private fun SeeAllTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    TileFrame(stringResource(R.string.upcoming_see_all_description), onClick, modifier) {
        Icon(
            painterResource(R.drawable.ic_week),
            contentDescription = null,
            tint = palette.primary,
            modifier = Modifier.size(24.dp)
        )
        Text(
            stringResource(R.string.upcoming_see_all),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = palette.primary
        )
    }
}

@Composable
private fun TileFrame(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val palette = LocalFuelPalette.current
    Surface(
        shape = TILE_SHAPE,
        color = palette.surface,
        contentColor = palette.onSurface,
        border = BorderStroke(1.dp, palette.outline),
        modifier = modifier
            .width(TILE_WIDTH)
            // 88 dp sans pastille ; la vignette grandit d'une ligne de pastilles au besoin.
            .heightIn(min = 88.dp)
            .clip(TILE_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick().let { true } }
            }
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) { content() }
    }
}

/**
 * Mini-graphique des étapes : barres à coins arrondis, largeur proportionnelle à la durée, hauteur à l'intensité,
 * couleur par groupe de zones (palette de l'appli) ; rampes en trapèze ; sans étapes : une barre unie neutre (CA2).
 */
@Composable
internal fun WorkoutChart(segments: List<WorkoutSegment>, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    val description = profileDescription(segments)
    Canvas(modifier.semantics { contentDescription = description }) {
        val total = segments.sumOf { it.durationSec }
        val radius = CornerRadius(3.dp.toPx())
        if (segments.isEmpty() || total <= 0.0) {
            val h = size.height * NEUTRAL_HEIGHT
            drawRoundRect(palette.neutralBar(), Offset(0f, size.height - h), Size(size.width, h), radius)
            return@Canvas
        }
        val gap = if (segments.size > 1) 1.dp.toPx() else 0f
        var x = 0f
        segments.forEach { segment ->
            val w = (segment.durationSec / total * size.width).toFloat()
            val drawn = (w - gap).coerceAtLeast(1f)
            val color =
                segment.meanPercent?.let { palette.zoneColor(WorkoutProfile.zoneOf(it)) } ?: palette.neutralBar()
            val hStart = heightOf(segment.startPercent) * size.height
            val hEnd = heightOf(segment.endPercent) * size.height
            if (segment.isRamp) {
                val path = Path().apply {
                    moveTo(x, size.height)
                    lineTo(x, size.height - hStart)
                    lineTo(x + drawn, size.height - hEnd)
                    lineTo(x + drawn, size.height)
                    close()
                }
                drawPath(path, color)
            } else {
                drawRoundRect(color, Offset(x, size.height - hStart), Size(drawn, hStart), radius)
            }
            x += w
        }
    }
}

private fun heightOf(percent: Double?): Float =
    percent?.let { (it / CHART_MAX_PERCENT).toFloat().coerceIn(MIN_HEIGHT, 1f) } ?: NEUTRAL_HEIGHT

/**
 * Zones 1-2 : vert clair ; 3 : vert sapin ; 4 : ocre ; 5 et plus : rouge (la hauteur double la couleur).
 * Ticket 020 (ENF-10) : le vert clair des zones 1-2 passe de 45 % à 70 % d'opacité ; à 45 %, la barre n'avait que
 * 2,1:1 de contraste sur le fond clair (3:1 demandé pour un élément graphique, `ThemeContrastTest`).
 */
internal fun FuelPalette.zoneColor(zone: Int): Color = when {
    zone <= 2 -> primary.copy(alpha = LIGHT_ZONE_ALPHA)
    zone == 3 -> primary
    zone == 4 -> belowTarget
    else -> error
}

// BUG-091 : à 35 % la barre neutre n'avait que 1,8:1 (clair) ; 75 % la porte au-dessus de 3:1 (`ThemeContrastTest`).
private fun FuelPalette.neutralBar(): Color = onSurfaceVariant.copy(alpha = NEUTRAL_BAR_ALPHA)

internal const val NEUTRAL_BAR_ALPHA = 0.75f

private const val LIGHT_ZONE_ALPHA = 0.7f

/** Description textuelle du graphique (CA4) : « profil zone 2, jusqu'à zone 5 », « profil non détaillé »… */
@Composable
internal fun profileDescription(segments: List<WorkoutSegment>): String {
    val dominant = WorkoutProfile.dominantZone(segments)
    val peak = WorkoutProfile.peakZone(segments)
    return when {
        segments.isEmpty() -> stringResource(R.string.upcoming_profile_none)
        dominant == null || peak == null -> stringResource(R.string.upcoming_profile_no_target)
        peak > dominant -> stringResource(R.string.upcoming_profile_mixed, dominant, peak)
        else -> stringResource(R.string.upcoming_profile_steady, dominant)
    }
}

private fun Sport?.iconRes(): Int = when (this) {
    Sport.CYCLING -> R.drawable.ic_sport_cycling
    Sport.RUNNING -> R.drawable.ic_sport_running
    Sport.TRAIL -> R.drawable.ic_sport_trail
    null -> R.drawable.ic_sport_other
}

@Composable
internal fun DayHeader.text(): String = when (this) {
    DayHeader.Today -> stringResource(R.string.upcoming_today)
    DayHeader.Tomorrow -> stringResource(R.string.upcoming_tomorrow)
    DayHeader.Unknown -> stringResource(R.string.upcoming_no_date)
    is DayHeader.Date -> text
}

/**
 * « Tout voir » : planning des 7 jours (aujourd'hui → J+6), séances du jour en vignettes, jour sans séance indiqué
 * (CA3). Affiche la liste déjà chargée par l'accueil : aucune requête de plus.
 */
@Composable
fun UpcomingWeekScreen(ui: UpcomingUi, today: LocalDate, onOpen: (UpcomingItem) -> Unit, onBack: () -> Unit) {
    val palette = LocalFuelPalette.current
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.navigate_back),
                    tint = palette.onSurface
                )
            }
            Column(Modifier.padding(start = 4.dp)) {
                Text(
                    stringResource(R.string.upcoming_week_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    stringResource(R.string.upcoming_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }
        }
        if (!ui.loaded) {
            // Rien de reçu encore (chargement ou échec) : pas de semaine « vide » trompeuse.
            Text(
                stringResource(if (ui.error == null) R.string.upcoming_loading else R.string.upcoming_error),
                color = palette.onSurface
            )
            return@Column
        }
        UpcomingDays(ui.items, today, onOpen)
    }
}

/**
 * Séances groupées par jour (aujourd'hui → J+6, jour sans séance indiqué, puis séances sans date), en vignettes,
 * dans l'ordre reçu : semaine de l'accueil (026) et liste « Choisir une séance Intervals.icu » (036, CA1).
 * À placer dans une colonne.
 */
@Composable
internal fun UpcomingDays(items: List<UpcomingItem>, today: LocalDate, onOpen: (UpcomingItem) -> Unit) {
    val byDay = items.groupBy { it.workout.start?.toLocalDate() }
    val days = (0 until DAYS_IN_WEEK).map { today.plusDays(it.toLong()) }
    val undated = byDay[null].orEmpty()
    days.forEach { date -> WeekDay(DayHeader.of(date, today), byDay[date].orEmpty(), today, onOpen) }
    if (undated.isNotEmpty()) WeekDay(DayHeader.Unknown, undated, today, onOpen)
}

@Composable
private fun WeekDay(header: DayHeader, items: List<UpcomingItem>, today: LocalDate, onOpen: (UpcomingItem) -> Unit) {
    val palette = LocalFuelPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            header.text(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = palette.primary,
            modifier = Modifier.semantics { heading() }
        )
        if (items.isEmpty()) {
            Text(
                stringResource(R.string.upcoming_week_rest),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { item -> WorkoutTile(item, today, onClick = { onOpen(item) }) }
            }
        }
    }
}

private const val DAYS_IN_WEEK = 7

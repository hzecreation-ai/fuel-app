package app.fuel.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.shortLabelRes
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CARD_SHAPE = RoundedCornerShape(16.dp)
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.FRANCE)
private val SPOKEN_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H 'h' mm", Locale.FRANCE)

/** Cartes visibles avant « Voir les N autres » (maquette 022). */
internal const val MAX_VISIBLE_UPCOMING = 5

/** Section « Séances à venir (Intervals.icu) » : états du tableau de la maquette 022 et cartes groupées par jour. */
@Composable
internal fun UpcomingSection(ui: UpcomingUi, actions: HomeActions, onNewSession: () -> Unit, today: LocalDate) {
    val palette = LocalFuelPalette.current
    if (!ui.connected) {
        ConnectRow(actions.onConnect)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            SectionHeading(R.string.upcoming_title)
            Text(
                stringResource(R.string.upcoming_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        ui.error?.let { ErrorBanner(it, ui, actions) }
        when {
            !ui.loaded && ui.error == null -> LoadingSkeletons()
            ui.loaded && ui.items.isEmpty() && ui.error == null -> EmptyState(onNewSession)
            else -> UpcomingList(ui.items, actions.onOpen, today)
        }
    }
}

@Composable
private fun ConnectRow(onConnect: () -> Unit) {
    val palette = LocalFuelPalette.current
    val title = stringResource(R.string.upcoming_connect)
    val help = stringResource(R.string.upcoming_connect_help)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CARD_SHAPE)
            .clickable(role = Role.Button, onClick = onConnect)
            .clearAndSetSemantics {
                contentDescription = "$title $help"
                role = Role.Button
                onClick { onConnect().let { true } }
            }
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        IntervalsLogo(Modifier.size(20.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, color = palette.primary, fontWeight = FontWeight.Medium)
            Text(help, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorBanner(error: UpcomingError, ui: UpcomingUi, actions: HomeActions) {
    val palette = LocalFuelPalette.current
    val message = when (error) {
        UpcomingError.OFFLINE -> ui.lastUpdateMillis?.takeIf { ui.loaded }?.let { millis ->
            stringResource(
                R.string.upcoming_offline_cached,
                TIME_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
            )
        } ?: stringResource(R.string.upcoming_offline_empty)

        UpcomingError.UNAUTHORIZED -> stringResource(R.string.upcoming_unauthorized)

        UpcomingError.OTHER -> stringResource(R.string.upcoming_error)
    }
    Surface(
        color = palette.skeleton,
        contentColor = palette.onSurface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            if (error == UpcomingError.UNAUTHORIZED) {
                TextButton(onClick = actions.onConnect, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.upcoming_check_key), color = palette.primary)
                }
            } else {
                TextButton(onClick = actions.onRefresh, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.upcoming_retry), color = palette.primary)
                }
            }
        }
    }
}

@Composable
private fun LoadingSkeletons() {
    val palette = LocalFuelPalette.current
    val label = stringResource(R.string.upcoming_loading)
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = label }
    ) {
        repeat(3) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(CARD_SHAPE)
                    .background(palette.skeleton)
            )
        }
    }
}

@Composable
private fun EmptyState(onNewSession: () -> Unit) {
    val palette = LocalFuelPalette.current
    Column {
        Text(stringResource(R.string.upcoming_empty), color = palette.onSurface)
        TextButton(onClick = onNewSession, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.home_new_session), color = palette.primary)
        }
    }
}

@Composable
private fun UpcomingList(items: List<UpcomingItem>, onOpen: (UpcomingItem) -> Unit, today: LocalDate) {
    val palette = LocalFuelPalette.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val visible = if (expanded) items else items.take(MAX_VISIBLE_UPCOMING)
    var previous: DayHeader? = null
    visible.forEach { item ->
        val header = DayHeader.of(item.workout.start?.toLocalDate(), today)
        if (header != previous) {
            Text(
                header.text(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = palette.primary,
                modifier = Modifier.padding(top = 4.dp)
            )
            previous = header
        }
        UpcomingCard(item, header, onClick = { onOpen(item) })
    }
    val hidden = items.size - MAX_VISIBLE_UPCOMING
    if (hidden > 0) {
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                if (expanded) {
                    stringResource(R.string.upcoming_show_less)
                } else {
                    pluralStringResource(R.plurals.upcoming_show_more, hidden, hidden)
                },
                color = palette.primary
            )
        }
    }
}

@Composable
private fun DayHeader.text(): String = when (this) {
    DayHeader.Today -> stringResource(R.string.upcoming_today)
    DayHeader.Tomorrow -> stringResource(R.string.upcoming_tomorrow)
    DayHeader.Unknown -> stringResource(R.string.upcoming_no_date)
    is DayHeader.Date -> text
}

/**
 * Carte d'une séance planifiée : un seul nœud cliquable ≥ 72 dp, lu d'un seul tenant (UI-2) ; nom, sport, heure,
 * durée et intensité seulement — aucun chiffre de glucides, d'eau ni de sodium (CA2, UI-1).
 */
@Composable
private fun UpcomingCard(item: UpcomingItem, header: DayHeader, onClick: () -> Unit) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val workout = item.workout
    val name = workout.name ?: stringResource(R.string.intervals_unnamed)
    val sport = workout.sport?.let { stringResource(it.labelRes()) } ?: workout.typeLabel
        ?: stringResource(R.string.intervals_sport_unknown)
    val time = workout.start?.let { TIME_FORMAT.format(it) } ?: stringResource(R.string.intervals_no_start)
    val duration = workout.durationMinutes?.let { SessionFormat.duration(resources, it.toDouble()) }
        ?: stringResource(R.string.intervals_no_duration)
    val intensity = workout.intensityFactor?.let {
        stringResource(R.string.intervals_if, SessionFormat.number(it, 2))
    } ?: workout.level?.let {
        stringResource(R.string.upcoming_level, stringResource(it.shortLabelRes()).lowercase(Locale.FRANCE))
    } ?: stringResource(R.string.intervals_no_intensity)
    val details = listOf(sport, time, duration, intensity).joinToString(" · ")
    val race = workout.raceLetter()
    val spoken = buildList {
        add(
            stringResource(
                R.string.upcoming_card_description,
                header.text(),
                workout.start?.let { SPOKEN_TIME_FORMAT.format(it) } ?: time,
                name,
                sport.lowercase(Locale.FRANCE),
                duration,
                intensity
            )
        )
        add(stringResource(R.string.origin_intervals) + ".")
        race?.let { add(stringResource(R.string.upcoming_card_race, it)) }
        add(
            stringResource(
                when {
                    item.savedSessionId != null -> R.string.upcoming_card_saved
                    item.needsInput -> R.string.upcoming_card_needs_input
                    else -> R.string.upcoming_card_calculate
                }
            )
        )
    }.joinToString(" ")
    Surface(
        shape = CARD_SHAPE,
        color = palette.surface,
        contentColor = palette.onSurface,
        border = BorderStroke(1.dp, palette.outline),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(CARD_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick { onClick().let { true } }
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(details, fontSize = 14.sp, color = palette.onSurfaceVariant)
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 8.dp)
            ) {
                IntervalsLogo(Modifier.size(20.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                    race?.let {
                        Pill(stringResource(R.string.upcoming_race, it), palette.tertiary, palette.onTertiary)
                    }
                    when {
                        item.savedSessionId != null -> Pill(
                            stringResource(R.string.upcoming_saved),
                            palette.primaryContainer,
                            palette.onPrimaryContainer
                        )

                        item.needsInput -> Pill(
                            stringResource(R.string.upcoming_needs_input),
                            palette.belowTargetContainer,
                            palette.belowTarget
                        )

                        race == null -> Text("›", fontSize = 22.sp, color = palette.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, container: Color, content: Color) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = content,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** Accès rapides (maquette 022, section C) ; « Nouvelle séance » est déjà le bouton principal en tête. */
@Composable
internal fun QuickAccess(actions: HomeActions) {
    SectionHeading(R.string.home_quick_access)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalButton(onClick = actions.onOpenProducts, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.home_quick_products))
        }
        FilledTonalButton(onClick = actions.onOpenHistory, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.home_quick_history))
        }
    }
}

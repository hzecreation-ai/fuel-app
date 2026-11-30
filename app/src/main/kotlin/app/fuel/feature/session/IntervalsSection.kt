package app.fuel.feature.session

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.feature.profile.labelRes
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.components.SubScreen
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Actions Intervals.icu de l'écran Nouvelle séance ; vides par défaut (tests de la saisie). */
data class IntervalsActions(val onOpen: () -> Unit = {}, val onUseFtp: () -> Unit = {})

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(
    FormatStyle.SHORT
).withLocale(Locale.FRENCH)

private fun durationText(minutes: Int): String = "%d h %02d".format(Locale.ROOT, minutes / 60, minutes % 60)

/** Haut du formulaire : bouton de choix et séance appliquée (champs à compléter, FTP, cible indicative). */
@Composable
internal fun IntervalsFormSection(intervals: IntervalsUi, profile: UserProfile, actions: IntervalsActions) {
    // Ticket 022 (CA3c) : séance de l'accueil impossible à calculer telle quelle.
    intervals.applied?.takeIf { intervals.incomplete }?.let { workout ->
        IntervalsIncompleteNotice(
            ftpNeeded = workout.ftpNeeded(profile),
            unsupportedSport = workout.typeLabel.takeIf { workout.sport == null }
                ?: stringResource(R.string.intervals_sport_unknown).takeIf { workout.sport == null }
        )
    }
    if (!intervals.available) return
    OutlinedButton(
        onClick = actions.onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Text(stringResource(R.string.intervals_pick))
    }
    val applied = intervals.applied ?: return
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.intervals_applied, applied.name ?: stringResource(R.string.intervals_unnamed)),
                fontWeight = FontWeight.SemiBold
            )
            Text(stringResource(R.string.intervals_applied_editable), style = MaterialTheme.typography.bodyMedium)
            if (applied.missing.isNotEmpty()) {
                val labels = applied.missing.map { stringResource(it.labelRes()) }
                val fields = labels.joinToString(", ")
                Text(
                    stringResource(R.string.intervals_missing, fields),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            val icuFtp = applied.ftpWatts.takeIf { applied.sport == Sport.CYCLING }
            val profileFtp = profile.ftpW
            if (icuFtp != null && profileFtp == null) {
                Text(stringResource(R.string.intervals_ftp_offer, icuFtp), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = actions.onUseFtp, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.intervals_ftp_use, icuFtp))
                }
            } else if (icuFtp != null && profileFtp != null && icuFtp != profileFtp) {
                Text(
                    stringResource(R.string.intervals_ftp_both, profileFtp, icuFtp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            applied.carbsPerHour?.let {
                Text(stringResource(R.string.intervals_carbs_info, it), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Liste des séances planifiées des 7 prochains jours. */
@Composable
internal fun IntervalsListContent(
    intervals: IntervalsUi,
    onPick: (PlannedWorkout) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    SubScreen(titleRes = R.string.intervals_list_title, onBack = onBack) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.intervals_list_help), style = MaterialTheme.typography.bodyMedium)
            val error = intervals.error
            when {
                intervals.loading -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.intervals_loading))
                }

                error != null -> {
                    val message = if (error.retryAfterSeconds != null) {
                        val minutes = ((error.retryAfterSeconds + 59) / 60).toInt().coerceAtLeast(1)
                        pluralStringResource(R.plurals.intervals_error_rate_limited_retry, minutes, minutes)
                    } else {
                        stringResource(error.messageRes)
                    }
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    Text(
                        stringResource(R.string.intervals_manual_possible),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.intervals_retry))
                        }
                        OutlinedButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.intervals_manual))
                        }
                    }
                }

                intervals.workouts.isEmpty() -> Text(stringResource(R.string.intervals_empty))

                else -> intervals.workouts.forEach { workout ->
                    WorkoutRow(workout, onClick = { onPick(workout) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun WorkoutRow(workout: PlannedWorkout, onClick: () -> Unit) {
    val sport = workout.sport?.let { stringResource(it.labelRes()) } ?: workout.typeLabel
        ?: stringResource(R.string.intervals_sport_unknown)
    // Heure par défaut d'un événement sans heure signalée (R3 de BUG-033).
    val defaulted = if (workout.startTimeDefaulted) " " + stringResource(R.string.intervals_default_time) else ""
    val start = workout.start?.let { "${SessionFormat.day(it.toLocalDate())} · ${TIME_FORMAT.format(it)}$defaulted" }
        ?: stringResource(R.string.intervals_no_start)
    val details = buildList {
        add(sport)
        add(workout.durationMinutes?.let(::durationText) ?: stringResource(R.string.intervals_no_duration))
        val intensity = workout.intensityFactor?.let {
            stringResource(R.string.intervals_if, SessionFormat.number(it, 2))
        } ?: workout.level?.let { stringResource(it.shortLabelRes()) }
        add(intensity ?: stringResource(R.string.intervals_no_intensity))
    }.joinToString(" · ")
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Text(start, style = MaterialTheme.typography.labelLarge)
        Text(workout.name ?: stringResource(R.string.intervals_unnamed), fontWeight = FontWeight.SemiBold)
        Text(details, style = MaterialTheme.typography.bodyMedium)
    }
}

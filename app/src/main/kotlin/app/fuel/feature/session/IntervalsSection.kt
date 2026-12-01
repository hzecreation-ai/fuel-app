package app.fuel.feature.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.feature.home.ConnectRow
import app.fuel.feature.home.UpcomingDays
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingStates
import app.fuel.feature.home.UpcomingUi
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate

/** Actions Intervals.icu de l'écran Nouvelle séance ; vides par défaut (tests de la saisie). */
data class IntervalsActions(val onOpen: () -> Unit = {}, val onUseFtp: () -> Unit = {})

/**
 * Haut du formulaire : bouton de choix et séance appliquée (champs à compléter, FTP, cible indicative). [enabled] à
 * `false` pendant le calcul (BUG-054).
 */
@Composable
internal fun IntervalsFormSection(
    intervals: IntervalsUi,
    profile: UserProfile,
    actions: IntervalsActions,
    enabled: Boolean = true
) {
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
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Text(stringResource(R.string.intervals_pick))
    }
    val applied = intervals.applied ?: return
    Card(
        // BUG-097 : carte et non conteneur tonal (texte d'erreur des champs manquants ≥ 4,5:1 en sombre).
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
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
                TextButton(
                    onClick = actions.onUseFtp,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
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

/**
 * Liste « Choisir une séance Intervals.icu » des 7 prochains jours, présentée comme sur l'accueil (ticket 036) :
 * vignettes du 026 groupées par jour (comme la semaine de « Tout voir »), pastilles « Enregistrée » / « Terminée »
 * (ticket 045) / « À compléter », et mêmes états que l'accueil (non connecté, chargement, hors ligne, clé refusée,
 * service, aucune séance). [onPick] reçoit la séance touchée : l'appelant ouvre la fiche de la séance terminée, la
 * séance enregistrée, ou pré-remplit le formulaire ([UpcomingItem.target]).
 */
@Composable
internal fun IntervalsListContent(
    upcoming: UpcomingUi,
    today: LocalDate,
    onPick: (UpcomingItem) -> Unit,
    onRetry: () -> Unit,
    onConnect: () -> Unit,
    onBack: () -> Unit
) {
    SubScreen(titleRes = R.string.intervals_list_title, onBack = onBack) {
        Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!upcoming.connected) {
                ConnectRow(onConnect)
                return@Column
            }
            Text(
                stringResource(R.string.intervals_list_help),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
            UpcomingStates(upcoming, onConnect = onConnect, onRetry = onRetry) {
                UpcomingDays(upcoming.items, today, onPick)
            }
        }
    }
}

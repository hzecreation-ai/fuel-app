package app.fuel.feature.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.data.model.UserProfile
import app.fuel.domain.ftpNeeded
import app.fuel.feature.home.ChevronIcon
import app.fuel.feature.home.ConnectRow
import app.fuel.feature.home.IntervalsLogo
import app.fuel.feature.home.UpcomingDays
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingStates
import app.fuel.feature.home.UpcomingUi
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate

/** Actions Intervals.icu de l'écran Nouvelle séance ; vides par défaut (tests de la saisie). */
data class IntervalsActions(val onOpen: () -> Unit = {}, val onUseFtp: () -> Unit = {})

/**
 * Haut du formulaire (ticket 076, §3.4) : ligne « Choisir une séance Intervals.icu » du kit (logo, chevron, cible
 * ≥ 56 dp) et, dessous dans le même groupe connecté, la séance appliquée (champs à compléter, FTP, cible indicative).
 * [enabled] à `false` pendant le calcul (BUG-054).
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
    val applied = intervals.applied
    SegmentedGroup {
        SegmentedItem(
            title = stringResource(R.string.intervals_pick),
            position = if (applied == null) SegmentPosition.Single else SegmentPosition.First,
            // Logo seul, décoratif (même marque que l'accueil) : le titre dit déjà Intervals.icu.
            leading = { IntervalsLogo(Modifier.size(FuelDimens.icon)) },
            trailing = { ChevronIcon() },
            onClick = actions.onOpen,
            enabled = enabled
        )
        if (applied != null) AppliedWorkout(applied, profile, actions, enabled)
    }
}

/**
 * Séance Intervals.icu appliquée au formulaire, sous la ligne de choix : nom, « valeurs modifiables », champs à
 * compléter (rouge sur la carte, jamais sur un fond tonal : BUG-097), FTP proposée, cible glucides indicative.
 */
@Composable
private fun AppliedWorkout(applied: PlannedWorkout, profile: UserProfile, actions: IntervalsActions, enabled: Boolean) {
    val palette = LocalFuelPalette.current
    SegmentedBlock(
        position = SegmentPosition.Last,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(
            Modifier.padding(FuelDimens.blockPadding),
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
        ) {
            Text(
                stringResource(R.string.intervals_applied, applied.name ?: stringResource(R.string.intervals_unnamed)),
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                stringResource(R.string.intervals_applied_editable),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
            if (applied.missing.isNotEmpty()) {
                val labels = applied.missing.map { stringResource(it.labelRes()) }
                Text(
                    stringResource(R.string.intervals_missing, labels.joinToString(", ")),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            val icuFtp = applied.ftpWatts.takeIf { applied.sport?.supportsPower == true }
            val profileFtp = profile.ftpW
            if (icuFtp != null && profileFtp == null) {
                Text(stringResource(R.string.intervals_ftp_offer, icuFtp), style = MaterialTheme.typography.bodyMedium)
                FuelButton(
                    text = stringResource(R.string.intervals_ftp_use, icuFtp),
                    onClick = actions.onUseFtp,
                    variant = FuelButtonVariant.Tonal,
                    size = FuelButtonSize.Medium,
                    enabled = enabled
                )
            } else if (icuFtp != null && profileFtp != null && icuFtp != profileFtp) {
                Text(
                    stringResource(R.string.intervals_ftp_both, profileFtp, icuFtp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            applied.carbsPerHour?.let {
                Text(
                    stringResource(R.string.intervals_carbs_info, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Liste « Choisir une séance Intervals.icu » des 7 prochains jours (tickets 036 et 076, §3.4) : lignes segmentées de
 * l'accueil groupées par jour (jour écrit, nom, sport, heure, durée, logo Intervals.icu), même ordre que l'accueil
 * (BUG-127), pastilles « Enregistrée » / « Terminée » (045) / « À compléter » / « Pas encore planifiée », et mêmes
 * états que l'accueil (non connecté, lignes fantômes, hors ligne, clé refusée, service, aucune séance). [onPick]
 * reçoit la séance touchée : l'appelant ouvre la fiche de la séance terminée, la séance enregistrée, ou pré-remplit le
 * formulaire ([UpcomingItem.target]).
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
        Column(
            Modifier.padding(vertical = FuelDimens.screenMargin),
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)
        ) {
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
                // BUG-127 : même ordre que l'accueil et « Tout voir », heures connues avant heures inconnues.
                UpcomingDays(upcoming.items, today, onPick, knownTimeFirst = true)
            }
        }
    }
}

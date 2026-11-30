package app.fuel.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.BuildConfig
import app.fuel.R
import app.fuel.feature.onboarding.DisclaimerText
import app.fuel.feature.profile.HydrationSection
import app.fuel.feature.profile.MainSportSection
import app.fuel.feature.profile.MeasurementsSection
import app.fuel.feature.profile.OtherSportsSection
import app.fuel.feature.profile.ProfileForm
import app.fuel.feature.profile.SweatSection
import app.fuel.ui.components.SubScreen
import kotlinx.coroutines.launch

/** Onglet Réglages (architecture §7) ; les autres entrées arrivent avec leurs tickets (017, 019). */
@Composable
fun SettingsScreen(
    onOpenProfile: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenIntervals: () -> Unit = {},
    onOpenReminders: () -> Unit = {},
    onOpenWatchHelp: () -> Unit = {},
    onOpenData: () -> Unit = {}
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .semantics { heading() }
        )
        SettingsEntry(R.string.settings_profile, R.string.settings_profile_summary, onOpenProfile)
        HorizontalDivider()
        // Ticket 018 : connexion Intervals.icu (clé API dans le coffre chiffré).
        SettingsEntry(R.string.settings_intervals, R.string.settings_intervals_summary, onOpenIntervals)
        HorizontalDivider()
        // Ticket 015 : diagnostic des rappels (ADR 003) et aide au relais sur la montre / le compteur (RAP-2 CA3).
        SettingsEntry(R.string.settings_reminders, R.string.settings_reminders_summary, onOpenReminders)
        HorizontalDivider()
        SettingsEntry(R.string.settings_watch_help, R.string.settings_watch_help_summary, onOpenWatchHelp)
        HorizontalDivider()
        // PRO-4 : information seulement (métrique seul au MVP).
        ListItem(
            headlineContent = { Text(stringResource(R.string.settings_units)) },
            supportingContent = { Text(stringResource(R.string.settings_units_summary)) }
        )
        HorizontalDivider()
        // Ticket 017 : export / import JSON, « Supprimer toutes mes données » (HIS-5, ENF-4).
        SettingsEntry(R.string.settings_data, R.string.settings_data_summary, onOpenData)
        HorizontalDivider()
        SettingsEntry(R.string.settings_about, R.string.settings_about_summary, onOpenAbout)
    }
}

@Composable
private fun SettingsEntry(@StringRes title: Int, @StringRes summary: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick)
    )
}

/** Écran Profil relié à son ViewModel. */
@Composable
fun ProfileRoute(viewModel: ProfileViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ProfileContent(
        state = state,
        onEdit = viewModel::edit,
        onSave = { viewModel.save() },
        onSaveAndLeave = { viewModel.save { saved -> if (saved) onBack() } },
        onSavedMessageShown = viewModel::onSavedMessageShown,
        onBack = onBack
    )
}

/**
 * Écran Profil sans état. Quitter avec des modifications non enregistrées (flèche ou retour système) demande
 * confirmation : Enregistrer / Quitter sans enregistrer / Annuler. (Changer d'onglet par la barre du bas ne
 * le demande pas : limite acceptée.)
 */
@Composable
fun ProfileContent(
    state: ProfileUiState,
    onEdit: ((ProfileForm) -> ProfileForm) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onSaveAndLeave: () -> Unit = {},
    onSavedMessageShown: () -> Unit = {}
) {
    val snackbar = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val savedMessage = stringResource(R.string.profile_saved)
    LaunchedEffect(state.saved) {
        if (state.saved) {
            // Même correction que BUG-023 : affiché dans une portée indépendante de la clé de l'effet, puis
            // consommé (consommer avant `showSnackbar` dans l'effet annulait l'affichage). Pas de réaffichage
            // après une rotation.
            snackbarScope.launch { snackbar.showSnackbar(savedMessage) }
            onSavedMessageShown()
        }
    }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val requestBack = { if (state.hasUnsavedChanges) confirmLeave = true else onBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { confirmLeave = true }
    if (confirmLeave && state.hasUnsavedChanges) {
        UnsavedChangesDialog(
            canSave = state.form?.isValid == true,
            onSave = {
                confirmLeave = false
                onSaveAndLeave()
            },
            onDiscard = {
                confirmLeave = false
                onBack()
            },
            onDismiss = { confirmLeave = false }
        )
    }
    SubScreen(titleRes = R.string.profile_title, onBack = requestBack, snackbar = snackbar) {
        val form = state.form ?: return@SubScreen
        MainSportSection(selected = form.mainSport, onSelect = { sport -> onEdit { it.withMainSport(sport) } })
        OtherSportsSection(form, onToggle = { sport -> onEdit { it.toggleSport(sport) } })
        MeasurementsSection(
            form,
            onFtpChange = { text -> onEdit { it.copy(ftpText = text) } },
            onWeightChange = { text -> onEdit { it.copy(weightText = text) } }
        )
        SweatSection(selected = form.sweatProfile, onSelect = { level -> onEdit { it.copy(sweatProfile = level) } })
        HydrationSection(
            form,
            onRhythm = { minutes -> onEdit { it.copy(hydrationRhythmMin = minutes) } },
            onSips = { enabled -> onEdit { it.copy(sipRemindersEnabled = enabled) } }
        )
        if (!form.isValid) {
            Text(
                stringResource(R.string.profile_fix_errors),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
        Button(
            onClick = onSave,
            enabled = form.isValid,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.profile_save))
        }
    }
}

@Composable
private fun UnsavedChangesDialog(canSave: Boolean, onSave: () -> Unit, onDiscard: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_unsaved_title)) },
        text = {
            Text(
                stringResource(
                    if (canSave) R.string.profile_unsaved_text else R.string.profile_unsaved_text_invalid
                )
            )
        },
        confirmButton = {
            if (canSave) {
                TextButton(onClick = onSave) { Text(stringResource(R.string.profile_save)) }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDiscard) { Text(stringResource(R.string.profile_unsaved_discard)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.profile_unsaved_cancel)) }
            }
        }
    )
}

/** « À propos » : version et avertissement santé (INF-1 CA2). Sources et attributions : ticket 019. */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    SubScreen(titleRes = R.string.about_title, onBack = onBack) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            stringResource(R.string.about_disclaimer_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(top = 24.dp, bottom = 8.dp)
                .semantics { heading() }
        )
        DisclaimerText()
    }
}

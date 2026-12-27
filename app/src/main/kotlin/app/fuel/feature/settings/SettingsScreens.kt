package app.fuel.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.domain.ProfileForm
import app.fuel.feature.profile.CarbToleranceSection
import app.fuel.feature.profile.HydrationSection
import app.fuel.feature.profile.MainSportSection
import app.fuel.feature.profile.MeasurementsSection
import app.fuel.feature.profile.OtherSportsSection
import app.fuel.feature.profile.SweatSection
import app.fuel.reminders.ReminderScheduler
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Onglet Réglages (architecture §7, ticket 078) : listes segmentées par thème ([SettingsMenu.groups]) ; chaque ligne
 * a son icône au trait, son titre, son résumé, la valeur actuelle en pastille quand elle est connue ([values]) et un
 * chevron si elle ouvre un écran. Lignes ≥ 56 dp ; la dernière n'est jamais cachée par la barre flottante (062).
 */
@Composable
fun SettingsScreen(
    onOpenProfile: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenIntervals: () -> Unit = {},
    onOpenReminders: () -> Unit = {},
    onOpenWatchHelp: () -> Unit = {},
    onOpenData: () -> Unit = {},
    onOpenMethod: () -> Unit = {},
    values: SettingsMenuValues = SettingsMenuValues(),
    onShowPlanProductsChange: (Boolean) -> Unit = {},
    /** Ticket 126 : interrupteur « Rappel de départ » (actif par défaut). */
    onDepartureReminderChange: (Boolean) -> Unit = {},
    /** Ticket 054, plan B (`intervals.disabled=true`) : l'entrée Intervals.icu est masquée. */
    intervalsEnabled: Boolean = true
) {
    val open: (SettingsEntry) -> Unit = { entry ->
        when (entry) {
            SettingsEntry.Profile -> onOpenProfile()

            // Ticket 081 : l'appui sur la ligne bascule l'interrupteur (pas encore lu : montré désactivé, un appui active).
            SettingsEntry.PlanProducts -> onShowPlanProductsChange(values.showPlanProducts != true)

            // Ticket 126 : même motif ; couper retire alarmes et notification, rallumer les reprogramme.
            SettingsEntry.DepartureReminder -> onDepartureReminderChange(values.departureReminder != true)

            // PRO-4 : information seulement (métrique seul au MVP).
            SettingsEntry.Units -> Unit

            // Ticket 018 : connexion Intervals.icu (clé API dans le coffre chiffré).
            SettingsEntry.Intervals -> onOpenIntervals()

            // Ticket 015 : diagnostic des rappels (ADR 003) et relais sur la montre / le compteur (RAP-2 CA3).
            SettingsEntry.Reminders -> onOpenReminders()

            SettingsEntry.WatchHelp -> onOpenWatchHelp()

            // Ticket 017 : export / import JSON, « Supprimer toutes mes données » (HIS-5, ENF-4).
            SettingsEntry.Data -> onOpenData()

            // Ticket 019 : méthodes et sources (INF-2), puis à propos (version, attributions, licences).
            SettingsEntry.Method -> onOpenMethod()

            SettingsEntry.About -> onOpenAbout()
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FuelDimens.screenMargin)
            .padding(
                top = FuelDimens.screenMargin,
                // Ticket 062 : la dernière entrée n'est jamais cachée par la barre flottante.
                bottom = max(FuelDimens.screenMargin, LocalBottomBarClearance.current)
            )
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        SettingsMenu.groups(intervalsEnabled).forEach { group ->
            SectionHeader(group.title)
            SegmentedGroup(Modifier.fillMaxWidth()) {
                SettingsMenu.positions(group).forEach { (entry, position) ->
                    SettingsRow(
                        entry,
                        position,
                        SettingsMenu.value(entry, values),
                        checked = SettingsMenu.checked(entry, values),
                        onClick = { open(entry) }
                    )
                }
            }
        }
    }
}

/**
 * Ligne du menu : icône, titre, résumé, pastille de la valeur actuelle, chevron (si elle ouvre un écran) ou
 * interrupteur (ticket 081 : toute la ligne, ≥ 56 dp, est la cible ; son état est lu avec son libellé).
 */
@Composable
private fun SettingsRow(
    entry: SettingsEntry,
    position: SegmentPosition,
    value: SettingsValue?,
    checked: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalFuelPalette.current
    SegmentedItem(
        position = position,
        modifier = if (entry.isToggle) {
            Modifier.semantics { toggleableState = ToggleableState(checked) }
        } else {
            Modifier
        },
        onClick = if (entry.opensScreen || entry.isToggle) onClick else null,
        leading = {
            Icon(
                painterResource(entry.icon),
                contentDescription = null,
                tint = palette.onSurfaceVariant,
                modifier = Modifier.size(FuelDimens.icon)
            )
        },
        trailing = if (entry.opensScreen) {
            {
                Icon(
                    painterResource(R.drawable.ic_kit_chevron_right),
                    contentDescription = null,
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(FuelDimens.icon)
                )
            }
        } else if (entry.isToggle) {
            // Interrupteur d'affichage seul : la ligne entière porte l'appui (pas de double cible).
            { Switch(checked = checked, onCheckedChange = null) }
        } else {
            null
        }
    ) {
        Text(stringResource(entry.title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(entry.summary),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
        if (value != null) {
            StatusPill(
                state = value.state,
                text = stringResource(value.label),
                modifier = Modifier.padding(top = FuelDimens.targetGap)
            )
        }
    }
}

/**
 * Valeurs actuelles du menu lues sur l'appareil : connexion Intervals.icu (coffre), état des rappels (relu à chaque
 * retour sur l'onglet, comme l'écran « Rappels & batterie ») et, si [profiles] est fourni, le réglage d'affichage du
 * ticket 081 (DataStore du profil).
 */
@Composable
fun rememberSettingsMenuValues(
    account: IntervalsAccountRepository,
    scheduler: ReminderScheduler,
    profiles: ProfileRepository? = null
): SettingsMenuValues {
    val connected by account.connected.collectAsStateWithLifecycle(initialValue = null)
    val diagnostics = rememberReminderDiagnostics(scheduler)
    val planProductsFlow = remember(profiles) { profiles?.profile?.map { it.showPlanProducts } ?: flowOf(null) }
    val showPlanProducts by planProductsFlow.collectAsStateWithLifecycle(initialValue = null)
    val departureFlow = remember(profiles) { profiles?.profile?.map { it.departureReminderEnabled } ?: flowOf(null) }
    val departureReminder by departureFlow.collectAsStateWithLifecycle(initialValue = null)
    return SettingsMenuValues(
        intervalsConnected = connected,
        reminders = diagnostics.health,
        showPlanProducts = showPlanProducts,
        departureReminder = departureReminder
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
 * confirmation : Enregistrer / Quitter sans enregistrer / Annuler. Pas de barre d'onglets sur ce sous-écran
 * (ticket 062) : le retour est la seule sortie.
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
    // Ticket 078 : cadre de J, « Enregistrer » en action flottante (toujours visible, au-dessus du clavier) ; les
    // champs viennent du 077 (`ProfileFormFields.kt`).
    val form = state.form
    SubScreen(
        titleRes = R.string.profile_title,
        onBack = requestBack,
        snackbar = snackbar,
        floatingAction = if (form != null) {
            {
                FuelButton(
                    text = stringResource(R.string.profile_save),
                    onClick = onSave,
                    enabled = form.isValid,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            null
        }
    ) {
        if (form == null) return@SubScreen
        // Les sections posent elles-mêmes leurs titres et leurs marges (077).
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
        // Ticket 097 : intestin entraîné (plafond des glucides vélo selon la durée).
        CarbToleranceSection(form, onTrainedGut = { enabled -> onEdit { it.copy(trainedGut = enabled) } })
        if (!form.isValid) {
            // Phrase sous les champs ; « Enregistrer » est désactivé tant qu'une valeur est hors bornes.
            Text(
                stringResource(R.string.profile_fix_errors),
                style = MaterialTheme.typography.bodyLarge,
                color = LocalFuelPalette.current.error,
                modifier = Modifier.padding(vertical = FuelDimens.blockGap)
            )
        }
        Spacer(Modifier.height(FuelDimens.blockGap))
    }
}

/** Quitter avec des modifications : « Enregistrer » (si valide), « Quitter sans enregistrer », « Annuler ». */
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
            Column(horizontalAlignment = Alignment.End) {
                if (canSave) DialogButton(R.string.profile_save, onSave)
                DialogButton(R.string.profile_unsaved_discard, onDiscard)
                DialogButton(R.string.profile_unsaved_cancel, onDismiss)
            }
        }
    )
}

@Composable
private fun DialogButton(@StringRes label: Int, onClick: () -> Unit) {
    FuelButton(
        text = stringResource(label),
        onClick = onClick,
        variant = FuelButtonVariant.Text,
        size = FuelButtonSize.Medium
    )
}

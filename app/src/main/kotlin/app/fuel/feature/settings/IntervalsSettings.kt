package app.fuel.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.fuel.R
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.feature.session.IntervalsError
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.ui.components.ErrorBanner
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.FuelTextField
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Test de connexion Intervals.icu (remplaçable dans les tests). */
fun interface IntervalsConnectionTester {
    suspend fun test(credentials: IntervalsCredentials, today: LocalDate): NetworkResult<Unit>
}

/** Résultat affiché sous le formulaire. */
sealed interface IntervalsStatus {
    data object Idle : IntervalsStatus

    data object Testing : IntervalsStatus

    /** Clé enregistrée et acceptée par Intervals.icu. */
    data object Connected : IntervalsStatus

    /** Clé enregistrée sans test possible (hors ligne, délai…) : à retester plus tard. */
    data class SavedUntested(val error: IntervalsError) : IntervalsStatus

    data class Failed(val error: IntervalsError) : IntervalsStatus

    /** Saisie refusée avant tout appel. */
    data object InvalidInput : IntervalsStatus

    /** Le coffre n'a pas pu enregistrer la clé (Android Keystore indisponible). */
    data object SaveFailed : IntervalsStatus

    data object Disconnected : IntervalsStatus
}

/**
 * @property connected une clé est enregistrée dans le coffre.
 * @property athleteId identifiant athlète enregistré (pas un secret) ; la clé n'est **jamais** dans l'état.
 * @property wasReset le coffre était illisible et a été réinitialisé : la clé doit être ressaisie.
 */
data class IntervalsSettingsState(
    val connected: Boolean = false,
    val athleteId: String? = null,
    val status: IntervalsStatus = IntervalsStatus.Idle,
    val wasReset: Boolean = false,
    /** La clé enregistrée a été refusée par Intervals.icu au dernier test. */
    val rejected: Boolean = false
)

/**
 * Réglages > Intervals.icu (ticket 018, INT-1 CA1). La clé saisie passe directement de l'écran au coffre : elle
 * n'est gardée ni dans l'état, ni dans un `SavedStateHandle`.
 */
class IntervalsSettingsViewModel(
    private val account: IntervalsAccountRepository,
    private val tester: IntervalsConnectionTester,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {
    private val _state = MutableStateFlow(IntervalsSettingsState())
    private var testJob: Job? = null
    val state: StateFlow<IntervalsSettingsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            account.connected.collect { connected ->
                val athlete = if (connected) account.credentials()?.athleteId else null
                _state.update { it.copy(connected = connected, athleteId = athlete, wasReset = account.wasReset) }
            }
        }
    }

    /** Teste la clé saisie puis l'enregistre (chiffrée) ; refusée (401/404) ⇒ non enregistrée. */
    fun saveAndTest(athleteIdText: String, apiKeyText: String) {
        val athleteId = athleteIdText.trim().ifEmpty { IntervalsCredentials.DEFAULT_ATHLETE_ID }
        if (!IntervalsCredentials.isValidAthleteId(athleteId) || !IntervalsCredentials.isValidApiKey(apiKeyText)) {
            _state.update { it.copy(status = IntervalsStatus.InvalidInput) }
            return
        }
        val credentials = IntervalsCredentials(athleteId, apiKeyText.trim())
        runTest(credentials, saveOnSuccess = true)
    }

    /** « Tester la connexion » avec la clé enregistrée. */
    fun testSaved() {
        viewModelScope.launch {
            val credentials = account.credentials()
            if (credentials == null) {
                _state.update { it.copy(connected = false, wasReset = account.wasReset, status = IntervalsStatus.Idle) }
                return@launch
            }
            runTest(credentials, saveOnSuccess = false)
        }
    }

    /** Déconnexion = suppression de la clé (le bouton de choix d'une séance disparaît). */
    fun disconnect() {
        // BUG-025 : un test en cours ne doit pas réenregistrer la clé après la déconnexion.
        testJob?.cancel()
        testJob = null
        viewModelScope.launch {
            account.disconnect()
            _state.update { it.copy(status = IntervalsStatus.Disconnected, rejected = false) }
        }
    }

    private fun runTest(credentials: IntervalsCredentials, saveOnSuccess: Boolean) {
        if (_state.value.status == IntervalsStatus.Testing) return
        _state.update { it.copy(status = IntervalsStatus.Testing) }
        testJob = viewModelScope.launch {
            val result = tester.test(credentials, LocalDate.now(clock))
            val status = when (result) {
                is NetworkResult.Success -> {
                    if (!saveOnSuccess || save(credentials)) IntervalsStatus.Connected else IntervalsStatus.SaveFailed
                }

                is NetworkResult.Failure -> {
                    val error = IntervalsError.of(result.error)
                    val refused = result.error == NetworkError.Unauthorized ||
                        (result.error as? NetworkError.Http)?.status == 404 ||
                        result.error == NetworkError.InvalidRequest
                    if (saveOnSuccess && !refused) {
                        // Hors ligne, délai, quota… : la clé est probablement bonne, on la garde.
                        if (save(credentials)) IntervalsStatus.SavedUntested(error) else IntervalsStatus.SaveFailed
                    } else {
                        IntervalsStatus.Failed(error)
                    }
                }
            }
            // Clé enregistrée refusée (401/403) : ne plus afficher « Connecté ».
            val refusedSaved = !saveOnSuccess && result == NetworkResult.Failure(NetworkError.Unauthorized)
            _state.update {
                it.copy(
                    status = status,
                    rejected = if (status ==
                        IntervalsStatus.Connected
                    ) {
                        false
                    } else {
                        it.rejected || refusedSaved
                    }
                )
            }
        }
    }

    /** Écriture dans le coffre ; échec (Keystore indisponible…) ⇒ `false`, sans plantage. */
    private suspend fun save(credentials: IntervalsCredentials): Boolean = try {
        account.save(credentials)
        _state.update { it.copy(rejected = false) }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}

@Composable
fun IntervalsSettingsRoute(viewModel: IntervalsSettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    IntervalsSettingsContent(
        state = state,
        onSave = viewModel::saveAndTest,
        onTest = viewModel::testSaved,
        onDisconnect = viewModel::disconnect,
        onBack = onBack
    )
}

/**
 * Réglages > Intervals.icu, sans état (ticket 018, habillé au 078) : compte connecté (pastille, « Tester la
 * connexion » qui passe en chargement, « Déconnecter » en `Danger` avec confirmation), champs habillés pour saisir ou
 * remplacer la clé, résultat du dernier test (pastille verte si réussi, bandeau d'erreur avec la cause sinon). Ni la
 * clé ni l'identifiant athlète ne s'affichent en clair (CA1 du 078).
 */
@Composable
fun IntervalsSettingsContent(
    state: IntervalsSettingsState,
    onSave: (athleteId: String, apiKey: String) -> Unit,
    onTest: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    // BUG-150 : le champ ne contient jamais l'identifiant enregistré (ni affiché, ni copiable). Il démarre vide ;
    // l'identifiant actuel n'apparaît que masqué, en aide sous le champ ; ce que l'on tape le remplace entièrement.
    var athleteId by rememberSaveable(state.athleteId) { mutableStateOf("") }
    // Clé : `remember` (pas `rememberSaveable`) — jamais écrite dans l'état sauvegardé de l'activité.
    var apiKey by remember { mutableStateOf("") }
    var confirmDisconnect by remember { mutableStateOf(false) }
    // Bouton à mettre en chargement pendant le test : celui sur lequel on a appuyé.
    var savedTest by remember { mutableStateOf(false) }
    val testing = state.status == IntervalsStatus.Testing
    SubScreen(titleRes = R.string.intervals_settings_title, onBack = onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.padding(vertical = FuelDimens.blockGap)
        ) {
            Text(stringResource(R.string.intervals_settings_intro), style = MaterialTheme.typography.bodyLarge)
            if (state.wasReset) {
                InfoBlock(variant = InfoBlockVariant.Warning, text = stringResource(R.string.intervals_settings_reset))
            }
            if (state.connected) {
                ConnectedAccount(
                    state = state,
                    testing = testing && savedTest,
                    enabled = !testing,
                    onTest = {
                        savedTest = true
                        onTest()
                    },
                    onDisconnect = { confirmDisconnect = true }
                )
                SectionHeader(R.string.intervals_settings_replace)
            }
            FuelTextField(
                value = athleteId,
                onValueChange = { athleteId = it },
                label = stringResource(R.string.intervals_settings_athlete),
                supportingText = athleteHelp(state.athleteId),
                placeholder = IntervalsCredentials.DEFAULT_ATHLETE_ID.takeIf { state.athleteId == null },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth()
            )
            FuelTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = stringResource(R.string.intervals_settings_key),
                supportingText = stringResource(R.string.intervals_settings_key_help),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth()
            )
            FuelButton(
                text = stringResource(R.string.intervals_settings_save),
                onClick = {
                    savedTest = false
                    // Champ laissé vide : on garde l'identifiant enregistré (« 0 » si aucun compte).
                    onSave(athleteId.ifBlank { state.athleteId.orEmpty() }, apiKey)
                    apiKey = ""
                },
                enabled = !testing && apiKey.isNotBlank(),
                loading = testing && !savedTest,
                modifier = Modifier.fillMaxWidth()
            )
            StatusMessage(state.status)
            Text(
                stringResource(R.string.intervals_settings_privacy),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
        }
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(R.string.intervals_settings_disconnect_title)) },
            text = { Text(stringResource(R.string.intervals_settings_disconnect_text)) },
            confirmButton = {
                FuelButton(
                    text = stringResource(R.string.intervals_settings_disconnect),
                    onClick = {
                        confirmDisconnect = false
                        onDisconnect()
                    },
                    variant = FuelButtonVariant.Danger,
                    size = FuelButtonSize.Medium
                )
            },
            dismissButton = {
                FuelButton(
                    text = stringResource(R.string.profile_unsaved_cancel),
                    onClick = { confirmDisconnect = false },
                    variant = FuelButtonVariant.Text,
                    size = FuelButtonSize.Medium
                )
            }
        )
    }
}

/**
 * Compte enregistré : pastille « Connecté » (ou « Clé refusée »), phrase avec l'identifiant masqué, puis les deux
 * actions en pleine largeur (empilées : elles tiennent à 200 % sans couper un mot).
 */
@Composable
private fun ConnectedAccount(
    state: IntervalsSettingsState,
    testing: Boolean,
    enabled: Boolean,
    onTest: () -> Unit,
    onDisconnect: () -> Unit
) {
    val connectedText =
        if (state.rejected) R.string.intervals_settings_rejected else R.string.intervals_settings_connected
    SegmentedGroup {
        SegmentedBlock(position = SegmentPosition.First) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
                    .semantics(mergeDescendants = true) {}
            ) {
                if (state.rejected) {
                    StatusPill(StatusPillState.Problem, stringResource(R.string.intervals_settings_pill_rejected))
                } else {
                    StatusPill(StatusPillState.Ready, stringResource(R.string.settings_value_intervals_connected))
                }
                Text(
                    stringResource(connectedText, maskAthleteId(state.athleteId ?: "0")),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        SegmentedBlock(position = SegmentPosition.Last) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                FuelButton(
                    text = stringResource(R.string.intervals_settings_test),
                    onClick = onTest,
                    variant = FuelButtonVariant.Tonal,
                    size = FuelButtonSize.Medium,
                    enabled = enabled,
                    loading = testing,
                    modifier = Modifier.fillMaxWidth()
                )
                FuelButton(
                    text = stringResource(R.string.intervals_settings_disconnect),
                    onClick = onDisconnect,
                    variant = FuelButtonVariant.Danger,
                    size = FuelButtonSize.Medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Résultat du dernier essai : pastille verte (réussi), bandeau d'erreur avec la cause (refusé, saisie invalide,
 * coffre indisponible), avertissement (clé gardée sans test possible), pastille neutre (test en cours, déconnecté).
 * Annoncé à son apparition.
 */
@Composable
private fun StatusMessage(status: IntervalsStatus) {
    val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (status) {
        IntervalsStatus.Idle -> Unit

        IntervalsStatus.Testing ->
            StatusPill(StatusPillState.Neutral, stringResource(R.string.intervals_settings_testing), live)

        IntervalsStatus.Connected ->
            StatusPill(StatusPillState.Ready, stringResource(R.string.intervals_settings_ok), live)

        IntervalsStatus.Disconnected ->
            StatusPill(StatusPillState.Neutral, stringResource(R.string.intervals_settings_disconnected), live)

        IntervalsStatus.InvalidInput -> ErrorBanner(stringResource(R.string.intervals_settings_invalid))

        IntervalsStatus.SaveFailed -> ErrorBanner(stringResource(R.string.intervals_settings_save_failed))

        is IntervalsStatus.Failed -> ErrorBanner(errorText(status.error))

        is IntervalsStatus.SavedUntested -> InfoBlock(
            variant = InfoBlockVariant.Warning,
            text = stringResource(R.string.intervals_settings_saved_untested, errorText(status.error)),
            modifier = live
        )
    }
}

/**
 * Identifiant athlète masqué (CA1 du 078) : « 0 » (le compte de la clé) reste lisible ; sinon on garde les 2 premiers
 * et les 2 derniers caractères (« i1•••56 »), ou le premier seul pour un identifiant de 4 caractères ou moins. Même
 * longueur que l'original.
 */
fun maskAthleteId(id: String): String = when {
    id == IntervalsCredentials.DEFAULT_ATHLETE_ID || id.isEmpty() -> id
    id.length <= SHORT_ID -> id.take(1) + MASK.toString().repeat(id.length - 1)
    else -> id.take(KEPT) + MASK.toString().repeat(id.length - 2 * KEPT) + id.takeLast(KEPT)
}

private const val MASK = '•'
private const val KEPT = 2
private const val SHORT_ID = 4

/** Aide du champ : l'identifiant actuel, masqué, s'il y en a un (BUG-150), puis l'aide habituelle. */
@Composable
private fun athleteHelp(saved: String?): String {
    val help = stringResource(R.string.intervals_settings_athlete_help)
    return if (saved == null) {
        help
    } else {
        stringResource(R.string.intervals_settings_athlete_current, maskAthleteId(saved)) + "\n" + help
    }
}

@Composable
private fun errorText(error: IntervalsError): String = error.retryAfterSeconds?.let { seconds ->
    val minutes = ((seconds + 59) / 60).toInt().coerceAtLeast(1)
    pluralStringResource(R.plurals.intervals_error_rate_limited_retry, minutes, minutes)
} ?: stringResource(
    // Sur l'écran Réglages, pas de « vérifiez-la dans Réglages ».
    if (error.messageRes ==
        R.string.intervals_error_unauthorized
    ) {
        R.string.intervals_settings_unauthorized
    } else {
        error.messageRes
    }
)

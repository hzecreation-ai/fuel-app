package app.fuel.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.fuel.R
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.feature.session.IntervalsError
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.ui.components.SubScreen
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

@Composable
fun IntervalsSettingsContent(
    state: IntervalsSettingsState,
    onSave: (athleteId: String, apiKey: String) -> Unit,
    onTest: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    var athleteId by rememberSaveable(state.athleteId) {
        mutableStateOf(state.athleteId ?: IntervalsCredentials.DEFAULT_ATHLETE_ID)
    }
    // Clé : `remember` (pas `rememberSaveable`) — jamais écrite dans l'état sauvegardé de l'activité.
    var apiKey by remember { mutableStateOf("") }
    var confirmDisconnect by remember { mutableStateOf(false) }
    val testing = state.status == IntervalsStatus.Testing
    SubScreen(titleRes = R.string.intervals_settings_title, onBack = onBack) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.intervals_settings_intro), style = MaterialTheme.typography.bodyMedium)
            if (state.wasReset) {
                Text(stringResource(R.string.intervals_settings_reset), color = MaterialTheme.colorScheme.error)
            }
            if (state.connected) {
                val connectedText =
                    if (state.rejected) R.string.intervals_settings_rejected else R.string.intervals_settings_connected
                Text(
                    stringResource(connectedText, state.athleteId ?: "0"),
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onTest, enabled = !testing, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.intervals_settings_test))
                    }
                    OutlinedButton(onClick = { confirmDisconnect = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.intervals_settings_disconnect))
                    }
                }
                Text(stringResource(R.string.intervals_settings_replace), style = MaterialTheme.typography.titleSmall)
            }
            OutlinedTextField(
                value = athleteId,
                onValueChange = { athleteId = it },
                label = { Text(stringResource(R.string.intervals_settings_athlete)) },
                supportingText = { Text(stringResource(R.string.intervals_settings_athlete_help)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text(stringResource(R.string.intervals_settings_key)) },
                supportingText = { Text(stringResource(R.string.intervals_settings_key_help)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    onSave(athleteId, apiKey)
                    apiKey = ""
                },
                enabled = !testing && apiKey.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.intervals_settings_save))
            }
            StatusText(state.status)
            Text(stringResource(R.string.intervals_settings_privacy), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(R.string.intervals_settings_disconnect_title)) },
            text = { Text(stringResource(R.string.intervals_settings_disconnect_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisconnect = false
                    onDisconnect()
                }) { Text(stringResource(R.string.intervals_settings_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmDisconnect = false
                }) { Text(stringResource(R.string.profile_unsaved_cancel)) }
            }
        )
    }
}

@Composable
private fun StatusText(status: IntervalsStatus) {
    val text = when (status) {
        IntervalsStatus.Idle -> return

        IntervalsStatus.Testing -> stringResource(R.string.intervals_settings_testing)

        IntervalsStatus.Connected -> stringResource(R.string.intervals_settings_ok)

        IntervalsStatus.InvalidInput -> stringResource(R.string.intervals_settings_invalid)

        IntervalsStatus.SaveFailed -> stringResource(R.string.intervals_settings_save_failed)

        IntervalsStatus.Disconnected -> stringResource(R.string.intervals_settings_disconnected)

        is IntervalsStatus.SavedUntested ->
            stringResource(R.string.intervals_settings_saved_untested, errorText(status.error))

        is IntervalsStatus.Failed -> errorText(status.error)
    }
    val isError = status is IntervalsStatus.Failed || status == IntervalsStatus.InvalidInput ||
        status == IntervalsStatus.SaveFailed
    Text(
        text,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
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

package app.fuel.feature.settings

import androidx.annotation.StringRes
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.fuel.R
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsAuthMode
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.feature.session.IntervalsError
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsClient
import app.fuel.repository.IntervalsAuthFailure
import app.fuel.repository.IntervalsAuthState
import app.fuel.repository.IntervalsAuthorizer
import app.fuel.repository.IntervalsRevocation
import app.fuel.runSuspendCatching
import app.fuel.ui.components.DialogButtons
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

/** Résultat affiché sous le formulaire de la clé ou après « Tester la connexion ». */
sealed interface IntervalsStatus {
    data object Idle : IntervalsStatus

    data object Testing : IntervalsStatus

    /** Connexion enregistrée et acceptée par Intervals.icu. */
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
 * @property connected une connexion (jeton OAuth ou, en debug, clé) est enregistrée dans le coffre.
 * @property mode mode de la connexion ; `null` avec [connected] = clé API (écrans construits sans mode, tests).
 * @property athleteId identifiant athlète enregistré (pas un secret) ; ni la clé ni le jeton ne sont **jamais** dans
 * l'état.
 * @property athleteName nom reçu d'Intervals.icu en OAuth (« Connecté à Intervals.icu (*nom*) »).
 * @property wasReset le coffre était illisible et a été réinitialisé : il faut se reconnecter.
 * @property rejected la clé API enregistrée a été refusée au dernier test.
 * @property expired le jeton OAuth a été refusé (401/403) : « Connexion à Intervals.icu expirée » (CA10).
 * @property oauthConfigured un identifiant client est présent dans ce build (sinon bouton désactivé, CA1).
 * @property apiKeyEntry saisie de la clé API permise (builds debug seulement, CA14).
 * @property auth connexion OAuth en cours ou son issue.
 * @property keyRemoved release : une clé API trouvée dans le coffre a été effacée (invitation à se connecter).
 * @property revocation issue de la révocation à la dernière déconnexion (échec : texte « Réglages › Apps »).
 */
data class IntervalsSettingsState(
    val connected: Boolean = false,
    val athleteId: String? = null,
    val status: IntervalsStatus = IntervalsStatus.Idle,
    val wasReset: Boolean = false,
    val rejected: Boolean = false,
    val mode: IntervalsAuthMode? = null,
    val athleteName: String? = null,
    val expired: Boolean = false,
    val oauthConfigured: Boolean = false,
    val apiKeyEntry: Boolean = true,
    val auth: IntervalsAuthState = IntervalsAuthState.Idle,
    val keyRemoved: Boolean = false,
    val disconnecting: Boolean = false,
    val revocation: IntervalsRevocation? = null
) {
    val oauthConnected: Boolean get() = connected && mode == IntervalsAuthMode.OAUTH
    val keyConnected: Boolean get() = connected && mode != IntervalsAuthMode.OAUTH
}

/**
 * Réglages > Intervals.icu (tickets 018 et 054). Connexion OAuth par [authorizer] (rien ne passe par l'état : ni URL,
 * ni code, ni jeton) ; en debug, la clé saisie passe directement de l'écran au coffre, sans état ni `SavedStateHandle`.
 *
 * @param apiKeyEntry `BuildConfig.INTERVALS_API_KEY_ENTRY` (injecté pour tester les deux configurations, CA14).
 */
class IntervalsSettingsViewModel(
    private val account: IntervalsAccountRepository,
    private val tester: IntervalsConnectionTester,
    private val clock: Clock,
    private val authorizer: IntervalsAuthorizer? = null,
    private val apiKeyEntry: Boolean = true
) : ViewModel() {
    private val _state = MutableStateFlow(
        IntervalsSettingsState(oauthConfigured = authorizer?.configured == true, apiKeyEntry = apiKeyEntry)
    )
    private var testJob: Job? = null
    val state: StateFlow<IntervalsSettingsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            account.connected.collect { connected ->
                val info = if (connected) runSuspendCatching { account.info() }.getOrNull() else null
                _state.update {
                    it.copy(
                        connected = connected,
                        mode = info?.mode,
                        athleteId = info?.athleteId,
                        athleteName = info?.athleteName,
                        wasReset = account.wasReset
                    )
                }
            }
        }
        viewModelScope.launch { account.rejected.collect { r -> _state.update { it.copy(expired = r) } } }
        authorizer?.let { auth ->
            viewModelScope.launch { auth.state.collect { s -> _state.update { it.copy(auth = s) } } }
        }
        if (!apiKeyEntry) {
            viewModelScope.launch {
                if (runSuspendCatching { account.purgeDisallowedApiKey() }.getOrDefault(false)) {
                    _state.update { it.copy(keyRemoved = true) }
                }
            }
        }
    }

    /**
     * Prépare la connexion OAuth et renvoie l'URL à ouvrir dans le navigateur (jamais gardée dans l'état), ou `null`
     * (non configurée, coffre indisponible : l'état le dit).
     */
    suspend fun prepareAuthorization(): String? {
        _state.update { it.copy(status = IntervalsStatus.Idle, revocation = null) }
        return authorizer?.begin()
    }

    /** Le navigateur choisi n'a pas pu s'ouvrir. */
    fun onBrowserLaunched(kind: BrowserKind) {
        if (kind == BrowserKind.NONE) authorizer?.browserUnavailable()
    }

    /** Résultat de l'Auth Tab : l'adresse de retour part telle quelle à l'autoriseur (même traitement que l'intent). */
    fun onAuthTabResult(ok: Boolean, uri: String?) {
        if (ok && uri != null) authorizer?.complete(uri) else authorizer?.cancelled()
    }

    /** Retour dans l'appli pendant l'attente, sans adresse de retour : « Connexion annulée », tentative gardée. */
    fun onReturnedFromBrowser() {
        authorizer?.cancelled()
    }

    /** Teste la clé saisie puis l'enregistre (chiffrée) ; refusée (401/404) ⇒ non enregistrée. */
    fun saveAndTest(athleteIdText: String, apiKeyText: String) {
        if (!apiKeyEntry) return
        val athleteId = athleteIdText.trim().ifEmpty { IntervalsCredentials.DEFAULT_ATHLETE_ID }
        if (!IntervalsClient.isValidAthleteId(athleteId) || !IntervalsClient.isValidApiKey(apiKeyText)) {
            _state.update { it.copy(status = IntervalsStatus.InvalidInput) }
            return
        }
        val credentials = IntervalsCredentials(athleteId, apiKeyText.trim())
        runTest(credentials, saveOnSuccess = true)
    }

    /** « Tester la connexion » avec la connexion enregistrée (jeton ou clé). */
    fun testSaved() {
        viewModelScope.launch {
            val credentials = runSuspendCatching { account.credentials() }.getOrNull()
            if (credentials == null) {
                _state.update { it.copy(connected = false, wasReset = account.wasReset, status = IntervalsStatus.Idle) }
                return@launch
            }
            runTest(credentials, saveOnSuccess = false)
        }
    }

    /**
     * Déconnexion : en OAuth, révocation tentée (≤ 5 s) puis effacement local dans tous les cas (CA11) ; le bouton de
     * choix d'une séance disparaît.
     */
    fun disconnect() {
        // BUG-025 : un test en cours ne doit pas réenregistrer la clé après la déconnexion.
        testJob?.cancel()
        testJob = null
        _state.update { it.copy(disconnecting = true, revocation = null) }
        viewModelScope.launch {
            val revocation = authorizer?.disconnect() ?: run {
                runSuspendCatching { account.disconnect() }
                IntervalsRevocation.NOT_NEEDED
            }
            _state.update {
                it.copy(
                    status = IntervalsStatus.Disconnected,
                    rejected = false,
                    disconnecting = false,
                    revocation = revocation
                )
            }
        }
    }

    override fun onCleared() {
        authorizer?.acknowledge()
    }

    private fun runTest(credentials: IntervalsCredentials, saveOnSuccess: Boolean) {
        if (_state.value.status == IntervalsStatus.Testing) return
        _state.update { it.copy(status = IntervalsStatus.Testing) }
        val oauth = credentials.mode == IntervalsAuthMode.OAUTH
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
            // Connexion enregistrée refusée (401/403) : ne plus afficher « Connecté ».
            val refusedSaved = !saveOnSuccess && result == NetworkResult.Failure(NetworkError.Unauthorized)
            // OAuth (CA10) : un test réussi relance les appels automatiques ; un refus les arrête.
            if (oauth && status == IntervalsStatus.Connected) account.clearRejected()
            if (oauth && refusedSaved) account.markRejected()
            _state.update {
                it.copy(
                    // Jeton refusé : le bloc « Connexion expirée » l'explique, pas de « Clé API refusée ».
                    status = if (oauth && refusedSaved) IntervalsStatus.Idle else status,
                    rejected = if (status == IntervalsStatus.Connected) {
                        false
                    } else {
                        it.rejected || (refusedSaved && !oauth)
                    }
                )
            }
        }
    }

    /** Écriture dans le coffre ; échec (Keystore indisponible…) ⇒ `false`, sans plantage. */
    private suspend fun save(credentials: IntervalsCredentials): Boolean =
        runSuspendCatching { account.save(credentials) }.fold(
            onSuccess = {
                _state.update { it.copy(rejected = false) }
                true
            },
            onFailure = { false }
        )
}

/**
 * Écran relié à son ViewModel : lancement du navigateur (Auth Tab, repli Custom Tab puis navigateur, [probe]) et
 * retour sans adresse de retour détecté à la reprise de l'écran.
 */
@Composable
fun IntervalsSettingsRoute(
    viewModel: IntervalsSettingsViewModel,
    onBack: () -> Unit,
    redirectScheme: String = "",
    // Une seule sonde par écran : sinon le lanceur du navigateur serait recréé à chaque recomposition.
    probe: BrowserProbe = LocalContext.current.let { context -> remember(context) { AndroidBrowserProbe(context) } }
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var launched by remember { mutableStateOf(false) }
    val launchBrowser = rememberIntervalsBrowserLauncher(redirectScheme, probe) { ok, uri ->
        launched = false
        viewModel.onAuthTabResult(ok, uri)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (launched) {
            launched = false
            viewModel.onReturnedFromBrowser()
        }
    }
    IntervalsSettingsContent(
        state = state,
        onSave = viewModel::saveAndTest,
        onTest = viewModel::testSaved,
        onDisconnect = viewModel::disconnect,
        onBack = onBack,
        onConnect = {
            scope.launch {
                val url = viewModel.prepareAuthorization() ?: return@launch
                val kind = launchBrowser(url)
                launched = kind != BrowserKind.NONE
                viewModel.onBrowserLaunched(kind)
            }
        }
    )
}

/**
 * Réglages > Intervals.icu, sans état (tickets 018, 078 et 054) :
 * - connexion OAuth : « Se connecter à Intervals.icu » (désactivé si ce build n'a pas d'identifiant client), état de
 *   la connexion en cours ou son échec, compte connecté « Connecté à Intervals.icu (*nom*) » avec « Tester la
 *   connexion » et « Déconnecter », ou « expirée » avec « Se reconnecter » ;
 * - builds debug : saisie de la clé API repliée sous « Clé API (développement) » (CA14), dépliée si la connexion
 *   actuelle utilise une clé.
 * Ni la clé, ni le jeton, ni l'identifiant athlète ne s'affichent en clair (CA1 du 078).
 */
@Composable
fun IntervalsSettingsContent(
    state: IntervalsSettingsState,
    onSave: (athleteId: String, apiKey: String) -> Unit,
    onTest: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
    onConnect: () -> Unit = {}
) {
    var confirmDisconnect by remember { mutableStateOf(false) }
    // Bouton à mettre en chargement pendant le test : celui sur lequel on a appuyé.
    var savedTest by remember { mutableStateOf(false) }
    val testing = state.status == IntervalsStatus.Testing
    SubScreen(titleRes = R.string.intervals_settings_title, onBack = onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.padding(vertical = FuelDimens.blockGap)
        ) {
            Text(stringResource(R.string.intervals_oauth_intro), style = MaterialTheme.typography.bodyLarge)
            if (state.wasReset) {
                InfoBlock(variant = InfoBlockVariant.Warning, text = stringResource(R.string.intervals_oauth_reset))
            }
            if (state.keyRemoved) {
                InfoBlock(variant = InfoBlockVariant.Info, text = stringResource(R.string.intervals_oauth_key_removed))
            }
            when {
                state.oauthConnected -> OAuthAccount(
                    state = state,
                    testing = testing,
                    onTest = {
                        savedTest = true
                        onTest()
                    },
                    onDisconnect = { confirmDisconnect = true },
                    onReconnect = onConnect
                )

                state.keyConnected -> ConnectedAccount(
                    state = state,
                    testing = testing && savedTest,
                    enabled = !testing && !state.disconnecting,
                    onTest = {
                        savedTest = true
                        onTest()
                    },
                    onDisconnect = { confirmDisconnect = true }
                )
            }
            if (!state.oauthConnected) ConnectBlock(state, onConnect)
            AuthMessage(state.auth)
            RevocationMessage(state)
            if (state.oauthConnected || !state.apiKeyEntry) StatusMessage(state.status, oauth = state.oauthConnected)
            Text(
                stringResource(R.string.intervals_oauth_privacy),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
            if (state.apiKeyEntry) {
                DevKeySection(state, testing = testing, savedTest = savedTest, onSave = { athlete, key ->
                    savedTest = false
                    onSave(athlete, key)
                })
            }
        }
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(stringResource(R.string.intervals_settings_disconnect_title)) },
            text = { Text(stringResource(R.string.intervals_oauth_disconnect_text)) },
            confirmButton = {
                DialogButtons(
                    confirmText = stringResource(R.string.intervals_settings_disconnect),
                    onConfirm = {
                        confirmDisconnect = false
                        onDisconnect()
                    },
                    dismissText = stringResource(R.string.profile_unsaved_cancel),
                    onDismiss = { confirmDisconnect = false },
                    destructive = true
                )
            }
        )
    }
}

/** « Se connecter à Intervals.icu » (ou message « non configurée » et bouton désactivé, CA1). */
@Composable
private fun ConnectBlock(state: IntervalsSettingsState, onConnect: () -> Unit) {
    val busy = state.auth == IntervalsAuthState.Awaiting || state.auth == IntervalsAuthState.Exchanging
    FuelButton(
        text = stringResource(R.string.intervals_oauth_connect),
        onClick = onConnect,
        enabled = state.oauthConfigured && !busy && !state.disconnecting,
        loading = busy,
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        stringResource(
            if (state.oauthConfigured) {
                R.string.intervals_oauth_connect_help
            } else {
                R.string.intervals_oauth_not_configured
            }
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/**
 * Compte OAuth : pastille « Connecté » (ou « Expirée » avec le bandeau et « Se reconnecter »), « Connecté à
 * Intervals.icu (*nom*) », puis « Tester la connexion » et « Déconnecter », empilés (200 % sans couper un mot).
 */
@Composable
private fun OAuthAccount(
    state: IntervalsSettingsState,
    testing: Boolean,
    onTest: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit
) {
    val busy = testing || state.disconnecting ||
        state.auth == IntervalsAuthState.Awaiting || state.auth == IntervalsAuthState.Exchanging
    SegmentedGroup {
        SegmentedBlock(position = SegmentPosition.First) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
                    .semantics(mergeDescendants = true) {}
            ) {
                if (state.expired) {
                    StatusPill(StatusPillState.Problem, stringResource(R.string.intervals_oauth_pill_expired))
                } else {
                    StatusPill(StatusPillState.Ready, stringResource(R.string.settings_value_intervals_connected))
                }
                Text(
                    state.athleteName?.let { stringResource(R.string.intervals_oauth_connected_named, it) }
                        ?: stringResource(R.string.intervals_oauth_connected),
                    style = MaterialTheme.typography.bodyLarge
                )
                if (state.expired) {
                    Text(stringResource(R.string.intervals_oauth_expired), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        SegmentedBlock(position = SegmentPosition.Last) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                if (state.expired) {
                    FuelButton(
                        text = stringResource(R.string.intervals_oauth_reconnect),
                        onClick = onReconnect,
                        size = FuelButtonSize.Medium,
                        enabled = state.oauthConfigured && !busy,
                        loading = state.auth == IntervalsAuthState.Awaiting ||
                            state.auth == IntervalsAuthState.Exchanging,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                FuelButton(
                    text = stringResource(R.string.intervals_settings_test),
                    onClick = onTest,
                    variant = FuelButtonVariant.Tonal,
                    size = FuelButtonSize.Medium,
                    enabled = !busy,
                    loading = testing,
                    modifier = Modifier.fillMaxWidth()
                )
                FuelButton(
                    text = stringResource(R.string.intervals_settings_disconnect),
                    onClick = onDisconnect,
                    variant = FuelButtonVariant.Danger,
                    size = FuelButtonSize.Medium,
                    enabled = !state.disconnecting,
                    loading = state.disconnecting,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Connexion en cours (pastille) ou son issue (réussie, annulée, échouée…), annoncée à son apparition. */
@Composable
private fun AuthMessage(auth: IntervalsAuthState) {
    val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (auth) {
        IntervalsAuthState.Idle -> Unit

        IntervalsAuthState.Awaiting ->
            StatusPill(StatusPillState.Neutral, stringResource(R.string.intervals_oauth_waiting), live)

        IntervalsAuthState.Exchanging ->
            StatusPill(StatusPillState.Neutral, stringResource(R.string.intervals_oauth_exchanging), live)

        IntervalsAuthState.Connected ->
            StatusPill(StatusPillState.Ready, stringResource(R.string.intervals_oauth_success), live)

        is IntervalsAuthState.Failed -> ErrorBanner(stringResource(auth.reason.messageRes()), live)
    }
}

/** Après une déconnexion : confirmation, ou révocation impossible avec le chemin dans Intervals.icu (CA11). */
@Composable
private fun RevocationMessage(state: IntervalsSettingsState) {
    when (state.revocation) {
        null -> Unit

        IntervalsRevocation.FAILED ->
            InfoBlock(variant = InfoBlockVariant.Warning, text = stringResource(R.string.intervals_oauth_revoke_failed))

        IntervalsRevocation.REVOKED, IntervalsRevocation.NOT_NEEDED -> StatusPill(
            StatusPillState.Neutral,
            stringResource(R.string.intervals_oauth_disconnected),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

/**
 * Builds debug : saisie de la clé API, repliée sous « Clé API (développement) » avec l'avertissement d'accès complet
 * (CA14). Dépliée d'office quand la connexion actuelle utilise une clé.
 */
@Composable
private fun DevKeySection(
    state: IntervalsSettingsState,
    testing: Boolean,
    savedTest: Boolean,
    onSave: (athleteId: String, apiKey: String) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(state.keyConnected) }
    // BUG-150 : le champ ne contient jamais l'identifiant enregistré (ni affiché, ni copiable). Il démarre vide ;
    // l'identifiant actuel n'apparaît que masqué, en aide sous le champ ; ce que l'on tape le remplace entièrement.
    var athleteId by rememberSaveable(state.athleteId) { mutableStateOf("") }
    // Clé : `remember` (pas `rememberSaveable`) — jamais écrite dans l'état sauvegardé de l'activité.
    var apiKey by remember { mutableStateOf("") }
    val keyAthlete = state.athleteId.takeIf { state.keyConnected }
    SectionHeader(R.string.intervals_dev_key_title)
    FuelButton(
        text = stringResource(if (expanded) R.string.intervals_dev_key_hide else R.string.intervals_dev_key_show),
        onClick = { expanded = !expanded },
        variant = FuelButtonVariant.Outline,
        size = FuelButtonSize.Medium,
        modifier = Modifier.fillMaxWidth()
    )
    if (!expanded) return
    InfoBlock(variant = InfoBlockVariant.Safety, text = stringResource(R.string.intervals_dev_key_warning))
    FuelTextField(
        value = athleteId,
        onValueChange = { athleteId = it },
        label = stringResource(R.string.intervals_settings_athlete),
        supportingText = athleteHelp(keyAthlete),
        placeholder = IntervalsCredentials.DEFAULT_ATHLETE_ID.takeIf { keyAthlete == null },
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
            // Champ laissé vide : on garde l'identifiant enregistré (« 0 » si aucun compte).
            onSave(athleteId.ifBlank { keyAthlete.orEmpty() }, apiKey)
            apiKey = ""
        },
        enabled = !testing && !state.disconnecting && apiKey.isNotBlank(),
        loading = testing && !savedTest,
        modifier = Modifier.fillMaxWidth()
    )
    if (!state.oauthConnected) StatusMessage(state.status)
    Text(
        stringResource(R.string.intervals_settings_privacy),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/**
 * Compte enregistré avec une clé API : pastille « Connecté » (ou « Clé refusée »), phrase avec l'identifiant masqué,
 * puis les deux actions en pleine largeur (empilées : elles tiennent à 200 % sans couper un mot).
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
                    enabled = !state.disconnecting,
                    loading = state.disconnecting,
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
private fun StatusMessage(status: IntervalsStatus, oauth: Boolean = false) {
    val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    when (status) {
        IntervalsStatus.Idle -> Unit

        IntervalsStatus.Testing ->
            StatusPill(StatusPillState.Neutral, stringResource(R.string.intervals_settings_testing), live)

        IntervalsStatus.Connected ->
            StatusPill(
                StatusPillState.Ready,
                stringResource(if (oauth) R.string.intervals_oauth_success else R.string.intervals_settings_ok),
                live
            )

        // La déconnexion est annoncée par [RevocationMessage].
        IntervalsStatus.Disconnected -> Unit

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

/** Texte d'un échec de connexion OAuth (ticket 054, CA6 ; ADR 011 : la cause est traduite à l'écran). */
@StringRes
fun IntervalsAuthFailure.messageRes(): Int = when (this) {
    IntervalsAuthFailure.CANCELLED -> R.string.intervals_oauth_cancelled
    IntervalsAuthFailure.FAILED -> R.string.intervals_oauth_failed
    IntervalsAuthFailure.INSUFFICIENT_SCOPE -> R.string.intervals_oauth_insufficient
    IntervalsAuthFailure.SAVE_FAILED -> R.string.intervals_oauth_save_failed
    IntervalsAuthFailure.NOT_CONFIGURED -> R.string.intervals_oauth_not_configured
    IntervalsAuthFailure.NO_BROWSER -> R.string.intervals_oauth_no_browser
}

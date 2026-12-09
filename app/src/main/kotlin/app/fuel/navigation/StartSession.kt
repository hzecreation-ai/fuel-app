package app.fuel.navigation

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import app.fuel.AppContainer
import app.fuel.BackgroundErrors
import app.fuel.R
import app.fuel.reminders.ReminderNotifications
import app.fuel.reminders.StartResult
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Suite d'un démarrage de séance, à traiter une seule fois par la coque (ticket 092). */
sealed interface StartSessionEvent {
    /** Ouvrir la séance en cours [sessionId] ; [otherActive] : c'est une autre séance, déjà en cours (message). */
    data class OpenLive(val sessionId: Long, val otherActive: Boolean) : StartSessionEvent

    /** Démarrage impossible ou en échec : message « live_start_failed », pas de navigation (ticket 044). */
    data object Failed : StartSessionEvent
}

/**
 * [event] en attente dans [StartSessionViewModel.events], avec son numéro [id], unique et croissant (BUG-192) : deux
 * événements égaux (deux échecs) restent distincts, si bien que deux listes en attente successives ne sont jamais
 * égales et que le `StateFlow` publie toujours la suivante.
 */
data class PendingStartSessionEvent(val id: Long, val event: StartSessionEvent)

/**
 * « Démarrer la séance » (ticket 015) sans `NavController` capturé (ticket 092, revue de conception §3) : le démarrage
 * tourne dans [appScope] (I2 : il va à son terme même si l'écran est quitté ou recréé pendant l'écriture), puis son
 * issue est déposée dans [events], que la coque lit avec **son** `NavController` du moment. Le ViewModel appartient à
 * l'activité : il survit à sa recréation (rotation, changement de thème), et un événement arrivé entre-temps attend
 * que la nouvelle coque le lise et l'acquitte ([consume]).
 *
 * Ticket 044 (ADR 007) : un démarrage en échec donne [StartSessionEvent.Failed], sans plantage ; la séance reste
 * « prévue ». Une `Error` remonte au gestionnaire commun de `appScope` sous le nom [START_SESSION].
 * [startSession] est remplaçable dans les tests.
 */
class StartSessionViewModel(
    private val appScope: CoroutineScope,
    private val startSession: suspend (Long) -> StartResult
) : ViewModel() {
    // BUG-184 : liste acquittée plutôt qu'un canal. Un événement lu d'un canal puis annulé avant son traitement (coque
    // détruite entre la reprise et l'exécution du collecteur) était perdu ; ici il reste en attente tant que la coque
    // ne l'a pas acquitté par [consume], juste après l'avoir traité (sans suspension entre les deux).
    // BUG-192 : chaque événement a son numéro, jamais réutilisé (même après acquittement), sans quoi un événement égal
    // au précédent, arrivé pendant son traitement, redonnait une liste égale à la dernière lue et restait en attente.
    private val pending = MutableStateFlow<List<PendingStartSessionEvent>>(emptyList())
    private val nextId = AtomicLong()

    /** Issues des démarrages pas encore traitées, de la plus ancienne à la plus récente. */
    val events: StateFlow<List<PendingStartSessionEvent>> = pending.asStateFlow()

    /** Acquitte l'événement numéro [id], traité par la coque : il n'est plus jamais relu. */
    fun consume(id: Long) {
        pending.update { list -> list.filterNot { it.id == id } }
    }

    /**
     * Démarre la séance [sessionId]. Ticket 040 : [openOnStarted] faux pour « Démarrer » de l'écran Séance en cours
     * en mode « prête » : l'écran, déjà affiché, passe en mode « en cours » sans changer de page.
     */
    fun start(sessionId: Long, openOnStarted: Boolean) {
        appScope.launch(CoroutineName(START_SESSION)) {
            outcome(startOrNull(sessionId, startSession), sessionId, openOnStarted)?.let { event ->
                val item = PendingStartSessionEvent(nextId.getAndIncrement(), event)
                pending.update { it + item }
            }
        }
    }
}

/** Événement à produire pour l'issue [result] du démarrage de [sessionId] (`null` : échec, voir [startOrNull]). */
internal fun outcome(result: StartResult?, sessionId: Long, openOnStarted: Boolean): StartSessionEvent? =
    when (result) {
        null, StartResult.NotStartable -> StartSessionEvent.Failed
        StartResult.Started -> if (openOnStarted) StartSessionEvent.OpenLive(sessionId, otherActive = false) else null
        is StartResult.OtherActive -> StartSessionEvent.OpenLive(result.sessionId, otherActive = true)
    }

/** Seule fabrique du ViewModel de démarrage : démarrage réel de la séance en cours (ticket 015). */
internal fun startSessionViewModelFactory(container: AppContainer) =
    screenViewModelFactory(container) { StartSessionViewModel(container.appScope) { container.liveSession.start(it) } }

/**
 * Lit les issues des démarrages (ticket 092) et navigue avec [navController], celui de la coque affichée. Un appel par
 * coque, **après** son `NavHost` et dans la même composition (BUG-184) : le graphe est donné au `NavController` avant
 * que l'effet ne lise un événement déjà en attente. Chaque événement est acquitté juste après son traitement.
 */
@Composable
internal fun StartSessionEvents(viewModel: StartSessionViewModel, navController: NavController) {
    val context = LocalContext.current.applicationContext
    val otherMessage = stringResource(R.string.live_start_other)
    val failedMessage = stringResource(R.string.live_start_failed)
    LaunchedEffect(viewModel, navController) {
        // Un événement à la fois : son acquittement publie la liste suivante (jamais égale à celle-ci, BUG-192).
        viewModel.events.collect { events ->
            val (id, event) = events.firstOrNull() ?: return@collect
            when (event) {
                StartSessionEvent.Failed -> Toast.makeText(context, failedMessage, Toast.LENGTH_LONG).show()

                is StartSessionEvent.OpenLive -> {
                    if (event.otherActive) Toast.makeText(context, otherMessage, Toast.LENGTH_LONG).show()
                    navController.navigate(Routes.Live(event.sessionId)) { popUpTo(Routes.Home) }
                }
            }
            viewModel.consume(id)
        }
    }
}

/**
 * « Démarrer la séance » (ticket 015) : demande d'abord l'autorisation des notifications si besoin (Android 13+,
 * note du ticket 009 : demandée au moment où les rappels servent), puis lance le démarrage par [viewModel], qui ouvre
 * la séance en cours (voir [StartSessionEvents]). Une autre séance déjà en cours est ouverte à la place.
 * [openOnStarted] : voir [StartSessionViewModel.start].
 *
 * [remindersDuringEffort] (ticket 084-g, CA5) : la séance a-t-elle des rappels pendant l'effort
 * (`Sport.remindersDuringEffort` de son sport) ? Sinon (natation), l'autorisation des notifications n'est **pas**
 * demandée : aucune notification ne sera envoyée. Inconnu (séance pas encore lue) : demandée, comme avant.
 */
@Composable
internal fun rememberStartSession(
    viewModel: StartSessionViewModel,
    openOnStarted: Boolean = true,
    remindersDuringEffort: (Long) -> Boolean = { true }
): (Long) -> Unit {
    val context = LocalContext.current
    var pendingStart by rememberSaveable { mutableStateOf<Long?>(null) }
    // Refus de l'autorisation : la séance démarre quand même (l'écran signale « Rappels peut-être en retard »).
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingStart?.let { viewModel.start(it, openOnStarted) }
        pendingStart = null
    }
    return { sessionId ->
        val asks = remindersDuringEffort(sessionId)
        if (asks && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotifications.canPost(context)) {
            pendingStart = sessionId
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.start(sessionId, openOnStarted)
        }
    }
}

/** Nom du traitement de fond du démarrage d'une séance (ADR 007), visible dans `adb logcat -s FuelBackground`. */
internal const val START_SESSION = "start-session"

/**
 * Démarrage protégé (ADR 007, `try/catch` ciblé) : `null` si [startSession] lève une exception, journalisée sans
 * donnée personnelle. L'annulation est relancée, jamais avalée ; une `Error` remonte au gestionnaire commun.
 */
internal suspend fun startOrNull(sessionId: Long, startSession: suspend (Long) -> StartResult): StartResult? = try {
    startSession(sessionId)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    BackgroundErrors.log(START_SESSION, e)
    null
}

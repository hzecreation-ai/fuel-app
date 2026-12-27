package app.fuel

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import app.fuel.data.DataModule
import app.fuel.domain.SessionPrecalculator
import app.fuel.feature.settings.AppDataManagement
import app.fuel.feature.settings.DataManagement
import app.fuel.feature.settings.IntervalsConnectionTester
import app.fuel.location.AndroidCoarseLocationProvider
import app.fuel.location.CoarseLocationProvider
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.intervals.IntervalsClient
import app.fuel.network.intervals.IntervalsOAuthClient
import app.fuel.network.weather.OpenMeteoClient
import app.fuel.network.weather.WeatherProvider
import app.fuel.reminders.DepartureReminders
import app.fuel.reminders.LiveSessionController
import app.fuel.repository.DisabledPlannedWorkoutSource
import app.fuel.repository.IntervalsAuthorizer
import app.fuel.repository.IntervalsOAuthConfig
import app.fuel.repository.IntervalsPlannedWorkoutSource
import app.fuel.repository.PlannedWorkoutSource
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.repository.toAuth
import io.ktor.client.HttpClient
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Conteneur de dépendances (DI manuelle, ADR 001), créé une seule fois par [FuelApplication].
 *
 * Les dépôts, clients HTTP et planificateurs y sont ajoutés par les tickets, sous forme de propriétés `by lazy`.
 */
class AppContainer(private val appContext: Context, val backgroundReporter: BackgroundErrorReporter) {
    /** Données locales (ticket 008) : base Room, DataStore du profil, dépôts. Une seule instance par processus. */
    val data: DataModule by lazy {
        DataModule(appContext, intervalsApiKeyAllowed = BuildConfig.INTERVALS_API_KEY_ENTRY) { clock.millis() }
    }

    /**
     * Horloge commune de l'appli (ticket 100) : **seule** lecture de l'heure système du code de production. Écrans,
     * ViewModels, dépôts, client météo, rappels et service de la séance en cours la reçoivent d'ici (garde-fou
     * `ProductionClockGuardTest`) ; remplaçable par une horloge fixe dans les tests (BUG-079, `TestClocks.fixed()`).
     * Les dépendances la lisent à chaque appel (`{ clock.millis() }`) ou à leur création, après ce remplacement.
     * Son fuseau suit celui du téléphone, même appli restée en mémoire (BUG-190, [SystemZoneClock]).
     */
    val clock: Clock by lazy { SystemZoneClock }

    /**
     * Gestionnaire commun des erreurs de fond (ticket 044, ADR 007) : journal local, message court en debug,
     * signalement strict dans les tests. Aussi utilisé par les actions de la séance en cours (décision P2).
     */
    val backgroundErrors: CoroutineExceptionHandler = BackgroundErrors.handler(backgroundReporter)

    /**
     * Portée de l'appli (vit autant que le processus) : traitements des récepteurs de rappels (`goAsync`) et du
     * service, qui ne doivent pas dépendre d'un écran. Seule portée de fond autorisée (ADR 007) : chaque
     * `appScope.launch` porte un `CoroutineName` ; une erreur imprévue y est signalée sans faire planter l'appli.
     */
    val appScope: CoroutineScope = appScopeOf(backgroundErrors)

    /**
     * Rappel de départ (ticket 126, ADR 015) : alarme unique et notification à l'heure prévue de la prochaine séance
     * prête ; même planificateur et même horloge que la séance en cours.
     */
    val departureReminders: DepartureReminders by lazy {
        DepartureReminders(appContext, data.sessionRepository, data.profileRepository, liveSession, clock)
    }

    /** Rappels de la séance en cours (ticket 015, ADR 003) : alarmes, notifications, service ; état en Room. */
    val liveSession: LiveSessionController by lazy {
        LiveSessionController(appContext, data.sessionRepository, data.profileRepository, clock = { clock.millis() })
    }

    /** Client HTTP unique de l'appli (moteur OkHttp), partagé par Open-Meteo et Intervals.icu (ticket 018). */
    val httpClient: HttpClient by lazy { HttpClientFactory.create() }

    /** Météo automatique (ticket 011, ADR 005). */
    val weatherProvider: WeatherProvider by lazy { OpenMeteoClient(httpClient, clock) }

    /** Client Intervals.icu (ticket 018, ADR 004) ; le jeton (ou la clé) est lu dans le coffre à chaque appel. */
    val intervalsClient: IntervalsClient by lazy { IntervalsClient(httpClient) }

    /**
     * Intervals.icu présent dans cette version (ticket 054, ADR 008 § 9) : `false` avec `intervals.disabled=true`
     * (plan B) ; la section est alors masquée (Réglages, accueil, Nouvelle séance).
     */
    val intervalsEnabled: Boolean = BuildConfig.INTERVALS_ENABLED

    /** Saisie de la clé API (ADR 008 § 5) : builds debug seulement. */
    val intervalsApiKeyEntry: Boolean = BuildConfig.INTERVALS_API_KEY_ENTRY && intervalsEnabled

    /** Connexion OAuth (ticket 054, ADR 008 § 7) : identifiant client de build, adresse de retour = applicationId. */
    val intervalsOAuthConfig: IntervalsOAuthConfig = IntervalsOAuthConfig(
        clientId = BuildConfig.INTERVALS_CLIENT_ID.takeIf { intervalsEnabled }.orEmpty(),
        redirectUri = IntervalsOAuthConfig.redirectUriFor(BuildConfig.APPLICATION_ID)
    )

    /**
     * Connexion à Intervals.icu (ticket 054) : un seul autoriseur par processus, point d'entrée des deux chemins de
     * retour (Auth Tab, `IntervalsRedirectActivity`). Après une connexion ou une déconnexion, caches 022/025 vidés.
     */
    val intervalsAuthorizer: IntervalsAuthorizer by lazy {
        IntervalsAuthorizer(
            account = data.intervalsAccount,
            oauth = IntervalsOAuthClient(httpClient),
            config = intervalsOAuthConfig,
            appScope = appScope,
            clock = clock,
            onConnectionChanged = {
                upcomingWorkouts.clear()
                sessionPrecalculator.clear()
            }
        )
    }

    /** Séances planifiées des 7 prochains jours (écran Nouvelle séance) ; aucune si Intervals.icu est masqué. */
    val plannedWorkouts: PlannedWorkoutSource by lazy {
        if (intervalsEnabled) {
            IntervalsPlannedWorkoutSource(data.intervalsAccount, intervalsClient, clock)
        } else {
            DisabledPlannedWorkoutSource
        }
    }

    /** Séances à venir de l'accueil (ticket 022) : cache mémoire de la session, une requête par minute au plus. */
    val upcomingWorkouts: UpcomingWorkoutsRepository by lazy {
        UpcomingWorkoutsRepository(plannedWorkouts, nowMillis = { clock.millis() })
    }

    /** Pré-calcul des séances à venir (ticket 025) : cache mémoire, jamais persisté. */
    val sessionPrecalculator: SessionPrecalculator by lazy {
        SessionPrecalculator(weatherProvider, locationProvider, clock = clock)
    }

    /** « Tester la connexion » (Réglages > Intervals.icu). */
    val intervalsConnectionTester: IntervalsConnectionTester by lazy {
        IntervalsConnectionTester { credentials, today ->
            intervalsClient.testConnection(credentials.athleteId, credentials.toAuth(), today)
        }
    }

    /**
     * Export / import et « Supprimer toutes mes données » (ticket 017) : la suppression arrête d'abord les rappels et
     * le service de la séance en cours, puis vide les caches mémoire (séances Intervals.icu à venir, pré-calculs).
     * Ticket 054 (CA12) : le jeton Intervals.icu est d'abord révoqué (tentative ≤ 5 s, jamais bloquante).
     */
    val dataManagement: DataManagement by lazy {
        AppDataManagement(data.backup, liveSession, revokeIntervals = { intervalsAuthorizer.revokeForWipe() }) {
            upcomingWorkouts.clear()
            sessionPrecalculator.clear()
            // Ticket 126 : alarme, notifications et mémoire du rappel de départ.
            departureReminders.clearAll()
        }
    }

    /** Position approximative ponctuelle pour la météo (ticket 011). */
    val locationProvider: CoarseLocationProvider by lazy { AndroidCoarseLocationProvider(appContext) }

    /**
     * Appelé pour chaque ViewModel créé par `screenViewModelFactory` (BUG-197). Ne fait rien en production (aucune
     * référence gardée) ; les tests de l'appli réelle (`RealAppRule`) y notent les ViewModels pour attendre leur fin.
     * Lu par la fabrique, remplacé par les tests seulement (d'où l'annotation sur l'écriture).
     */
    @set:VisibleForTesting
    @Volatile
    internal var onViewModelCreated: (ViewModel) -> Unit = {}
}

/**
 * Construit la portée de fond de l'appli (ADR 007) : supervision (l'échec d'un traitement n'annule pas les autres),
 * `Dispatchers.Default`, nom `app` et gestionnaire commun [errors]. Seul `CoroutineScope(...)` autorisé dans
 * `src/main` (garde-fou `BackgroundScopeGuardTest`) ; séparé pour être testé sans Android.
 */
internal fun appScopeOf(errors: CoroutineExceptionHandler): CoroutineScope =
    CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineName("app") + errors)

/**
 * Horloge système dont le fuseau est relu à chaque appel (BUG-190) : `Clock.systemDefaultZone()` fige le fuseau à sa
 * création, alors qu'Android change le fuseau par défaut du processus quand le téléphone change de fuseau (voyage).
 * « Aujourd'hui » suit ainsi le fuseau de l'affichage des heures (`ZoneId.systemDefault()`), comme avant le ticket 100.
 * [withZone] rend, comme `Clock.systemDefaultZone().withZone(zone)`, une horloge système au fuseau fixe [zone].
 */
internal object SystemZoneClock : Clock() {
    /** Instant système, sans fuseau utile : seule lecture de l'heure de l'appli (garde-fou `ProductionClockGuardTest`). */
    private val system: Clock = Clock.systemDefaultZone()

    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system.withZone(zone)

    override fun instant(): Instant = system.instant()

    override fun millis(): Long = system.millis()

    override fun toString(): String = "SystemZoneClock[${ZoneId.systemDefault()}]"
}

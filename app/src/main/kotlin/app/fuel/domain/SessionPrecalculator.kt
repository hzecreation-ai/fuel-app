package app.fuel.domain

import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.engine.EngineParameters
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.ForecastCoverage
import app.fuel.network.weather.WeatherProvider
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Séance de l'accueil déjà calculée (ticket 025) : formulaire pré-rempli (météo comprise) et résultat du moteur. */
data class PrecomputedSession(val form: SessionForm, val calculation: SessionCalculation, val startAtMillis: Long)

/**
 * Pré-calcul des séances à venir Intervals.icu (ticket 025), lancé par l'accueil, pour que l'appui sur une séance
 * affiche son résultat sans attendre la position ni la météo (CA1, CA2).
 *
 * - Même chemin que le calcul direct du 022 : [PlannedWorkout.toPrefill], puis météo si la position est **déjà**
 *   autorisée, puis [SessionCalculator]. Les séances à compléter ([needsInput]) ne sont pas pré-calculées.
 * - Cache **en mémoire** (une instance dans `AppContainer`), jamais persisté ; il ne contient ni clé ni position
 *   (les coordonnées restent locales à [precompute]) (CA3).
 * - Invalidation (CA3) : une entrée n'est servie que pour la même séance (contenu identique), le même profil, les
 *   mêmes paramètres moteur, le même état de la permission de localisation, et tant qu'elle a moins de [maxAgeMillis]
 *   (la prévision météo vieillit). Un échec de position ou de météo n'est pas mis en cache : l'ouverture refait le
 *   calcul à la demande, comme aujourd'hui.
 * - Réseau : aucune requête Intervals.icu (la liste vient du cache du 022) ; au plus une position et une prévision
 *   par séance non encore en cache.
 */
class SessionPrecalculator(
    private val weatherProvider: WeatherProvider? = null,
    private val locationProvider: CoarseLocationProvider? = null,
    private val calculator: SessionCalculator = SessionCalculator(),
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val maxAgeMillis: Long = MAX_AGE_MS
) {
    private data class Key(
        val workout: PlannedWorkout,
        val profile: UserProfile,
        val parameters: EngineParameters,
        val weatherAllowed: Boolean
    )

    private class Entry(val key: Key, val computedAtMillis: Long, val result: PrecomputedSession)

    private val cache = ConcurrentHashMap<String, Entry>()

    private val weatherAllowed: Boolean
        get() = weatherProvider != null && locationProvider?.hasPermission() == true

    /** Résultat pré-calculé encore valable pour cette séance et ce profil ; `null` ⇒ calcul à la demande (CA2). */
    fun get(workout: PlannedWorkout, profile: UserProfile, parameters: EngineParameters): PrecomputedSession? {
        val entry = cache[workout.id] ?: return null
        val key = Key(workout, profile, parameters, weatherAllowed)
        val fresh = clock.millis() - entry.computedAtMillis in 0 until maxAgeMillis
        return entry.result.takeIf { entry.key == key && fresh }
    }

    /**
     * Pré-calcule, hors du thread principal, les séances absentes du cache ou périmées ; oublie celles qui ne sont
     * plus dans [workouts]. Annulable (accueil quitté) : rien n'est écrit pour une séance interrompue.
     *
     * [saved] : événements déjà enregistrés dans l'appli. Ils ne sont pas calculés (ni position ni prévision pour
     * eux) mais leur pré-calcul est **gardé** (BUG-075) : si la séance est supprimée, l'appui suivant sur la vignette
     * le réutilise ; s'il a vieilli entre-temps, la passe relancée par la suppression le refait.
     */
    suspend fun precompute(workouts: List<PlannedWorkout>, profile: UserProfile, saved: Set<String> = emptySet()) =
        withContext(dispatcher) {
            val ids = workouts.mapTo(HashSet()) { it.id }
            cache.keys.retainAll(ids)
            var here: Coordinates? = null
            var located = false
            for (workout in workouts) {
                val skipped = workout.id in saved || workout.needsInput(profile)
                if (skipped || get(workout, profile, calculator.parameters) != null) continue
                val key = Key(workout, profile, calculator.parameters, weatherAllowed)
                val now = clock.instant()
                var form = SessionForm.initial(profile, now, clock.zone)
                    // Consultation sans enregistrement (BUG-115) : départ par défaut gardé (BUG-154 : seul le formulaire
                    // demande l'heure).
                    .prefilled(workout.toPrefill(profile, clock.zone), profile, now, clock.zone, askUnknownTime = false)
                val startMillis = form.startAtMillis(now, clock.zone) ?: continue
                val provider = weatherProvider
                // Même fenêtre départ → fin que « Récupérer la météo » (BUG-033), horizon jugé sur la fenêtre
                // (BUG-047).
                val endMillis = form.endAtMillis(startMillis)
                // Sport d'eau (ticket 084-e) : pas de météo de l'air, ni position ni prévision.
                if (form.usesAirWeather && key.weatherAllowed && provider != null &&
                    provider.coverage(
                        Instant.ofEpochMilli(startMillis),
                        Duration.ofMillis(endMillis - startMillis)
                    ) == ForecastCoverage.COVERED
                ) {
                    // Une seule position pour toutes les séances ; échec ⇒ pas de cache (nouvel essai à
                    // l'ouverture).
                    if (!located) {
                        here = locationProvider?.current()
                        located = true
                    }
                    val position = here ?: continue
                    val forecast = provider.forecastFor(
                        position.latitude,
                        position.longitude,
                        Instant.ofEpochMilli(startMillis),
                        Duration.ofMillis(endMillis - startMillis)
                    )
                    if (forecast !is NetworkResult.Success) continue
                    form = form.withForecast(forecast.value, startMillis, endMillis)
                }
                val outcome = form.toRequest(profile)?.let(calculator::calculate)
                if (outcome is SessionOutcome.Success) {
                    cache[workout.id] =
                        Entry(key, clock.millis(), PrecomputedSession(form, outcome.calculation, startMillis))
                }
            }
        }

    /** Déconnexion d'Intervals.icu : plus aucune séance du compte en mémoire. */
    fun clear() = cache.clear()

    companion object {
        /** Durée de validité d'un pré-calcul (prévision météo mise à jour, départ « aujourd'hui/demain »). */
        const val MAX_AGE_MS: Long = 30 * 60_000L
    }
}

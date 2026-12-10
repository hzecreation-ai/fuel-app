package app.fuel.feature.session

import app.fuel.domain.SessionForm
import app.fuel.location.CoarseLocationProvider
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Météo du parcours « Nouvelle séance » (ticket 011), extraite de `NewSessionViewModel` au ticket 091.
 *
 * - [fetch] localise l'appareil (approximatif), interroge [provider] pour toute la fenêtre départ → fin (BUG-033 CA2)
 *   et remplit le formulaire via [SessionForm.withForecast] (source `AUTO`). Les coordonnées restent des variables
 *   locales : ni état, ni sauvegarde, ni base (HYD-2 CA3). Un échec n'efface rien.
 * - Agit sur l'état du parcours [state] : le champ `weather`, et le formulaire quand une prévision est appliquée
 *   (même mise à jour, BUG-020). [onFormChanged] est appelé après chaque changement du formulaire (sauvegarde de la
 *   saisie, R4).
 * - Les traitements sont lancés dans [scope] (celui du ViewModel).
 */
class SessionWeatherController(
    private val provider: WeatherProvider,
    private val location: CoarseLocationProvider,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<NewSessionUiState>,
    private val onFormChanged: () -> Unit
) {
    /** Relance de la météo après un changement de départ ou de durée (BUG-033 CA3). */
    private var refreshJob: Job? = null

    /** Fenêtre (départ + durée) de la dernière récupération tentée (BUG-045). */
    private var lastFetchWindowKey: String? = null

    /** URL de la source météo, affichée avec l'attribution (CC BY 4.0). */
    val attributionUrl: String get() = provider.attributionUrl

    /** Position déjà autorisée : la météo peut être récupérée sans boîte de dialogue. */
    fun hasPermission(): Boolean = location.hasPermission()

    /**
     * « Récupérer la météo » : à appeler une fois la permission de localisation approximative accordée
     * (sinon [onPermissionDenied]). Sans effet pendant un chargement, ni pendant le calcul (BUG-054).
     */
    fun fetch() {
        if (state.value.calculating) return
        startFetch()
    }

    /** Comme [fetch], mais aussi pendant « Calculer » (BUG-044 : le calcul attend la prévision du nouveau créneau). */
    fun startFetch() {
        val form = state.value.form ?: return
        // Sport d'eau (ticket 084-e) : aucune météo de l'air, donc ni position ni prévision.
        if (!form.usesAirWeather) return
        if (state.value.weather == WeatherFetch.Loading) return
        val startMillis = form.startAtMillis(clock.instant(), clock.zone)
        if (startMillis == null) {
            fail(WeatherFailure.START_TIME_NEEDED)
            return
        }
        val startAt = Instant.ofEpochMilli(startMillis)
        // Fenêtre tentée : pas de nouvelle relance automatique tant qu'elle ne change pas (BUG-045).
        lastFetchWindowKey = form.weatherWindowKey
        // Toute la fenêtre départ → fin, pas une seule heure (BUG-033 CA2).
        val endMillis = form.endAtMillis(startMillis)
        val duration = Duration.ofMillis(endMillis - startMillis)
        // Horizon vérifié avant la position : pas d'attente inutile (R7), message propre au départ passé (BUG-022),
        // séance surtout au-delà de l'horizon (BUG-047).
        WeatherFailure.of(provider.coverage(startAt, duration))?.let {
            fail(it)
            return
        }
        if (!location.hasPermission()) {
            fail(WeatherFailure.PERMISSION_DENIED)
            return
        }
        val launchedFor = form.weatherFetchKey
        state.update { it.copy(weather = WeatherFetch.Loading) }
        scope.launch {
            val here = location.current()
            if (here == null) {
                fail(WeatherFailure.NO_LOCATION)
                return@launch
            }
            when (val result = provider.forecastFor(here.latitude, here.longitude, startAt, duration)) {
                is NetworkResult.Success -> applyForecast(result.value, launchedFor, startMillis, endMillis)
                is NetworkResult.Failure -> fail(WeatherFailure.of(result.error))
            }
        }
    }

    /** Attend la fin de la récupération en cours (prévision appliquée ou échec). */
    suspend fun awaitIdle() {
        state.first { it.weather != WeatherFetch.Loading }
    }

    /**
     * Départ ou durée modifiés après une prévision ou pendant une récupération (BUG-033 CA3) : nouvelle
     * récupération après une courte pause de saisie, si la position est déjà autorisée (aucune boîte de dialogue) ;
     * sinon le message « Départ modifié » (BUG-019) reste affiché. Revenir à la fenêtre d'origine annule la relance.
     * - Une seule tentative par fenêtre : hors ligne, les autres saisies ne relancent rien (BUG-045).
     * - Jamais par-dessus une météo saisie à la main, ni une fois le résultat affiché (BUG-046).
     */
    fun refreshOutdated() {
        cancelRefresh()
        if (!needsRefresh()) return
        refreshJob = scope.launch {
            delay(REFRESH_DELAY_MS)
            awaitIdle()
            if (needsRefresh()) fetch()
        }
    }

    /** Annule la relance en attente (passage au résultat, BUG-046 ; « Calculer » qui attend la météo, BUG-054). */
    fun cancelRefresh() {
        refreshJob?.cancel()
        refreshJob = null
    }

    /** La prévision affichée ne correspond plus à la fenêtre saisie et peut être relancée sans rien écraser. */
    fun needsRefresh(): Boolean {
        val current = state.value
        val form = current.form ?: return false
        if (!form.usesAirWeather) return false
        if (!location.hasPermission()) return false
        if (current.step != SessionStep.FORM) return false
        // Valeurs venues de la prévision, ou encore vides : rien de saisi à la main à écraser.
        val fromForecast = form.weatherFromForecast ||
            (form.temperatureText.isBlank() && form.humidityText.isBlank())
        // Fenêtre de la dernière tentative ; à défaut (séance rouverte), celle de la prévision enregistrée.
        val lastWindow = lastFetchWindowKey ?: form.forecastDeparture.takeIf { form.weatherFromForecast }
        return fromForecast && lastWindow != null && lastWindow != form.weatherWindowKey &&
            form.startAtMillis(clock.instant(), clock.zone) != null
    }

    /** Permission de localisation refusée : message, saisie manuelle (HYD-2 CA2). */
    fun onPermissionDenied() = fail(WeatherFailure.PERMISSION_DENIED)

    /** Ferme le message d'échec météo. */
    fun dismissMessage() = state.update { it.copy(weather = WeatherFetch.Idle) }

    private fun fail(failure: WeatherFailure) = state.update { it.copy(weather = WeatherFetch.Failed(failure)) }

    /**
     * Applique la prévision seulement si ni la météo ni le départ n'ont changé depuis le lancement (BUG-020) :
     * une saisie faite pendant le chargement l'emporte ; un départ modifié demande une nouvelle récupération.
     */
    private fun applyForecast(forecast: WeatherForecast, launchedFor: String, startMillis: Long, endMillis: Long) {
        val form = state.value.form ?: return
        // Résultat déjà affiché : le formulaire ne change plus en arrière-plan (BUG-046).
        if (state.value.step != SessionStep.FORM) {
            state.update { it.copy(weather = WeatherFetch.Idle) }
            return
        }
        if (form.weatherFetchKey != launchedFor) {
            val launchedWindow = launchedFor.substringBefore('|')
            val failure = when {
                form.weatherWindowKey == launchedWindow -> null

                // Seule la durée a changé : message propre (R2).
                form.departureKey == SessionForm.departureOf(launchedWindow) -> WeatherFailure.DURATION_CHANGED

                else -> WeatherFailure.DEPARTURE_CHANGED
            }
            state.update { it.copy(weather = failure?.let(WeatherFetch::Failed) ?: WeatherFetch.Idle) }
            return
        }
        state.update { current ->
            current.copy(
                form = current.form?.withForecast(forecast, startMillis, endMillis),
                engineErrors = emptyList(),
                weather = WeatherFetch.Idle
            )
        }
        onFormChanged()
    }

    private companion object {
        /** Pause de saisie avant de relancer la météo (évite une requête par chiffre tapé, BUG-033). */
        const val REFRESH_DELAY_MS = 1_500L
    }
}

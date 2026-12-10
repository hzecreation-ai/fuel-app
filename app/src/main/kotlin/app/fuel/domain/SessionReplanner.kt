package app.fuel.domain

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.location.CoarseLocationProvider
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.ForecastCoverage
import app.fuel.network.weather.WeatherProvider
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Jour du nouveau départ d'une séance replanifiée (ticket 053) : aujourd'hui, demain ou une date du calendrier. */
enum class ReplanDay { TODAY, TOMORROW, OTHER }

/** Saisie du nouveau départ refusée (ticket 053, CA2). */
enum class ReplanIssue {
    /** « Autre date » choisi sans date. */
    DATE_NEEDED,

    /** Heure vide ou illisible. */
    TIME_INVALID,

    /** Départ déjà passé (heure passée aujourd'hui, ou date passée après minuit). */
    PAST_START
}

/**
 * Nouveau départ d'une séance « Pas démarrée » (ticket 053, CA2). Pure, testée en JVM.
 *
 * @property dateIso date choisie au calendrier (ISO `AAAA-MM-JJ`), utilisée seulement avec [ReplanDay.OTHER].
 * @property timeText heure saisie, même format que la saisie d'une séance (« 7:30 », « 07h30 », « 7h »).
 */
data class ReplanForm(val day: ReplanDay, val dateIso: String?, val timeText: String) {
    /** Jour de départ choisi ; `null` si « Autre date » sans date lisible. */
    fun date(today: LocalDate): LocalDate? = when (day) {
        ReplanDay.TODAY -> today
        ReplanDay.TOMORROW -> today.plusDays(1)
        ReplanDay.OTHER -> dateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }

    /** Départ (epoch ms) dans le fuseau [zone] ; `null` si la date ou l'heure manque. */
    fun startAtMillis(now: Instant, zone: ZoneId): Long? {
        val date = date(now.atZone(zone).toLocalDate()) ?: return null
        val time = SessionForm.parseTime(timeText) ?: return null
        return ZonedDateTime.of(date, time, zone).toInstant().toEpochMilli()
    }

    /** Ce qui empêche de valider ; `null` si le départ est futur (seul un départ futur est accepté, CA2). */
    fun issue(now: Instant, zone: ZoneId): ReplanIssue? {
        if (date(now.atZone(zone).toLocalDate()) == null) return ReplanIssue.DATE_NEEDED
        val start = startAtMillis(now, zone) ?: return ReplanIssue.TIME_INVALID
        return if (start <= now.toEpochMilli()) ReplanIssue.PAST_START else null
    }

    /** Date choisie au calendrier : « Autre date ». */
    fun withDate(date: LocalDate): ReplanForm = copy(day = ReplanDay.OTHER, dateIso = date.toString())

    companion object {
        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        /**
         * Proposition à l'ouverture : l'heure de départ d'origine, aujourd'hui si elle est encore à venir, sinon
         * demain.
         */
        fun initial(plannedStartAt: Long, now: Instant, zone: ZoneId): ReplanForm {
            val time = Instant.ofEpochMilli(plannedStartAt).atZone(zone).toLocalTime().withSecond(0).withNano(0)
            val today = ReplanForm(ReplanDay.TODAY, null, time.format(TIME_FORMAT))
            return if (today.issue(now, zone) == null) today else today.copy(day = ReplanDay.TOMORROW)
        }
    }
}

/** Météo d'une séance replanifiée (CA4). */
enum class ReplanWeather {
    /** Météo saisie à la main ou absente : inchangée. */
    NOT_AUTO,

    /** Prévision automatique récupérée pour le nouveau départ. */
    REFRESHED,

    /** Prévision indisponible (hors ligne, trop loin, position) : valeurs précédentes gardées, comme en saisie. */
    KEPT
}

/** Issue d'une replanification (ticket 053). */
sealed interface ReplanResult {
    /** Même séance, nouveau départ ; [scheduleReset] : prises `PENDING` effacées, horaires à recalculer. */
    data class Replanned(val startAtMillis: Long, val scheduleReset: Boolean, val weather: ReplanWeather) :
        ReplanResult

    /** La nouvelle météo change les besoins alors que des horaires sont enregistrés : confirmation (023, CA3). */
    data object ConfirmScheduleReset : ReplanResult

    /** Départ déjà passé au moment de valider. */
    data object PastStart : ReplanResult

    /** Séance supprimée entre-temps. */
    data object NotFound : ReplanResult

    /** Séance démarrée ou terminée entre-temps. */
    data object NotEditable : ReplanResult

    /** Séance impossible à recalculer avec le profil actuel. */
    data object Invalid : ReplanResult
}

/**
 * Replanifier une séance « Pas démarrée » (ticket 053) : la **même** séance (même id, origine et id externe conservés)
 * prend un nouveau départ et redevient une séance prévue à venir.
 *
 * Même chemin que « Modifier la séance » du 023, sans le formulaire : [SessionEditing.formOf] reconstruit la saisie,
 * seul le départ change, puis calcul ([SessionCalculator]) et [SessionRepository.updateCalculation] sur la même ligne.
 * - Départ seul modifié ([SessionChange.START_ONLY]) : plan et prises conservés, décalages relatifs inchangés, heures
 *   réelles recalculées sur le nouveau départ (023, CA3).
 * - Météo `AUTO` (BUG-033) : prévision de la nouvelle fenêtre si la position est **déjà** autorisée (aucune boîte de
 *   dialogue) ; indisponible ⇒ valeurs précédentes gardées et la météo devient manuelle (BUG-019), comme en saisie.
 *   Météo saisie à la main : inchangée.
 * - Besoins changés par la météo alors que des prises `PENDING` sont enregistrées : [ReplanResult.ConfirmScheduleReset]
 *   tant que [resetConfirmed] est faux (règle du 023, CA3).
 * - Séance Intervals.icu : rien n'est écrit sur Intervals.icu (décision du porteur ; écriture = ticket 048).
 */
class SessionReplanner(
    private val sessionRepository: SessionRepository,
    private val weatherProvider: WeatherProvider? = null,
    private val locationProvider: CoarseLocationProvider? = null,
    private val calculator: SessionCalculator = SessionCalculator(),
    private val clock: Clock
) {
    suspend fun replan(
        sessionId: Long,
        startAtMillis: Long,
        profile: UserProfile,
        resetConfirmed: Boolean = false
    ): ReplanResult {
        val now = clock.instant()
        if (startAtMillis <= now.toEpochMilli()) return ReplanResult.PastStart
        val session = sessionRepository.get(sessionId) ?: return ReplanResult.NotFound
        // Ticket 085-d1 : la replanification relit la séance comme simple ; un triathlon se modifie par son parcours.
        if (!SessionCapabilities.readsAsSingle(session)) return ReplanResult.NotFound
        if (!session.editable) return ReplanResult.NotEditable
        val start = Instant.ofEpochMilli(startAtMillis).atZone(clock.zone)
        var form = SessionEditing.formOf(session, profile.ftpW != null, now, clock.zone).copy(
            startDay = StartDay.TODAY,
            startDateIso = start.toLocalDate().toString(),
            startTimeText = start.toLocalTime().format(TIME_FORMAT),
            defaultedStartTimeText = null
        )
        val newStart = form.startAtMillis(now, clock.zone) ?: startAtMillis
        val weather = if (session.weatherSource == WeatherSource.AUTO) {
            val refreshed = forecastFor(form, newStart)
            if (refreshed != null) form = refreshed
            if (refreshed != null) ReplanWeather.REFRESHED else ReplanWeather.KEPT
        } else {
            ReplanWeather.NOT_AUTO
        }
        val request = form.toRequest(profile) ?: return ReplanResult.Invalid
        val calculation = (calculator.calculate(request) as? SessionOutcome.Success)?.calculation
            ?: return ReplanResult.Invalid
        val entity = calculation.toSessionEntity(newStart, form.weatherSource, form.origin)
        val stored = SavedSessionRecord(session.id, session.storedRequest(), session.plannedStartAt)
        // Les besoins changent seulement si l'entrée moteur **et** les cibles changent : une prévision devenue
        // manuelle (hors ligne) perd son heure la plus chaude sans changer les cibles, les horaires restent.
        val targetsChanged = SessionEditing.changeOf(stored, calculation.request, newStart) == SessionChange.TARGETS &&
            entity.targets() != session.targets()
        val reset = targetsChanged && hasPendingIntakes(session.id)
        if (reset && !resetConfirmed) return ReplanResult.ConfirmScheduleReset
        return when (sessionRepository.updateCalculation(session.id, entity, resetSchedule = reset)) {
            SessionUpdateResult.UPDATED -> ReplanResult.Replanned(newStart, reset, weather)
            SessionUpdateResult.NOT_FOUND -> ReplanResult.NotFound
            SessionUpdateResult.NOT_EDITABLE -> ReplanResult.NotEditable
        }
    }

    /**
     * Prévision de la fenêtre départ → fin (BUG-033), mêmes conditions que le pré-calcul de l'accueil (025) : horizon
     * couvert, position déjà autorisée. `null` si indisponible. Les coordonnées restent locales (HYD-2 CA3).
     */
    private suspend fun forecastFor(form: SessionForm, startMillis: Long): SessionForm? {
        // Sport d'eau (ticket 084-e) : pas de météo de l'air (sa séance n'est jamais en météo `AUTO`).
        if (!form.usesAirWeather) return null
        val provider = weatherProvider ?: return null
        val location = locationProvider ?: return null
        val endMillis = form.endAtMillis(startMillis)
        val startAt = Instant.ofEpochMilli(startMillis)
        val duration = Duration.ofMillis(endMillis - startMillis)
        if (provider.coverage(startAt, duration) != ForecastCoverage.COVERED) return null
        if (!location.hasPermission()) return null
        val here = location.current() ?: return null
        val forecast = provider.forecastFor(here.latitude, here.longitude, startAt, duration)
        return (forecast as? NetworkResult.Success)?.let { form.withForecast(it.value, startMillis, endMillis) }
    }

    private fun SessionEntity.targets() = listOf(targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph)

    private suspend fun hasPendingIntakes(sessionId: Long): Boolean =
        sessionRepository.getDetails(sessionId)?.intakes.orEmpty().any { it.status == IntakeStatus.PENDING }

    private companion object {
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

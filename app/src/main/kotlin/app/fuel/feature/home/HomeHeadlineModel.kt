package app.fuel.feature.home

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.reminders.ReminderPlan
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Verbe du titre selon le sport (ticket 063, D3) : « tu roules », « tu cours », « tu cours … en trail », sinon « tu t'entraînes ». */
enum class HeadlineVerb {
    RIDE,
    RUN,
    TRAIL,
    TRAIN;

    companion object {
        fun of(sport: Sport?): HeadlineVerb = when (sport) {
            Sport.CYCLING -> RIDE
            Sport.RUNNING -> RUN
            Sport.TRAIL -> TRAIL
            null -> TRAIN
        }
    }
}

/** Jour de la séance du titre, compté en jours calendaires dans le fuseau de l'horloge (D3). */
sealed interface HeadlineDay {
    data object Today : HeadlineDay

    data object Tomorrow : HeadlineDay

    /** J+2 à J+6 : jour de la semaine (« Samedi » en tête de titre, « samedi » après « Et 1 autre séance »). */
    data class Weekday(val day: DayOfWeek) : HeadlineDay

    /** J+7 et au-delà : date (« Lundi 15 déc. »), même format que `DayHeader`. */
    data class Date(val date: LocalDate) : HeadlineDay
}

/** Séance mise en avant par le titre et le bloc héros. */
sealed interface HeroSubject {
    /** Séance en cours ou en pause (D1.1). */
    data class Live(val session: SessionEntity) : HeroSubject

    /** Séance prévue de l'appli (statut `PLANNED`). */
    data class App(val planned: PlannedSession) : HeroSubject

    /** Séance Intervals.icu à venir, pas encore enregistrée dans l'appli. */
    data class Intervals(val item: UpcomingItem) : HeroSubject
}

/** Moment de la séance prévue par rapport à maintenant (D2) : compte à rebours, ou retard sans reproche. */
sealed interface HeroTiming {
    /** Départ dans [minutes] minutes (arrondi au supérieur) ; [days] jours calendaires d'écart. */
    data class Countdown(val minutes: Long, val days: Long) : HeroTiming

    /** Départ passé de [minutes] minutes, fin prévue pas encore passée (« Prévue il y a 25 min »). */
    data class Late(val minutes: Long) : HeroTiming

    /**
     * Heure inconnue (BUG-115, E2.4) : le jour seulement, [days] jours calendaires d'écart (« aujourd'hui »,
     * « demain », « dans 3 jours »), jamais d'heures ni de minutes.
     */
    data class Day(val days: Long) : HeroTiming
}

/** Titre en phrase de l'accueil (D3) : quand (ligne 1, accent), quoi et durée (ligne 2). */
sealed interface Headline {
    /** Première liste Intervals.icu en cours, aucune séance de l'appli candidate (D1.5). */
    data object Loading : Headline

    /** « Rien de prévu. » */
    data object Empty : Headline

    /**
     * Séance prévue : « [day] à [time], » + « tu roules [durationMin]. ». [time] nul : heure inconnue (Intervals.icu,
     * `startTimeDefaulted`) ; [durationMin] nul : durée inconnue.
     */
    data class Planned(val day: HeadlineDay, val time: LocalTime?, val verb: HeadlineVerb, val durationMin: Int?) :
        Headline

    /** Séance en cours (« En ce moment, tu roules depuis 1 h 12. ») ou en pause (« En pause, après 1 h 12 de séance. »). */
    data class Live(val paused: Boolean, val verb: HeadlineVerb, val elapsedMin: Long) : Headline
}

/**
 * Haut de l'accueil (ticket 063) : titre, séance du bloc héros, moment de la séance, et autres séances du même jour
 * (« Et 1 autre séance demain », [othersCount] = 0 : pas de ligne).
 */
data class HomeHeadlineState(
    val headline: Headline,
    val subject: HeroSubject? = null,
    val timing: HeroTiming? = null,
    val othersCount: Int = 0,
    val othersDay: HeadlineDay? = null
)

/**
 * Choix de la séance du bloc héros et composition du titre en phrase (ticket 063, décisions du PO du 01/12/2026, D1 à
 * D3). Pur : horloge ([nowMs]) et fuseau ([zone]) injectés, testé en JVM.
 */
object HomeHeadlineModel {
    /** Durée supposée d'une séance Intervals.icu sans durée, pour sa fin prévue (D1.3). */
    const val UNKNOWN_DURATION_MIN: Int = 60

    private const val MS_PER_MINUTE = 60_000L
    private val LOCALE: Locale = Locale.FRANCE
    private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMM", LOCALE)

    /** Candidate au bloc héros : départ, fin prévue, rang à heure égale (appli d'abord, puis plus petite id). */
    private data class Candidate(
        val subject: HeroSubject,
        val startMs: Long,
        val endMs: Long,
        val fromApp: Boolean,
        val appId: Long,
        val timeKnown: Boolean,
        val verb: HeadlineVerb,
        val durationMin: Int?
    )

    /**
     * Ordre entre candidates (BUG-115, E2.2) : jour calendaire d'abord ; le même jour, heure connue avant heure
     * inconnue ; puis D1.4 (départ, appli avant Intervals.icu, plus petite id).
     */
    private fun order(zone: ZoneId) = compareBy<Candidate>(
        { dateOf(it.startMs, zone) },
        { !it.timeKnown },
        { it.startMs },
        { !it.fromApp },
        { it.appId }
    )

    /**
     * @param planned séances prévues de l'accueil (`HomeViewModel.planned`).
     * @param upcoming dernière liste Intervals.icu connue (hors ligne ou en erreur : la dernière reçue, sinon vide).
     * @param active séance en cours ou en pause (`HomeViewModel.active`).
     */
    fun state(
        planned: List<PlannedSession>,
        upcoming: UpcomingUi,
        active: SessionEntity?,
        nowMs: Long,
        zone: ZoneId
    ): HomeHeadlineState {
        if (active != null && (active.status == SessionStatus.RUNNING || active.status == SessionStatus.PAUSED)) {
            val elapsedMin = ReminderPlan.elapsedMs(active, nowMs) / MS_PER_MINUTE
            return HomeHeadlineState(
                headline = Headline.Live(
                    paused = active.status == SessionStatus.PAUSED,
                    verb = HeadlineVerb.of(active.sport),
                    elapsedMin = elapsedMin
                ),
                subject = HeroSubject.Live(active)
            )
        }
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val appCandidates = planned.mapNotNull { appCandidate(it) }
        val candidates = (appCandidates + upcoming.items.mapNotNull { intervalsCandidate(it, zone) })
            // D2 : jamais une séance d'un jour passé ; la fin prévue ne doit pas être passée.
            .filter { !dateOf(it.startMs, zone).isBefore(today) && it.endMs > nowMs }
            .sortedWith(order(zone))
        val hero = candidates.firstOrNull()
        if (hero == null) {
            val loading = upcoming.connected && upcoming.loading && !upcoming.loaded
            return HomeHeadlineState(if (loading) Headline.Loading else Headline.Empty)
        }
        val heroDate = dateOf(hero.startMs, zone)
        val day = dayOf(heroDate, today)
        val others = candidates.count { it !== hero && dateOf(it.startMs, zone) == heroDate }
        return HomeHeadlineState(
            headline = Headline.Planned(
                day = day,
                time = if (hero.timeKnown) Instant.ofEpochMilli(hero.startMs).atZone(zone).toLocalTime() else null,
                verb = hero.verb,
                durationMin = hero.durationMin
            ),
            subject = hero.subject,
            timing = ChronoUnit.DAYS.between(today, heroDate).let { days ->
                if (hero.timeKnown) timing(hero.startMs, nowMs, days) else HeroTiming.Day(days)
            },
            othersCount = others,
            othersDay = day.takeIf { others > 0 }
        )
    }

    private fun appCandidate(item: PlannedSession): Candidate? {
        val session = item.session
        if (session.status != SessionStatus.PLANNED) return null
        return Candidate(
            subject = HeroSubject.App(item),
            startMs = session.plannedStartAt,
            endMs = session.plannedStartAt + session.durationMin * MS_PER_MINUTE,
            fromApp = true,
            appId = session.id,
            timeKnown = true,
            verb = HeadlineVerb.of(session.sport),
            durationMin = session.durationMin
        )
    }

    /**
     * Séance Intervals.icu non liée à l'appli, non terminée, datée (D1.2). Heure inconnue (BUG-115, E1) : fin prévue
     * au début du jour suivant dans le fuseau [zone] (E2.1, correct au changement d'heure), quelle que soit la durée.
     */
    private fun intervalsCandidate(item: UpcomingItem, zone: ZoneId): Candidate? {
        if (item.savedSessionId != null || item.done) return null
        val start = item.workout.start ?: return null
        val startMs = start.atZone(zone).toInstant().toEpochMilli()
        val duration = item.workout.durationMinutes?.takeIf { it > 0 }
        val timeKnown = !timeUnknown(item.workout)
        val endMs = if (timeKnown) {
            startMs + (duration ?: UNKNOWN_DURATION_MIN) * MS_PER_MINUTE
        } else {
            start.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        }
        return Candidate(
            subject = HeroSubject.Intervals(item),
            startMs = startMs,
            endMs = endMs,
            fromApp = false,
            appId = Long.MAX_VALUE,
            timeKnown = timeKnown,
            verb = HeadlineVerb.of(item.workout.sport),
            durationMin = duration
        )
    }

    /**
     * Heure inconnue d'une séance Intervals.icu sur l'accueil (BUG-115, E1) : date seule (départ par défaut du mapper,
     * BUG-033) ou départ local à minuit pile. Choix du projet [INCERTAIN] : une séance posée sans heure précise arrive
     * souvent à 00:00 ; le mapper et le formulaire gardent minuit comme vraie heure (décision du porteur du 30/11).
     * Une séance de l'appli a toujours une heure connue (E1).
     */
    fun timeUnknown(workout: PlannedWorkout): Boolean {
        val start = workout.start ?: return true
        return workout.startTimeDefaulted || (start.hour == 0 && start.minute == 0)
    }

    private fun dateOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** Jour du titre en jours calendaires : correct à minuit et au changement d'heure (D3). */
    fun dayOf(date: LocalDate, today: LocalDate): HeadlineDay = when (ChronoUnit.DAYS.between(today, date)) {
        0L -> HeadlineDay.Today
        1L -> HeadlineDay.Tomorrow
        in 2L..6L -> HeadlineDay.Weekday(date.dayOfWeek)
        else -> HeadlineDay.Date(date)
    }

    /** Compte à rebours arrondi à la minute supérieure ; retard arrondi à la minute inférieure. */
    fun timing(startMs: Long, nowMs: Long, days: Long): HeroTiming {
        val delta = startMs - nowMs
        return if (delta > 0) {
            HeroTiming.Countdown(minutes = (delta + MS_PER_MINUTE - 1) / MS_PER_MINUTE, days = days)
        } else {
            HeroTiming.Late(minutes = -delta / MS_PER_MINUTE)
        }
    }

    /** Vrai si le compte à rebours s'écrit en jours (« dans 3 jours ») plutôt qu'en heures et minutes. */
    fun countdownInDays(timing: HeroTiming.Countdown): Boolean = timing.days >= 2

    /** Jour de la semaine ou date, avec majuscule (en tête de titre) ou en minuscule (dans une phrase). */
    fun dayName(day: HeadlineDay, capitalized: Boolean): String? {
        val text = when (day) {
            is HeadlineDay.Weekday -> day.day.getDisplayName(TextStyle.FULL, LOCALE)
            is HeadlineDay.Date -> DATE_FORMAT.format(day.date)
            HeadlineDay.Today, HeadlineDay.Tomorrow -> return null
        }
        return if (capitalized) text.replaceFirstChar { it.titlecase(LOCALE) } else text
    }

    /** Heure au format 24 h « 08:30 ». */
    fun time(time: LocalTime): String = "%02d:%02d".format(time.hour, time.minute)

    /** Durée écoulée du bandeau de la séance en cours : « 1:12 », « 0:45 ». */
    fun clock(minutes: Long): String = "%d:%02d".format(minutes / 60, minutes % 60)
}

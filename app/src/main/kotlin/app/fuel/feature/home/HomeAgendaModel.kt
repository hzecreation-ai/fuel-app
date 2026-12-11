package app.fuel.feature.home

import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.engine.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.UpcomingError
import app.fuel.ui.components.CalendarDisc
import app.fuel.ui.components.WeekStripDay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Séances de la section « Mes séances » de l'accueil (ticket 082) pour la plage affichée (semaine de la liste, mois du
 * calendrier) : séances de l'appli de la plage (prévues, terminées, interrompues) et séances Intervals.icu de la
 * plage, déjà reliées à leur séance de l'appli ([UpcomingItem.savedSessionId]).
 *
 * @property error échec du chargement d'un mois affiché (hors ligne, service) ; les séances déjà reçues restent.
 * @property fetchedAtMillis heure de la plus ancienne liste de mois affichée (bandeau hors ligne).
 */
data class HomeAgenda(
    val sessions: List<PlannedSession> = emptyList(),
    val items: List<UpcomingItem> = emptyList(),
    val error: UpcomingError? = null,
    val fetchedAtMillis: Long? = null
)

/**
 * Résumé d'un jour du calendrier : nombre de séances, disque de la séance retenue et son sport ; [triathlon] : la séance
 * retenue est un triathlon (`MULTISPORT`), icône triathlon et non celle de [sport] (BUG-212).
 */
data class AgendaDay(
    val date: LocalDate,
    val count: Int,
    val disc: CalendarDisc,
    val sport: Sport?,
    val triathlon: Boolean = false
)

/**
 * Règles pures de « Mes séances » (ticket 082, R3 de l'ADR 009, testées en JVM) : lignes de toute la plage sans doublon
 * (règles du 064 et de BUG-115 : heure inconnue en fin de journée), filtre par jour, disques du calendrier, jours de la
 * bande, fusion de la semaine et des mois chargés.
 *
 * Contrairement à la liste « Cette semaine » du 064, la séance du bloc héros **n'est pas** retirée : la liste ne montre
 * qu'un jour et doit le montrer en entier (maquette, écran 1).
 */
object HomeAgendaModel {
    /** Étapes d'une séance prête à démarrer (disque « prête ») : horaires calés, ou triathlon sans glucides (085-e). */
    private val READY_STEPS = setOf(HeroStep.READY, HeroStep.FOLLOW)

    /** Séances de l'appli montrées par « Mes séances » : prévues, terminées, interrompues. */
    internal val SHOWN_STATUSES = setOf(SessionStatus.PLANNED, SessionStatus.DONE, SessionStatus.ABANDONED)

    /**
     * Lignes de la plage, dans l'ordre de l'accueil : séances de l'appli (prévues → [WeekRow.App], terminées ou
     * interrompues → [WeekRow.Done]), puis séances Intervals.icu qu'aucune de ces lignes ne représente déjà.
     */
    fun rows(sessions: List<PlannedSession>, items: List<UpcomingItem>, zone: ZoneId): List<WeekRow> {
        val shown = sessions.filter { it.session.status in SHOWN_STATUSES }
        val appRows = shown.map { item ->
            val start = Instant.ofEpochMilli(item.session.plannedStartAt).atZone(zone)
            val date = start.toLocalDate()
            val time = start.toLocalTime().withSecond(0).withNano(0)
            if (item.session.status == SessionStatus.PLANNED) {
                WeekRow.App(item, date, time)
            } else {
                WeekRow.Done(item.session, date, time)
            }
        }
        val shownIds = shown.map { it.session.id }.toSet()
        val intervalsRows = items
            .distinctBy { it.workout.id }
            .filter { it.savedSessionId == null || it.savedSessionId !in shownIds }
            .map { item ->
                val start = item.workout.start
                WeekRow.Intervals(
                    item,
                    start?.toLocalDate(),
                    start?.takeUnless { HomeHeadlineModel.timeUnknown(item.workout) }?.toLocalTime()
                )
            }
        return (appRows + intervalsRows).sortedWith(HomeWeekModel.ORDER)
    }

    /** Séances du seul jour [date] (onglet Liste, séances sous la grille). */
    fun rowsOn(date: LocalDate, rows: List<WeekRow>): List<WeekRow> = rows.filter { it.date == date }

    /** Disque d'une ligne : couleur de son état, la même que sa pastille ou son icône (CA5). */
    fun disc(row: WeekRow, today: LocalDate): CalendarDisc = when (row) {
        is WeekRow.App -> when {
            row.date.isBefore(today) -> CalendarDisc.NotStarted
            row.planned.heroStep() in READY_STEPS -> CalendarDisc.Ready
            else -> CalendarDisc.ToCompose
        }

        is WeekRow.Done -> CalendarDisc.Done

        is WeekRow.Intervals -> when {
            row.item.savedSessionId != null && row.item.done -> CalendarDisc.Done
            row.item.savedSessionId != null -> CalendarDisc.Ready
            isPast(row, today) -> CalendarDisc.NotStarted
            else -> CalendarDisc.ToPlan
        }
    }

    private fun isPast(row: WeekRow, today: LocalDate): Boolean = row.date?.isBefore(today) == true

    /**
     * Séance retenue pour le disque d'un jour : la première qui reste à faire (ordre de l'accueil), sinon la dernière
     * terminée, sinon la première.
     */
    fun retained(dayRows: List<WeekRow>, today: LocalDate): WeekRow? {
        val discs = dayRows.map { it to disc(it, today) }
        return discs.firstOrNull { it.second != CalendarDisc.Done && it.second != CalendarDisc.NotStarted }?.first
            ?: discs.lastOrNull { it.second == CalendarDisc.Done }?.first
            ?: dayRows.firstOrNull()
    }

    /** Jours du mois [month] qui ont au moins une séance, avec leur disque. */
    fun calendarDays(month: YearMonth, rows: List<WeekRow>, today: LocalDate): Map<LocalDate, AgendaDay> =
        rows.filter { row -> row.date?.let { YearMonth.from(it) == month } == true }
            .groupBy { it.date!! }
            .mapValues { (date, dayRows) ->
                val kept = retained(dayRows, today)
                AgendaDay(
                    date,
                    dayRows.size,
                    kept?.let { disc(it, today) } ?: CalendarDisc.None,
                    kept?.sport(),
                    kept?.isTriathlon() == true
                )
            }

    /** Les 7 jours de la bande (semaine de [selected], lundi → dimanche) avec leur nombre de séances. */
    fun weekDays(selected: LocalDate, rows: List<WeekRow>): List<WeekStripDay> {
        val counts = rows.mapNotNull { it.date }.groupingBy { it }.eachCount()
        return HomeWeekModel.weekOf(selected).map { WeekStripDay(it, counts[it] ?: 0) }
    }

    /** Mois à charger pour afficher la semaine de [selected] et le mois de [selected] (les deux onglets). */
    fun visibleMonths(selected: LocalDate): Set<YearMonth> =
        (HomeWeekModel.weekOf(selected).map(YearMonth::from) + YearMonth.from(selected)).toSet()

    /**
     * Séances Intervals.icu connues pour la plage : la semaine (aujourd'hui → J+6, plus fraîche, chargée à chaque
     * ouverture) fait foi sur ses jours ; les mois chargés par le calendrier complètent les autres jours. Une même
     * séance n'apparaît qu'une fois.
     */
    fun mergeWorkouts(
        week: List<PlannedWorkout>?,
        weekDays: ClosedRange<LocalDate>,
        months: List<List<PlannedWorkout>>
    ): List<PlannedWorkout> {
        val fromMonths = months.flatten().filter { workout ->
            val date = workout.start?.toLocalDate()
            week == null || date == null || date !in weekDays
        }
        return (week.orEmpty() + fromMonths).distinctBy { it.id }
    }

    private fun WeekRow.isTriathlon(): Boolean = when (this) {
        is WeekRow.App -> planned.session.format == SessionFormat.MULTISPORT
        is WeekRow.Done -> session.format == SessionFormat.MULTISPORT
        is WeekRow.Intervals -> false
    }

    private fun WeekRow.sport(): Sport? = when (this) {
        is WeekRow.App -> planned.session.sport
        is WeekRow.Done -> session.sport
        is WeekRow.Intervals -> item.workout.sport
    }
}

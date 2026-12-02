package app.fuel.feature.home

import app.fuel.data.db.entity.SessionEntity
import app.fuel.ui.components.WeekStripDay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Ligne de la liste « Cette semaine » de l'accueil (ticket 064), sous le bloc héros. */
sealed interface WeekRow {
    /** Jour de la séance ; `null` : séance Intervals.icu sans date (cas théorique). */
    val date: LocalDate?

    /** Heure de départ ; `null` : heure inconnue (séance Intervals.icu sans heure ou à minuit pile, BUG-115). */
    val time: LocalTime?

    /** Séance prévue de l'appli (statut `PLANNED`), hors séance du bloc héros. */
    data class App(val planned: PlannedSession, override val date: LocalDate, override val time: LocalTime) : WeekRow

    /**
     * Séance de l'appli terminée ou interrompue (ticket 082 : jours passés du calendrier et de la liste filtrée) ;
     * l'appui ouvre sa fiche, comme depuis l'historique.
     */
    data class Done(val session: SessionEntity, override val date: LocalDate, override val time: LocalTime) : WeekRow

    /** Séance Intervals.icu qu'aucune ligne de l'appli ne représente déjà (pas de doublon), hors bloc héros. */
    data class Intervals(val item: UpcomingItem, override val date: LocalDate?, override val time: LocalTime?) :
        WeekRow
}

/**
 * Liste « Cette semaine » et bande de la semaine de l'accueil (ticket 064). Pur, fuseau injecté, testé en JVM.
 *
 * - Lignes : séances prévues de l'appli et séances Intervals.icu à venir, **sauf** la séance du bloc héros (déjà
 *   montrée au-dessus) ; une séance Intervals.icu déjà enregistrée et présente dans la liste de l'appli n'est montrée
 *   qu'une fois, par sa séance de l'appli. Ordre : jour, puis heure connue avant heure inconnue (comme le bloc héros,
 *   BUG-115), puis heure, puis l'appli avant Intervals.icu ; séances sans date à la fin.
 * - Bande : la semaine en cours du lundi au dimanche (maquette), avec le nombre de séances de chaque jour, séance du
 *   bloc héros comprise.
 */
object HomeWeekModel {
    /** Les 7 jours de la semaine de [today], du lundi au dimanche. */
    fun weekOf(today: LocalDate): List<LocalDate> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (0L until DAYS_IN_WEEK).map { monday.plusDays(it) }
    }

    fun rows(
        planned: List<PlannedSession>,
        upcoming: List<UpcomingItem>,
        hero: HeroSubject?,
        zone: ZoneId
    ): List<WeekRow> {
        val heroAppId = (hero as? HeroSubject.App)?.planned?.session?.id
        val heroEventId = (hero as? HeroSubject.Intervals)?.item?.workout?.id
        val appRows = planned.filter { it.session.id != heroAppId }.map { item ->
            val start = Instant.ofEpochMilli(item.session.plannedStartAt).atZone(zone)
            WeekRow.App(item, start.toLocalDate(), start.toLocalTime().withSecond(0).withNano(0))
        }
        // Séances de l'appli déjà montrées (ligne ou bloc héros) : leur événement Intervals.icu n'est pas répété.
        val shownAppIds = planned.map { it.session.id }.toSet()
        val intervalsRows = upcoming
            .filter { it.workout.id != heroEventId }
            .filter { it.savedSessionId == null || it.savedSessionId !in shownAppIds }
            .map { item ->
                val start = item.workout.start
                WeekRow.Intervals(
                    item,
                    start?.toLocalDate(),
                    start?.takeUnless { HomeHeadlineModel.timeUnknown(item.workout) }?.toLocalTime()
                )
            }
        return (appRows + intervalsRows).sortedWith(ORDER)
    }

    /** Jour de la séance du bloc héros (point de la bande, cible du défilement) ; `null` sans séance prévue. */
    fun heroDate(hero: HeroSubject?, zone: ZoneId): LocalDate? = when (hero) {
        is HeroSubject.App -> Instant.ofEpochMilli(hero.planned.session.plannedStartAt).atZone(zone).toLocalDate()
        is HeroSubject.Intervals -> hero.item.workout.start?.toLocalDate()
        is HeroSubject.Live, null -> null
    }

    /** Les 7 jours de la bande avec leur nombre de séances (lignes de la liste et séance du bloc héros). */
    fun days(today: LocalDate, rows: List<WeekRow>, heroDate: LocalDate?): List<WeekStripDay> {
        val counts = (rows.mapNotNull { it.date } + listOfNotNull(heroDate)).groupingBy { it }.eachCount()
        return weekOf(today).map { WeekStripDay(it, counts[it] ?: 0) }
    }

    /** Index de la première ligne du jour [date] (cible du défilement), `null` si la liste n'en a pas. */
    fun firstRowOf(date: LocalDate, rows: List<WeekRow>): Int? =
        rows.indexOfFirst { it.date == date }.takeIf { it >= 0 }

    internal val ORDER = compareBy<WeekRow>(
        { it.date == null },
        { it.date },
        { it.time == null },
        { it.time },
        { it is WeekRow.Intervals },
        { (it as? WeekRow.App)?.planned?.session?.id ?: Long.MAX_VALUE }
    )

    private const val DAYS_IN_WEEK = 7L
}

package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * État du disque d'un jour du calendrier (ticket 082, `docs/design/082-accueil-calendrier.md`) : couleur de la séance
 * retenue pour ce jour, toujours redite en mot dans la liste des séances du jour.
 */
enum class CalendarDisc {
    /** Aucune séance : disque de carte, numéro du jour. */
    None,

    /** Séance prête : vert. */
    Ready,

    /** Ravito à composer (ou horaires à caler) : ambre. */
    ToCompose,

    /** Séance terminée : indigo. */
    Done,

    /** Séance Intervals.icu pas encore planifiée : cyan « à planifier ». */
    ToPlan,

    /** Séance passée, pas démarrée (plus planifiable) : disque discret. */
    NotStarted
}

/**
 * Un jour du calendrier : nombre de séances, disque de la séance retenue et icône de son sport ([icon], à la place du
 * numéro), [stateLabel] (« Pas encore planifiée ») lu avec la date.
 */
@Immutable
data class CalendarDay(
    val date: LocalDate,
    val sessionCount: Int,
    val disc: CalendarDisc,
    @DrawableRes val icon: Int? = null,
    val stateLabel: String? = null
) {
    /** Point en haut à droite : au moins une autre séance ce jour-là. */
    val hasMore: Boolean get() = sessionCount > 1
}

/** Règles pures du calendrier mensuel (testées en JVM, ADR 009 R3) : grille, navigation, titres. */
object MonthCalendarModel {
    private val locale: Locale = Locale.FRANCE
    private val TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", locale)
    private const val DAYS_IN_WEEK = 7L

    /**
     * Semaines affichées pour [month], du lundi au dimanche : 4 à 6 rangées de 7 dates, jours des mois voisins compris
     * (affichés estompés, sans séance ni cible).
     */
    fun weeks(month: YearMonth): List<List<LocalDate>> {
        val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val last = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        return generateSequence(first) { it.plusWeeks(1) }
            .takeWhile { !it.isAfter(last) }
            .map { monday -> (0 until DAYS_IN_WEEK).map { monday.plusDays(it) } }
            .toList()
    }

    /** Mois précédent / suivant en gardant le même numéro de jour, borné au dernier jour du mois (31 → 30). */
    fun shiftMonth(selected: LocalDate, months: Long): LocalDate {
        val target = YearMonth.from(selected).plusMonths(months)
        return target.atDay(minOf(selected.dayOfMonth, target.lengthOfMonth()))
    }

    /** Titre du mois : « Décembre 2026 ». */
    fun title(month: YearMonth): String = TITLE.format(month).replaceFirstChar { it.titlecase(locale) }

    /** Lettres des colonnes, du lundi au dimanche : « L », « M », « M », « J », « V », « S », « D ». */
    fun letters(): List<String> {
        val monday = LocalDate.of(2026, 11, 30)
        return (0 until DAYS_IN_WEEK).map { WeekStripModel.letter(monday.plusDays(it)) }
    }
}

package app.fuel.ui.components

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Un jour de la bande de la semaine ([WeekStrip]) : sa date et le nombre de séances prévues ce jour-là. */
@Immutable
data class WeekStripDay(val date: LocalDate, val sessionCount: Int)

/** État d'affichage d'un jour : décide de l'apparence (ticket 060, `024-j-specs.md` §2 `WeekStrip`). */
enum class WeekDayState {
    /** Jour courant : pilule citron (repérable sans la couleur par sa forme). */
    Today,

    /** Jour avec au moins une séance : conteneur tonal et point. */
    WithSession,

    /** Jour sans séance : carte. */
    Empty
}

/**
 * Règles pures de la bande de la semaine (testées en JVM, ADR 009 R3) : lettre et date lue du jour, état
 * d'affichage, jour appuyable. Textes français (l'appli n'existe qu'en français), comme `SessionFormat`.
 */
object WeekStripModel {
    private val locale: Locale = Locale.FRANCE
    private val SPOKEN_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", locale)
    private val FIRST_OF_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE '1er' MMMM", locale)

    /** Lettre du jour : « L », « M », « M », « J », « V », « S », « D ». */
    fun letter(date: LocalDate): String = date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale).uppercase(locale)

    /** Numéro du jour dans le mois : « 2 ». */
    fun number(date: LocalDate): String = date.dayOfMonth.toString()

    /** Date lue en entier : « mercredi 2 décembre », « mardi 1er décembre » (usage français pour le premier). */
    fun spokenDate(date: LocalDate): String = if (date.dayOfMonth ==
        1
    ) {
        FIRST_OF_MONTH.format(date)
    } else {
        SPOKEN_DATE.format(date)
    }

    /** Apparence du jour : aujourd'hui l'emporte sur la séance (le point reste affiché). */
    fun state(day: WeekStripDay, today: LocalDate): WeekDayState = when {
        day.date == today -> WeekDayState.Today
        day.sessionCount > 0 -> WeekDayState.WithSession
        else -> WeekDayState.Empty
    }

    /**
     * Un jour n'est appuyable que si la bande est interactive (décision du porteur au ticket 064 : l'appui fait
     * défiler jusqu'aux séances du jour) et qu'il a au moins une séance : un jour vide n'a rien vers quoi défiler.
     */
    fun isClickable(day: WeekStripDay, interactive: Boolean): Boolean = interactive && day.sessionCount > 0
}

package app.fuel.reminders

import android.content.res.Resources
import app.fuel.R
import app.fuel.engine.Sport
import app.fuel.engine.schedule.PlannedReminder
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.ui

/**
 * Mots des rappels (ressources), séparés de la logique pour la tester en JVM.
 *
 * @property drink suffixe d'une prise quand un plan de boisson est actif (« boire »).
 * @property containerToFinish « Bidon %1$d à finir » ou « Flasque %1$d à finir » selon le sport ; `null` pour un
 *   sport sans contenant (natation, ticket 084-c) : le rappel ne nomme pas de contenant.
 * @property sips rappel « gorgées » : « Boire ~%1$s mL (2 à 4 gorgées) ».
 */
data class ReminderWording(val drink: String, val containerToFinish: String?, val sips: String) {
    companion object {
        /** Contenant du sport ([Sport.container]) : bidons au vélo, flasques à pied (ticket 028). */
        fun of(resources: Resources, sport: Sport): ReminderWording = ReminderWording(
            drink = resources.getString(R.string.reminder_text_drink),
            containerToFinish = sport.ui.container?.let { resources.getString(it.reminderToFinish) },
            sips = resources.getString(R.string.reminder_text_sips)
        )
    }
}

/**
 * Textes des rappels (ticket 028, CA4), prêts pour le ticket 015 : au plus 40 caractères (relais montre / compteur,
 * RAP-2 CA2). Exemples : « Gel + boire », « Gel + bidon 1 à finir », « Bidon 1 à finir », « Boire ~83 mL (2 à 4
 * gorgées) ». Trop long : c'est le libellé de la prise qui est raccourci (« … »), jamais la consigne de boisson.
 */
object ReminderTexts {
    private const val SEPARATOR = " + "
    private const val ELLIPSIS = "…"

    fun text(reminder: PlannedReminder, wording: ReminderWording): String {
        val container = reminder.container?.let { c -> wording.containerToFinish?.format(c.number) }
        val intake = reminder.intake
        val sipMl = reminder.sipMl
        val text = when {
            intake != null -> {
                val suffix = container?.replaceFirstChar { it.lowercase() } ?: wording.drink.takeIf { reminder.drink }
                if (suffix == null) intake.label else withSuffix(intake.label, SEPARATOR + suffix)
            }

            container != null -> container

            sipMl != null -> wording.sips.format(SessionFormat.number(sipMl))

            else -> ""
        }
        return ReminderPlan.fitNotificationText(text)
    }

    /** [label] + [suffix] en au plus 40 caractères : le libellé est raccourci, sans couper une paire de substitution. */
    private fun withSuffix(label: String, suffix: String): String {
        val max = ReminderPlan.MAX_NOTIFICATION_TEXT
        if (label.length + suffix.length <= max) return label + suffix
        var cut = (max - suffix.length - ELLIPSIS.length).coerceAtLeast(0)
        if (cut in 1 until label.length && Character.isLowSurrogate(label[cut])) cut--
        return label.take(cut).trimEnd() + ELLIPSIS + suffix
    }
}

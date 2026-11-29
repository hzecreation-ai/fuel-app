package app.fuel.reminders

import android.content.res.Resources
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.engine.schedule.PlannedReminder
import kotlin.math.roundToLong

/**
 * Mots des rappels (ressources), séparés de la logique pour la tester en JVM.
 *
 * @property drink suffixe d'une prise quand un plan de boisson est actif (« boire »).
 * @property containerToFinish « Bidon %1$d à finir » ou « Flasque %1$d à finir » selon le sport.
 * @property sips rappel « gorgées » : « Boire ~%1$s mL (2 à 4 gorgées) ».
 */
data class ReminderWording(val drink: String, val containerToFinish: String, val sips: String) {
    companion object {
        /** Course à pied et trail : flasques ; vélo : bidons (ticket 028). */
        fun of(resources: Resources, sport: Sport): ReminderWording = ReminderWording(
            drink = resources.getString(R.string.reminder_text_drink),
            containerToFinish = resources.getString(
                if (sport == Sport.CYCLING) {
                    R.string.reminder_text_bottle_to_finish
                } else {
                    R.string.reminder_text_flask_to_finish
                }
            ),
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
        val container = reminder.container?.let { wording.containerToFinish.format(it.number) }
        val intake = reminder.intake
        val sipMl = reminder.sipMl
        val text = when {
            intake != null -> {
                val suffix = container?.replaceFirstChar { it.lowercase() } ?: wording.drink.takeIf { reminder.drink }
                if (suffix == null) intake.label else withSuffix(intake.label, SEPARATOR + suffix)
            }

            container != null -> container

            sipMl != null -> wording.sips.format(sipMl.roundToLong().toString())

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

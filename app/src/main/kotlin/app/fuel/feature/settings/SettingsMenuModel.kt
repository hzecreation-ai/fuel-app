package app.fuel.feature.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.StatusPillState

/**
 * Entrées du menu des réglages (ticket 078) : titre, résumé, icône au trait. [opensScreen] faux : ligne
 * d'information sans chevron ni appui (« Unités », métrique seul au MVP, PRO-4), ou ligne à interrupteur
 * ([isToggle], ticket 081) : l'appui sur la ligne bascule le réglage.
 */
enum class SettingsEntry(
    @StringRes val title: Int,
    @StringRes val summary: Int,
    @DrawableRes val icon: Int,
    val opensScreen: Boolean = true,
    val isToggle: Boolean = false
) {
    Profile(R.string.settings_profile, R.string.settings_profile_summary, R.drawable.ic_settings_profile),
    Units(R.string.settings_units, R.string.settings_units_summary, R.drawable.ic_settings_units, opensScreen = false),
    Intervals(R.string.settings_intervals, R.string.settings_intervals_summary, R.drawable.ic_settings_connection),
    Reminders(R.string.settings_reminders, R.string.settings_reminders_summary, R.drawable.ic_settings_reminders),

    /**
     * Ticket 126 (décision du porteur du 27/12/2026) : rappel de départ, actif par défaut, entre « Rappels & batterie »
     * et l'aide montre ; toute la ligne bascule (même motif que le ticket 081).
     */
    DepartureReminder(
        R.string.settings_departure_reminder,
        R.string.settings_departure_reminder_summary,
        R.drawable.ic_settings_reminders,
        opensScreen = false,
        isToggle = true
    ),
    WatchHelp(R.string.settings_watch_help, R.string.settings_watch_help_summary, R.drawable.ic_settings_watch),

    /** Ticket 081 : produits du ravito sur les séances planifiées de l'accueil (désactivé par défaut). */
    PlanProducts(
        R.string.settings_plan_products,
        R.string.settings_plan_products_summary,
        R.drawable.ic_settings_display,
        opensScreen = false,
        isToggle = true
    ),
    Data(R.string.settings_data, R.string.settings_data_summary, R.drawable.ic_settings_data),
    Method(R.string.settings_method, R.string.settings_method_summary, R.drawable.ic_settings_method),
    About(R.string.settings_about, R.string.settings_about_summary, R.drawable.ic_kit_info)
}

/** Groupe du menu : un thème, ses entrées dans l'ordre. */
data class SettingsGroup(@StringRes val title: Int, val entries: List<SettingsEntry>)

/** Valeur actuelle d'une entrée, montrée en pastille (couleur + icône + mot). */
data class SettingsValue(val state: StatusPillState, @StringRes val label: Int)

/**
 * Valeurs actuelles connues du menu. `null` : inconnue (pas encore lue, ou écran affiché sans données, ex. tests) ⇒
 * pas de pastille, le résumé seul. [showPlanProducts] : état de l'interrupteur du ticket 081 (`null` : pas encore lu,
 * interrupteur montré désactivé). [departureReminder] : interrupteur « Rappel de départ » du ticket 126 (même règle).
 */
data class SettingsMenuValues(
    val intervalsConnected: Boolean? = null,
    val reminders: ReminderHealth? = null,
    val showPlanProducts: Boolean? = null,
    val departureReminder: Boolean? = null
)

/** Règles pures du menu des réglages, testées en JVM. */
object SettingsMenu {
    /**
     * Thèmes dans l'ordre d'affichage. Ticket 081 : « Affichage » (interrupteur « Afficher les produits du ravito sur
     * les séances planifiées ») entre « Séances et rappels » et « Tes données et l'appli ».
     */
    val groups: List<SettingsGroup> = listOf(
        SettingsGroup(R.string.settings_section_profile, listOf(SettingsEntry.Profile, SettingsEntry.Units)),
        SettingsGroup(
            R.string.settings_section_connections,
            listOf(
                SettingsEntry.Intervals,
                SettingsEntry.Reminders,
                SettingsEntry.DepartureReminder,
                SettingsEntry.WatchHelp
            )
        ),
        SettingsGroup(R.string.settings_section_display, listOf(SettingsEntry.PlanProducts)),
        SettingsGroup(
            R.string.settings_section_app,
            listOf(SettingsEntry.Data, SettingsEntry.Method, SettingsEntry.About)
        )
    )

    /** Groupes affichés : sans l'entrée Intervals.icu quand elle est masquée (ticket 054, plan B de l'ADR 008). */
    fun groups(intervalsEnabled: Boolean): List<SettingsGroup> = if (intervalsEnabled) {
        groups
    } else {
        groups.map { group -> group.copy(entries = group.entries - SettingsEntry.Intervals) }
    }

    /** Place de chaque entrée dans son groupe connecté (coins extérieurs en tête et en fin de groupe). */
    fun positions(group: SettingsGroup): List<Pair<SettingsEntry, SegmentPosition>> =
        group.entries.mapIndexed { index, entry -> entry to SegmentPosition.of(index, group.entries.size) }

    /** État de l'interrupteur de [entry] (ticket 081) ; faux pour une ligne sans interrupteur ou une valeur pas lue. */
    fun checked(entry: SettingsEntry, values: SettingsMenuValues): Boolean = when (entry) {
        SettingsEntry.PlanProducts -> values.showPlanProducts == true
        SettingsEntry.DepartureReminder -> values.departureReminder == true
        else -> false
    }

    /** Valeur actuelle à montrer pour [entry], ou `null` (résumé seul). */
    fun value(entry: SettingsEntry, values: SettingsMenuValues): SettingsValue? = when (entry) {
        SettingsEntry.Intervals -> values.intervalsConnected?.let { connected ->
            if (connected) {
                SettingsValue(StatusPillState.Ready, R.string.settings_value_intervals_connected)
            } else {
                SettingsValue(StatusPillState.Neutral, R.string.settings_value_intervals_disconnected)
            }
        }

        SettingsEntry.Reminders -> values.reminders?.pill()

        else -> null
    }
}

/**
 * État global des rappels (ticket 078) : prêts, fiabilité réduite (alarmes exactes refusées : jusqu'à 10 min de
 * retard), bloqués (notifications bloquées : aucun rappel). La batterie optimisée reste signalée sur sa ligne sans
 * dégrader l'état global (même règle que [ReminderDiagnostics.degraded]).
 */
enum class ReminderHealth { Ready, Reduced, Blocked }

/** Pastille d'une autorisation du diagnostic : verte si accordée, corail si elle bloque tout, jaune sinon. */
fun permissionPill(granted: Boolean, blocking: Boolean): SettingsValue = when {
    granted -> SettingsValue(StatusPillState.Ready, R.string.reminders_pill_ok)
    blocking -> SettingsValue(StatusPillState.Problem, R.string.reminders_pill_blocked)
    else -> SettingsValue(StatusPillState.Warning, R.string.reminders_pill_warning)
}

/** Pastille de l'état global des rappels, dans le menu et en tête de « Rappels & batterie ». */
fun ReminderHealth.pill(): SettingsValue = when (this) {
    ReminderHealth.Ready -> SettingsValue(StatusPillState.Ready, R.string.settings_value_reminders_ready)
    ReminderHealth.Reduced -> SettingsValue(StatusPillState.Warning, R.string.settings_value_reminders_reduced)
    ReminderHealth.Blocked -> SettingsValue(StatusPillState.Problem, R.string.settings_value_reminders_blocked)
}

/**
 * Phrase sous la pastille de l'état global (BUG-151) : la conséquence pour l'utilisateur, sans redire le mot de la
 * pastille ; une panne (notifications bloquées) n'est jamais présentée comme une simple baisse de fiabilité.
 */
@StringRes
fun ReminderHealth.sentence(): Int = when (this) {
    ReminderHealth.Ready -> R.string.reminders_status_ok
    ReminderHealth.Reduced -> R.string.reminders_status_reduced
    ReminderHealth.Blocked -> R.string.reminders_status_blocked
}

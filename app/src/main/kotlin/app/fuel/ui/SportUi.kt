package app.fuel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.engine.DrinkContainer
import app.fuel.engine.Sport

/**
 * Ce que l'interface montre d'un sport (ticket 083) : le **seul** endroit qui associe un sport du catalogue
 * ([Sport], `:engine`) à son libellé, son icône, le verbe du titre de l'accueil et les mots de son contenant.
 * Les `when` sont exhaustifs : un nouveau sport ne compile pas tant qu'il n'est pas décrit ici.
 */
data class SportUi(
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    /** Verbe du titre de l'accueil (ticket 063, D3) : « tu roules », « tu cours », « tu cours … en trail ». */
    val headlineVerb: HeadlineVerb,
    /** Mots du contenant de boisson ([Sport.container]) ; `null` pour un sport sans contenant (natation, ticket 084-c). */
    val container: ContainerUi?,
    /**
     * Sport proposé dans les listes de choix (onboarding, profil, formulaire, filtre de l'historique). Champ
     * **provisoire** du ticket 084-c (D6) : la natation est au catalogue mais masquée jusqu'au ticket 084-j.
     */
    val offered: Boolean = true
)

/**
 * Mots du contenant de boisson (ticket 028) : bidon sur le vélo, flasque à pied.
 *
 * @property reminderToFinish rappel « Bidon %1$d à finir ».
 * @property scheduleDone échéancier, ligne d'un contenant fini.
 * @property timelineMarker frise, repère d'un contenant (description du repère).
 * @property timelineDetailDone frise, détail d'un contenant fini.
 * @property timelinePlainWater frise, phrase de boisson à l'eau plate (pluriel).
 * @property timelineMix frise, phrase de boisson avec une boisson de l'effort (pluriel).
 */
data class ContainerUi(
    @StringRes val reminderToFinish: Int,
    @StringRes val scheduleDone: Int,
    @StringRes val timelineMarker: Int,
    @StringRes val timelineDetailDone: Int,
    @PluralsRes val timelinePlainWater: Int,
    @PluralsRes val timelineMix: Int
)

val DrinkContainer.ui: ContainerUi
    get() = when (this) {
        DrinkContainer.BOTTLE -> ContainerUi(
            reminderToFinish = R.string.reminder_text_bottle_to_finish,
            scheduleDone = R.string.schedule_hydration_bottle_done,
            timelineMarker = R.string.timeline_bottle_marker,
            timelineDetailDone = R.string.timeline_detail_bottle_done,
            timelinePlainWater = R.plurals.timeline_drink_bottles,
            timelineMix = R.plurals.timeline_drink_mix_bottles
        )

        DrinkContainer.FLASK -> ContainerUi(
            reminderToFinish = R.string.reminder_text_flask_to_finish,
            scheduleDone = R.string.schedule_hydration_flask_done,
            timelineMarker = R.string.timeline_flask_marker,
            timelineDetailDone = R.string.timeline_detail_flask_done,
            timelinePlainWater = R.plurals.timeline_drink_flasks,
            timelineMix = R.plurals.timeline_drink_mix_flasks
        )
    }

val Sport.ui: SportUi
    get() = when (this) {
        Sport.CYCLING -> SportUi(R.string.sport_cycling, R.drawable.ic_sport_cycling, HeadlineVerb.RIDE, container?.ui)

        Sport.RUNNING -> SportUi(R.string.sport_running, R.drawable.ic_sport_running, HeadlineVerb.RUN, container?.ui)

        Sport.TRAIL -> SportUi(R.string.sport_trail, R.drawable.ic_sport_trail, HeadlineVerb.TRAIL, container?.ui)

        // Masquée (084-c, D6) ; icône provisoire, l'icône originale arrive au 084-j (maquette 084-a).
        Sport.SWIMMING -> SportUi(
            R.string.sport_swimming,
            R.drawable.ic_sport_other,
            HeadlineVerb.SWIM,
            container?.ui,
            offered = false
        )
    }

@StringRes
fun Sport.labelRes(): Int = ui.label

/** Icône du sport (vignettes, tuiles, historique, ticket 026) ; sport inconnu (Intervals.icu) : icône générique. */
@DrawableRes
fun Sport?.iconRes(): Int = this?.ui?.icon ?: R.drawable.ic_sport_other

/**
 * Sports proposés dans les listes de choix (onboarding, profil, formulaire, filtre de l'historique), dans l'ordre du
 * catalogue : ceux dont [SportUi.offered] est vrai (la natation est masquée, ticket 084-c, D6).
 */
val OFFERED_SPORTS: List<Sport> = Sport.entries.filter { it.ui.offered }

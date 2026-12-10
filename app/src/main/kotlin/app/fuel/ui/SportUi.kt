package app.fuel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.engine.DrinkContainer
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue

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
    val container: ContainerUi?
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
 * @property name nom du contenant (« bidon », « flasque ») : sélecteur de segment du ravito d'un triathlon (085-d2).
 */
data class ContainerUi(
    @StringRes val reminderToFinish: Int,
    @StringRes val scheduleDone: Int,
    @StringRes val timelineMarker: Int,
    @StringRes val timelineDetailDone: Int,
    @PluralsRes val timelinePlainWater: Int,
    @PluralsRes val timelineMix: Int,
    @StringRes val name: Int
)

val DrinkContainer.ui: ContainerUi
    get() = when (this) {
        DrinkContainer.BOTTLE -> ContainerUi(
            reminderToFinish = R.string.reminder_text_bottle_to_finish,
            scheduleDone = R.string.schedule_hydration_bottle_done,
            timelineMarker = R.string.timeline_bottle_marker,
            timelineDetailDone = R.string.timeline_detail_bottle_done,
            timelinePlainWater = R.plurals.timeline_drink_bottles,
            timelineMix = R.plurals.timeline_drink_mix_bottles,
            name = R.string.container_bottle_name
        )

        DrinkContainer.FLASK -> ContainerUi(
            reminderToFinish = R.string.reminder_text_flask_to_finish,
            scheduleDone = R.string.schedule_hydration_flask_done,
            timelineMarker = R.string.timeline_flask_marker,
            timelineDetailDone = R.string.timeline_detail_flask_done,
            timelinePlainWater = R.plurals.timeline_drink_flasks,
            timelineMix = R.plurals.timeline_drink_mix_flasks,
            name = R.string.container_flask_name
        )
    }

val Sport.ui: SportUi
    get() = when (this) {
        Sport.CYCLING -> SportUi(R.string.sport_cycling, R.drawable.ic_sport_cycling, HeadlineVerb.RIDE, container?.ui)

        Sport.RUNNING -> SportUi(R.string.sport_running, R.drawable.ic_sport_running, HeadlineVerb.RUN, container?.ui)

        Sport.TRAIL -> SportUi(R.string.sport_trail, R.drawable.ic_sport_trail, HeadlineVerb.TRAIL, container?.ui)

        // Icône originale du projet (maquette 084-a § 6, ticket 084-j).
        Sport.SWIMMING ->
            SportUi(R.string.sport_swimming, R.drawable.ic_sport_swimming, HeadlineVerb.SWIM, container?.ui)
    }

@StringRes
fun Sport.labelRes(): Int = ui.label

/** Icône du sport (vignettes, tuiles, historique, ticket 026) ; sport inconnu (Intervals.icu) : icône générique. */
@DrawableRes
fun Sport?.iconRes(): Int = this?.ui?.icon ?: R.drawable.ic_sport_other

/** Libellé d'une variante d'eau (« Piscine », « Eau libre » ; ticket 084-e). */
@StringRes
fun WaterVenue.labelRes(): Int = when (this) {
    WaterVenue.POOL -> R.string.water_venue_pool
    WaterVenue.OPEN_WATER -> R.string.water_venue_open_water
}

/** Marque du lieu (bassin, bouée ; maquette 084-a § 1), décorative : toujours suivie du mot ([labelRes]). */
@DrawableRes
fun WaterVenue.markRes(): Int = when (this) {
    WaterVenue.POOL -> R.drawable.ic_venue_pool
    WaterVenue.OPEN_WATER -> R.drawable.ic_venue_open_water
}

package app.fuel.network.intervals

import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue

/**
 * Types d'activité Intervals.icu → sport de l'appli (table de l'ADR 004) : la **seule** correspondance (ticket 083).
 * Le `when` est exhaustif : un nouveau sport ne compile pas tant que ses types n'y sont pas déclarés (ensemble vide
 * s'il n'en a pas). Un type inconnu donne `null`, d'où le champ « Sport » à compléter (repli prévu par INT-1).
 *
 * Sport d'eau (ticket 084-h, décision D1 du 084) : chaque variante d'eau a **un** type Intervals.icu ([typeOf], `when`
 * exhaustif sur [WaterVenue]) ; les types du sport sont ceux de ses variantes ([Sport.waterVenues]), sans comparaison
 * de sport. [waterVenueOf] fait le chemin inverse.
 */
object IntervalsSportTypes {
    /** Types Intervals.icu reconnus pour [sport]. */
    fun typesOf(sport: Sport): Set<String> = when (sport) {
        Sport.CYCLING -> setOf("Ride", "VirtualRide", "GravelRide", "MountainBikeRide", "EBikeRide", "TrackRide")

        Sport.RUNNING -> setOf("Run", "VirtualRun")

        Sport.TRAIL -> setOf("TrailRun")

        // Natation (ticket 084-h) : « Swim » (piscine) et « OpenWaterSwim » (eau libre), un type par variante.
        Sport.SWIMMING -> sport.waterVenues.mapTo(LinkedHashSet(), ::typeOf)
    }

    /** Type Intervals.icu d'une variante d'eau : piscine ↔ `Swim`, eau libre ↔ `OpenWaterSwim`. */
    fun typeOf(venue: WaterVenue): String = when (venue) {
        WaterVenue.POOL -> "Swim"
        WaterVenue.OPEN_WATER -> "OpenWaterSwim"
    }

    private val SPORT_BY_TYPE: Map<String, Sport> =
        Sport.entries.flatMap { sport -> typesOf(sport).map { it to sport } }.toMap()

    private val VENUE_BY_TYPE: Map<String, WaterVenue> = WaterVenue.entries.associateBy(::typeOf)

    /** Sport d'un type Intervals.icu, ou `null` s'il n'est pas reconnu (casse exacte, comme l'API). */
    fun sportOf(type: String?): Sport? = type?.let(SPORT_BY_TYPE::get)

    /** Variante d'eau d'un type Intervals.icu (`Swim`, `OpenWaterSwim`), ou `null` (sport à terre, type inconnu). */
    fun waterVenueOf(type: String?): WaterVenue? = type?.let(VENUE_BY_TYPE::get)
}

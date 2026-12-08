package app.fuel.network.intervals

import app.fuel.engine.Sport

/**
 * Types d'activité Intervals.icu → sport de l'appli (table de l'ADR 004) : la **seule** correspondance (ticket 083).
 * Le `when` est exhaustif : un nouveau sport ne compile pas tant que ses types n'y sont pas déclarés (ensemble vide
 * s'il n'en a pas). Un type inconnu donne `null`, d'où le champ « Sport » à compléter (repli prévu par INT-1).
 */
object IntervalsSportTypes {
    /** Types Intervals.icu reconnus pour [sport]. */
    fun typesOf(sport: Sport): Set<String> = when (sport) {
        Sport.CYCLING -> setOf("Ride", "VirtualRide", "GravelRide", "MountainBikeRide", "EBikeRide", "TrackRide")

        Sport.RUNNING -> setOf("Run", "VirtualRun")

        Sport.TRAIL -> setOf("TrailRun")

        // Natation masquée (ticket 084-c, D6) : aucun type reconnu tant qu'elle n'est pas proposée (084-h).
        Sport.SWIMMING -> emptySet()
    }

    private val SPORT_BY_TYPE: Map<String, Sport> =
        Sport.entries.flatMap { sport -> typesOf(sport).map { it to sport } }.toMap()

    /** Sport d'un type Intervals.icu, ou `null` s'il n'est pas reconnu (casse exacte, comme l'API). */
    fun sportOf(type: String?): Sport? = type?.let(SPORT_BY_TYPE::get)
}

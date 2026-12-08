package app.fuel.engine

/**
 * Variante d'un sport d'eau (ticket 084, décision D1 de l'architecte) : un seul sport « Natation », deux variantes.
 * Pour le moteur, la différence tient au ravitaillement possible ou non (`SessionInput.feedSupport`, refusé en piscine
 * à partir du 084-c) ; le catalogue des sports (`Sport.waterVenues`, 084-c) dit quelles variantes un sport propose.
 */
enum class WaterVenue {
    /** Piscine : aucune prise planifiée pendant la séance. */
    POOL,

    /** Eau libre : prises possibles avec un ravitaillement déclaré (accompagnateur, ponton). */
    OPEN_WATER
}

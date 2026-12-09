package app.fuel.engine

/**
 * Variante d'un sport d'eau (ticket 084, décision D1 de l'architecte) : un seul sport « Natation », deux variantes.
 * Pour le moteur, la différence tient au ravitaillement possible ou non ([feedSupportPossible] : un ravitaillement
 * déclaré là où il n'est pas possible est refusé, ticket 084-c) ; le catalogue des sports (`Sport.waterVenues`) dit
 * quelles variantes un sport propose.
 *
 * @property feedSupportPossible un ravitaillement (accompagnateur, ponton) peut être déclaré : prises pendant possibles
 * selon les règles du sport, et message « accompagnateur » d'une longue séance sans ravitaillement (ticket 084-c).
 */
enum class WaterVenue(val feedSupportPossible: Boolean) {
    /** Piscine : aucune prise planifiée pendant la séance ; on peut sortir de l'eau à tout moment. */
    POOL(feedSupportPossible = false),

    /** Eau libre : prises possibles avec un ravitaillement déclaré (accompagnateur, ponton). */
    OPEN_WATER(feedSupportPossible = true)
}

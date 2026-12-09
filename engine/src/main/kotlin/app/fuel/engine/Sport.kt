package app.fuel.engine

/** Contenant de boisson porté pendant l'effort (ticket 028) : bidon sur le vélo, flasque à pied. */
enum class DrinkContainer { BOTTLE, FLASK }

/**
 * Catalogue des sports (ticket 083) : le **seul** endroit qui dit ce que chaque sport permet. Le reste du code lit ces
 * caractéristiques (ou fait un `when` exhaustif) et ne compare jamais un sport à une constante (test garde-fou
 * `SportCatalogGuardTest`). Ajouter un sport = une constante ici, puis ce que le compilateur réclame (libellé et
 * icône dans `SportUi.kt`, types Intervals.icu dans `IntervalsSportTypes.kt`, règles dans `SportRules.defaultFor`).
 *
 * Room, DataStore et l'export stockent le **nom** de la constante : ne jamais renommer une constante existante (en
 * ajouter une est sans migration). L'ordre des constantes sert au tri de l'export : un sport nouveau s'ajoute à la
 * fin. `TRIATHLON` (plusieurs sports dans une séance) demandera d'abord des segments.
 *
 * @property supportsPower la méthode « avec puissance » (CAL-1 : IF, Pmoy + VI, FTP, travail prévu) s'applique ;
 * sinon, méthode sans capteur (CAL-2) seulement.
 * @property supportsCourseEstimate la durée peut être estimée d'un parcours, distance + D+ (CAL-2 CA2).
 * @property container contenant de boisson nommé dans l'échéancier et les rappels de la piste « boire en continu » ;
 * `null` = aucun contenant porté (natation, ticket 084-c, décision D5) : ce sport n'a pas de piste « boire en continu »
 * (`SportRules.continuousHydration` faux), ses boissons sont planifiées comme des prises.
 * @property waterVenues variantes d'eau proposées (ticket 084-c, décision D1) : vide à terre ; piscine et eau libre
 * pour la natation. Lue par les contrôles du moteur (conditions d'eau exigées ou refusées), puis par le formulaire,
 * l'import Intervals.icu et l'affichage.
 * @property remindersDuringEffort rappels (alarmes, notifications) des prises pendant la séance (ADR 013 § 1, ticket
 * 084-c, décision D8) : vrai à terre ; faux en natation (le téléphone n'est pas sur le nageur). Premier lecteur : la
 * séance en cours (ticket 084-g) ; déclarée et testée seule au 084-c, exception notée à la règle de l'ADR 010 (« pas de
 * caractéristique sans lecteur ») puisque son lecteur est planifié.
 *
 * Ce que le moteur lit pour calculer (prise pendant l'effort, plafonds, rythme…) n'est pas ici mais dans les
 * règles par sport versionnées (`SportRules`, `EngineParameters.sportRules`, ADR 013 § 1) ; `canFuelDuringEffort`,
 * qu'aucun code ne lisait, a été remplacée par `SportRules.duringEffort` (ticket 111).
 */
enum class Sport(
    val supportsPower: Boolean,
    val supportsCourseEstimate: Boolean,
    val container: DrinkContainer?,
    val waterVenues: Set<WaterVenue>,
    val remindersDuringEffort: Boolean
) {
    CYCLING(
        supportsPower = true,
        supportsCourseEstimate = false,
        container = DrinkContainer.BOTTLE,
        waterVenues = emptySet(),
        remindersDuringEffort = true
    ),
    RUNNING(
        supportsPower = false,
        supportsCourseEstimate = false,
        container = DrinkContainer.FLASK,
        waterVenues = emptySet(),
        remindersDuringEffort = true
    ),
    TRAIL(
        supportsPower = false,
        supportsCourseEstimate = true,
        container = DrinkContainer.FLASK,
        waterVenues = emptySet(),
        remindersDuringEffort = true
    ),

    /**
     * Natation (ticket 084, décisions D1 et D5) : piscine ou eau libre, intensité au ressenti seul, aucun contenant.
     * Masquée dans l'appli jusqu'au ticket 084-j (décision D6), proposée partout depuis.
     */
    SWIMMING(
        supportsPower = false,
        supportsCourseEstimate = false,
        container = null,
        waterVenues = setOf(WaterVenue.POOL, WaterVenue.OPEN_WATER),
        remindersDuringEffort = false
    )
}

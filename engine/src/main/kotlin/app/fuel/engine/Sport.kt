package app.fuel.engine

/** Contenant de boisson porté pendant l'effort (ticket 028) : bidon sur le vélo, flasque à pied. */
enum class DrinkContainer { BOTTLE, FLASK }

/**
 * Catalogue des sports (ticket 083) : le **seul** endroit qui dit ce que chaque sport permet. Le reste du code lit ces
 * caractéristiques (ou fait un `when` exhaustif) et ne compare jamais un sport à une constante (test garde-fou
 * `SportCatalogGuardTest`). Ajouter un sport = une constante ici, puis ce que le compilateur réclame (libellé et
 * icône dans `SportUi.kt`, types Intervals.icu dans `IntervalsSportTypes.kt`).
 *
 * Room, DataStore et l'export stockent le **nom** de la constante : ne jamais renommer une constante existante (en
 * ajouter une est sans migration). `TRIATHLON` (plusieurs sports dans une séance) demandera d'abord des segments.
 *
 * @property supportsPower la méthode « avec puissance » (CAL-1 : IF, Pmoy + VI, FTP, travail prévu) s'applique ;
 * sinon, méthode sans capteur (CAL-2) seulement.
 * @property supportsCourseEstimate la durée peut être estimée d'un parcours, distance + D+ (CAL-2 CA2).
 * @property container contenant de boisson nommé dans l'échéancier et les rappels.
 * @property canFuelDuringEffort on peut manger et boire pendant l'effort (vrai pour les trois sports actuels ; faux
 * pour un sport comme la natation, qui demandera un échéancier adapté).
 */
enum class Sport(
    val supportsPower: Boolean,
    val supportsCourseEstimate: Boolean,
    val container: DrinkContainer,
    val canFuelDuringEffort: Boolean
) {
    CYCLING(
        supportsPower = true,
        supportsCourseEstimate = false,
        container = DrinkContainer.BOTTLE,
        canFuelDuringEffort = true
    ),
    RUNNING(
        supportsPower = false,
        supportsCourseEstimate = false,
        container = DrinkContainer.FLASK,
        canFuelDuringEffort = true
    ),
    TRAIL(
        supportsPower = false,
        supportsCourseEstimate = true,
        container = DrinkContainer.FLASK,
        canFuelDuringEffort = true
    )
}

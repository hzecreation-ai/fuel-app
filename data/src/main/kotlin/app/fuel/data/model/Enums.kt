package app.fuel.data.model

// Énumérations persistées (architecture §5). Room et DataStore stockent le **nom** de chaque constante :
// ne jamais renommer une constante existante sans migration (ajouter une constante est sans risque).

/** Sport d'une séance ou du profil (PRO-1). `TRIATHLON` arrivera en V2. */
enum class Sport { CYCLING, RUNNING, TRAIL }

/**
 * Type de produit de ravitaillement (RAV-1). `SALT_TABLET` (pastille de sel) ajouté au ticket 029. `FOOD` et
 * `HOMEMADE_GEL` ne sont plus proposés à la création (ticket 029) mais restent lisibles (anciennes données).
 */
enum class ProductType { GEL, BAR, DRINK, FOOD, HOMEMADE_GEL, OTHER, SALT_TABLET }

/** Mode de saisie de l'intensité d'une séance (CAL-1, CAL-2). */
enum class IntensityMode {
    /** Facteur d'intensité IF (`intensityValue1`), VI facultatif (`intensityValue2`). */
    IF,

    /** Puissance moyenne en W (`intensityValue1`) et VI (`intensityValue2`). */
    POWER_VI,

    /** Effort perçu RPE (`intensityValue1`). */
    RPE,

    /** Niveau d'intensité nommé (`intensityLevel`, énumération `IntensityLevel` du moteur ; `intensityValue1` nul). */
    LEVEL
}

/** Origine des conditions météo d'une séance (HYD-2). */
enum class WeatherSource { AUTO, MANUAL, NONE }

/** Cycle de vie d'une séance. */
enum class SessionStatus { DRAFT, PLANNED, RUNNING, PAUSED, DONE, ABANDONED }

/** Origine d'une séance : saisie dans l'appli ou créée depuis une séance planifiée Intervals.icu (INT-1). */
enum class SessionOrigin { MANUAL, INTERVALS }

/** Nature d'une prise planifiée. */
enum class IntakeKind { EAT, DRINK, BOTH }

/** État d'une prise planifiée (RAP-1). Seules les prises `TAKEN` comptent dans le réalisé (HIS-1 CA2). */
enum class IntakeStatus { PENDING, FIRED, TAKEN, SKIPPED, MISSED }

/** Symptômes du formulaire de ressenti (HIS-2 CA1). */
enum class Symptom { NAUSEA, BLOATING, CRAMPS, BONK, URGENCY }

/** Profil de transpiration (PRO-1 CA3), `MEDIUM` par défaut. */
enum class SweatProfile { LIGHT, MEDIUM, HEAVY }

/** Système d'unités (PRO-4) : métrique seul au MVP. */
enum class Units { METRIC }

/** Statuts d'une séance encore modifiable (ticket 023, CA4) : ni démarrée ni terminée. */
val EDITABLE_SESSION_STATUSES: Set<SessionStatus> = setOf(SessionStatus.DRAFT, SessionStatus.PLANNED)

/** Issue de la mise à jour du calcul d'une séance enregistrée (ticket 023). */
enum class SessionUpdateResult {
    UPDATED,
    NOT_FOUND,

    /** Séance en cours ou terminée : lecture seule (CA4). */
    NOT_EDITABLE
}

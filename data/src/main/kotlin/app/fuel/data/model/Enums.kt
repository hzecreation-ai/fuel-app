package app.fuel.data.model

// Énumérations persistées (architecture §5). Room et DataStore stockent le **nom** de chaque constante :
// ne jamais renommer une constante existante sans migration (ajouter une constante est sans risque).
// Le sport, lui aussi stocké par son nom, est dans le moteur avec ses caractéristiques (`app.fuel.engine.Sport`,
// ticket 083).

/**
 * Type de produit de ravitaillement (RAV-1). `SALT_TABLET` (pastille de sel) ajouté au ticket 029. `FOOD` et
 * `HOMEMADE_GEL` ne sont plus proposés à la création (ticket 029) mais restent lisibles (anciennes données).
 */
enum class ProductType { GEL, BAR, DRINK, FOOD, HOMEMADE_GEL, OTHER, SALT_TABLET }

/**
 * Icône d'un produit (ticket 032), choisie dans l'éditeur pour reconnaître ses produits d'un coup d'œil. L'ordre
 * des constantes est celui de la grille de choix. `null` en base = icône par défaut du type ([defaultFor]).
 */
enum class ProductIcon {
    GEL,
    FLASK,
    BAR,
    WAFFLE,
    BOTTLE,
    TABLET,
    BANANA,
    PUREE,
    CANDY,
    CAFFEINE,
    BAG;

    companion object {
        /** Icône par défaut d'un type (ticket 032, CA2) : celle des modèles génériques et des produits sans choix. */
        fun defaultFor(type: ProductType): ProductIcon = when (type) {
            ProductType.GEL, ProductType.HOMEMADE_GEL -> GEL
            ProductType.BAR -> BAR
            ProductType.DRINK -> BOTTLE
            ProductType.SALT_TABLET -> TABLET
            ProductType.FOOD -> BANANA
            ProductType.OTHER -> BAG
        }

        /** Constante de nom [name], `null` si absent ou inconnu (donnée écrite par une version plus récente). */
        fun fromName(name: String?): ProductIcon? = entries.firstOrNull { it.name == name }
    }
}

/**
 * Couleur d'accent de l'icône d'un produit (ticket 032), prise dans la palette validée (`docs/design/principes.md`)
 * pour distinguer deux produits du même type. `null` en base = [GREEN]. Ni l'ambre (réservé à la prochaine prise), ni
 * les couleurs d'état (sous la cible, erreur) n'en font partie (ticket 035). La couleur ne porte jamais seule une
 * information : le nom du produit reste affiché.
 *
 * Persistée par **nom** (base, instantanés JSON, export 017). Le ticket 035 a remplacé `OCHRE` par [TEAL] et `RED` par
 * [PLUM] : les anciens noms restent lus grâce à [fromName] ; seuls les nouveaux sont écrits.
 */
enum class ProductAccent {
    GREEN,

    /** Bleu canard (ticket 035, remplace l'ocre `OCHRE`). */
    TEAL,

    /** Prune (ticket 035, remplace le rouge `RED`). */
    PLUM,
    SLATE;

    companion object {
        /** Anciens noms persistés avant le ticket 035 → accent qui les remplace (lecture seule, sans migration). */
        val LEGACY_NAMES: Map<String, ProductAccent> = mapOf("OCHRE" to TEAL, "RED" to PLUM)

        /** Constante de nom [name] (ou d'un ancien nom de [LEGACY_NAMES]), `null` si absent ou inconnu. */
        fun fromName(name: String?): ProductAccent? = entries.firstOrNull { it.name == name } ?: LEGACY_NAMES[name]
    }
}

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

/**
 * Format d'une séance (ADR 014 § 1, ticket 085-b, base v10). [SINGLE] (défaut, toute séance antérieure à la v10) : un
 * seul sport, aucune ligne `session_segment`. [MULTISPORT] (triathlon) : segments dans `session_segment`,
 * `session.sport` = sport du segment vélo, durée et cibles de la séance = totaux.
 */
enum class SessionFormat { SINGLE, MULTISPORT }

/** Nature d'un segment de séance multisport (ADR 014 § 1) : sport, ou transition (T1, T2) sans sport. */
enum class SegmentKind { SPORT, TRANSITION }

/** Nature d'une prise planifiée. */
enum class IntakeKind { EAT, DRINK, BOTH }

/** État d'une prise planifiée (RAP-1). Seules les prises `TAKEN` comptent dans le réalisé (HIS-1 CA2). */
enum class IntakeStatus { PENDING, FIRED, TAKEN, SKIPPED, MISSED }

/** Symptômes du formulaire de ressenti (HIS-2 CA1). */
enum class Symptom { NAUSEA, BLOATING, CRAMPS, BONK, URGENCY }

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

package app.fuel.engine

// Modèle commun des résultats du moteur (ADR 006). Aucun texte utilisateur ici : uniquement des codes, traduits
// dans `:app` (ENF-6).

/** Unité d'une valeur d'étape. */
enum class StepUnit {
    WATTS,
    RATIO,
    KILOJOULES_PER_HOUR,
    KCAL_PER_HOUR,
    GRAMS_PER_HOUR,
    GRAMS,
    HOURS,
    KILOMETERS,
    METERS,
    KILOMETERS_PER_HOUR,

    /** Indice d'intensité commun, en équivalent RPE (échelle 1–10). */
    RPE,

    // --- Hydratation (HYD-1, ticket 005) ---
    CELSIUS,
    PERCENT,
    KILOGRAMS,
    MILLILITERS_PER_HOUR,
    MILLILITERS,
    MILLIGRAMS_PER_LITER,
    MILLIGRAMS_PER_HOUR,
    MILLIGRAMS,

    /** Nombre entier (arrêts de la fenêtre des prises, ticket 119). */
    COUNT
}

/** Identifiant d'une étape du « Détail du calcul » (CAL-1 CA4), dans l'ordre d'affichage. */
enum class StepId {
    /** Durée de la séance (h). */
    DURATION,

    /** Puissance normalisée NP = IF × FTP, ou Pmoy × VI (W). */
    NORMALIZED_POWER,

    /** Facteur d'intensité IF = NP / FTP. */
    INTENSITY_FACTOR,

    /** Indice de variabilité VI = NP / Pmoy. */
    VARIABILITY_INDEX,

    /** Puissance moyenne Pmoy = NP / VI (W). */
    AVERAGE_POWER,

    /** Travail horaire issu de la puissance moyenne : Pmoy × 3 600 / 1 000 (kJ/h). */
    WORK_PER_HOUR,

    /** Travail horaire issu du travail prévu (séance Intervals.icu) : joules / 1 000 / durée (kJ/h). */
    WORK_PER_HOUR_FROM_PLANNED_WORK,

    /** Dépense énergétique ≈ kJ mécaniques × kcal/kJ (kcal/h). */
    ENERGY_PER_HOUR,

    /** Part glucidique de la dépense, lue dans la table f(IF). */
    CARB_SHARE,

    /** Glucides oxydés = dépense × part / 4 (g/h). */
    CARBS_OXIDIZED_PER_HOUR,

    /** Facteur de remplacement, lu dans la table f(durée). */
    REPLACEMENT_FACTOR,

    /** Cible brute = oxydés × facteur, avant plafond (g/h). */
    RAW_TARGET_PER_HOUR,

    /** Plafond doux configuré (g/h). */
    SOFT_CAP,

    /**
     * Plafond par prise (ticket 119, moteur v9 ; natation) : nombre d'arrêts de la fenêtre des prises à l'intervalle du
     * sport (`IntakeScheduler.carbSlots`). Présente aussi dans les étapes de l'eau, comme [DURATION].
     */
    INTAKE_STOPS,

    /** Glucides au plus par arrêt (`SportRules.maxCarbsPerIntakeGrams`, g). */
    MAX_CARBS_PER_INTAKE,

    /** Plafond des glucides dû aux arrêts = par arrêt × arrêts ÷ durée (g/h) ; la cible retenue ne le dépasse pas. */
    CARBS_INTAKE_CAP_PER_HOUR,

    /** Cible retenue = min(brute, plafond) (g/h), et au plus le plafond dû aux arrêts s'il existe. */
    TARGET_PER_HOUR,

    /** Total de la séance = cible × durée (g). */
    TOTAL,

    // --- Méthode simplifiée sans capteur (CAL-2, ticket 004), dans l'ordre d'affichage ---

    /** Trail : distance du parcours (km). */
    COURSE_DISTANCE,

    /** Trail : dénivelé positif du parcours (m). */
    COURSE_ELEVATION_GAIN,

    /** Trail : distance-effort = distance + D+ / (m de D+ par km-effort) (km-effort). */
    EFFORT_DISTANCE,

    /** Trail : vitesse en km-effort/h (saisie ou par défaut). */
    EFFORT_SPEED,

    /** Trail : durée estimée = distance-effort / vitesse (h). */
    ESTIMATED_DURATION,

    /** Indice d'intensité commun (équivalent RPE 1–10), issu du RPE ou du niveau nommé (CAL-2 CA1). */
    INTENSITY_INDEX,

    /** Cible lue dans la matrice durée × intensité, avant plafond (g/h). */
    MATRIX_TARGET_PER_HOUR,

    // --- Eau et sodium (HYD-1, ticket 005), dans l'ordre d'affichage ---
    // DURATION et INTENSITY_INDEX (ci-dessus) servent aussi.

    /** Température retenue (°C), saisie, issue de la météo ou par défaut. */
    TEMPERATURE,

    /** Humidité relative retenue (%). */
    RELATIVE_HUMIDITY,

    /** Taux de sudation de base du profil, aux conditions de référence (mL/h). */
    BASE_SWEAT_RATE,

    /** Facteur de sudation lié à la température, lu dans la table f(°C). */
    TEMPERATURE_SWEAT_FACTOR,

    /** Facteur de sudation lié à l'humidité, lu dans la table f(%). */
    HUMIDITY_SWEAT_FACTOR,

    /** Facteur de sudation lié à l'intensité, lu dans la table f(indice). */
    INTENSITY_SWEAT_FACTOR,

    /** Poids retenu (kg) : saisi, ou poids de référence. */
    BODY_MASS,

    /** Facteur de sudation lié au poids = poids / poids de référence, borné. */
    BODY_MASS_SWEAT_FACTOR,

    // --- Sudation dans l'eau (natation, ticket 084-b), à la place de la base et des facteurs ci-dessus ---

    /** Température de l'eau saisie (°C) ; absente sans température saisie (hypothèse `DEFAULT_WATER_TEMPERATURE`). */
    WATER_TEMPERATURE,

    /** Perte sudorale lue dans la table de l'eau d'après la température (mL/h), avant la combinaison. */
    WATER_SWEAT_RATE,

    /** Combinaison en eau chaude (≥ 22 °C par défaut) : perte sudorale minimale retenue (mL/h). */
    WETSUIT_SWEAT_FLOOR,

    /** Perte sudorale estimée = base × facteurs (mL/h). */
    SWEAT_RATE,

    /** Déficit hydrique toléré sur la séance = fraction × poids (mL ; 1 kg ≈ 1 L). */
    ALLOWED_FLUID_DEFICIT,

    /** Eau nécessaire pour ne pas dépasser le déficit toléré = max(0, perte totale − déficit) / durée (mL/h). */
    WATER_NEEDED_PER_HOUR,

    /** Plancher d'eau (garde-fou bas, mL/h). */
    WATER_FLOOR,

    /** Plafond d'eau = min(garde-fou haut, fraction max × perte sudorale) (mL/h) — prévention de l'hyponatrémie. */
    WATER_CEILING,

    /** Eau au plus par arrêt (`SportRules.maxWaterPerIntakeMl`, mL ; ticket 119). */
    MAX_WATER_PER_INTAKE,

    /** Plafond d'eau dû aux arrêts = par arrêt × arrêts ÷ durée (mL/h ; ticket 119). */
    WATER_INTAKE_CAP_PER_HOUR,

    /** Eau conseillée = min(max(nécessaire, plancher), plafond) (mL/h), et au plus le plafond dû aux arrêts s'il existe. */
    WATER_TARGET_PER_HOUR,

    /** Eau sur la séance (mL). */
    WATER_TOTAL,

    /** Perte de poids attendue malgré l'eau conseillée (% du poids retenu). */
    EXPECTED_BODY_MASS_LOSS,

    /** Concentration de sodium de la sueur selon le profil (mg/L). */
    SWEAT_SODIUM_CONCENTRATION,

    /** Sodium pour accompagner l'eau conseillée = eau × concentration (mg/h), avant garde-fous. */
    SODIUM_NEEDED_PER_HOUR,

    /** Plancher de sodium effectif = min(200, eau × concentration sudorale maximale) (mg/h). */
    SODIUM_FLOOR,

    /** Sodium conseillé, borné par les garde-fous (mg/h). */
    SODIUM_TARGET_PER_HOUR,

    /** Sodium sur la séance (mg). */
    SODIUM_TOTAL
}

/** Une étape intermédiaire du calcul. */
data class CalcStep(val id: StepId, val value: Double, val unit: StepUnit)

/** Avertissements à afficher avec le résultat. */
enum class WarningCode {
    /** La cible brute dépasse le plafond doux : la cible est plafonnée (CAL-1 CA3). */
    CAPPED_AT_SOFT_CAP,

    /** IF sous le premier palier de la table de part glucidique : valeur bornée. */
    INTENSITY_BELOW_TABLE,

    /** IF au-dessus du dernier palier de la table de part glucidique : valeur bornée. */
    INTENSITY_ABOVE_TABLE,

    /** Durée au-delà du dernier palier de la table de remplacement : valeur bornée. */
    DURATION_ABOVE_TABLE,

    /**
     * Travail prévu incohérent avec l'intensité saisie : Pmoy implicite (joules / durée) au-dessus de NP de plus de
     * la tolérance (VI implicite < 1), ou en dessous de NP / VI max (VI implicite trop élevé). BUG-001.
     */
    PLANNED_WORK_INCONSISTENT_WITH_INTENSITY,

    /**
     * Méthode sans capteur : la matrice donne 0 g/h (séance courte — ≤ 30 min par défaut — ou trop facile pour
     * justifier une prise pendant l'effort). Permet à l'UI d'expliquer le zéro (ticket 004, remarque QA).
     */
    SHORT_SESSION_NO_INTAKE,

    // --- Eau et sodium (HYD-1, ticket 005) ---

    /** L'eau nécessaire dépasse le garde-fou haut : l'eau conseillée est plafonnée (HYD-1 CA2). */
    WATER_CAPPED_AT_MAX,

    /**
     * L'eau conseillée est limitée par la perte sudorale estimée (fraction max), au besoin sous le plancher :
     * on ne conseille jamais de boire plus que ce qu'on perd (hyponatrémie, R5).
     */
    WATER_LIMITED_BY_SWEAT_LOSS,

    /** Malgré l'eau conseillée, la perte de poids attendue dépasse le déficit toléré (2 % par défaut). */
    EXPECTED_LOSS_ABOVE_TARGET,

    /** Le sodium nécessaire dépasse le garde-fou haut : sodium plafonné. */
    SODIUM_CAPPED_AT_MAX,

    /** Température élevée (≥ 30 °C par défaut) : chaleur, prudence. */
    HEAT_STRESS,

    /** Température hors du domaine de la table : facteur borné. */
    TEMPERATURE_OUTSIDE_TABLE,

    /** Poids élevé : facteur de poids borné à sa valeur haute (la borne basse n'agit jamais, revue 005 I2). */
    BODY_MASS_FACTOR_BOUNDED,

    /** Perte sudorale estimée au-delà du plafond de plausibilité (3 000 mL/h par défaut) : valeur plafonnée. */
    SWEAT_LOSS_CAPPED,

    /** Sodium relevé jusqu'au plancher effectif (min(200 mg/h, eau × concentration sudorale maximale)). */
    SODIUM_RAISED_TO_MIN,

    /**
     * Natation (ticket 084-c ; décision PO du 08/12/2026, Q11) : eau chaude (au-delà de 28 °C, ou de 24 °C avec la
     * combinaison ; seuils de `WaterSweatParameters`). Distinct de [HEAT_STRESS] (air) ; décrit l'estimation de la
     * perte, donc gardé pour une séance sans prise.
     */
    WARM_WATER,

    /**
     * Plafond par prise (ticket 119, moteur v9 ; natation) : la cible des glucides est ramenée à glucides au plus par arrêt ×
     * arrêts ÷ durée (étapes `INTAKE_STOPS`, `MAX_CARBS_PER_INTAKE`, `CARBS_INTAKE_CAP_PER_HOUR`). Seulement quand ce
     * plafond limite vraiment la cible.
     */
    CARBS_LIMITED_BY_INTAKE_SIZE,

    /** Même règle pour l'eau conseillée (étapes `MAX_WATER_PER_INTAKE`, `WATER_INTAKE_CAP_PER_HOUR`). */
    WATER_LIMITED_BY_INTAKE_SIZE,

    // --- Contrôle d'un plan de boisson (HydrationPlanChecker, pour le ticket 006) ---

    /** Eau prévue au-dessus du plafond conseillé (étape `WATER_CEILING` = min(1 200, 0,8 × perte)). */
    PLANNED_WATER_ABOVE_RECOMMENDED_CEILING,

    /** Alerte forte : eau prévue au-dessus de la perte sudorale estimée (100 %) — risque d'hyponatrémie (R5). */
    PLANNED_WATER_ABOVE_SWEAT_LOSS,

    /** Eau prévue au-dessus du garde-fou haut. */
    PLANNED_WATER_ABOVE_MAX,

    /** Beaucoup d'eau prévue sur une séance longue avec peu de sodium (concentration faible). */
    HIGH_WATER_LOW_SODIUM,

    /** Sodium prévu au-dessus du garde-fou haut. */
    PLANNED_SODIUM_ABOVE_MAX,

    // --- Composition du ravito (RAV-2, ticket 006) ---

    /**
     * Glucose (et polymères) prévu au-delà de la capacité d'un seul transporteur (≈ 60 g/h) : du fructose est
     * nécessaire (transporteurs multiples) mais absent ou insuffisant dans le plan.
     */
    GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT,

    /** Glucides prévus au-delà du plafond doux (120 g/h par défaut). */
    PLANNED_CARBS_ABOVE_SOFT_CAP,

    /** Sans estimation hydratation : eau prévue au-delà du garde-fou générique (1 200 mL/h, BUG-008). */
    PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE,

    /** Produit : boisson trop concentrée en glucides (> 80 g/L par défaut, hypertonique). */
    DRINK_CARB_CONCENTRATION_HIGH,

    /** Produit : boisson plus salée qu'une concentration plausible (> 1 500 mg/L par défaut). */
    DRINK_SODIUM_CONCENTRATION_HIGH,

    // --- Échéancier (RAV-4, ticket 007) ---

    /** Des produits n'ont pu être placés : aucun créneau autorisé (séance trop courte, fenêtre sans glucides). */
    ITEMS_NOT_SCHEDULED,

    /** Après édition manuelle, une prise de glucides tombe dans les premières ou dernières minutes (RAV-4 CA2). */
    INTAKE_IN_NO_CARB_WINDOW,

    /**
     * Grosse prise d'un coup (ticket 119) : une prise dépasse un seuil d'alerte de l'échéancier
     * (`ScheduleParameters.largeIntakeCarbsGrams` ou `largeIntakeWaterMl`) — intervalle allongé, prises déplacées ou
     * fusionnées à la main. Repère de la ligne : `IntakeSchedule.largeIntake`.
     */
    LARGE_INTAKE
}

// Les avertissements de bornes (INTENSITY_BELOW_TABLE, INTENSITY_ABOVE_TABLE, DURATION_ABOVE_TABLE) et
// CAPPED_AT_SOFT_CAP servent aussi à la méthode sans capteur (ticket 004) : « intensité » y désigne l'indice
// commun (équivalent RPE) et la table est la matrice durée × intensité.

/** Hypothèses retenues, à afficher en clair avec le résultat. */
enum class AssumptionCode {
    /** VI non saisi : la valeur par défaut est utilisée (puissance moyenne = NP). */
    DEFAULT_VARIABILITY_INDEX,

    /** La dépense est estimée par « 1 kJ mécanique ≈ 1 kcal » (rendement ≈ 24 %). */
    MECHANICAL_WORK_AS_KCAL,

    /** Le travail horaire vient du travail prévu de la séance (joules) et non de la puissance moyenne. */
    PLANNED_WORK_USED,

    /** Méthode sans capteur : estimation par durée × intensité perçue, sans mesure de la dépense (CAL-2, R6). */
    PERCEIVED_EFFORT_ESTIMATE,

    /** Trail : la durée est estimée à partir de la distance et du D+ (CAL-2 CA2). */
    DURATION_ESTIMATED_FROM_COURSE,

    /** Trail : vitesse en km-effort/h non saisie, la valeur par défaut est utilisée. */
    DEFAULT_EFFORT_SPEED,

    /** Une durée et un parcours sont saisis : la durée saisie prime (CAL-2 CA2). */
    ENTERED_DURATION_TAKES_PRECEDENCE,

    // --- Eau et sodium (HYD-1 CA3, ticket 005) : les valeurs sont dans `HydrationResult.conditions` ---

    /** Eau et sodium : estimation à partir de taux de sudation typiques, pas d'une mesure personnelle. */
    HYDRATION_ESTIMATE,

    /** Température non fournie (ni météo ni saisie) : valeur par défaut. */
    DEFAULT_TEMPERATURE,

    /** Humidité non fournie : valeur par défaut. */
    DEFAULT_HUMIDITY,

    /** Profil de transpiration non renseigné : profil par défaut. */
    DEFAULT_SWEAT_PROFILE,

    /** Salinité de la sueur non renseignée : valeur par défaut. */
    DEFAULT_SWEAT_SALTINESS,

    /** Poids non renseigné : poids de référence (facteur de poids neutre). */
    REFERENCE_BODY_MASS,

    /** Poids saisi utilisé (sudation et déficit toléré). */
    BODY_MASS_USED,

    /**
     * Natation (ticket 084-b) : température de l'eau non saisie ; perte sudorale de la ligne 18–24 °C, combinaison
     * sans effet (décision PO du 08/12/2026, Q12).
     */
    DEFAULT_WATER_TEMPERATURE,

    /**
     * Natation (ticket 084-c, note de la revue du 084-b) : poids saisi utilisé pour la perte tolérée et la perte de
     * poids attendue ; dans l'eau, il n'entre pas dans la perte sudorale (décision PO du 08/12/2026, Q6). Remplace
     * [BODY_MASS_USED] pour une sudation dans l'eau.
     */
    BODY_MASS_USED_IN_WATER,

    // --- Composition (ticket 006) ---

    /** Composition : des produits n'indiquent pas leur ratio glucose:fructose ; leurs glucides comptent comme glucose. */
    CARB_TYPE_UNKNOWN
}

/** Erreurs de saisie (erreur typée, ticket 003). */
enum class InputError {
    DURATION_NOT_POSITIVE,
    DURATION_TOO_LONG,
    FTP_OUT_OF_RANGE,
    INTENSITY_FACTOR_OUT_OF_RANGE,
    AVERAGE_POWER_NOT_POSITIVE,
    VARIABILITY_INDEX_BELOW_ONE,

    /** VI non fini ou au-delà de `maxVariabilityIndex`. */
    VARIABILITY_INDEX_OUT_OF_RANGE,
    PLANNED_WORK_NOT_POSITIVE,

    /** Travail prévu non fini, ou Pmoy implicite (joules / durée) > `maxIntensityFactor` × FTP. BUG-001. */
    PLANNED_WORK_OUT_OF_RANGE,

    // --- Méthode simplifiée sans capteur (CAL-2, ticket 004) ---

    /** RPE hors de l'échelle 1–10. */
    RPE_OUT_OF_RANGE,

    /** Ni durée ni parcours de trail : impossible d'estimer la durée. */
    DURATION_MISSING,

    /** Parcours (distance + D+) fourni pour un autre sport que le trail. */
    COURSE_ESTIMATE_TRAIL_ONLY,

    /** Distance ≤ 0, non finie ou au-delà de `maxCourseDistanceKm`. */
    DISTANCE_OUT_OF_RANGE,

    /** D+ négatif, non fini ou au-delà de `maxElevationGainMeters`. */
    ELEVATION_GAIN_OUT_OF_RANGE,

    /** Vitesse en km-effort/h non finie ou hors de la plage de plausibilité. */
    EFFORT_SPEED_OUT_OF_RANGE,

    // --- Eau et sodium (HYD-1, ticket 005) ---

    /** Durée sous la durée minimale (1 min par défaut, BUG-003). */
    DURATION_TOO_SHORT,

    /** Température non finie ou hors de la plage acceptée (−20 à 50 °C par défaut). */
    TEMPERATURE_OUT_OF_RANGE,

    /** Humidité non finie ou hors de 0–100 %. */
    HUMIDITY_OUT_OF_RANGE,

    /** Poids non fini ou hors de la plage acceptée (30–200 kg par défaut). */
    BODY_MASS_OUT_OF_RANGE,

    /** Température de l'eau non finie ou hors de la plage acceptée (0 à 40 °C par défaut ; natation, ticket 084-b). */
    WATER_TEMPERATURE_OUT_OF_RANGE,

    /** Conditions d'eau fournies pour un sport sans variante d'eau (`Sport.waterVenues` vide ; ticket 084-c, D2). */
    WATER_CONDITIONS_NOT_ALLOWED,

    /** Sport d'eau sans variante (piscine, eau libre), ou variante que le sport ne propose pas (ticket 084-c, D2). */
    WATER_VENUE_INVALID,

    /** Ravitaillement déclaré là où il n'est pas possible : piscine, ou sport sans variante d'eau (ticket 084-c, D2). */
    FEED_SUPPORT_NOT_ALLOWED,

    /** Plan de boisson : eau prévue négative ou non finie. */
    PLANNED_WATER_INVALID,

    /** Plan de boisson : sodium prévu négatif ou non fini. */
    PLANNED_SODIUM_INVALID,

    // --- Composition (ticket 006) ---

    /** Produit sans identifiant (chaîne vide). */
    ITEM_ID_BLANK,

    /** Deux produits avec le même identifiant. */
    ITEM_ID_DUPLICATE,

    /** Glucides par unité négatifs, non finis ou au-delà de `maxItemCarbsGrams`. */
    ITEM_CARBS_OUT_OF_RANGE,

    /** Sodium par unité négatif, non fini ou au-delà de `maxItemSodiumMg`. */
    ITEM_SODIUM_OUT_OF_RANGE,

    /** Eau par unité négative, non finie ou au-delà de `maxItemWaterMl`. */
    ITEM_WATER_OUT_OF_RANGE,

    /** Ratio glucose:fructose 1:x négatif, non fini ou au-delà du maximum (produit). */
    FRUCTOSE_RATIO_OUT_OF_RANGE,

    /** Quantité négative, non finie ou au-delà de `maxQuantity`. */
    QUANTITY_OUT_OF_RANGE,

    /** Cible glucides négative ou non finie. */
    TARGET_CARBS_OUT_OF_RANGE,

    /** La durée des cibles diffère de celle de l'estimation hydratation fournie. */
    TARGET_DURATION_MISMATCH,

    // --- Échéancier (RAV-4, ticket 007) ---

    /** Intervalle entre prises hors de la plage acceptée (5–120 min par défaut). */
    INTERVAL_OUT_OF_RANGE,

    /** Édition : numéro de prise inexistant. */
    INTAKE_INDEX_OUT_OF_RANGE,

    /** Édition : heure de prise hors de la séance (0 à la durée). */
    INTAKE_TIME_OUT_OF_RANGE,

    /** Échéancier : plus de prises que `maxIntakes` (600 par défaut, BUG-011). */
    TOO_MANY_INTAKES,

    /** Ajout : un identifiant déjà présent dans l'échéancier arrive avec d'autres valeurs (BUG-012). */
    ITEM_ID_CONFLICT,

    // --- Hydratation en continu (ticket 028) ---

    /** Rythme de boisson hors des choix proposés (10, 15 ou 20 min par défaut). */
    HYDRATION_RHYTHM_OUT_OF_RANGE,

    // --- Triathlon (ticket 085-c, BUG-211) ---

    /**
     * Triathlon incohérent : segment d'un autre sport que natation / vélo / course, natation hors eau libre ou avec
     * ravitaillement, ou règles des sports qui ne s'y prêtent pas (natation avec prises pendant, vélo ou course sans
     * prises pendant). Jamais produit par l'adaptateur de l'appli avec les règles livrées.
     */
    MULTISPORT_INCONSISTENT
}

/** Résultat d'un calculateur : succès, ou saisie invalide avec la liste des erreurs. */
sealed interface EngineResult<out T> {
    data class Success<T>(val value: T) : EngineResult<T>

    data class Invalid(val errors: List<InputError>) : EngineResult<Nothing> {
        init {
            require(errors.isNotEmpty()) { "Invalid must carry at least one error" }
        }
    }
}

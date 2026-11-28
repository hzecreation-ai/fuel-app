package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Ensemble des paramètres du moteur (ADR 006). Toutes les valeurs par défaut sont documentées avec leur source
 * ici et dans `engine/SOURCES.md` ; changer une valeur par défaut impose d'incrémenter [ENGINE_VERSION].
 *
 * Blocs : [cycling] (vélo avec puissance, ticket 003), [perceivedEffort] (course, trail, vélo sans capteur,
 * ticket 004), [recovery] (conseil de récupération, ticket 004), [hydration] (eau et sodium, ticket 005),
 * [composition] et [homemadeGel] (ravito et gels maison, ticket 006), [schedule] (échéancier, ticket 007). Un
 * JSON ancien sans les nouveaux blocs se relit avec leurs valeurs par défaut.
 *
 * **Persistance (obligatoire)** : toute sérialisation destinée à être stockée (séance, export) doit utiliser un
 * `Json` configuré avec `encodeDefaults = true` (le module `:data` fournit `PersistenceJson` dans ce sens). Sans
 * cela, les valeurs égales aux défauts ne sont pas écrites et une séance relue avec une version ultérieure du
 * moteur prendrait silencieusement les **nouveaux** défauts : le calcul ne serait plus reproductible (PRO-3 CA2).
 */
@Serializable
data class EngineParameters(
    val cycling: CyclingParameters = CyclingParameters(),
    val perceivedEffort: PerceivedEffortParameters = PerceivedEffortParameters(),
    val recovery: RecoveryParameters = RecoveryParameters(),
    val hydration: HydrationParameters = HydrationParameters(),
    val composition: CompositionParameters = CompositionParameters(),
    val homemadeGel: HomemadeGelParameters = HomemadeGelParameters(),
    val schedule: ScheduleParameters = ScheduleParameters()
) {
    init {
        // Un gel maison doit rester utilisable dans la composition (revue 006, M6).
        require(homemadeGel.maxFructoseRatio <= composition.maxItemFructoseRatio) {
            "homemadeGel.maxFructoseRatio must be <= composition.maxItemFructoseRatio"
        }
    }

    companion object {
        /** Paramètres par défaut de la version [ENGINE_VERSION]. */
        val DEFAULT: EngineParameters = EngineParameters()
    }
}

/** Vrai si [value] est fini et strictement positif (rejette NaN et ±∞). */
internal fun isPositiveFinite(value: Double): Boolean = value.isFinite() && value > 0.0

/**
 * Paramètres du calcul glucidique vélo avec puissance (CAL-1, méthode de Pulford « étendue », architecture §6.1).
 *
 * **Statut : tables par défaut validées par le porteur (décision D1 vélo, 25/11/2026).**
 *
 * Les deux tables doivent avoir des valeurs dans [0, 1] et non décroissantes (vérifié à la construction) : c'est
 * ce qui garantit la monotonie du résultat avec l'IF et la durée.
 *
 * @property carbShareByIntensityFactor part de la dépense énergétique couverte par les glucides en fonction de
 * l'IF (IF → fraction 0..1). Défaut : [DEFAULT_CARB_SHARE_BY_IF].
 * @property replacementFactorByDurationHours fraction des glucides oxydés à apporter en fonction de la durée
 * (heures → fraction 0..1). Défaut : [DEFAULT_REPLACEMENT_FACTOR_BY_DURATION].
 * @property softCapGramsPerHour plafond doux de la cible, en g/h. Défaut 120 g/h : borne haute des apports étudiés
 * et tolérés par des athlètes entraînés (Viribay et al., *Nutrients* 2020, 12(5):1367 ; Podlogar & Wallis,
 * *Sports Medicine* 2022, 52(Suppl 1):5-23 — revue des apports > 90 g/h) ; au-delà, l'absorption intestinale
 * devient limitante pour la plupart des pratiquants (Jeukendrup, *Sports Medicine* 2014, 44(Suppl 1):S25-S33).
 * @property kcalPerMechanicalKj kcal métaboliques dépensées par kJ de travail mécanique. Défaut 1,0 : avec un
 * rendement brut de pédalage d'environ 24 % (fourchette usuelle 20–25 %, Ettema & Lorås, *Eur J Appl Physiol*
 * 2009, 106:1-14), 1 kJ mécanique ≈ 1 / 0,24 kJ métaboliques ≈ 4,17 kJ ≈ 1,0 kcal (1 kcal = 4,184 kJ).
 * Approximation classique, également utilisée par Pulford (CTS), selon laquelle les kJ affichés par le capteur
 * valent à peu près les kcal dépensées.
 * @property kcalPerGramCarb énergie d'un gramme de glucides. Défaut 4 kcal/g (coefficient d'Atwater, FAO 2003,
 * *Food energy — methods of analysis and conversion factors*, FAO Food and Nutrition Paper 77).
 * @property defaultVariabilityIndex VI utilisé quand seul l'IF est saisi. Défaut 1,0 (effort régulier : puissance
 * moyenne = NP) — hypothèse signalée dans le résultat.
 * @property minFtpWatts FTP minimale acceptée (garde-fou de saisie). Défaut 50 W (ticket 003).
 * @property maxFtpWatts FTP maximale acceptée (garde-fou de saisie). Défaut 600 W (ticket 003).
 * @property maxIntensityFactor IF maximal accepté. Défaut 1,5 : au-delà, une sortie d'endurance n'est plus
 * physiologiquement plausible (erreur de saisie probable).
 * @property maxDurationMinutes durée maximale acceptée. Défaut 24 h (1 440 min).
 * @property maxVariabilityIndex VI maximal accepté. Défaut 2,0 : **borne de plausibilité du projet** (un VI de
 * 1,0–1,1 est typique d'un effort régulier, 1,2–1,3 d'une course très variable ; au-delà de 2, erreur de saisie
 * probable). Sert aussi de seuil bas de cohérence du travail prévu (Pmoy implicite < NP / VI max).
 * @property plannedWorkTolerance tolérance relative du contrôle de cohérence travail prévu / intensité. Défaut
 * 0,05 (5 %) : marge du projet pour les arrondis de durée et de puissance d'une séance planifiée (BUG-001).
 */
@Serializable
data class CyclingParameters(
    val carbShareByIntensityFactor: PiecewiseLinearTable = DEFAULT_CARB_SHARE_BY_IF,
    val replacementFactorByDurationHours: PiecewiseLinearTable = DEFAULT_REPLACEMENT_FACTOR_BY_DURATION,
    val softCapGramsPerHour: Double = 120.0,
    val kcalPerMechanicalKj: Double = 1.0,
    val kcalPerGramCarb: Double = 4.0,
    val defaultVariabilityIndex: Double = 1.0,
    val minFtpWatts: Double = 50.0,
    val maxFtpWatts: Double = 600.0,
    val maxIntensityFactor: Double = 1.5,
    val maxDurationMinutes: Double = 24.0 * 60.0,
    val maxVariabilityIndex: Double = 2.0,
    val plannedWorkTolerance: Double = 0.05
) {
    init {
        requireFractionTable(carbShareByIntensityFactor, "carbShareByIntensityFactor")
        requireFractionTable(replacementFactorByDurationHours, "replacementFactorByDurationHours")
        // Toutes les valeurs doivent être finies (revue 004, BUG-002) : une borne infinie désactiverait un garde-fou.
        require(maxVariabilityIndex.isFinite() && maxVariabilityIndex >= defaultVariabilityIndex) {
            "maxVariabilityIndex must be finite and >= default VI"
        }
        require(plannedWorkTolerance in 0.0..1.0) { "plannedWorkTolerance must be in [0, 1]" }
        require(isPositiveFinite(softCapGramsPerHour)) { "softCapGramsPerHour must be finite and > 0" }
        require(isPositiveFinite(kcalPerMechanicalKj)) { "kcalPerMechanicalKj must be finite and > 0" }
        require(isPositiveFinite(kcalPerGramCarb)) { "kcalPerGramCarb must be finite and > 0" }
        require(defaultVariabilityIndex.isFinite() && defaultVariabilityIndex >= 1.0) {
            "defaultVariabilityIndex must be finite and >= 1"
        }
        require(isPositiveFinite(minFtpWatts) && isPositiveFinite(maxFtpWatts) && maxFtpWatts > minFtpWatts) {
            "invalid FTP range"
        }
        require(isPositiveFinite(maxIntensityFactor)) { "maxIntensityFactor must be finite and > 0" }
        require(isPositiveFinite(maxDurationMinutes)) { "maxDurationMinutes must be finite and > 0" }
    }

    companion object {
        private fun requireFractionTable(table: PiecewiseLinearTable, name: String) {
            val ys = table.points.map { it.y }
            require(ys.all { it in 0.0..1.0 }) { "$name values must be in [0, 1]" }
            require(ys.zipWithNext().all { (a, b) -> b >= a }) { "$name values must be non-decreasing" }
        }

        /**
         * Part glucidique de la dépense selon l'IF (IF → fraction).
         *
         * Paliers : 0,50 → 0,40 ; 0,70 → 0,60 ; 0,85 → 0,75 ; 1,00 → 0,85 ; 1,05 → 0,88 (interpolation linéaire,
         * bornée en dehors : sous 0,50 la part reste 0,40, au-dessus de 1,05 elle reste 0,88, avec avertissement).
         *
         * Sources : la part des glucides dans l'oxydation des substrats croît avec l'intensité (concept du
         * « crossover », Brooks & Mercier, *J Appl Physiol* 1994, 76:2253-2261). Ordres de grandeur mesurés chez
         * des cyclistes entraînés : ≈ 50–60 % de l'énergie à 55 % de Wmax, ≈ 75 % à 75 % de Wmax (van Loon et al.,
         * *J Physiol* 2001, 536:295-304) ; ≈ 70 % à 85 % de VO2max (Romijn et al., *Am J Physiol* 1993,
         * 265:E380-E391). La FTP se situant vers 72–77 % de Wmax, IF 0,70 ≈ 52–54 % de Wmax (≈ 60 %), IF 1,0 ≈
         * 75 % de Wmax (≈ 75–85 %). La méthode de Pulford (CTS) utilise le même principe (part glucidique croissante
         * avec l'intensité). Les paliers exacts sont une **calibration du projet** (cas CAL-1 CA2), validée par le
         * porteur (D1 vélo, 25/11/2026).
         */
        val DEFAULT_CARB_SHARE_BY_IF: PiecewiseLinearTable = PiecewiseLinearTable.of(
            0.50 to 0.40,
            0.70 to 0.60,
            0.85 to 0.75,
            1.00 to 0.85,
            1.05 to 0.88
        )

        /**
         * Facteur de remplacement selon la durée (heures → fraction des glucides oxydés à apporter).
         *
         * Paliers : 0 h → 0 ; 0,5 h → 0,15 ; 1 h → 0,30 ; 1,5 h → 0,47 ; 2 h → 0,60 ; 3 h → 0,75 ; 4 h → 0,85 ;
         * 5 h → 0,90 ; 6 h → 0,95 (bornée à 0,95 au-delà de 6 h, avec avertissement).
         *
         * Principe (Pulford, CTS) : on ne remplace pas tout ce qui est oxydé — les réserves de glycogène couvrent
         * l'essentiel d'un effort court, et la part à apporter augmente avec la durée.
         *
         * Repères de comparaison (et non règle appliquée) : les recommandations publiées par durée — < 30–45 min,
         * rien ou presque ; 1–2 h, jusqu'à ≈ 30 g/h ; 2–3 h, jusqu'à ≈ 60 g/h ; > 2,5 h, jusqu'à ≈ 90 g/h
         * (Jeukendrup, *Sports Medicine* 2014, 44(Suppl 1):S25-S33 ; Thomas, Erdman & Burke, ACSM/AND/DC,
         * *Med Sci Sports Exerc* 2016, 48:543-568). Ces repères sont exprimés en g/h indépendamment de la
         * puissance ; notre méthode, elle, part de la dépense mesurée, donc de la **puissance absolue** : à FTP
         * 210 W et intensité modérée les résultats restent proches de ces repères, mais à haute intensité (ex. IF
         * 0,85 sur 5 h : 108 g/h) ou haute FTP ils peuvent
         * les dépasser (jusqu'au plafond doux), ou rester en dessous pour un effort faible.
         *
         * Le palier 1,5 h (0,47) est calé pour que 1 h 25 donne 0,44 (cas CAL-1 CA2). Calibration du projet,
         * validée par le porteur (D1 vélo, 25/11/2026).
         */
        val DEFAULT_REPLACEMENT_FACTOR_BY_DURATION: PiecewiseLinearTable = PiecewiseLinearTable.of(
            0.0 to 0.0,
            0.5 to 0.15,
            1.0 to 0.30,
            1.5 to 0.47,
            2.0 to 0.60,
            3.0 to 0.75,
            4.0 to 0.85,
            5.0 to 0.90,
            6.0 to 0.95
        )
    }
}

package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Ensemble des paramètres du moteur (ADR 006). Toutes les valeurs par défaut sont documentées avec leur source
 * ici et dans `engine/SOURCES.md` ; changer une valeur par défaut impose d'incrémenter [ENGINE_VERSION].
 *
 * Blocs : [cycling] (vélo avec puissance, ticket 003), [perceivedEffort] (course, trail, vélo sans capteur,
 * ticket 004), [recovery] (conseil de récupération, ticket 004), [hydration] (eau et sodium, ticket 005),
 * [composition] (ravito, ticket 006), [schedule] (échéancier, ticket 007). Un JSON ancien sans les nouveaux blocs
 * se relit avec leurs valeurs par défaut ; un bloc retiré depuis (`homemadeGel`, gels maison, présent jusqu'à la
 * version 1 du moteur — ticket 029) est ignoré à la lecture par `PersistenceJson` (`ignoreUnknownKeys`).
 *
 * **Persistance (obligatoire)** : toute sérialisation destinée à être stockée (séance, export) doit utiliser un
 * `Json` configuré avec `encodeDefaults = true` (le module `:data` fournit `PersistenceJson` dans ce sens). Sans
 * cela, les valeurs égales aux défauts ne sont pas écrites et une séance relue avec une version ultérieure du
 * moteur prendrait silencieusement les **nouveaux** défauts : le calcul ne serait plus reproductible (PRO-3 CA2).
 *
 * Bloc [cycling] : la valeur par défaut est [CyclingParameters.DEFAULT] (plafond selon la durée, ticket 097), et non
 * `CyclingParameters()`, dont les tables de plafond sont absentes pour qu'un bloc enregistré avant la version 7 se
 * relise avec son plafond fixe d'origine (voir [CyclingParameters.softCapByDurationHours]).
 *
 * Bloc [sportRules] (règles par sport, ADR 013 § 1, ticket 111) : vide au constructeur, donc pour un bloc enregistré
 * avant le ticket 111 ; [DEFAULT] porte une entrée par sport ([SportRules.defaultFor]). Un sport absent du bloc a les
 * règles communes ([rulesFor]).
 * Relecture tolérante ([SportRulesMapSerializer], ticket 084-b) : JSON écrit inchangé ; à la lecture, l'entrée d'un sport
 * inconnu (ajouté par une version ultérieure) est ignorée, une valeur inconnue dans l'entrée d'un sport connu reste
 * une erreur.
 *
 * Bloc [multisport] (triathlon, ADR 014 § 2, ticket 085-c, moteur v10) : valeurs du PO au constructeur
 * ([MultisportParameters]) ; lu seulement pour une séance `MULTISPORT`, qui n'existe pas avant la v10. Un bloc enregistré
 * avant la v10 n'a pas ce champ : relu, il prend ces valeurs, sans effet sur une séance simple.
 */
@Serializable
data class EngineParameters(
    val cycling: CyclingParameters = CyclingParameters.DEFAULT,
    val perceivedEffort: PerceivedEffortParameters = PerceivedEffortParameters(),
    val recovery: RecoveryParameters = RecoveryParameters(),
    val hydration: HydrationParameters = HydrationParameters(),
    val composition: CompositionParameters = CompositionParameters(),
    val schedule: ScheduleParameters = ScheduleParameters(),
    @Serializable(with = SportRulesMapSerializer::class)
    val sportRules: Map<Sport, SportRules> = emptyMap(),
    val multisport: MultisportParameters = MultisportParameters()
) {
    init {
        require(multisport.bikeNoCarbFirstMinutes + multisport.bikeNoCarbLastMinutes < schedule.maxDurationMinutes) {
            "bike no-carb windows longer than the max duration"
        }
        // Règles d'un sport cohérentes avec l'échéancier commun (tickets 111 et 084-c) : bornes du sport dans celles de
        // `schedule`, intervalle du sport (ou commun) dans les bornes effectives, fenêtres plus courtes que la durée max.
        sportRules.values.forEach { rules ->
            val minInterval = rules.minIntakeIntervalMinutes ?: schedule.minIntervalMinutes
            val maxInterval = rules.maxIntakeIntervalMinutes ?: schedule.maxIntervalMinutes
            require(minInterval >= schedule.minIntervalMinutes && maxInterval <= schedule.maxIntervalMinutes) {
                "sport interval range out of the schedule range"
            }
            require(minInterval <= maxInterval) { "invalid sport interval range" }
            val interval = rules.intakeIntervalMinutes ?: schedule.defaultIntervalMinutes
            require(interval in minInterval..maxInterval) { "sport intake interval out of the schedule range" }
            val first = rules.noCarbFirstMinutes ?: schedule.noCarbFirstMinutes
            val last = rules.noCarbLastMinutes ?: schedule.noCarbLastMinutes
            require(first + last < schedule.maxDurationMinutes) { "sport no-carb windows longer than the max duration" }
        }
    }

    /** Règles de [sport] : celles du bloc [sportRules], sinon les règles communes ([SportRules.COMMON]). */
    fun rulesFor(sport: Sport): SportRules = sportRules[sport] ?: SportRules.COMMON

    /**
     * Paramètres effectifs de l'échéancier pour [sport] (ADR 013 § 2) : [schedule] avec les surcharges du sport
     * (intervalle par défaut et ses bornes, fenêtres sans prise). Sans piste « boire en continu »
     * ([SportRules.continuousHydration] faux, ticket 084-c), les fenêtres valent aussi pour l'eau plate et le sel
     * ([ScheduleParameters.windowsApplyToAllIntakes]). Plafond par prise du sport (ticket 119) : seuils d'alerte
     * de l'échéancier = plafond × (1 + `composition.inRangeTolerance`) ([ScheduleParameters.largeIntakeCarbsGrams],
     * [ScheduleParameters.largeIntakeWaterMl]) : la proposition vise la cible à la tolérance des jauges près (produits
     * entiers), elle ne doit pas lever de fausse alerte. Pour les règles communes, un objet **égal** à [schedule].
     */
    fun scheduleFor(sport: Sport): ScheduleParameters {
        val rules = rulesFor(sport)
        return schedule.copy(
            defaultIntervalMinutes = rules.intakeIntervalMinutes ?: schedule.defaultIntervalMinutes,
            minIntervalMinutes = rules.minIntakeIntervalMinutes ?: schedule.minIntervalMinutes,
            maxIntervalMinutes = rules.maxIntakeIntervalMinutes ?: schedule.maxIntervalMinutes,
            noCarbFirstMinutes = rules.noCarbFirstMinutes ?: schedule.noCarbFirstMinutes,
            noCarbLastMinutes = rules.noCarbLastMinutes ?: schedule.noCarbLastMinutes,
            windowsApplyToAllIntakes = schedule.windowsApplyToAllIntakes || !rules.continuousHydration,
            largeIntakeCarbsGrams =
                rules.maxCarbsPerIntakeGrams?.let(::largeIntakeThreshold) ?: schedule.largeIntakeCarbsGrams,
            largeIntakeWaterMl = rules.maxWaterPerIntakeMl?.let(::largeIntakeThreshold) ?: schedule.largeIntakeWaterMl
        )
    }

    /**
     * Intervalle par défaut des prises d'une séance de [sport] (ticket 084-c ; décision PO du 08/12/2026, Q1) :
     * l'intervalle du sport ([SportRules.intakeIntervalMinutes]) **prime** sur la préférence du profil
     * ([profilePreferenceMinutes]) ; sans intervalle du sport, la préférence, sinon l'intervalle commun. Le sportif peut
     * ensuite le changer dans les bornes de [scheduleFor]. Premier lecteur dans l'appli : le plan d'eau libre (084-g).
     */
    fun intervalFor(sport: Sport, profilePreferenceMinutes: Double?): Double =
        rulesFor(sport).intakeIntervalMinutes ?: profilePreferenceMinutes ?: schedule.defaultIntervalMinutes

    /** Seuil d'alerte d'une prise pour un plafond par prise [cap] : cap + cap × tolérance (66 g pour 60 g, 330 mL pour 300 mL). */
    private fun largeIntakeThreshold(cap: Double): Double = cap + cap * composition.inRangeTolerance

    companion object {
        /** Paramètres par défaut de la version [ENGINE_VERSION], avec les règles de chaque sport. */
        val DEFAULT: EngineParameters =
            EngineParameters(sportRules = Sport.entries.associateWith(SportRules::defaultFor))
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
 * @property softCapGramsPerHour plafond doux **absolu** de la cible, en g/h, quelle que soit la durée. Défaut
 * 120 g/h : borne haute des apports étudiés et tolérés par des athlètes entraînés (Viribay et al., *Nutrients* 2020,
 * 12(5):1367 ; Podlogar & Wallis, *Sports Medicine* 2022, 52(Suppl 1):5-23 — revue des apports > 90 g/h) ; au-delà,
 * l'absorption intestinale devient limitante pour la plupart des pratiquants (Jeukendrup, *Sports Medicine* 2014,
 * 44(Suppl 1):S25-S33). Le plafond appliqué est min(ce plafond, plafond selon la durée) (ticket 097).
 * @property softCapByDurationHours plafond doux selon la durée (heures → g/h), intestin non entraîné (ticket 097).
 * Défaut [DEFAULT_SOFT_CAP_BY_DURATION] dans [DEFAULT] ; `null` (valeur du constructeur, donc d'un bloc enregistré
 * avant la version 7 du moteur qui ne le contient pas) : pas de plafond selon la durée, seul [softCapGramsPerHour]
 * s'applique — une séance enregistrée garde ainsi son plafond d'origine (PRO-3 CA2).
 * @property trainedGutSoftCapByDurationHours plafond doux selon la durée quand le profil indique un intestin
 * entraîné (`CyclingInput.trainedGut`). Défaut [DEFAULT_TRAINED_GUT_SOFT_CAP_BY_DURATION] dans [DEFAULT] ; `null` :
 * [softCapByDurationHours] s'applique aussi à l'intestin entraîné.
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
    val plannedWorkTolerance: Double = 0.05,
    val softCapByDurationHours: PiecewiseLinearTable? = null,
    val trainedGutSoftCapByDurationHours: PiecewiseLinearTable? = null
) {
    init {
        requireFractionTable(carbShareByIntensityFactor, "carbShareByIntensityFactor")
        requireFractionTable(replacementFactorByDurationHours, "replacementFactorByDurationHours")
        softCapByDurationHours?.let { requireCapTable(it, "softCapByDurationHours") }
        trainedGutSoftCapByDurationHours?.let { requireCapTable(it, "trainedGutSoftCapByDurationHours") }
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

    /**
     * Plafond doux appliqué à une sortie de [durationHours] heures (ticket 097) : min([softCapGramsPerHour], table
     * selon la durée), la table étant celle de l'intestin entraîné si [trainedGut] (à défaut, la table commune).
     * Sans table (paramètres enregistrés avant la version 7), [softCapGramsPerHour] seul. La table est bornée à ses
     * extrémités (pas d'avertissement : ce n'est pas une estimation, c'est une limite).
     */
    fun softCapAt(durationHours: Double, trainedGut: Boolean): Double {
        val table = if (trainedGut) {
            trainedGutSoftCapByDurationHours ?: softCapByDurationHours
        } else {
            softCapByDurationHours
        }
        return table?.let { minOf(softCapGramsPerHour, it.valueAt(durationHours)) } ?: softCapGramsPerHour
    }

    companion object {
        private fun requireFractionTable(table: PiecewiseLinearTable, name: String) {
            val ys = table.points.map { it.y }
            require(ys.all { it in 0.0..1.0 }) { "$name values must be in [0, 1]" }
            require(ys.zipWithNext().all { (a, b) -> b >= a }) { "$name values must be non-decreasing" }
        }

        /**
         * Table de plafond : valeurs > 0 et non décroissantes, ce qui garde la cible non décroissante avec la durée
         * (la cible brute l'est déjà).
         */
        private fun requireCapTable(table: PiecewiseLinearTable, name: String) {
            val ys = table.points.map { it.y }
            require(ys.all { it > 0.0 }) { "$name values must be > 0" }
            require(ys.zipWithNext().all { (a, b) -> b >= a }) { "$name values must be non-decreasing" }
        }

        /**
         * Plafond doux selon la durée, intestin non entraîné (heures → g/h ; ticket 097, décision du porteur P2 du
         * 02/12/2026).
         *
         * Paliers : jusqu'à 1 h 15 → 60 g/h ; 2 h → 80 g/h ; à partir de 2 h 30 → 90 g/h (interpolation linéaire
         * entre les paliers, bornée aux extrémités : 60 g/h en dessous de 1 h 15, 90 g/h au-delà de 2 h 30).
         *
         * Sources : ≈ 60 g/h, limite d'oxydation des glucides ingérés avec un seul transporteur (glucose), et
         * jusqu'à ≈ 90 g/h avec glucose + fructose sur les efforts de plus de 2 h 30 (Jeukendrup, *Sports Medicine*
         * 2014, 44(Suppl 1):S25-S33 ; Thomas, Erdman & Burke, ACSM/AND/DC, *Med Sci Sports Exerc* 2016,
         * 48:543-568) ; optimum ≈ 78 g/h observé sur 2 h d'effort suivies d'un contre-la-montre (Smith et al.,
         * *Med Sci Sports Exerc* 2013, 45:336-341). Au-delà, l'absorption intestinale ne suit pas la puissance chez
         * la plupart des pratiquants : risque de nausées et de troubles digestifs (Pfeiffer et al., *Med Sci Sports
         * Exerc* 2012, 44:344-351). Les paliers exacts sont un **choix du projet [INCERTAIN]**, à faire relire par un
         * diététicien ou un médecin du sport avant publication (Q12).
         */
        val DEFAULT_SOFT_CAP_BY_DURATION: PiecewiseLinearTable = PiecewiseLinearTable.of(
            1.25 to 60.0,
            2.0 to 80.0,
            2.5 to 90.0
        )

        /**
         * Plafond doux selon la durée, intestin entraîné (réglage du profil, ticket 097 ; courbe corrigée sur
         * décision du porteur du 02/12/2026, suite du 097) : 60 g/h jusqu'à 1 h 15, puis montée linéaire directe
         * jusqu'à 120 g/h à 2 h 30 (≈ 72 g/h à 1 h 30, 96 g/h à 2 h), 120 g/h au-delà. Toujours au moins égal à
         * [DEFAULT_SOFT_CAP_BY_DURATION] et non décroissant.
         *
         * Sources : l'entraînement de l'intestin (apports répétés pendant l'effort) augmente l'oxydation des glucides
         * ingérés et réduit les troubles digestifs (Cox et al., *J Appl Physiol* 2010, 109:126-134 ; Costa et al.,
         * *Appl Physiol Nutr Metab* 2017, 42:547-557 ; Jeukendrup, *Sports Medicine* 2014, 44(Suppl 1):S25-S33) ;
         * apports de 90 à 120 g/h tolérés par des athlètes entraînés à ces apports (Podlogar & Wallis, *Sports
         * Medicine* 2022, 52(Suppl 1):5-23 ; Viribay et al., *Nutrients* 2020, 12(5):1367). Les paliers
         * intermédiaires (montée linéaire entre 1 h 15 et 2 h 30) sont un **choix du projet [INCERTAIN]**, à faire
         * relire avant publication (Q12).
         */
        val DEFAULT_TRAINED_GUT_SOFT_CAP_BY_DURATION: PiecewiseLinearTable = PiecewiseLinearTable.of(
            1.25 to 60.0,
            2.5 to 120.0
        )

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
         * 0,85 sur 5 h : 108 g/h brut) ou haute FTP ils peuvent
         * les dépasser, ou rester en dessous pour un effort faible. Depuis le ticket 097, le plafond selon la durée
         * ([DEFAULT_SOFT_CAP_BY_DURATION] : 60 → 90 g/h) ramène ces cas dans les repères (108 → 90 g/h).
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

        /**
         * Paramètres vélo par défaut de la version [ENGINE_VERSION] (avec le plafond selon la durée). Déclaré après
         * les tables : l'objet compagnon s'initialise dans l'ordre.
         */
        val DEFAULT: CyclingParameters = CyclingParameters(
            softCapByDurationHours = DEFAULT_SOFT_CAP_BY_DURATION,
            trainedGutSoftCapByDurationHours = DEFAULT_TRAINED_GUT_SOFT_CAP_BY_DURATION
        )
    }
}

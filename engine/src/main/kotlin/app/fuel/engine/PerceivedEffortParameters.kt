package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Les 5 niveaux d'intensité nommés (CAL-2 CA1, architecture §6.2), du plus facile au plus dur. Ils correspondent
 * aux 5 zones classiques d'entraînement ; libellés traduits dans `:app` (ENF-6).
 */
enum class IntensityLevel { VERY_EASY, EASY, TEMPO, THRESHOLD, RACE }

/**
 * Paramètres de la méthode simplifiée sans capteur (CAL-2 : course, trail, vélo sans capteur ; architecture §6.2).
 *
 * **Statut : valeurs par défaut validées telles quelles par le porteur le 28/11/2026 (décision D1 course, point
 * 1 h 30–2 h conservé en l'état).** Méthode présentée comme
 * une **estimation** (R6, Q5) : aucune dépense n'est mesurée, la cible est lue dans une matrice durée × intensité
 * construite à partir des recommandations publiées.
 *
 * @property rpeByLevel conversion niveau nommé → indice commun (équivalent RPE, échelle CR10 modifiée de Foster
 * et al., *J Strength Cond Res* 2001, 15:109-115, dérivée de l'échelle CR10 de Borg, *Med Sci Sports Exerc* 1982,
 * 14:377-381). Défaut : Très facile 2, Facile 3, Tempo 5, Seuil 7, Course 8 — ancrage sur les repères verbaux de
 * l'échelle (2 « facile », 3 « modéré », 5 « dur », 7 « très dur ») ; « Course » = allure de compétition
 * d'endurance (≥ 1 h), soutenable donc sous 9–10. Correspondance = **choix du projet**.
 * @property carbsByDurationAndIntensity matrice durée (h) × indice d'intensité → g/h. Défaut : [DEFAULT_MATRIX].
 * @property softCapGramsPerHour plafond doux de la cible. Défaut 90 g/h : borne haute des recommandations
 * générales pour les efforts > 2,5 h avec glucides multi-transporteurs (Jeukendrup, *Sports Med* 2014,
 * 44(Suppl 1):S25-S33). Rester sous les 120 g/h du vélo avec puissance est un **choix de prudence du projet** :
 * Pfeiffer et al. (*Med Sci Sports Exerc* 2012, 44:344-351), étude de terrain multi-épreuves (marathon, Ironman,
 * course cycliste), observent que les apports élevés vont de pair avec plus de troubles digestifs (en Ironman),
 * sans établir de seuil propre à la course à pied. La matrice par défaut ne dépasse pas 90 g/h : le plafond ne
 * joue qu'avec une matrice personnalisée.
 * @property maxDurationMinutes durée maximale acceptée (saisie ou estimée). Défaut 48 h : ultra-trails compris
 * (borne de plausibilité du projet ; la matrice est bornée à 6 h, avec avertissement au-delà).
 * @property elevationGainMetersPerEffortKm mètres de D+ équivalant à 1 km à plat. Défaut 100 m : « kilomètre-effort »
 * de l'ITRA (km-effort = km + D+ / 100), dérivé de la règle de Naismith ; Scarf (*J Sports Sci* 2007, 25:719-726)
 * trouve une équivalence de 1:8 à 1:10 (soit 80–100 m de D+ par km) sur des records de course en montagne.
 * @property defaultEffortSpeedKmPerHour vitesse en km-effort/h quand elle n'est pas saisie. Défaut 8 km-effort/h :
 * **hypothèse du projet** pour un traileur amateur (ex. 22 km et 2 000 m D+ = 42 km-effort ⇒ 5 h 15) ; à
 * personnaliser (PRO-3) — signalée par [AssumptionCode.DEFAULT_EFFORT_SPEED].
 * @property minEffortSpeedKmPerHour vitesse minimale acceptée. Défaut 1 km-effort/h (garde-fou de saisie).
 * @property maxEffortSpeedKmPerHour vitesse maximale acceptée. Défaut 25 km-effort/h (au-delà des meilleurs
 * coureurs sur route : erreur de saisie probable).
 * @property maxCourseDistanceKm distance maximale acceptée. Défaut 500 km (garde-fou).
 * @property maxElevationGainMeters D+ maximal accepté. Défaut 30 000 m (garde-fou).
 */
@Serializable
data class PerceivedEffortParameters(
    val rpeByLevel: Map<IntensityLevel, Double> = DEFAULT_RPE_BY_LEVEL,
    val carbsByDurationAndIntensity: IntensityDurationMatrix = DEFAULT_MATRIX,
    val softCapGramsPerHour: Double = 90.0,
    val maxDurationMinutes: Double = 48.0 * 60.0,
    val elevationGainMetersPerEffortKm: Double = 100.0,
    val defaultEffortSpeedKmPerHour: Double = 8.0,
    val minEffortSpeedKmPerHour: Double = 1.0,
    val maxEffortSpeedKmPerHour: Double = 25.0,
    val maxCourseDistanceKm: Double = 500.0,
    val maxElevationGainMeters: Double = 30_000.0
) {
    init {
        require(rpeByLevel.keys == IntensityLevel.entries.toSet()) { "rpeByLevel must cover every level" }
        val rpes = IntensityLevel.entries.map { rpeByLevel.getValue(it) }
        require(rpes.all { it in MIN_RPE.toDouble()..MAX_RPE.toDouble() }) { "level RPE must be in [1, 10]" }
        require(rpes.zipWithNext().all { (a, b) -> b > a }) { "level RPE must be strictly increasing" }
        // Toutes les bornes doivent être finies (BUG-002) : une borne infinie désactiverait un garde-fou.
        require(isPositiveFinite(softCapGramsPerHour)) { "softCapGramsPerHour must be finite and > 0" }
        require(isPositiveFinite(maxDurationMinutes)) { "maxDurationMinutes must be finite and > 0" }
        require(isPositiveFinite(elevationGainMetersPerEffortKm)) {
            "elevationGainMetersPerEffortKm must be finite and > 0"
        }
        require(
            isPositiveFinite(minEffortSpeedKmPerHour) &&
                isPositiveFinite(maxEffortSpeedKmPerHour) &&
                maxEffortSpeedKmPerHour > minEffortSpeedKmPerHour
        ) {
            "invalid effort speed range"
        }
        require(defaultEffortSpeedKmPerHour in minEffortSpeedKmPerHour..maxEffortSpeedKmPerHour) {
            "defaultEffortSpeedKmPerHour must be within the accepted range"
        }
        require(isPositiveFinite(maxCourseDistanceKm)) { "maxCourseDistanceKm must be finite and > 0" }
        require(isPositiveFinite(maxElevationGainMeters)) { "maxElevationGainMeters must be finite and > 0" }
    }

    companion object {
        /** Bornes de l'échelle RPE saisie (CR10 : 1 à 10 ; 0 = repos, non pertinent pour une séance). */
        const val MIN_RPE: Int = 1
        const val MAX_RPE: Int = 10

        /** Voir [rpeByLevel]. */
        val DEFAULT_RPE_BY_LEVEL: Map<IntensityLevel, Double> = mapOf(
            IntensityLevel.VERY_EASY to 2.0,
            IntensityLevel.EASY to 3.0,
            IntensityLevel.TEMPO to 5.0,
            IntensityLevel.THRESHOLD to 7.0,
            IntensityLevel.RACE to 8.0
        )

        private val DEFAULT_DURATIONS = listOf(0.0, 0.5, 0.75, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0)

        private fun row(intensity: Double, vararg gramsPerHour: Double) = MatrixRow(
            intensity,
            PiecewiseLinearTable(DEFAULT_DURATIONS.zip(gramsPerHour.toList()) { x, y -> Breakpoint(x, y) })
        )

        /**
         * Matrice par défaut durée × intensité → g/h (une ligne par niveau nommé ; indices 2, 3, 5, 7, 8).
         *
         * | Indice \ durée (h) | 0 | 0,5 | 0,75 | 1 | 1,5 | 2 | 2,5 | 3 | 4 | 5 | 6 |
         * |---|---|---|---|---|---|---|---|---|---|---|---|
         * | 2 Très facile | 0 | 0 | 0 | 5 | 15 | 20 | 25 | 30 | 35 | 40 | 45 |
         * | 3 Facile | 0 | 0 | 5 | 15 | 25 | 35 | 40 | 45 | 50 | 55 | 60 |
         * | 5 Tempo | 0 | 0 | 10 | 20 | 35 | 45 | 50 | 55 | 65 | 70 | 75 |
         * | 7 Seuil | 0 | 0 | 15 | 30 | 40 | 50 | 60 | 70 | 75 | 80 | 85 |
         * | 8 Course | 0 | 0 | 20 | 30 | 45 | 60 | 70 | 80 | 85 | 90 | 90 |
         *
         * Construction (calibration du projet, validée telle quelle par le porteur le 28/11/2026 — D1 course) :
         * - **forme par durée** issue des recommandations publiées : rien sous ≈ 30–45 min, petites quantités vers
         *   1 h, jusqu'à ≈ 30 g/h pour 1–2 h, ≈ 60 g/h pour 2–3 h et jusqu'à ≈ 90 g/h au-delà de 2,5 h avec glucides
         *   multi-transporteurs (Jeukendrup, *Sports Med* 2014, 44(Suppl 1):S25-S33) ; 30–60 g/h pour 1–2,5 h et
         *   jusqu'à 90 g/h au-delà de 2,5–3 h (Thomas, Erdman & Burke, ACSM/AND/DC, *Med Sci Sports Exerc* 2016,
         *   48:543-568 ; fourchettes relues via des sources secondaires, [INCERTAIN] — voir `engine/SOURCES.md`) ;
         * - **modulation par l'intensité** : ces recommandations visent la compétition et l'effort soutenu ; elles
         *   peuvent être abaissées à faible intensité absolue (Jeukendrup 2014), où la part des lipides dans la
         *   dépense est plus forte (Romijn et al., *Am J Physiol* 1993, 265:E380-E391 ; van Loon et al.,
         *   *J Physiol* 2001, 536:295-304). D'où des lignes « Très facile » et « Facile » sous la fourchette, et
         *   la ligne « Course » qui atteint 90 g/h à partir de 5 h.
         * - **Écart de sources (validé par le porteur)** : entre 1,5 et 2 h, les lignes Tempo, Seuil et Course
         *   (35–60 g/h) **dépassent le repère de Jeukendrup 2014** (≤ ≈ 30 g/h pour 1–2 h) ; elles ne s'appuient
         *   que sur la fourchette ACSM 2016 (30–60 g/h pour 1–2,5 h), relue via des sources secondaires
         *   [INCERTAIN]. Validé tel quel par le porteur le 28/11/2026 (point 1 h 30–2 h conservé en l'état,
         *   confirmé le 03/12/2026, ticket 098).
         * - Une cible nulle (séances courtes, ≤ 30 min ou très faciles) est signalée par
         *   [WarningCode.SHORT_SESSION_NO_INTAKE].
         * - Au-delà de 6 h, valeur bornée (avertissement) ; sous l'indice 2 ou au-dessus de 8, ligne bornée
         *   (avertissement) — un RPE 9–10 n'est pas soutenable au-delà de quelques dizaines de minutes.
         */
        val DEFAULT_MATRIX: IntensityDurationMatrix = IntensityDurationMatrix(
            listOf(
                row(2.0, 0.0, 0.0, 0.0, 5.0, 15.0, 20.0, 25.0, 30.0, 35.0, 40.0, 45.0),
                row(3.0, 0.0, 0.0, 5.0, 15.0, 25.0, 35.0, 40.0, 45.0, 50.0, 55.0, 60.0),
                row(5.0, 0.0, 0.0, 10.0, 20.0, 35.0, 45.0, 50.0, 55.0, 65.0, 70.0, 75.0),
                row(7.0, 0.0, 0.0, 15.0, 30.0, 40.0, 50.0, 60.0, 70.0, 75.0, 80.0, 85.0),
                row(8.0, 0.0, 0.0, 20.0, 30.0, 45.0, 60.0, 70.0, 80.0, 85.0, 90.0, 90.0)
            )
        )
    }
}

/**
 * Paramètres du conseil de récupération (CAL-3, architecture §6.3).
 *
 * **Statut : à valider par le porteur.** Défaut : 24–30 g de glucides dans les 15 min suivant l'effort (base
 * fonctionnelle de Bike Fuel, citée par CAL-3 CA1 ; texte affiché original, dans `:app`). Repère de comparaison :
 * quand une récupération rapide est nécessaire (nouvelle séance dans moins de 4–8 h), les recommandations sont
 * plus élevées et rapportées au poids — 0,6–1,0 g/kg dans les 30 premières minutes puis ≈ 1,2 g/kg/h pendant
 * 4–6 h (Kerksick et al., ISSN, *J Int Soc Sports Nutr* 2017, 14:33) ; ≈ 1,0–1,2 g/kg/h les 4 premières heures
 * (Thomas, Erdman & Burke 2016). Sinon, le moment de la prise importe peu si l'apport quotidien est suffisant
 * (Kerksick 2017). Le défaut est donc une **première collation**, pas un plan de recharge complet.
 *
 * @property minCarbGrams borne basse de la collation (g). Défaut 24 g.
 * @property maxCarbGrams borne haute de la collation (g). Défaut 30 g.
 * @property withinMinutes délai après l'effort (min). Défaut 15 min.
 */
@Serializable
data class RecoveryParameters(
    val minCarbGrams: Double = 24.0,
    val maxCarbGrams: Double = 30.0,
    val withinMinutes: Double = 15.0
) {
    init {
        require(minCarbGrams > 0.0 && maxCarbGrams >= minCarbGrams && maxCarbGrams.isFinite()) {
            "invalid recovery carb range"
        }
        require(withinMinutes > 0.0 && withinMinutes.isFinite()) { "withinMinutes must be > 0" }
    }
}

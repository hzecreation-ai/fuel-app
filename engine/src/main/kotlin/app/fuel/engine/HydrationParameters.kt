package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Profil de transpiration (volume de sueur), du plus faible au plus fort ; libellés traduits dans `:app`.
 * Seule énumération du projet (ticket 086) : `:data` la stocke telle quelle (profil, séances, export 017),
 * par le nom de l'entrée ; renommer une entrée casserait les données enregistrées.
 */
enum class SweatProfile { LIGHT, MEDIUM, HEAVY }

/** Salinité de la sueur (concentration en sodium) ; « traces blanches » sur les vêtements ⇒ HIGH. */
enum class SweatSaltiness { LOW, AVERAGE, HIGH }

/**
 * Paramètres de l'estimation eau et sodium (HYD-1, architecture §6.4, ticket 005).
 *
 * **Statut : valeurs par défaut validées par le porteur (décision D1 hydratation/sodium, 28/11/2026).** Méthode
 * présentée comme une **estimation** : la sudation varie fortement d'une personne à l'autre (Baker, *Sports Med*
 * 2017, 47(Suppl 1):111-128) ; seule une pesée avant/après effort la mesure vraiment (ACSM, Sawka et al.,
 * *Med Sci Sports Exerc* 2007, 39:377-390).
 *
 * Principe : perte sudorale = base(profil) × f(température) × f(humidité) × f(intensité) × f(poids) ; l'eau
 * conseillée vise à ne pas dépasser un déficit de 2 % du poids (objectif ACSM 2007), **sans jamais dépasser une
 * fraction de la perte estimée** (l'excès d'eau est la cause principale de l'hyponatrémie d'effort, consensus
 * Hew-Butler et al., *Clin J Sport Med* 2015, 25:303-320) ; sodium = eau conseillée × concentration sudorale.
 *
 * @property baseSweatRateMlPerHourByProfile perte sudorale aux conditions de référence (20 °C, 50 %, indice 5,
 * 70 kg). Défaut LIGHT 500, MEDIUM 800, HEAVY 1 200 mL/h : encadre les moyennes mesurées chez des athlètes
 * (sports d'endurance ≈ 1,28 ± 0,57 L/h, Barnes et al., *J Sports Sci* 2019, 37:2356-2366, mesures
 * souvent au chaud). Paliers = **calibration du projet**.
 * @property sodiumMgPerLiterBySaltiness concentration sodée de la sueur. Défaut LOW 500, AVERAGE 850, HIGH
 * 1 300 mg/L : sueur « corps entier » ≈ 35,9 ± 10,4 mmol/L (18–71), soit ≈ 825 ± 240 mg/L (1 mmol Na = 23 mg),
 * Baker et al., *J Sports Sci* 2016 (34:358-368) ; LOW/HIGH ≈ moyenne ∓ 1,4 écart-type (choix du projet).
 * @property temperatureSweatFactor facteur f(°C), 1,0 à 20 °C. La sudation suit surtout la charge thermique
 * (température interne et cutanée, Baker 2017). Paliers = **calibration du projet** [INCERTAIN quant à la pente
 * exacte] : 0 °C 0,60 ; 10 °C 0,75 ; 20 °C 1,00 ; 25 °C 1,15 ; 30 °C 1,30 ; 35 °C 1,45 ; 40 °C 1,60.
 * @property humiditySweatFactor facteur f(humidité %), 1,0 à 50 %. Une humidité élevée gêne l'évaporation : plus de
 * sueur ruisselle sans refroidir. Paliers = **calibration du projet** : 0 % 0,90 ; 50 % 1,00 ; 100 % 1,15.
 * @property intensitySweatFactor facteur f(indice d'intensité, équivalent RPE), 1,0 à l'indice 5 (Tempo) :
 * la production de chaleur, donc la sudation, croît avec l'intensité (Baker 2017). Paliers = calibration.
 * @property rpeByLevel conversion niveau nommé → indice (défaut : celle de la méthode sans capteur, ticket 004).
 * @property intensityIndexByIntensityFactor conversion IF (vélo avec puissance) → indice : 0,50 → 2 ; 0,70 → 3 ;
 * 0,80 → 5 ; 0,90 → 7 ; 1,00 → 8 ; 1,20 → 10 (zones de puissance usuelles ; **choix du projet**).
 * @property maxIntensityFactor IF maximal accepté (1,5, comme le vélo).
 * @property referenceBodyMassKg poids utilisé sans poids saisi (facteur 1,0). Défaut 70 kg.
 * @property minBodyMassFactor / [maxBodyMassFactor] bornes du facteur poids / référence. Défaut
 * [minBodyMassKg] / [referenceBodyMassKg] (≈ 0,43) – 1,35 : la sudation suit la production de chaleur, liée à la
 * masse surtout en course (choix du projet). **La borne basse ne doit jamais relever le facteur** d'une personne
 * légère (sens dangereux : plus d'eau conseillée que sa perte réelle) — vérifié à la construction
 * (`minBodyMassFactor ≤ minBodyMassKg / referenceBodyMassKg`) ; seule la borne haute peut agir (revue 005, I2).
 * @property minBodyMassKg / [maxBodyMassKg] poids acceptés (garde-fou). Défaut 30–200 kg.
 * @property allowedBodyMassLossFraction déficit hydrique toléré sur la séance. Défaut 0,02 (2 % du poids, ACSM 2007).
 * @property maxReplacementFractionOfSweat part maximale de la perte estimée que l'eau conseillée peut couvrir.
 * Défaut 0,8 : marge de sécurité du projet, la perte étant estimée (± 50 % entre individus) — boire plus que
 * ce qu'on perd expose à l'hyponatrémie (Hew-Butler 2015).
 * @property minWaterMlPerHour / [maxWaterMlPerHour] garde-fous d'eau (HYD-1 CA2). Défaut 300–1 200 mL/h
 * (hypothèse des besoins ; le plafond prime : le plancher cède devant la perte sudorale).
 * @property minSodiumMgPerHour / [maxSodiumMgPerHour] garde-fous de sodium (HYD-1 CA2). Défaut 200–1 500 mg/h.
 * Le plancher effectif est min(200, eau (L/h) × concentration sudorale maximale des paramètres) : relever le
 * sodium ne doit jamais donner une concentration plus forte que la sueur la plus salée (revue 005, M4).
 * @property maxSweatRateMlPerHour plafond de la perte sudorale estimée. Défaut 3 000 mL/h : au-delà des débits
 * rapportés chez la plupart des athlètes ; **choix du projet** [INCERTAIN] (revue 005, M5).
 * @property minDurationMinutes durée minimale acceptée. Défaut 1 min (BUG-003 : une durée infime donnait 0 h).
 * @property heatStressHumidTemperatureCelsius / [heatStressHumidityPercent] avertissement chaleur aussi dès
 * 27 °C si l'humidité atteint 70 % (chaleur humide ; choix du projet, à valider, revue 005, M6).
 * @property defaultTemperatureCelsius / [defaultRelativeHumidityPercent] sans météo ni saisie. Défaut 20 °C, 50 %.
 * @property minTemperatureCelsius / [maxTemperatureCelsius] températures acceptées. Défaut −20 à 50 °C.
 * @property heatStressTemperatureCelsius seuil de l'avertissement chaleur. Défaut 30 °C (choix du projet).
 * @property maxDurationMinutes durée maximale. Défaut 48 h.
 * @property defaultSweatProfile / [defaultSweatSaltiness] défauts du profil. MEDIUM, AVERAGE.
 * @property planHighWaterMlPerHour seuil « beaucoup d'eau » du contrôle de plan. Défaut 600 mL/h.
 * @property planLowSodiumMgPerLiter seuil « peu de sodium » du contrôle de plan. Défaut 300 mg/L (sous les
 * boissons de l'effort usuelles ; choix du projet).
 * @property planLowSodiumMinDurationHours durée à partir de laquelle « beaucoup d'eau, peu de sodium » est signalé.
 * Défaut 2 h (choix du projet ; l'hyponatrémie d'effort concerne surtout les efforts longs).
 * @property waterSweat table de sudation dans l'eau (natation, ticket 084-b), lue **seulement** pour un sport dont la
 * source de sudation est `SweatSource.WATER` ; elle remplace alors base × facteurs (aucun facteur de l'air, du profil,
 * de l'intensité ni du poids). Ajoutée sans changer de version du moteur (précédent du 111) : un bloc `hydration`
 * enregistré avant le 084-b se relit avec la table par défaut, jamais lue pour un sport `AIR`.
 */
@Serializable
data class HydrationParameters(
    val baseSweatRateMlPerHourByProfile: Map<SweatProfile, Double> = DEFAULT_BASE_SWEAT_RATE,
    val sodiumMgPerLiterBySaltiness: Map<SweatSaltiness, Double> = DEFAULT_SWEAT_SODIUM,
    val temperatureSweatFactor: PiecewiseLinearTable = DEFAULT_TEMPERATURE_FACTOR,
    val humiditySweatFactor: PiecewiseLinearTable = DEFAULT_HUMIDITY_FACTOR,
    val intensitySweatFactor: PiecewiseLinearTable = DEFAULT_INTENSITY_FACTOR,
    val rpeByLevel: Map<IntensityLevel, Double> = PerceivedEffortParameters.DEFAULT_RPE_BY_LEVEL,
    val intensityIndexByIntensityFactor: PiecewiseLinearTable = DEFAULT_INDEX_BY_IF,
    val maxIntensityFactor: Double = 1.5,
    val referenceBodyMassKg: Double = 70.0,
    val minBodyMassFactor: Double = 30.0 / 70.0,
    val maxBodyMassFactor: Double = 1.35,
    val minBodyMassKg: Double = 30.0,
    val maxBodyMassKg: Double = 200.0,
    val allowedBodyMassLossFraction: Double = 0.02,
    val maxReplacementFractionOfSweat: Double = 0.8,
    val minWaterMlPerHour: Double = 300.0,
    val maxWaterMlPerHour: Double = 1_200.0,
    val minSodiumMgPerHour: Double = 200.0,
    val maxSodiumMgPerHour: Double = 1_500.0,
    val defaultTemperatureCelsius: Double = 20.0,
    val defaultRelativeHumidityPercent: Double = 50.0,
    val minTemperatureCelsius: Double = -20.0,
    val maxTemperatureCelsius: Double = 50.0,
    val heatStressTemperatureCelsius: Double = 30.0,
    val maxDurationMinutes: Double = 48.0 * 60.0,
    val defaultSweatProfile: SweatProfile = SweatProfile.MEDIUM,
    val defaultSweatSaltiness: SweatSaltiness = SweatSaltiness.AVERAGE,
    val planHighWaterMlPerHour: Double = 600.0,
    val planLowSodiumMgPerLiter: Double = 300.0,
    val planLowSodiumMinDurationHours: Double = 2.0,
    val maxSweatRateMlPerHour: Double = 3_000.0,
    val minDurationMinutes: Double = 1.0,
    val heatStressHumidTemperatureCelsius: Double = 27.0,
    val heatStressHumidityPercent: Double = 70.0,
    val waterSweat: WaterSweatParameters = WaterSweatParameters()
) {
    init {
        requireIncreasingMap(baseSweatRateMlPerHourByProfile, SweatProfile.entries, "baseSweatRateMlPerHourByProfile")
        requireIncreasingMap(sodiumMgPerLiterBySaltiness, SweatSaltiness.entries, "sodiumMgPerLiterBySaltiness")
        requireIncreasingMap(rpeByLevel, IntensityLevel.entries, "rpeByLevel")
        require(rpeByLevel.values.all { it in 1.0..10.0 }) { "rpeByLevel values must be in [1, 10]" }
        requirePositiveNonDecreasing(temperatureSweatFactor, "temperatureSweatFactor")
        requirePositiveNonDecreasing(humiditySweatFactor, "humiditySweatFactor")
        requirePositiveNonDecreasing(intensitySweatFactor, "intensitySweatFactor")
        requirePositiveNonDecreasing(intensityIndexByIntensityFactor, "intensityIndexByIntensityFactor")
        val positives = listOf(
            maxIntensityFactor,
            referenceBodyMassKg,
            minBodyMassFactor,
            maxBodyMassFactor,
            minBodyMassKg,
            maxBodyMassKg,
            allowedBodyMassLossFraction,
            maxReplacementFractionOfSweat,
            minWaterMlPerHour,
            maxWaterMlPerHour,
            minSodiumMgPerHour,
            maxSodiumMgPerHour,
            maxDurationMinutes,
            planHighWaterMlPerHour,
            planLowSodiumMgPerLiter,
            planLowSodiumMinDurationHours,
            maxSweatRateMlPerHour,
            minDurationMinutes
        )
        require(positives.all(::isPositiveFinite)) { "hydration parameters must be finite and > 0" }
        val finites = listOf(
            defaultTemperatureCelsius,
            defaultRelativeHumidityPercent,
            minTemperatureCelsius,
            maxTemperatureCelsius,
            heatStressTemperatureCelsius,
            heatStressHumidTemperatureCelsius,
            heatStressHumidityPercent
        )
        require(finites.all { it.isFinite() }) { "temperatures and humidity must be finite" }
        require(minBodyMassFactor <= 1.0 && maxBodyMassFactor >= 1.0) { "body mass factor bounds must include 1" }
        require(minBodyMassFactor <= minBodyMassKg / referenceBodyMassKg) {
            "minBodyMassFactor must never raise the factor of an accepted light body mass"
        }
        require(minDurationMinutes < maxDurationMinutes) { "invalid duration range" }
        require(heatStressHumidityPercent in 0.0..100.0) { "heatStressHumidityPercent must be in [0, 100]" }
        require(referenceBodyMassKg in minBodyMassKg..maxBodyMassKg && maxBodyMassKg > minBodyMassKg) {
            "invalid body mass range"
        }
        require(allowedBodyMassLossFraction < 1.0) { "allowedBodyMassLossFraction must be < 1" }
        require(maxReplacementFractionOfSweat <= 1.0) { "water must never exceed the estimated sweat loss" }
        require(maxWaterMlPerHour > minWaterMlPerHour) { "invalid water range" }
        require(maxSodiumMgPerHour > minSodiumMgPerHour) { "invalid sodium range" }
        require(maxTemperatureCelsius > minTemperatureCelsius) { "invalid temperature range" }
        require(defaultTemperatureCelsius in minTemperatureCelsius..maxTemperatureCelsius) {
            "default temperature out of range"
        }
        require(defaultRelativeHumidityPercent in 0.0..100.0) { "default humidity out of range" }
    }

    companion object {
        private fun <K> requireIncreasingMap(map: Map<K, Double>, keys: List<K>, name: String) {
            require(map.keys == keys.toSet()) { "$name must cover every key" }
            val values = keys.map { map.getValue(it) }
            require(values.all(::isPositiveFinite)) { "$name values must be finite and > 0" }
            require(values.zipWithNext().all { (a, b) -> b > a }) { "$name values must be strictly increasing" }
        }

        private fun requirePositiveNonDecreasing(table: PiecewiseLinearTable, name: String) {
            val ys = table.points.map { it.y }
            require(ys.all { it > 0.0 }) { "$name values must be > 0" }
            require(ys.zipWithNext().all { (a, b) -> b >= a }) { "$name values must be non-decreasing" }
        }

        /** Voir [baseSweatRateMlPerHourByProfile]. */
        val DEFAULT_BASE_SWEAT_RATE: Map<SweatProfile, Double> = mapOf(
            SweatProfile.LIGHT to 500.0,
            SweatProfile.MEDIUM to 800.0,
            SweatProfile.HEAVY to 1_200.0
        )

        /** Voir [sodiumMgPerLiterBySaltiness]. */
        val DEFAULT_SWEAT_SODIUM: Map<SweatSaltiness, Double> = mapOf(
            SweatSaltiness.LOW to 500.0,
            SweatSaltiness.AVERAGE to 850.0,
            SweatSaltiness.HIGH to 1_300.0
        )

        /** Voir [temperatureSweatFactor]. */
        val DEFAULT_TEMPERATURE_FACTOR: PiecewiseLinearTable = PiecewiseLinearTable.of(
            0.0 to 0.60,
            10.0 to 0.75,
            20.0 to 1.00,
            25.0 to 1.15,
            30.0 to 1.30,
            35.0 to 1.45,
            40.0 to 1.60
        )

        /** Voir [humiditySweatFactor]. */
        val DEFAULT_HUMIDITY_FACTOR: PiecewiseLinearTable = PiecewiseLinearTable.of(
            0.0 to 0.90,
            50.0 to 1.00,
            100.0 to 1.15
        )

        /** Voir [intensitySweatFactor] : indice 1 → 0,50 ; 2 → 0,60 ; 3 → 0,75 ; 5 → 1,00 ; 7 → 1,20 ; 8 → 1,30 ; 10 → 1,45. */
        val DEFAULT_INTENSITY_FACTOR: PiecewiseLinearTable = PiecewiseLinearTable.of(
            1.0 to 0.50,
            2.0 to 0.60,
            3.0 to 0.75,
            5.0 to 1.00,
            7.0 to 1.20,
            8.0 to 1.30,
            10.0 to 1.45
        )

        /** Voir [intensityIndexByIntensityFactor]. */
        val DEFAULT_INDEX_BY_IF: PiecewiseLinearTable = PiecewiseLinearTable.of(
            0.50 to 2.0,
            0.70 to 3.0,
            0.80 to 5.0,
            0.90 to 7.0,
            1.00 to 8.0,
            1.20 to 10.0
        )
    }
}

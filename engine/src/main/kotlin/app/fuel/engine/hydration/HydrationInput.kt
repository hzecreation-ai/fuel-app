package app.fuel.engine.hydration

import app.fuel.engine.IntensityLevel
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.SweatSource

/** Intensité de la séance pour l'hydratation : RPE, niveau nommé (CAL-2) ou IF (vélo avec puissance, CAL-1). */
sealed interface HydrationIntensity {
    /** RPE 1–10 ; l'indice vaut ce RPE. */
    data class Rpe(val value: Int) : HydrationIntensity

    /** Niveau nommé ; indice lu dans `HydrationParameters.rpeByLevel`. */
    data class Level(val level: IntensityLevel) : HydrationIntensity

    /** IF du vélo avec puissance ; indice lu dans `HydrationParameters.intensityIndexByIntensityFactor`. */
    data class IntensityFactor(val intensityFactor: Double) : HydrationIntensity
}

/**
 * Entrée de l'estimation eau et sodium (HYD-1).
 *
 * @property durationMinutes durée prévue (min, > 0).
 * @property intensity intensité de la séance.
 * @property temperatureCelsius température prévue (météo Open-Meteo `temperature_2m`, ADR 005, ou saisie) ;
 * `null` ⇒ valeur par défaut, signalée.
 * @property relativeHumidityPercent humidité relative (météo `relative_humidity_2m` ou saisie) ; `null` ⇒ défaut.
 * @property sweatProfile profil de transpiration (PRO) ; `null` ⇒ défaut, signalé.
 * @property sweatSaltiness salinité de la sueur ; `null` ⇒ défaut, signalé.
 * @property bodyMassKg poids facultatif ; `null` ⇒ poids de référence (facteur neutre), signalé.
 * @property peakTemperatureCelsius / [peakRelativeHumidityPercent] heure la plus chaude de la séance (météo sur la
 * fenêtre départ → fin, BUG-033) : l'avertissement chaleur est aussi évalué sur ces valeurs ; la sudation reste
 * calculée sur [temperatureCelsius] / [relativeHumidityPercent] (moyennes). `null` ⇒ ignoré.
 * @property sportMaxWaterMlPerHour plafond d'eau propre au sport (`SportRules`, ticket 111), en plus des garde-fous
 * (plafond absolu, part de la perte) ; `null` = aucun.
 * @property sweatSource source de la perte sudorale (`SportRules.sweatSource`, ticket 084-b). [SweatSource.WATER] : table
 * de l'eau ([waterTemperatureCelsius], [wetsuit]) ; la température et l'humidité de l'air (moyennes et pic), le profil de
 * sudation, l'intensité et le poids ne servent alors pas à la perte sudorale (le poids sert encore au déficit toléré).
 * @property waterTemperatureCelsius température de l'eau saisie ; `null` ⇒ ligne par défaut, signalée. Contrôlée (bornes
 * de `WaterSweatParameters`) dès qu'elle est fournie.
 * @property wetsuit combinaison portée.
 * @property intakeWaterCap plafond d'eau par arrêt (ticket 119, moteur v9 ; `SportRules.maxWaterPerIntakeMl`) et nombre
 * d'arrêts de la séance, fournis par `SessionEngine` seulement si les prises pendant sont permises ; `null` = aucun.
 * @property allowedFluidDeficitMl déficit hydrique toléré sur la séance (mL, étape `ALLOWED_FLUID_DEFICIT`), fourni
 * seulement pour le vélo et la course d'un triathlon (ticket 124, moteur v12 : leur part de la marge de 2 % partagée sur
 * tout le triathlon) ; `null` = celui de la séance simple, `allowedBodyMassLossFraction` × poids.
 */
data class HydrationInput(
    val durationMinutes: Double,
    val intensity: HydrationIntensity,
    val temperatureCelsius: Double? = null,
    val relativeHumidityPercent: Double? = null,
    val sweatProfile: SweatProfile? = null,
    val sweatSaltiness: SweatSaltiness? = null,
    val bodyMassKg: Double? = null,
    val peakTemperatureCelsius: Double? = null,
    val peakRelativeHumidityPercent: Double? = null,
    val sportMaxWaterMlPerHour: Double? = null,
    val sweatSource: SweatSource = SweatSource.AIR,
    val waterTemperatureCelsius: Double? = null,
    val wetsuit: Boolean = false,
    val intakeWaterCap: IntakeWaterCap? = null,
    val allowedFluidDeficitMl: Double? = null
)

/**
 * Plafond d'eau dû aux arrêts (ticket 119) : au plus [maxPerIntakeMl] à chacun des [stops] arrêts de la fenêtre des
 * prises (à l'intervalle du sport). Eau conseillée ≤ [maxPerIntakeMl] × [stops] ÷ durée ; 0 arrêt ⇒ 0.
 */
data class IntakeWaterCap(val stops: Int, val maxPerIntakeMl: Double) {
    init {
        require(stops >= 0) { "stops must be >= 0" }
        require(maxPerIntakeMl.isFinite() && maxPerIntakeMl > 0.0) { "maxPerIntakeMl must be finite and > 0" }
    }
}

package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Un palier de la table de sudation dans l'eau (ticket 084-b) : la perte sudorale [sweatRateMlPerHour] s'applique
 * jusqu'à [upToCelsius] (inclus si [upToInclusive], exclu sinon), à partir de la borne du palier précédent.
 * [upToCelsius] `null` : dernier palier, sans borne haute.
 */
@Serializable
data class WaterSweatBand(
    val sweatRateMlPerHour: Double,
    val upToCelsius: Double? = null,
    val upToInclusive: Boolean = true
) {
    /** Vrai si [temperatureCelsius] est sous la borne haute du palier (ou l'atteint, si elle est incluse). */
    fun covers(temperatureCelsius: Double): Boolean = upToCelsius == null ||
        temperatureCelsius < upToCelsius ||
        (upToInclusive && temperatureCelsius == upToCelsius)
}

/**
 * Sudation dans l'eau (natation, ticket 084-b, décisions D3 de l'architecte et Q6 / Q12 du PO du 08/12/2026), lue
 * **seulement** pour un sport dont la source de sudation est `SweatSource.WATER`. La perte sudorale dépend
 * **uniquement** de la température de l'eau et de la combinaison : ni l'air (température, humidité), ni le profil de
 * sudation, ni l'intensité, ni le poids (Q6 : aucune mesure publiée dans l'eau ne donne de coefficient pour ces
 * facteurs ; les multiplier par des facteurs établis à terre donnerait une précision illusoire).
 *
 * **Statut : [CHOIX PROJET]**, cohérent avec les mesures publiées (petits effectifs) : 0,14 L/h à 22 °C et 0,57 L/h à
 * 30 °C en piscine ; 0,31 L/h à 27,4 °C sur 105 min ; 0,48 / 0,76 / 1,25 L/h à 23 / 27 / 32 °C sur 5 km à allure de
 * course ; nageurs d'élite 107–138 mL/km (Cox et al., *J Sci Med Sport* 2002, 5(3):183-193). Sources détaillées dans
 * `engine/SOURCES.md`. Relecture par un diététicien du sport recommandée avant publication (084, CA20).
 *
 * @property bands paliers par température de l'eau, dans l'ordre croissant. Défaut (Q12) : moins de 18 °C → 200 mL/h ;
 * de 18 à 24 °C inclus → 300 ; plus de 24 jusqu'à 28 °C inclus → 500 ; plus de 28 °C → 800.
 * @property withoutTemperatureMlPerHour perte sans température saisie : ligne 18–24 °C (300 mL/h), **avec ou sans
 * combinaison** (on ne déduit pas une eau chaude d'une combinaison, Q12), hypothèse signalée.
 * @property wetsuitFromCelsius à partir de cette température (incluse), la combinaison relève la perte à au moins
 * [wetsuitMinSweatRateMlPerHour]. Défaut 22 °C (repère : World Triathlon interdit la combinaison aux groupes d'âge à
 * partir de 22 °C jusqu'à 1 500 m). Sous ce seuil, la combinaison ne change rien.
 * @property wetsuitMinSweatRateMlPerHour perte minimale avec combinaison en eau chaude. Défaut 500 mL/h : la plus haute
 * valeur entre la ligne de la température et 500 mL/h (donc 500 de 22 à 28 °C, 800 au-delà).
 * @property minTemperatureCelsius / [maxTemperatureCelsius] températures de l'eau acceptées. Défaut 0 à 40 °C
 * (garde-fou de saisie [CHOIX PROJET], Q12).
 * @property warmWaterAboveCelsius avertissement « eau chaude » (`WarningCode.WARM_WATER`, ticket 084-c ; décision PO du
 * 08/12/2026, Q11) quand l'eau dépasse **strictement** cette température. Défaut 28 °C [CHOIX PROJET] (sudation
 * mesurée 0,76 L/h à 27 °C et 1,25 L/h à 32 °C sur 5 km ; World Aquatics : 31 °C maximum en compétition d'eau libre).
 * @property wetsuitWarmWaterAboveCelsius même avertissement avec la combinaison quand l'eau dépasse **strictement**
 * cette température. Défaut 24 °C [CHOIX PROJET] (World Triathlon : combinaison interdite aux groupes d'âge à partir de
 * 22 °C jusqu'à 1 500 m, de 24,6 °C au-delà). Sans température saisie, jamais d'avertissement (on ne déduit pas une
 * eau chaude d'une combinaison).
 */
@Serializable
data class WaterSweatParameters(
    val bands: List<WaterSweatBand> = DEFAULT_BANDS,
    val withoutTemperatureMlPerHour: Double = 300.0,
    val wetsuitFromCelsius: Double = 22.0,
    val wetsuitMinSweatRateMlPerHour: Double = 500.0,
    val minTemperatureCelsius: Double = 0.0,
    val maxTemperatureCelsius: Double = 40.0,
    val warmWaterAboveCelsius: Double = 28.0,
    val wetsuitWarmWaterAboveCelsius: Double = 24.0
) {
    init {
        require(bands.isNotEmpty()) { "water sweat bands must not be empty" }
        require(bands.all { isPositiveFinite(it.sweatRateMlPerHour) }) { "water sweat rates must be finite and > 0" }
        require(bands.last().upToCelsius == null) { "the last water sweat band must have no upper bound" }
        val bounds = bands.dropLast(1).map { it.upToCelsius }
        require(bounds.all { it != null && it.isFinite() }) { "only the last water sweat band may be unbounded" }
        require(bounds.filterNotNull().zipWithNext().all { (a, b) -> b > a }) {
            "water sweat band bounds must be strictly increasing"
        }
        require(bands.map { it.sweatRateMlPerHour }.zipWithNext().all { (a, b) -> b >= a }) {
            "water sweat rates must be non-decreasing"
        }
        require(isPositiveFinite(withoutTemperatureMlPerHour) && isPositiveFinite(wetsuitMinSweatRateMlPerHour)) {
            "water sweat rates must be finite and > 0"
        }
        require(
            wetsuitFromCelsius.isFinite() && minTemperatureCelsius.isFinite() && maxTemperatureCelsius.isFinite() &&
                warmWaterAboveCelsius.isFinite() && wetsuitWarmWaterAboveCelsius.isFinite() &&
                maxTemperatureCelsius > minTemperatureCelsius
        ) { "invalid water temperature range" }
    }

    /**
     * Eau « chaude » (ticket 084-c, Q11) : au-delà de [warmWaterAboveCelsius], ou de [wetsuitWarmWaterAboveCelsius]
     * avec la combinaison. Sans température saisie : faux.
     */
    fun isWarm(temperatureCelsius: Double?, wetsuit: Boolean): Boolean = temperatureCelsius != null &&
        (
            temperatureCelsius > warmWaterAboveCelsius ||
                (wetsuit && temperatureCelsius > wetsuitWarmWaterAboveCelsius)
            )

    /** Perte sudorale du palier de [temperatureCelsius] (sans la combinaison). */
    fun bandRateAt(temperatureCelsius: Double): Double =
        bands.first { it.covers(temperatureCelsius) }.sweatRateMlPerHour

    companion object {
        /** Voir [bands]. */
        val DEFAULT_BANDS: List<WaterSweatBand> = listOf(
            WaterSweatBand(200.0, upToCelsius = 18.0, upToInclusive = false),
            WaterSweatBand(300.0, upToCelsius = 24.0),
            WaterSweatBand(500.0, upToCelsius = 28.0),
            WaterSweatBand(800.0)
        )
    }
}

package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Paramètres du triathlon (ADR 014 § 2, ticket 085-c, moteur v10) : valeurs du PO du 09/12/2026 (fiche 085-a, section
 * « Valeurs du PO », numéros entre parenthèses), sources et statuts dans `engine/SOURCES.md`, section « Triathlon ».
 * Lus seulement par `MultisportEngine`, donc pour une séance `MULTISPORT` : un bloc absent (paramètres enregistrés avant
 * la v10) se relit avec ces valeurs, sans effet sur une séance simple. Conventions de seuil reprises de la natation :
 * « au-delà » = strictement supérieur, « ≤ » = seuil inclus.
 *
 * @property bikeNoCarbFirstMinutes aucun glucide pendant les premières minutes du vélo (1) : 15 min [P]. L'eau n'est
 * pas bloquée (piste « boire en continu » du vélo).
 * @property bikeNoCarbLastMinutes aucun glucide pendant les dernières minutes du vélo (7) : 0 min [P] (le gel de fin de
 * vélo prépare la course). La course garde les fenêtres communes de `scheduleFor(RUNNING)` (10 / 15 min).
 * @property shortFormatMaxTotalMinutes format court : durée totale prévue (natation et transitions comprises) **≤** ce
 * seuil (2) : 150 min [F] fourchette / [P] seuil exact.
 * @property shortFormatMinCarbsGramsPerHour / [shortFormatMaxCarbsGramsPerHour] format court : cible du vélo et de la
 * course entre 30 et 60 g/h (3a) ; 60 g/h est aussi le plafond horaire du total (6). Plancher imposé [P].
 * @property shortFormatNoCarbsMaxTotalMinutes format court : durée totale **≤** ce seuil ⇒ aucun glucide pendant ; au-delà,
 * le plancher s'impose (3a, 3b) : 75 min [F].
 * @property shortFormatNoCarbsMaxSegmentMinutes format court : segment vélo ou course **≤** ce seuil ⇒ aucun glucide sur
 * ce segment (3b) : 30 min [P].
 * @property catchUpSurplusWarningGrams rattrapage de la natation : surplus abandonné signalé **au-delà** de ce seuil
 * (5b) : 10 g [P].
 * @property snackLatestMinutesBefore collation d'avant course prise **au plus tard** ce nombre de minutes avant le
 * départ (9) : 15 min [P].
 * @property runCarbCapGramsPerHour plafond des glucides de la **course du triathlon**, intestin non entraîné : 60 g/h
 * (décision du porteur du 09/12/2026, recette PO du 085-c, point 3) ; [F] ordre de grandeur (limite d'un seul
 * transporteur, Jeukendrup 2014), [P] application à la course après le vélo. Les séances de course seule ne changent pas.
 * @property trainedGutRunCarbCapGramsPerHour même plafond, intestin entraîné : 90 g/h ([F] / [P]). En format court, le
 * plafond du format court ([shortFormatMaxCarbsGramsPerHour], jamais plus haut que ces deux valeurs) s'applique.
 * @property runMaxWaterMlPerHour eau de la **course du triathlon** au plus : 800 mL/h (décision du porteur du 10/12/2026,
 * recette PO du ticket 124, moteur v12) ; [P], borne haute de la fourchette de 0,4 à 0,8 L/h (Sawka 2007, ACSM) ; le
 * surplus est reporté sur le vélo. Les séances de course seule ne changent pas.
 */
@Serializable
data class MultisportParameters(
    val bikeNoCarbFirstMinutes: Double = 15.0,
    val bikeNoCarbLastMinutes: Double = 0.0,
    val shortFormatMaxTotalMinutes: Double = 150.0,
    val shortFormatMinCarbsGramsPerHour: Double = 30.0,
    val shortFormatMaxCarbsGramsPerHour: Double = 60.0,
    val shortFormatNoCarbsMaxTotalMinutes: Double = 75.0,
    val shortFormatNoCarbsMaxSegmentMinutes: Double = 30.0,
    val catchUpSurplusWarningGrams: Double = 10.0,
    val snackLatestMinutesBefore: Double = 15.0,
    val runCarbCapGramsPerHour: Double = 60.0,
    val trainedGutRunCarbCapGramsPerHour: Double = 90.0,
    val runMaxWaterMlPerHour: Double = 800.0
) {
    init {
        val nonNegative = listOf(
            bikeNoCarbFirstMinutes,
            bikeNoCarbLastMinutes,
            shortFormatMaxTotalMinutes,
            shortFormatMinCarbsGramsPerHour,
            shortFormatNoCarbsMaxTotalMinutes,
            shortFormatNoCarbsMaxSegmentMinutes,
            catchUpSurplusWarningGrams,
            snackLatestMinutesBefore
        )
        require(nonNegative.all { it.isFinite() && it >= 0.0 }) { "multisport parameters must be finite and >= 0" }
        require(isPositiveFinite(shortFormatMaxCarbsGramsPerHour)) { "short format carb cap must be finite and > 0" }
        require(shortFormatMinCarbsGramsPerHour <= shortFormatMaxCarbsGramsPerHour) {
            "invalid short format carb range"
        }
        require(shortFormatNoCarbsMaxTotalMinutes <= shortFormatMaxTotalMinutes) {
            "no-carb threshold must be within the short format"
        }
        require(isPositiveFinite(runCarbCapGramsPerHour) && isPositiveFinite(trainedGutRunCarbCapGramsPerHour)) {
            "run carb caps must be finite and > 0"
        }
        require(isPositiveFinite(runMaxWaterMlPerHour)) { "run water cap must be finite and > 0" }
        require(shortFormatMaxCarbsGramsPerHour <= runCarbCapGramsPerHour) { "run carb cap below the short format cap" }
        require(runCarbCapGramsPerHour <= trainedGutRunCarbCapGramsPerHour) {
            "trained gut run carb cap below the other"
        }
    }
}

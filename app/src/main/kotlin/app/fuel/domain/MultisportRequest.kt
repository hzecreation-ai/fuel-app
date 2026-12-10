package app.fuel.domain

import app.fuel.engine.SweatProfile
import app.fuel.engine.WaterVenue
import app.fuel.engine.multisport.MultisportInput
import app.fuel.engine.multisport.MultisportLeg
import kotlinx.serialization.Serializable

/**
 * Format prérempli d'un triathlon (décisions du porteur du 09 et du 10/12/2026 ; durées types du PO, fiche 085-a).
 * Affichage et préremplissage du formulaire seulement : **jamais lu par le calcul** (tout reste modifiable). Affichés
 * S, M, L, XXL (`SPRINT`, `STANDARD`, `HALF`, `FULL`) : identifiants neutres, jamais de nom de marque à l'écran.
 */
@Serializable
enum class TriathlonPreset { SPRINT, STANDARD, HALF, FULL }

/**
 * Conditions communes à tous les segments d'un triathlon (ADR 014 § 1) : air (saisi ou météo), poids, sudation, intestin
 * entraîné. Recopiées sur chaque segment par l'adaptateur ([toInput]) ; les champs correspondants des [SessionRequest]
 * de segment ne sont pas lus.
 */
@Serializable
data class MultisportConditions(
    val temperatureCelsius: Double? = null,
    val relativeHumidityPercent: Double? = null,
    val peakTemperatureCelsius: Double? = null,
    val peakRelativeHumidityPercent: Double? = null,
    val sweatProfile: SweatProfile? = null,
    val bodyMassKg: Double? = null,
    val trainedGut: Boolean = false
)

/**
 * Entrée complète d'un triathlon, telle qu'enregistrée dans `SessionEntity.inputsJson` d'une séance `MULTISPORT` (ADR
 * 014 § 1, ticket 085-c), versionnée par son propre [formatVersion] et sérialisée avec `PersistenceJson`.
 * [SessionRequest] est **inchangée** : une par segment sportif ([swim], [bike], [run], avec la durée et l'intensité du
 * segment). La **distance n'y est jamais** : le moteur la refuse hors trail (`COURSE_ESTIMATE_TRAIL_ONLY`) et elle ne
 * change aucun calcul ; elle est enregistrée dans `session_segment.distanceKm` (décision du porteur du 10/12/2026, revue
 * de l'architecte du 085-d § 4). Lue par le décodeur unique d'`inputsJson` ([decodeStoredInputs]).
 *
 * @property t1Minutes / [t2Minutes] durées des transitions (aucune prise).
 * @property preset format prérempli choisi ; `null` = saisie libre.
 * @property conditions conditions communes, recopiées sur chaque segment.
 */
@Serializable
data class MultisportRequest(
    val swim: SessionRequest,
    val t1Minutes: Double,
    val bike: SessionRequest,
    val t2Minutes: Double,
    val run: SessionRequest,
    val preset: TriathlonPreset? = null,
    val conditions: MultisportConditions = MultisportConditions(),
    val formatVersion: Int = FORMAT_VERSION
) {
    init {
        // Sports des segments : ceux de [MultisportLeg], seule définition de l'ordre du triathlon.
        require(
            swim.sport == MultisportLeg.SWIM.sport && bike.sport == MultisportLeg.BIKE.sport &&
                run.sport == MultisportLeg.RUN.sport
        ) {
            "triathlon segments must be swimming, cycling, running"
        }
    }

    companion object {
        const val FORMAT_VERSION: Int = 1
    }
}

/**
 * Entrée du moteur multisport correspondant à la saisie (adaptateur sans règle, ADR 014 § 2) : chaque segment par
 * [segmentRequest] puis [SessionRequest.toInput]. Natation (ADR 014 § 3, décision du porteur du 09/12/2026) : eau libre
 * imposée, température de l'eau par défaut, sans combinaison, sans ravitaillement.
 */
fun MultisportRequest.toInput(): MultisportInput = MultisportInput(
    swim = segmentRequest(MultisportLeg.SWIM).toInput(),
    t1Minutes = t1Minutes,
    bike = segmentRequest(MultisportLeg.BIKE).toInput(),
    t2Minutes = t2Minutes,
    run = segmentRequest(MultisportLeg.RUN).toInput()
)

/**
 * Entrée d'un segment sportif telle que le moteur la reçoit (revue de l'architecte du 085-d § 2) : la [SessionRequest]
 * du segment avec les [MultisportRequest.conditions] communes recopiées (air, poids, sudation, intestin entraîné) et,
 * pour la natation, l'eau libre imposée sans ravitaillement. Recopie sans règle ; sert à [toInput] et au résultat (une
 * `SessionCalculation` par segment). Transition : `IllegalArgumentException`.
 */
fun MultisportRequest.segmentRequest(leg: MultisportLeg): SessionRequest = when (leg) {
    MultisportLeg.SWIM -> swim.withCommon(conditions).copy(
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureCelsius = null,
        wetsuit = false,
        feedSupport = false
    )

    MultisportLeg.BIKE -> bike.withCommon(conditions)

    MultisportLeg.RUN -> run.withCommon(conditions)

    MultisportLeg.T1, MultisportLeg.T2 -> throw IllegalArgumentException("transition sans entrée de segment : $leg")
}

private fun SessionRequest.withCommon(c: MultisportConditions): SessionRequest = copy(
    temperatureCelsius = c.temperatureCelsius,
    relativeHumidityPercent = c.relativeHumidityPercent,
    peakTemperatureCelsius = c.peakTemperatureCelsius,
    peakRelativeHumidityPercent = c.peakRelativeHumidityPercent,
    sweatProfile = c.sweatProfile,
    bodyMassKg = c.bodyMassKg,
    trainedGut = c.trainedGut
)

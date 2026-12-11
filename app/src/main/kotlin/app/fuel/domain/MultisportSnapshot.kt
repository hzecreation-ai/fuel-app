package app.fuel.domain

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.engine.EngineParameters
import app.fuel.engine.multisport.MultisportLeg
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Détail du calcul d'un triathlon figé dans `SessionEntity.calcDetailsJson` (revue de l'architecte du 085-d § 5),
 * versionné ([formatVersion] = 1) : un [CalcDetailsSnapshot] par segment sportif (cibles enregistrées de chaque segment,
 * relues au 085-d2), le report de la natation, le plafond total et les totaux. Codes stockés par leur nom.
 */
@Serializable
data class MultisportDetailsSnapshot(
    val swim: CalcDetailsSnapshot,
    val t1Minutes: Double,
    val bike: CalcDetailsSnapshot,
    val t2Minutes: Double,
    val run: CalcDetailsSnapshot,
    val shortFormat: Boolean,
    val catchUpDeficitGrams: Double,
    val catchUpAddedGrams: Double,
    val catchUpDroppedGrams: Double,
    val totalCapGramsPerHour: Double,
    val totalCapGrams: Double,
    val totalCapReducedGrams: Double,
    val totalDurationMinutes: Double,
    val totalCarbsGrams: Double,
    val totalWaterMl: Double,
    val totalSodiumMg: Double,
    val warnings: List<String>,
    val formatVersion: Int = FORMAT_VERSION
) {
    companion object {
        const val FORMAT_VERSION: Int = 1

        fun of(calculation: MultisportCalculation): MultisportDetailsSnapshot {
            val r = calculation.result
            return MultisportDetailsSnapshot(
                swim = CalcDetailsSnapshot.of(calculation.legCalculation(MultisportLeg.SWIM)),
                t1Minutes = r.t1Minutes,
                bike = CalcDetailsSnapshot.of(calculation.legCalculation(MultisportLeg.BIKE)),
                t2Minutes = r.t2Minutes,
                run = CalcDetailsSnapshot.of(calculation.legCalculation(MultisportLeg.RUN)),
                shortFormat = r.shortFormat,
                catchUpDeficitGrams = r.catchUp.deficitGrams,
                catchUpAddedGrams = r.catchUp.addedGrams,
                catchUpDroppedGrams = r.catchUp.droppedGrams,
                totalCapGramsPerHour = r.totalCarbsCap.gramsPerHour,
                totalCapGrams = r.totalCarbsCap.grams,
                totalCapReducedGrams = r.totalCarbsCap.reducedGrams,
                totalDurationMinutes = r.totals.durationMinutes,
                totalCarbsGrams = r.totals.carbsGrams,
                totalWaterMl = r.totals.waterMl,
                totalSodiumMg = r.totals.sodiumMg,
                warnings = r.warnings.map { it.name }
            )
        }
    }
}

/**
 * Séance triathlon à enregistrer (statut `PLANNED`, ADR 014 § 1, revue de l'architecte du 085-d § 4 et § 5) :
 * `format = MULTISPORT`, `sport` = sport du segment vélo (segment principal du ravitaillement), durée et cibles =
 * **totaux** (moyennes horaires sur la durée totale), intensité = celle du vélo, `distanceKm` nulle (la distance est par
 * segment), `inputsJson` = [MultisportRequest], `calcDetailsJson` = [MultisportDetailsSnapshot].
 */
fun MultisportCalculation.toSessionEntity(plannedStartAt: Long, weatherSource: WeatherSource): SessionEntity {
    val totals = result.totals
    val bike = request.bike
    val conditions = result.bike.result.hydration.conditions
    return SessionEntity(
        sport = requireNotNull(MultisportLeg.BIKE.sport),
        plannedStartAt = plannedStartAt,
        durationMin = totals.durationMinutes.roundToInt(),
        distanceKm = null,
        elevationGainM = null,
        intensityMode = bike.intensityMode,
        intensityValue1 = bike.intensityValue1(),
        intensityValue2 = bike.variabilityIndex.takeIf { bike.intensityMode in SessionRequest.POWER_MODES },
        intensityLevel = bike.level.takeIf { bike.intensityMode == IntensityMode.LEVEL },
        tempC = conditions.temperatureCelsius.takeIf { request.conditions.temperatureCelsius != null },
        humidityPct = conditions.relativeHumidityPercent.takeIf { request.conditions.relativeHumidityPercent != null },
        weatherSource = weatherSource,
        status = SessionStatus.PLANNED,
        inputsJson = PersistenceJson.encodeToString(MultisportRequest.serializer(), request),
        engineVersion = engineVersion,
        paramsJson = PersistenceJson.encodeToString(EngineParameters.serializer(), parameters),
        targetCarbsGph = totals.carbsGramsPerHour,
        targetCarbsTotalG = totals.carbsGrams,
        targetWaterMlph = totals.waterMlPerHour,
        targetSodiumMgph = totals.sodiumMgPerHour,
        calcDetailsJson = PersistenceJson.encodeToString(
            MultisportDetailsSnapshot.serializer(),
            MultisportDetailsSnapshot.of(this)
        ),
        format = SessionFormat.MULTISPORT
    )
}

/**
 * Les cinq segments à enregistrer, dans l'ordre (ADR 014 § 1) : segments sportifs avec leur durée, leur intensité
 * (conventions de `session`) et la distance saisie ([distances], jamais envoyée au moteur) ; transitions sans sport ni
 * intensité. Durées en minutes entières (le formulaire ne saisit que des minutes entières, risque 4 de l'architecte).
 */
fun MultisportCalculation.toSegments(distances: Map<MultisportLeg, Double?>): List<SessionSegmentEntity> =
    MultisportLeg.entries.map { leg ->
        val sport = leg.sport
        if (sport == null) {
            val minutes = if (leg == MultisportLeg.T1) request.t1Minutes else request.t2Minutes
            SessionSegmentEntity(
                sessionId = 0,
                position = leg.position,
                kind = SegmentKind.TRANSITION,
                durationMin = minutes.roundToInt()
            )
        } else {
            val r = when (leg) {
                MultisportLeg.SWIM -> request.swim
                MultisportLeg.BIKE -> request.bike
                else -> request.run
            }
            SessionSegmentEntity(
                sessionId = 0,
                position = leg.position,
                kind = SegmentKind.SPORT,
                sport = sport,
                durationMin = (r.durationMinutes ?: 0.0).roundToInt(),
                distanceKm = distances[leg]?.takeIf { it > 0.0 },
                intensityMode = r.intensityMode,
                intensityValue1 = r.intensityValue1(),
                intensityValue2 = r.variabilityIndex.takeIf { r.intensityMode in SessionRequest.POWER_MODES },
                intensityLevel = r.level.takeIf { r.intensityMode == IntensityMode.LEVEL }
            )
        }
    }

/** Valeur 1 de l'intensité, conventions de `session` (ticket 008). */
private fun SessionRequest.intensityValue1(): Double? = when (intensityMode) {
    IntensityMode.IF -> intensityFactor
    IntensityMode.POWER_VI -> averagePowerWatts
    IntensityMode.RPE -> rpe?.toDouble()
    IntensityMode.LEVEL -> null
}

/** Saisie d'un triathlon enregistré (`inputsJson`) ; `null` pour une séance simple ou une entrée illisible. */
fun SessionEntity.storedMultisportRequestOrNull(): MultisportRequest? =
    (storedInputsOrNull() as? StoredInputs.Multisport)?.request

/**
 * Détail du calcul d'un triathlon enregistré (`calcDetailsJson`, [MultisportDetailsSnapshot]) : cibles enregistrées de
 * chaque segment (ticket 085-d2) ; `null` pour une séance simple ou un JSON absent ou illisible.
 */
fun SessionEntity.storedMultisportDetailsOrNull(): MultisportDetailsSnapshot? =
    if (format != SessionFormat.MULTISPORT) {
        null
    } else {
        runCatching { PersistenceJson.decodeFromString(MultisportDetailsSnapshot.serializer(), calcDetailsJson) }
            .getOrNull()
    }

/** Distances saisies, lues dans les segments enregistrés (jamais dans `inputsJson`). */
fun List<SessionSegmentEntity>.distancesByLeg(): Map<MultisportLeg, Double?> =
    MultisportLeg.entries.filter { it.sport != null }
        .associateWith { leg -> firstOrNull { it.position == leg.position }?.distanceKm }

/**
 * Ce qu'une séance enregistrée permet (revue de l'architecte du 085-d § 7) : **un seul** prédicat par action, lu par
 * l'accueil, l'écran Horaires, la liste et la séance en cours ([canSchedule] : ticket 085-d3 ; [canStart] : 085-e).
 */
object SessionCapabilities {
    /**
     * « Démarrer » (accueil, Horaires, liste) et entrée de la séance en cours : séance simple ; triathlon (ticket 085-e)
     * dont la saisie se relit (ses rappels se calculent par segment depuis `inputsJson` + `paramsJson`).
     */
    fun canStart(session: SessionEntity): Boolean = when (session.format) {
        SessionFormat.SINGLE -> true
        SessionFormat.MULTISPORT -> session.storedMultisportRequestOrNull() != null
    }

    /**
     * Triathlon qui se démarre **sans ravito ni horaires** (décision du porteur du 11/12/2026) : sans glucides à prendre
     * (pas de ravito à composer, donc pas d'horaires), mais lisible ([canStart]) ; la séance en cours suit quand même ses
     * segments et rappelle de boire selon sa soif.
     */
    fun startsWithoutSchedule(session: SessionEntity): Boolean =
        session.format == SessionFormat.MULTISPORT && canStart(session) && !canComposeFueling(session)

    /** « Carte accompagnateur » : jamais pour un triathlon (maquette 085 § 2.7). */
    fun canShowCompanionCard(session: SessionEntity): Boolean = session.format == SessionFormat.SINGLE

    /**
     * « Composer le ravito » : séance simple ; triathlon (ticket 085-d2, ravito par segment) avec des glucides à prendre
     * (vélo ou course) et une saisie lisible (sinon le résultat se lit en lecture seule, architecte du 085-d § 6).
     */
    fun canComposeFueling(session: SessionEntity): Boolean = when (session.format) {
        SessionFormat.SINGLE -> true

        SessionFormat.MULTISPORT ->
            session.targetCarbsTotalG > CARBS_EPSILON && session.storedMultisportRequestOrNull() != null
    }

    /**
     * « Horaires » : séance simple ; triathlon (ticket 085-d3, Horaires à segments) dès que son ravito peut se composer
     * ([canComposeFueling] : des glucides à prendre et une saisie lisible, dont l'écran recalcule les réglages).
     */
    fun canSchedule(session: SessionEntity): Boolean = when (session.format) {
        SessionFormat.SINGLE -> true
        SessionFormat.MULTISPORT -> canComposeFueling(session)
    }

    /**
     * Écrans qui lisent la séance comme une séance simple (`storedRequest()`, `scheduleFor(session.sport)`,
     * `SessionTargets.of`) : ils refusent un triathlon (état « introuvable »), jamais un affichage de vélo.
     */
    fun readsAsSingle(session: SessionEntity): Boolean = session.format == SessionFormat.SINGLE

    /**
     * « Replanifier » (historique, séance pas démarrée, ticket 053) : `SessionReplanner` lit la séance comme simple et
     * refuse un triathlon ; l'action n'est donc pas proposée (BUG-213).
     */
    fun canReplan(session: SessionEntity): Boolean = readsAsSingle(session)

    private const val CARBS_EPSILON = 1e-6
}

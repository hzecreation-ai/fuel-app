package app.fuel.domain

import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.multisport.MultisportLeg
import kotlinx.serialization.Serializable

/**
 * Triathlon enregistré depuis le parcours (ticket 085-d1) : identifiant, saisie du moteur, distances (dans
 * `session_segment`, pas dans la saisie) et départ. Sert à « Séance enregistrée » / « Mettre à jour » et survit à la
 * mort du processus.
 *
 * @property distances distances de la natation, du vélo et de la course (km), dans cet ordre ; `null` = vide.
 */
@Serializable
data class SavedTriathlonRecord(
    val id: Long,
    val request: MultisportRequest,
    val distances: List<Double?>,
    val startAtMillis: Long
) {
    companion object {
        fun distancesOf(byLeg: Map<MultisportLeg, Double?>): List<Double?> =
            listOf(MultisportLeg.SWIM, MultisportLeg.BIKE, MultisportLeg.RUN).map { byLeg[it] }
    }
}

/**
 * Enregistrement d'un triathlon calculé (ticket 085-d1, revue de l'architecte du 085-d § 4 et § 7) : mêmes règles que
 * [SaveSessionCalculation] (ticket 023), pour une séance `MULTISPORT` et ses cinq segments.
 * - Rien d'enregistré depuis le parcours : `createMultisport` (séance, segments, une transaction).
 * - Déjà enregistré : `updateMultisportCalculation` (instantané et segments remplacés, une transaction, plan gardé).
 * - Besoins changés (saisie du moteur différente ; une distance seule ne change rien au calcul) alors que des horaires
 *   de prises sont enregistrés : confirmation avant de les effacer.
 */
class SaveMultisportCalculation(private val sessions: SessionRepository) {
    /**
     * @param distances distances saisies, enregistrées dans `session_segment.distanceKm` (jamais envoyées au moteur).
     * @param existing triathlon déjà enregistré depuis ce parcours (`null` : aucun).
     */
    @Suppress("LongParameterList")
    suspend operator fun invoke(
        calculation: MultisportCalculation,
        distances: Map<MultisportLeg, Double?>,
        startAtMillis: Long,
        weatherSource: WeatherSource,
        existing: SavedTriathlonRecord?,
        editing: Boolean,
        resetConfirmed: Boolean
    ): Outcome {
        val entity = calculation.toSessionEntity(startAtMillis, weatherSource)
        val segments = calculation.toSegments(distances)
        val record =
            SavedTriathlonRecord(0, calculation.request, SavedTriathlonRecord.distancesOf(distances), startAtMillis)
        if (existing == null) return Outcome.Saved(record.copy(id = sessions.createMultisport(entity, segments)))
        val reset = calculation.request != existing.request && hasPendingIntakes(existing.id)
        if (reset && !resetConfirmed) return Outcome.ScheduleResetToConfirm
        return when (sessions.updateMultisportCalculation(existing.id, entity, segments, resetSchedule = reset)) {
            SessionUpdateResult.UPDATED -> Outcome.Saved(record.copy(id = existing.id), scheduleReset = reset)

            SessionUpdateResult.NOT_FOUND -> if (editing) {
                Outcome.Unavailable(EditUnavailable.NOT_FOUND)
            } else {
                Outcome.Saved(record.copy(id = sessions.createMultisport(entity, segments)))
            }

            SessionUpdateResult.NOT_EDITABLE -> Outcome.Unavailable(EditUnavailable.READ_ONLY)
        }
    }

    /** Résultat d'un enregistrement (mêmes cas que [SaveSessionCalculation.Outcome]). */
    sealed interface Outcome {
        data class Saved(val record: SavedTriathlonRecord, val scheduleReset: Boolean = false) : Outcome

        data object ScheduleResetToConfirm : Outcome

        data class Unavailable(val reason: EditUnavailable) : Outcome
    }

    private suspend fun hasPendingIntakes(sessionId: Long): Boolean =
        sessions.getDetails(sessionId)?.intakes.orEmpty().any { it.status == IntakeStatus.PENDING }
}

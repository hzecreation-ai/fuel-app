package app.fuel.feature.session

import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository

/**
 * Enregistrement d'une séance calculée (statut `PLANNED`, instantané complet), extrait de `NewSessionViewModel` au
 * ticket 091. Sans état d'écran : le ViewModel traduit le [Outcome] en état affiché.
 *
 * - Rien d'enregistré depuis le parcours : nouvelle séance.
 * - Déjà enregistrée : mise à jour de la même séance (pas de doublon, BUG-014, ticket 023 CA2).
 * - Ticket 023, CA3 : départ seul modifié ⇒ plan et horaires conservés (décalages relatifs inchangés). Besoins
 *   modifiés alors que des horaires de prises sont enregistrés ⇒ confirmation demandée avant de les effacer ; le plan
 *   est toujours conservé (réévalué par « Composer le ravito »).
 * - Supprimée entre-temps : parcours « Nouvelle séance » ⇒ nouvelle séance ; modification ⇒ introuvable.
 * - Démarrée entre-temps (CA4) : lecture seule.
 */
class SaveSessionCalculation(private val sessions: SessionRepository) {
    /** Résultat d'un enregistrement. */
    sealed interface Outcome {
        /** Séance créée ou mise à jour ; [scheduleReset] : horaires de prises effacés, à recalculer. */
        data class Saved(val record: SavedSessionRecord, val scheduleReset: Boolean = false) : Outcome

        /** Les besoins changent alors que des horaires de prises sont enregistrés : confirmation demandée (CA3). */
        data object ScheduleResetToConfirm : Outcome

        /** Séance à modifier supprimée ou démarrée entre-temps : rien n'est écrit. */
        data class Unavailable(val reason: EditUnavailable) : Outcome
    }

    /**
     * @param existing séance déjà enregistrée depuis ce parcours (`null` : aucune).
     * @param editing parcours « Modifier la séance » (ticket 023) plutôt que « Nouvelle séance ».
     * @param resetConfirmed effacement des horaires déjà confirmé (« Mettre à jour » de la confirmation).
     */
    suspend operator fun invoke(
        calculation: SessionCalculation,
        startAtMillis: Long,
        weatherSource: WeatherSource,
        origin: SessionOriginInfo,
        existing: SavedSessionRecord?,
        editing: Boolean,
        resetConfirmed: Boolean
    ): Outcome {
        val entity = calculation.toSessionEntity(startAtMillis, weatherSource, origin)
        val record = SavedSessionRecord(0, calculation.request, startAtMillis)
        if (existing == null) return Outcome.Saved(record.copy(id = sessions.create(entity)))
        val targetsChanged =
            SessionEditing.changeOf(existing, calculation.request, startAtMillis) == SessionChange.TARGETS
        val reset = targetsChanged && hasPendingIntakes(existing.id)
        if (reset && !resetConfirmed) return Outcome.ScheduleResetToConfirm
        return when (sessions.updateCalculation(existing.id, entity, resetSchedule = reset)) {
            SessionUpdateResult.UPDATED -> Outcome.Saved(record.copy(id = existing.id), scheduleReset = reset)

            SessionUpdateResult.NOT_FOUND -> if (editing) {
                Outcome.Unavailable(EditUnavailable.NOT_FOUND)
            } else {
                Outcome.Saved(record.copy(id = sessions.create(entity)))
            }

            SessionUpdateResult.NOT_EDITABLE -> Outcome.Unavailable(EditUnavailable.READ_ONLY)
        }
    }

    private suspend fun hasPendingIntakes(sessionId: Long): Boolean =
        sessions.getDetails(sessionId)?.intakes.orEmpty().any { it.status == IntakeStatus.PENDING }
}

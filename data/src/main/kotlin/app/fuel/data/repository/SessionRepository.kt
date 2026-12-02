package app.fuel.data.repository

import android.database.sqlite.SQLiteConstraintException
import app.fuel.data.db.dao.SessionDao
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.IntakeTotals
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Produit prévu pour une séance : l'instantané est pris au moment de l'enregistrement.
 *
 * [productId] est `null` pour un élément sans produit en bibliothèque (gel maison calculé par l'outil, ticket 013 ;
 * élément repris d'une séance dont le produit a été purgé) : seul l'instantané [snapshot] le décrit.
 */
data class PlannedItem(val productId: Long?, val snapshot: ProductSnapshot, val quantity: Double) {
    /** Produit de la bibliothèque (cas habituel). */
    constructor(product: ProductEntity, quantity: Double) : this(product.id, ProductSnapshot.of(product), quantity)
}

/**
 * Prise prévue : [itemIndex] = index de l'élément correspondant dans la liste des [PlannedItem] (`null` = prise
 * sans produit, ex. eau seule). Les champs `id`, `sessionId` et `sessionItemId` de [intake] sont ignorés.
 */
data class PlannedIntake(val itemIndex: Int?, val intake: ScheduledIntakeEntity)

/** Séances, échéancier et ressenti (HIS-1, HIS-2, HIS-3, RAP-1). [clock] : heure en epoch ms. */
class SessionRepository(private val dao: SessionDao, private val clock: () -> Long = System::currentTimeMillis) {
    /** Historique filtré (HIS-3 CA1) : [sport] `null` = tous ; période `[fromMs, toMs[` sur le départ prévu. */
    fun sessions(sport: Sport? = null, fromMs: Long = 0, toMs: Long = Long.MAX_VALUE): Flow<List<SessionEntity>> =
        dao.observeSessions(sport, fromMs, toMs)

    /**
     * Historique (HIS-3 CA1, ticket 016) : séances terminées, interrompues, ou prévues et passées sans démarrage ;
     * [sport] `null` = tous ; à partir de [fromMs] (départ réel, sinon prévu) ; plus récentes d'abord.
     */
    fun history(sport: Sport? = null, fromMs: Long = 0, nowMs: Long = clock()): Flow<List<SessionDetails>> =
        dao.observeHistory(sport, fromMs, nowMs)

    fun details(sessionId: Long): Flow<SessionDetails?> = dao.observeDetails(sessionId)

    suspend fun getDetails(sessionId: Long): SessionDetails? = dao.getDetails(sessionId)

    fun intakes(sessionId: Long): Flow<List<ScheduledIntakeEntity>> = dao.observeIntakes(sessionId)

    /** Réalisé (HIS-1 CA2) : glucides, eau, sodium des prises `TAKEN`. */
    fun realizedTotals(sessionId: Long): Flow<IntakeTotals> = dao.observeTakenTotals(sessionId).distinctUntilChanged()

    suspend fun activeSession(): SessionEntity? = dao.getActiveSession()

    /** Toutes les séances complètes, ordre chronologique (export, ticket 017). */
    suspend fun allForExport(): List<SessionDetails> = dao.getAllDetails()

    /** Enregistre une nouvelle séance avec ses produits (instantanés) et son échéancier ; retourne son id. */
    suspend fun create(
        session: SessionEntity,
        items: List<PlannedItem> = emptyList(),
        intakes: List<PlannedIntake> = emptyList()
    ): Long = dao.insertSessionWithPlan(session, items.toEntities(), intakes.map { it.itemIndex to it.intake })

    /**
     * Remplace la partie à venir du plan (prises `PENDING` et éléments non référencés), avant ou pendant la
     * séance (RAV-4 CA3) ; les prises déjà notifiées, prises, sautées ou ajoutées à la main sont conservées.
     */
    suspend fun replacePlan(sessionId: Long, items: List<PlannedItem>, intakes: List<PlannedIntake>) =
        dao.replacePlan(sessionId, items.toEntities(), intakes.map { it.itemIndex to it.intake })

    /**
     * Horaires des prises (ticket 014) : comme [replacePlan], et enregistre l'intervalle qui les a produits
     * (`SessionEntity.intakeIntervalMin`, BUG-027) et le rythme de la piste hydratation
     * (`SessionEntity.hydrationRhythmMin`, ticket 028), dans la même transaction. `false` : séance absente ou plus
     * `DRAFT`/`PLANNED` (démarrée entre-temps, BUG-052), rien n'est écrit.
     */
    suspend fun replaceSchedule(
        sessionId: Long,
        items: List<PlannedItem>,
        intakes: List<PlannedIntake>,
        intervalMinutes: Int?,
        hydrationRhythmMinutes: Int? = null
    ): Boolean = dao.replaceSchedule(
        sessionId,
        items.toEntities(),
        intakes.map { it.itemIndex to it.intake },
        intervalMinutes,
        hydrationRhythmMinutes
    )

    suspend fun update(session: SessionEntity) = dao.updateSession(session)

    suspend fun get(sessionId: Long): SessionEntity? = dao.getSession(sessionId)

    /**
     * « Mettre à jour la séance » (ticket 023) : remplace l'instantané du calcul de la séance [sessionId] par celui de
     * [snapshot], sans doublon (même id) et sans toucher au plan. [resetSchedule] : les besoins ont changé, les
     * prises `PENDING` sont supprimées (horaires à recalculer depuis « Horaires des prises »). Refusé pour une séance
     * en cours ou terminée (CA4).
     */
    suspend fun updateCalculation(
        sessionId: Long,
        snapshot: SessionEntity,
        resetSchedule: Boolean = false
    ): SessionUpdateResult = dao.updateCalculation(sessionId, snapshot, resetSchedule)

    /** Supprime une séance prévue (ticket 023, CA6) ; `false` si elle n'existe pas ou n'est plus modifiable. */
    suspend fun deletePlanned(sessionId: Long): Boolean = dao.deleteIfEditable(sessionId)

    suspend fun updateStatus(sessionId: Long, status: SessionStatus) = dao.updateStatus(sessionId, status)

    /** Supprime la séance et tout ce qui en dépend (HIS-1 CA3, confirmation demandée par l'écran). */
    suspend fun delete(sessionId: Long) = dao.deleteSession(sessionId)

    /** Rappel déclenché ; `false` si la prise n'était plus `PENDING` (déjà traitée). */
    suspend fun markIntakeFired(intakeId: Long, firedAtElapsed: Long, firedAtWall: Long = clock()): Boolean =
        dao.markFired(intakeId, firedAtElapsed, firedAtWall) > 0

    /** « Pris » / « Sauté » (RAP-1 CA4) ; `false` si la prise avait déjà ce statut (action répétée, ignorée). */
    suspend fun setIntakeStatus(intakeId: Long, status: IntakeStatus, actedAt: Long? = clock()): Boolean =
        dao.updateIntakeStatus(intakeId, status, actedAt) > 0

    /**
     * Correction d'une prise depuis l'historique (HIS-1 CA3, recette PO du 015) : [taken] vrai ⇒ `TAKEN`, faux ⇒
     * `SKIPPED` (« non prise »). Seulement pour une séance terminée ou interrompue ; `false` si rien n'a changé.
     */
    suspend fun correctIntake(sessionId: Long, intakeId: Long, taken: Boolean): Boolean = dao.correctIntake(
        sessionId,
        intakeId,
        if (taken) IntakeStatus.TAKEN else IntakeStatus.SKIPPED,
        clock()
    ) > 0

    /** Toutes les prises d'une séance terminée ou interrompue marquées « Pris » ; retourne leur nombre. */
    suspend fun markAllTaken(sessionId: Long): Int = dao.markAllTaken(sessionId, clock())

    /**
     * Séance prévue enregistrée comme faite a posteriori (HIS-1 CA1) ; `false` si elle n'est plus prévue. Les réglages
     * des rappels absents de la séance sont figés avec ceux de [profile] (comme au démarrage, ticket 015).
     */
    suspend fun recordAsDone(sessionId: Long, profile: UserProfile): Boolean = dao.recordAsDone(
        sessionId,
        intervalMin = profile.reminderIntervalMin,
        hydrationRhythmMin = profile.hydrationRhythmMin,
        sipReminders = profile.sipRemindersEnabled
    )

    /** Suppression depuis l'historique (BUG-039) : refusée pour une séance en cours ; `true` si supprimée. */
    suspend fun deleteIfNotActive(sessionId: Long): Boolean = dao.deleteIfNotActive(sessionId)

    /**
     * Annule une séance démarrée par erreur (BUG-155) : en cours ou en pause, elle redevient prévue (même id), prises
     * remises en attente (stock rendu), plan et horaires conservés, en une transaction. `false` sinon (rien n'est fait).
     * Alarmes, notifications et service restent à la charge de l'appelant (`LiveSessionController.cancel`).
     */
    suspend fun cancelStart(sessionId: Long): Boolean = dao.cancelStart(sessionId)

    /** Fin de séance : prises `PENDING` / `FIRED` → `MISSED` ; retourne leur nombre. */
    suspend fun markMissed(sessionId: Long): Int = dao.markMissed(sessionId)

    /** Prise ajoutée à la main, comptée directement dans le réalisé (statut `TAKEN`). */
    suspend fun addManualIntake(sessionId: Long, intake: ScheduledIntakeEntity): Long = dao.insertIntakes(
        listOf(
            intake.copy(
                id = 0,
                sessionId = sessionId,
                sessionItemId = null,
                status = IntakeStatus.TAKEN,
                actedAt = intake.actedAt ?: clock()
            )
        )
    ).single()

    /**
     * Enregistre le ressenti (création ou remplacement). [SessionUpdateResult.NOT_FOUND] : la séance n'existe plus
     * (supprimée entre la lecture et l'écriture, clé étrangère refusée), rien n'est écrit ; sinon
     * [SessionUpdateResult.UPDATED]. L'erreur SQLite ne sort pas du dépôt (ticket 088).
     */
    suspend fun saveFeedback(feedback: FeedbackEntity): SessionUpdateResult = try {
        dao.upsertFeedback(feedback)
        SessionUpdateResult.UPDATED
    } catch (_: SQLiteConstraintException) {
        SessionUpdateResult.NOT_FOUND
    }

    suspend fun deleteFeedback(sessionId: Long) = dao.deleteFeedback(sessionId)

    private fun List<PlannedItem>.toEntities(): List<SessionItemEntity> = map {
        SessionItemEntity(
            sessionId = 0,
            productId = it.productId,
            productSnapshotJson = it.snapshot.toJson(),
            quantity = it.quantity
        )
    }
}

package app.fuel.data.repository

import android.database.sqlite.SQLiteConstraintException
import app.fuel.data.db.dao.SessionDao
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.UserProfile
import app.fuel.engine.Sport
import kotlinx.coroutines.flow.Flow

/**
 * Produit prévu pour une séance : l'instantané est pris au moment de l'enregistrement.
 *
 * [productId] est `null` pour un élément sans produit en bibliothèque (gel maison calculé par l'outil, ticket 013 ;
 * élément repris d'une séance dont le produit a été purgé) : seul l'instantané [snapshot] le décrit.
 *
 * [segmentPosition] : segment où le produit est emporté dans une séance multisport (ticket 085-b, ADR 014) ; `null`
 * pour une séance simple.
 */
data class PlannedItem(
    val productId: Long?,
    val snapshot: ProductSnapshot,
    val quantity: Double,
    val segmentPosition: Int? = null
) {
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
    fun history(
        sport: Sport? = null,
        fromMs: Long = 0,
        nowMs: Long = clock(),
        format: SessionFormat? = null
    ): Flow<List<SessionDetails>> = dao.observeHistory(sport, fromMs, nowMs, format)

    /** Au moins un triathlon enregistré (ticket 085-f, filtre de l'historique). */
    fun hasMultisport(): Flow<Boolean> = dao.observeHasMultisport()

    fun details(sessionId: Long): Flow<SessionDetails?> = dao.observeDetails(sessionId)

    suspend fun getDetails(sessionId: Long): SessionDetails? = dao.getDetails(sessionId)

    fun intakes(sessionId: Long): Flow<List<ScheduledIntakeEntity>> = dao.observeIntakes(sessionId)

    /**
     * Rappel de départ (ticket 126) : séances prévues à partir de [fromMs] et séance en cours, avec leurs détails ;
     * émet à chaque écriture de ces séances, de leur plan ou de leurs prises.
     */
    fun departureCandidates(fromMs: Long): Flow<List<SessionDetails>> = dao.observeDepartureCandidates(fromMs)

    /** Lecture unique de [departureCandidates]. */
    suspend fun getDepartureCandidates(fromMs: Long): List<SessionDetails> = dao.getDepartureCandidates(fromMs)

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
     * Enregistre une nouvelle séance multisport (triathlon, ticket 085-b, ADR 014) avec ses [segments], ses produits et
     * son échéancier, dans une même transaction ; retourne son id. [session] doit être au format `MULTISPORT` et
     * [segments] non vide, à positions distinctes dans [SessionSegmentEntity.POSITIONS], chaque segment cohérent
     * ([SessionSegmentEntity.isConsistent] : transition sans sport ni intensité, segment sportif avec sport et
     * mode) ; sinon `IllegalArgumentException`, rien n'est écrit. Les `id` / `sessionId` des segments sont ignorés.
     */
    suspend fun createMultisport(
        session: SessionEntity,
        segments: List<SessionSegmentEntity>,
        items: List<PlannedItem> = emptyList(),
        intakes: List<PlannedIntake> = emptyList()
    ): Long {
        checkMultisport(session, segments)
        return dao.insertMultisportSessionWithPlan(
            session,
            segments,
            items.toEntities(),
            intakes.map { it.itemIndex to it.intake }
        )
    }

    /**
     * « Mettre à jour » un triathlon (ticket 085-d1) : comme [updateCalculation], et remplace ses [segments] dans la
     * même transaction (mêmes contrôles que [createMultisport], `IllegalArgumentException` avant toute écriture). Refusé
     * pour une séance en cours ou terminée ; jamais de passage d'une séance simple à un triathlon ni l'inverse.
     */
    suspend fun updateMultisportCalculation(
        sessionId: Long,
        snapshot: SessionEntity,
        segments: List<SessionSegmentEntity>,
        resetSchedule: Boolean = false
    ): SessionUpdateResult {
        checkMultisport(snapshot, segments)
        return dao.updateMultisportCalculation(sessionId, snapshot, segments, resetSchedule)
    }

    /** Contrôles d'une séance multisport et de ses segments (ADR 014 § 1), avant toute écriture. */
    private fun checkMultisport(session: SessionEntity, segments: List<SessionSegmentEntity>) {
        require(session.format == SessionFormat.MULTISPORT) { "séance multisport attendue : ${session.format}" }
        require(segments.isNotEmpty()) { "séance multisport sans segment" }
        val positions = segments.map { it.position }
        require(positions.all { it in SessionSegmentEntity.POSITIONS } && positions.toSet().size == positions.size) {
            "positions de segment invalides : $positions"
        }
        // ADR 014 § 1 (architecte, 09/12/2026) : transition sans sport ni intensité, segment sportif avec les deux.
        segments.firstOrNull { !it.isConsistent() }?.let { segment ->
            throw IllegalArgumentException("segment incohérent en position ${segment.position} : $segment")
        }
    }

    /** Segments de la séance dans l'ordre de leur position (ticket 085-b) ; vide pour une séance simple. */
    suspend fun segments(sessionId: Long): List<SessionSegmentEntity> = dao.getSegments(sessionId)

    /** Comme [segments], observé. */
    fun observeSegments(sessionId: Long): Flow<List<SessionSegmentEntity>> = dao.observeSegments(sessionId)

    /**
     * Séance en cours d'un triathlon (ticket 085-e) : heure de début du segment [position] (epoch ms ; `null` : non
     * confirmé). `false` si le segment n'existe pas.
     */
    suspend fun setSegmentStartedAt(sessionId: Long, position: Int, startedAt: Long?): Boolean =
        dao.setSegmentStartedAt(sessionId, position, startedAt) > 0

    /** Décale de [byMs] l'heure de début des segments confirmés (reprise après une pause, ticket 085-e). */
    suspend fun shiftSegmentStarts(sessionId: Long, byMs: Long) {
        dao.shiftSegmentStarts(sessionId, byMs)
    }

    /**
     * Reprise d'un triathlon (ticket 085-e) : séance reprise et débuts de segment confirmés décalés de [pauseMs], en une
     * transaction.
     */
    suspend fun resumeTriathlon(session: SessionEntity, pauseMs: Long) = dao.resumeTriathlon(session, pauseMs)

    /**
     * Fin d'un triathlon (ticket 085-e), en une transaction : débuts confirmés décalés de la pause finale, prises
     * [missedIntakeIds] « Non confirmé » (si encore en attente ou notifiées), séance terminée ([session]).
     */
    suspend fun finishTriathlon(session: SessionEntity, finalPauseMs: Long, missedIntakeIds: List<Long>) =
        dao.finishTriathlon(session, finalPauseMs, missedIntakeIds)

    /** Efface l'heure de début de tous les segments (démarrage défait, ticket 085-e). */
    suspend fun clearSegmentStarts(sessionId: Long) {
        dao.clearSegmentStarts(sessionId)
    }

    /** Intervalle et rythme figés de chaque segment au démarrage d'un triathlon (ticket 085-e), en une transaction. */
    suspend fun freezeSegmentSchedules(sessionId: Long, schedules: Map<Int, SegmentSchedule>) =
        dao.freezeSegmentSchedules(sessionId, schedules)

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

    /**
     * Horaires d'un triathlon (ticket 085-d3) : comme [replaceSchedule], avec l'intervalle et le rythme de chaque segment
     * ([segmentSchedules] : position du segment → réglages) écrits dans `session_segment`, dans la même transaction ;
     * ceux de la séance restent `null`. Chaque prise porte son `segmentPosition`. `false` : séance absente, pas un
     * triathlon, ou plus `DRAFT`/`PLANNED` (BUG-052), rien n'est écrit.
     */
    suspend fun replaceMultisportSchedule(
        sessionId: Long,
        items: List<PlannedItem>,
        intakes: List<PlannedIntake>,
        segmentSchedules: Map<Int, SegmentSchedule>
    ): Boolean = dao.replaceMultisportSchedule(
        sessionId,
        items.toEntities(),
        intakes.map { it.itemIndex to it.intake },
        segmentSchedules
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

    /** Supprime le ressenti de la séance (ticket 106) ; la séance et ses prises restent. Sans ressenti : sans effet. */
    suspend fun deleteFeedback(sessionId: Long) = dao.deleteFeedback(sessionId)

    private fun List<PlannedItem>.toEntities(): List<SessionItemEntity> = map {
        SessionItemEntity(
            sessionId = 0,
            productId = it.productId,
            productSnapshotJson = it.snapshot.toJson(),
            quantity = it.quantity,
            segmentPosition = it.segmentPosition
        )
    }
}

package app.fuel.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.EDITABLE_SESSION_STATUSES
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.data.model.Stock
import app.fuel.data.model.UserProfile
import app.fuel.engine.Sport
import kotlinx.coroutines.flow.Flow

/** Accès aux séances, à leurs éléments, prises planifiées et ressentis. */
@Dao
abstract class SessionDao {
    // --- Séances ---

    @Insert
    abstract suspend fun insertSession(session: SessionEntity): Long

    @Update
    abstract suspend fun updateSession(session: SessionEntity)

    /** Supprime la séance et, en cascade, ses éléments, prises, ressenti (HIS-1 CA3) et segments (ticket 085-b). */
    @Query("DELETE FROM session WHERE id = :id")
    abstract suspend fun deleteSession(id: Long)

    @Query("UPDATE session SET status = :status WHERE id = :id")
    abstract suspend fun updateStatus(id: Long, status: SessionStatus)

    /** Intervalle des horaires des prises de la séance (ticket 014, BUG-027). */
    @Query("UPDATE session SET intakeIntervalMin = :minutes WHERE id = :id")
    abstract suspend fun updateIntakeInterval(id: Long, minutes: Int?)

    /** Rythme de la piste hydratation de la séance (ticket 028). */
    @Query("UPDATE session SET hydrationRhythmMin = :minutes WHERE id = :id")
    abstract suspend fun updateHydrationRhythm(id: Long, minutes: Int?)

    /** Historique (HIS-3 CA1), plus récentes d'abord ; [sport] `null` = tous ; période sur `plannedStartAt`. */
    @Query(
        """
        SELECT * FROM session
        WHERE (:sport IS NULL OR sport = :sport) AND plannedStartAt >= :fromMs AND plannedStartAt < :toMs
        ORDER BY plannedStartAt DESC, id DESC
        """
    )
    abstract fun observeSessions(sport: Sport?, fromMs: Long, toMs: Long): Flow<List<SessionEntity>>

    /**
     * Historique (HIS-3 CA1, ticket 016), plus récentes d'abord : séances terminées ou interrompues, et séances prévues
     * dont l'heure de fin prévue est passée sans démarrage (à enregistrer a posteriori, HIS-1 CA1). [sport] `null` =
     * tous ; [format] `null` = tous (ticket 085-f : `SINGLE` pour un sport, un triathlon n'apparaît pas sous « Vélo »,
     * `MULTISPORT` pour « Triathlon ») ; période sur le départ réel, sinon prévu (`>= fromMs`) ; [nowMs] = heure
     * courante.
     */
    @Transaction
    @Query(
        """
        SELECT * FROM session
        WHERE (:sport IS NULL OR sport = :sport) AND (:format IS NULL OR format = :format)
        AND COALESCE(startedAt, plannedStartAt) >= :fromMs
        AND (status IN ('DONE', 'ABANDONED')
             OR (status IN ('DRAFT', 'PLANNED') AND plannedStartAt + durationMin * 60000 <= :nowMs))
        ORDER BY COALESCE(startedAt, plannedStartAt) DESC, id DESC
        """
    )
    abstract fun observeHistory(
        sport: Sport?,
        fromMs: Long,
        nowMs: Long,
        format: SessionFormat?
    ): Flow<List<SessionDetails>>

    /** Au moins une séance triathlon enregistrée (option « Triathlon » du filtre de l'historique, ticket 085-f). */
    @Query("SELECT EXISTS(SELECT 1 FROM session WHERE format = 'MULTISPORT')")
    abstract fun observeHasMultisport(): Flow<Boolean>

    /**
     * Rappel de départ (ticket 126, ADR 015 § 2.2 A) : séances prévues (`PLANNED`) dont le départ est à partir de
     * [fromMs], et séance en cours ou en pause, avec leurs détails (plan, prises, segments). Observée par
     * l'application : toute écriture sur ces tables (création, déplacement, suppression, horaires, démarrage, fin)
     * émet une nouvelle liste.
     */
    @Transaction
    @Query(
        """
        SELECT * FROM session
        WHERE (status = 'PLANNED' AND plannedStartAt >= :fromMs) OR status IN ('RUNNING', 'PAUSED')
        ORDER BY plannedStartAt, id
        """
    )
    abstract fun observeDepartureCandidates(fromMs: Long): Flow<List<SessionDetails>>

    /** Même lecture que [observeDepartureCandidates], une fois (calcul du rappel de départ). */
    @Transaction
    @Query(
        """
        SELECT * FROM session
        WHERE (status = 'PLANNED' AND plannedStartAt >= :fromMs) OR status IN ('RUNNING', 'PAUSED')
        ORDER BY plannedStartAt, id
        """
    )
    abstract suspend fun getDepartureCandidates(fromMs: Long): List<SessionDetails>

    /** Séance en cours ou en pause, s'il y en a une (reprogrammation après redémarrage, ticket 015). */
    @Query("SELECT * FROM session WHERE status IN ('RUNNING', 'PAUSED') ORDER BY startedAt DESC LIMIT 1")
    abstract suspend fun getActiveSession(): SessionEntity?

    @Query("SELECT * FROM session WHERE id = :id")
    abstract suspend fun getSession(id: Long): SessionEntity?

    @Transaction
    @Query("SELECT * FROM session WHERE id = :id")
    abstract fun observeDetails(id: Long): Flow<SessionDetails?>

    @Transaction
    @Query("SELECT * FROM session WHERE id = :id")
    abstract suspend fun getDetails(id: Long): SessionDetails?

    /** Toutes les séances complètes, dans l'ordre chronologique (export, ticket 017). */
    @Transaction
    @Query("SELECT * FROM session ORDER BY plannedStartAt, id")
    abstract suspend fun getAllDetails(): List<SessionDetails>

    // --- Éléments et prises ---

    @Insert
    protected abstract suspend fun insertItem(item: SessionItemEntity): Long

    @Insert
    abstract suspend fun insertIntakes(intakes: List<ScheduledIntakeEntity>): List<Long>

    /** Éléments de la séance qu'aucune prise restante ne référence. */
    @Query(
        """
        DELETE FROM session_item WHERE sessionId = :sessionId
        AND id NOT IN (SELECT sessionItemId FROM scheduled_intake WHERE sessionItemId IS NOT NULL)
        """
    )
    protected abstract suspend fun deleteUnreferencedItemsOf(sessionId: Long)

    @Query("DELETE FROM scheduled_intake WHERE sessionId = :sessionId AND status = 'PENDING'")
    protected abstract suspend fun deletePendingIntakesOf(sessionId: Long)

    @Query("SELECT * FROM scheduled_intake WHERE sessionId = :sessionId ORDER BY plannedOffsetSec, id")
    abstract fun observeIntakes(sessionId: Long): Flow<List<ScheduledIntakeEntity>>

    @Query("SELECT * FROM scheduled_intake WHERE sessionId = :sessionId ORDER BY plannedOffsetSec, id")
    abstract suspend fun getIntakes(sessionId: Long): List<ScheduledIntakeEntity>

    @Query("SELECT * FROM scheduled_intake WHERE id = :id")
    abstract suspend fun getIntake(id: Long): ScheduledIntakeEntity?

    /** Déclenchement d'un rappel : n'agit que sur une prise encore `PENDING` ; retourne le nombre de lignes. */
    @Query(
        """
        UPDATE scheduled_intake SET status = 'FIRED', firedAtElapsed = :firedAtElapsed, firedAtWall = :firedAtWall
        WHERE id = :id AND status = 'PENDING'
        """
    )
    abstract suspend fun markFired(id: Long, firedAtElapsed: Long, firedAtWall: Long): Int

    @Query("UPDATE scheduled_intake SET status = :status, actedAt = :actedAt WHERE id = :id AND status != :status")
    protected abstract suspend fun writeIntakeStatus(id: Long, status: IntakeStatus, actedAt: Long?): Int

    /**
     * Action « Pris » / « Sauté » (RAP-1 CA4), ou correction depuis l'historique (HIS-1 CA3). Idempotente :
     * répéter la même action ne change rien (ni le statut ni `actedAt`). Retourne le nombre de lignes modifiées.
     * Le stock des produits de la prise suit le changement de statut, dans la même transaction ([syncStock]).
     */
    @Transaction
    open suspend fun updateIntakeStatus(id: Long, status: IntakeStatus, actedAt: Long?): Int {
        val before = getIntake(id) ?: return 0
        val changed = writeIntakeStatus(id, status, actedAt)
        if (changed > 0) syncStock(before, status)
        return changed
    }

    /**
     * Fin de séance : les prises encore en attente (`PENDING`) ou notifiées sans réponse (`FIRED`) deviennent
     * `MISSED`. Idempotente ; ne touche pas aux prises `TAKEN` / `SKIPPED`. Retourne le nombre de lignes.
     */
    @Query(
        "UPDATE scheduled_intake SET status = 'MISSED' WHERE sessionId = :sessionId AND status IN ('PENDING', 'FIRED')"
    )
    abstract suspend fun markMissed(sessionId: Long): Int

    @Query(
        """
        UPDATE scheduled_intake SET status = :status, actedAt = :actedAt
        WHERE id = :intakeId AND sessionId = :sessionId AND status != :status
        AND sessionId IN (SELECT id FROM session WHERE status IN ('DONE', 'ABANDONED'))
        """
    )
    protected abstract suspend fun writeCorrection(
        sessionId: Long,
        intakeId: Long,
        status: IntakeStatus,
        actedAt: Long?
    ): Int

    /**
     * Correction depuis la fiche d'historique (HIS-1 CA3, ticket 016) : n'agit que sur une prise de la séance
     * [sessionId] **terminée ou interrompue** (jamais pendant la séance, dont les rappels sont en cours) et dont le
     * statut change. Le stock suit, dans la même transaction (ticket 049). Retourne le nombre de lignes modifiées.
     */
    @Transaction
    open suspend fun correctIntake(sessionId: Long, intakeId: Long, status: IntakeStatus, actedAt: Long?): Int {
        val before = getIntake(intakeId) ?: return 0
        val changed = writeCorrection(sessionId, intakeId, status, actedAt)
        if (changed > 0) syncStock(before, status)
        return changed
    }

    @Query(
        """
        UPDATE scheduled_intake SET status = 'TAKEN', actedAt = :actedAt
        WHERE sessionId = :sessionId AND status != 'TAKEN'
        AND sessionId IN (SELECT id FROM session WHERE status IN ('DONE', 'ABANDONED'))
        """
    )
    protected abstract suspend fun writeAllTaken(sessionId: Long, actedAt: Long): Int

    /**
     * « Tout marquer pris » (ticket 016) : toutes les prises d'une séance terminée ou interrompue passent `TAKEN` ;
     * chacune décompte son stock (ticket 049), dans la même transaction. Retourne le nombre de prises modifiées.
     */
    @Transaction
    open suspend fun markAllTaken(sessionId: Long, actedAt: Long): Int {
        val before = getIntakes(sessionId).filter { it.status != IntakeStatus.TAKEN }
        val changed = writeAllTaken(sessionId, actedAt)
        // La condition sur la séance vaut pour toutes ses prises : aucune, ou toutes celles lues ci-dessus.
        if (changed > 0) before.forEach { syncStock(it, IntakeStatus.TAKEN) }
        return changed
    }

    // --- Stock des produits (ticket 049) ---

    /** Stock suivi d'un produit de l'utilisateur ; `null` si non suivi, générique ou absent. */
    @Query("SELECT stock FROM product WHERE id = :productId AND isBuiltIn = 0 AND type != 'DRINK'")
    protected abstract suspend fun stockOf(productId: Long): Double?

    @Query("UPDATE product SET stock = :stock WHERE id = :productId AND stock IS NOT NULL")
    protected abstract suspend fun writeStock(productId: Long, stock: Double)

    @Query("UPDATE scheduled_intake SET portionsJson = :portionsJson WHERE id = :intakeId")
    protected abstract suspend fun writePortions(intakeId: Long, portionsJson: String?)

    /**
     * Stock des produits d'une prise après le passage de son statut de `before.status` à [status] (ticket 049, CA4),
     * à appeler dans la transaction qui change le statut :
     * - vers `TAKEN` : chaque produit au stock suivi perd sa part, sans descendre sous 0 ; la quantité réellement
     *   retirée est notée dans la prise (`IntakePortion.deducted`) ;
     * - depuis `TAKEN` (Pas pris, Sauté, Annuler) : chaque produit récupère exactement ce qui lui avait été retiré.
     *
     * Idempotent : une part déjà décomptée ne l'est pas deux fois, une part non décomptée n'est jamais rendue. Un
     * produit sans stock suivi n'est pas décompté. Une prise sans parts (ajout manuel, enregistrée avant la v8) ne
     * touche à rien.
     */
    private suspend fun syncStock(before: ScheduledIntakeEntity, status: IntakeStatus) {
        val wasTaken = before.status == IntakeStatus.TAKEN
        val isTaken = status == IntakeStatus.TAKEN
        if (wasTaken == isTaken) return
        val portions = Stock.decode(before.portionsJson)
        if (portions.isEmpty()) return
        val updated = portions.map { portion ->
            if (isTaken) {
                if (portion.deducted != null) return@map portion
                val stock = stockOf(portion.productId) ?: return@map portion
                val deducted = Stock.deductible(stock, portion.quantity)
                writeStock(portion.productId, Stock.normalize(stock - deducted))
                portion.copy(deducted = deducted)
            } else {
                val deducted = portion.deducted ?: return@map portion
                // Stock effacé à la main entre-temps (plus suivi) : rien à rendre.
                stockOf(portion.productId)?.let { writeStock(portion.productId, Stock.normalize(it + deducted)) }
                portion.copy(deducted = null)
            }
        }
        if (updated != portions) writePortions(before.id, Stock.encode(updated))
    }

    /**
     * Remplace atomiquement la **partie à venir** du plan d'une séance, y compris en cours de séance (RAV-4 CA3) :
     * - seules les prises `PENDING` sont supprimées ; les prises `FIRED`, `TAKEN`, `SKIPPED`, `MISSED` et les
     *   ajouts manuels sont conservés (le réalisé ne change pas) ;
     * - seuls les éléments qu'aucune prise conservée ne référence sont supprimés ; les autres restent, avec leur
     *   instantané (l'appelant fournit dans [items] ce qui reste à emporter / à prendre).
     *
     * [intakes] associe chaque nouvelle prise à l'index de son élément dans [items] (`null` = prise sans
     * élément) ; les `id`/`sessionId`/`sessionItemId` fournis sont ignorés.
     */
    @Transaction
    open suspend fun replacePlan(
        sessionId: Long,
        items: List<SessionItemEntity>,
        intakes: List<Pair<Int?, ScheduledIntakeEntity>>
    ) {
        deletePendingIntakesOf(sessionId)
        deleteUnreferencedItemsOf(sessionId)
        val itemIds = items.map { insertItem(it.copy(id = 0, sessionId = sessionId)) }
        insertIntakes(
            intakes.map { (itemIndex, intake) ->
                intake.copy(id = 0, sessionId = sessionId, sessionItemId = itemIndex?.let { itemIds[it] })
            }
        )
    }

    /**
     * Horaires des prises enregistrés avec leur intervalle (ticket 014, BUG-027) et le rythme de la piste
     * hydratation (ticket 028), atomiquement. Seulement pour une séance `DRAFT`/`PLANNED` (BUG-052 : une séance
     * démarrée entre-temps garde ses prises, sur lesquelles ses rappels sont programmés) ; `false` sinon.
     */
    @Transaction
    open suspend fun replaceSchedule(
        sessionId: Long,
        items: List<SessionItemEntity>,
        intakes: List<Pair<Int?, ScheduledIntakeEntity>>,
        intervalMinutes: Int?,
        hydrationRhythmMinutes: Int? = null
    ): Boolean {
        val status = getSession(sessionId)?.status ?: return false
        if (status !in EDITABLE_SESSION_STATUSES) return false
        replacePlan(sessionId, items, intakes)
        updateIntakeInterval(sessionId, intervalMinutes)
        updateHydrationRhythm(sessionId, hydrationRhythmMinutes)
        return true
    }

    /**
     * Remplace l'instantané du calcul d'une séance `DRAFT`/`PLANNED` (ticket 023), **sur la même ligne** :
     * paramètres de la séance, entrée moteur, paramètres, détail, cibles et version du moteur viennent de
     * [snapshot] ; identifiant, statut, dates de déroulement, pauses et intervalle des horaires sont conservés.
     * Le plan (éléments) est toujours conservé ; [resetSchedule] supprime les prises `PENDING` (horaires à
     * recalculer, les besoins ayant changé). Séance en cours ou terminée : rien n'est modifié (CA4).
     */
    @Transaction
    open suspend fun updateCalculation(
        sessionId: Long,
        snapshot: SessionEntity,
        resetSchedule: Boolean
    ): SessionUpdateResult {
        val existing = getSession(sessionId) ?: return SessionUpdateResult.NOT_FOUND
        if (existing.status !in EDITABLE_SESSION_STATUSES) return SessionUpdateResult.NOT_EDITABLE
        // Ticket 085-d1 : jamais de changement de forme (séance simple <-> triathlon), revue QA du 085-b (remarque 3).
        require(snapshot.format == existing.format) {
            "changement de forme refusé : ${existing.format} -> ${snapshot.format}"
        }
        updateSession(
            snapshot.copy(
                id = existing.id,
                status = existing.status,
                startedAt = existing.startedAt,
                pausedAt = existing.pausedAt,
                endedAt = existing.endedAt,
                pausedTotalMs = existing.pausedTotalMs,
                intakeIntervalMin = existing.intakeIntervalMin,
                hydrationRhythmMin = existing.hydrationRhythmMin,
                sipRemindersEnabled = existing.sipRemindersEnabled
            )
        )
        if (resetSchedule) deletePendingIntakesOf(sessionId)
        return SessionUpdateResult.UPDATED
    }

    /** Supprime une séance seulement si elle est encore prévue (`DRAFT`/`PLANNED`) ; `true` si supprimée. */
    @Transaction
    open suspend fun deleteIfEditable(sessionId: Long): Boolean {
        val existing = getSession(sessionId) ?: return false
        if (existing.status !in EDITABLE_SESSION_STATUSES) return false
        deleteSession(sessionId)
        return true
    }

    /**
     * Séance faite sans le mode « Séance en cours », enregistrée a posteriori (HIS-1 CA1, ticket 016) : une séance
     * encore prévue (`DRAFT`/`PLANNED`) passe `DONE`, déroulée comme prévu (départ prévu, durée prévue, sans pause) ;
     * ses prises deviennent `MISSED` (« non confirmées »), à marquer « Pris » ensuite. `false` sinon (rien n'est fait).
     *
     * Comme au démarrage (ticket 015, I1), les réglages effectifs sont figés sur la séance : intervalle des prises et
     * rythme de la piste hydratation de la séance s'ils existent (rythme seulement s'il fait partie des choix),
     * sinon [intervalMin] / [hydrationRhythmMin] du profil ; option « gorgées » de la séance, sinon [sipReminders].
     */
    @Transaction
    open suspend fun recordAsDone(
        sessionId: Long,
        intervalMin: Int,
        hydrationRhythmMin: Int,
        sipReminders: Boolean
    ): Boolean {
        val existing = getSession(sessionId) ?: return false
        if (existing.status !in EDITABLE_SESSION_STATUSES) return false
        updateSession(
            existing.copy(
                status = SessionStatus.DONE,
                startedAt = existing.plannedStartAt,
                pausedAt = null,
                endedAt = existing.plannedStartAt + existing.durationMin * MS_PER_MINUTE,
                pausedTotalMs = 0,
                intakeIntervalMin = existing.intakeIntervalMin ?: intervalMin,
                hydrationRhythmMin = existing.hydrationRhythmMin
                    ?.takeIf { it in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN }
                    ?: hydrationRhythmMin,
                sipRemindersEnabled = existing.sipRemindersEnabled ?: sipReminders
            )
        )
        markMissed(sessionId)
        return true
    }

    /**
     * Suppression depuis l'historique (HIS-1 CA3, BUG-039) : refusée pour une séance en cours ou en pause, dont les
     * rappels et le service tournent. `true` si la séance a été supprimée.
     */
    @Transaction
    open suspend fun deleteIfNotActive(sessionId: Long): Boolean {
        val existing = getSession(sessionId) ?: return false
        if (existing.status == SessionStatus.RUNNING || existing.status == SessionStatus.PAUSED) return false
        deleteSession(sessionId)
        return true
    }

    /** Toutes les prises de la séance remises « en attente », sans trace de rappel ni d'action (BUG-155). */
    @Query(
        """
        UPDATE scheduled_intake SET status = 'PENDING', firedAtElapsed = NULL, firedAtWall = NULL, actedAt = NULL
        WHERE sessionId = :sessionId
        """
    )
    protected abstract suspend fun writeAllPending(sessionId: Long): Int

    /**
     * Annulation d'une séance démarrée par erreur (BUG-155, décision du porteur du 02/12/2026), atomiquement : une
     * séance `RUNNING` / `PAUSED` redevient `PLANNED` (même id), comme avant le démarrage :
     * - dates de démarrage, de pause et de fin effacées, cumul des pauses à zéro, option « gorgées » remise à `null`
     *   (« séance non démarrée ») ; intervalle et rythme d'hydratation, figés au démarrage, sont conservés ;
     * - toutes ses prises redeviennent `PENDING` (notification, « Pris », « Sauté », « Manquée » effacés) ; le stock
     *   retiré par une prise « Pris » est rendu ([syncStock], ticket 049) ;
     * - le plan (éléments) et les horaires des prises ne changent pas ; aucune entrée d'historique n'est créée ;
     * - triathlon (ticket 085-e) : l'heure de début de chaque segment est effacée (aucun segment confirmé).
     *
     * `false` si la séance n'existe pas ou n'est ni en cours ni en pause (rien n'est modifié).
     */
    @Transaction
    open suspend fun cancelStart(sessionId: Long): Boolean {
        val existing = getSession(sessionId) ?: return false
        if (existing.status != SessionStatus.RUNNING && existing.status != SessionStatus.PAUSED) return false
        clearSegmentStarts(sessionId)
        updateSession(
            existing.copy(
                status = SessionStatus.PLANNED,
                startedAt = null,
                pausedAt = null,
                endedAt = null,
                pausedTotalMs = 0,
                sipRemindersEnabled = null
            )
        )
        val taken = getIntakes(sessionId).filter { it.status == IntakeStatus.TAKEN }
        writeAllPending(sessionId)
        taken.forEach { syncStock(it, IntakeStatus.PENDING) }
        return true
    }

    /** Crée une séance avec ses éléments et son échéancier, atomiquement ; retourne son identifiant. */
    @Transaction
    open suspend fun insertSessionWithPlan(
        session: SessionEntity,
        items: List<SessionItemEntity>,
        intakes: List<Pair<Int?, ScheduledIntakeEntity>>
    ): Long {
        val id = insertSession(session.copy(id = 0))
        replacePlan(id, items, intakes)
        return id
    }

    // --- Segments d'une séance multisport (ticket 085-b, ADR 014 § 1) ---

    @Insert
    protected abstract suspend fun insertSegments(segments: List<SessionSegmentEntity>): List<Long>

    /** Segments de la séance dans l'ordre de `position` ; liste vide pour une séance simple. */
    @Query("SELECT * FROM session_segment WHERE sessionId = :sessionId ORDER BY position")
    abstract suspend fun getSegments(sessionId: Long): List<SessionSegmentEntity>

    /** Comme [getSegments], observé. */
    @Query("SELECT * FROM session_segment WHERE sessionId = :sessionId ORDER BY position")
    abstract fun observeSegments(sessionId: Long): Flow<List<SessionSegmentEntity>>

    @Query("DELETE FROM session_segment WHERE sessionId = :sessionId")
    protected abstract suspend fun deleteSegmentsOf(sessionId: Long)

    /**
     * « Mettre à jour » un triathlon (ticket 085-d1, revue de l'architecte du 085-d § 7), **dans une même transaction** :
     * instantané du calcul remplacé comme [updateCalculation] (plan gardé, prises `PENDING` supprimées si
     * [resetSchedule]) et les segments remplacés par [segments]. Séance absente, plus modifiable, ou pas un triathlon :
     * rien n'est écrit. Ticket 085-d3 : l'intervalle et le rythme choisis pour chaque segment sont gardés (lus dans le
     * segment enregistré à la même position), comme [updateCalculation] garde ceux d'une séance simple.
     */
    @Transaction
    open suspend fun updateMultisportCalculation(
        sessionId: Long,
        snapshot: SessionEntity,
        segments: List<SessionSegmentEntity>,
        resetSchedule: Boolean
    ): SessionUpdateResult {
        val result = updateCalculation(sessionId, snapshot, resetSchedule)
        if (result != SessionUpdateResult.UPDATED) return result
        val previous = getSegments(sessionId).associateBy { it.position }
        deleteSegmentsOf(sessionId)
        insertSegments(
            segments.map { segment ->
                val kept = previous[segment.position]?.takeIf { it.sport == segment.sport }
                segment.copy(
                    id = 0,
                    sessionId = sessionId,
                    intakeIntervalMin = kept?.intakeIntervalMin,
                    hydrationRhythmMin = kept?.hydrationRhythmMin
                )
            }
        )
        return result
    }

    // --- Séance en cours d'un triathlon (ticket 085-e, ADR 014 § 4) ---

    /** Pose l'heure de début (epoch ms, `null` : non confirmé) du segment [position] ; nombre de lignes modifiées. */
    @Query("UPDATE session_segment SET startedAt = :startedAt WHERE sessionId = :sessionId AND position = :position")
    abstract suspend fun setSegmentStartedAt(sessionId: Long, position: Int, startedAt: Long?): Int

    /**
     * Décale de [byMs] l'heure de début de chaque segment déjà confirmé (reprise après une pause : même convention que
     * l'heure prévue des prises, `startedAt + pausedTotalMs + décalage`).
     */
    @Query(
        "UPDATE session_segment SET startedAt = startedAt + :byMs WHERE sessionId = :sessionId AND startedAt IS NOT NULL"
    )
    abstract suspend fun shiftSegmentStarts(sessionId: Long, byMs: Long): Int

    /**
     * Reprise d'un triathlon après une pause (ticket 085-e, défaut D2 de la QA), en une transaction : la séance reprise
     * ([session], `pausedTotalMs` augmenté de la pause) et les débuts de segment confirmés décalés de [pauseMs].
     */
    @Transaction
    open suspend fun resumeTriathlon(session: SessionEntity, pauseMs: Long) {
        updateSession(session)
        if (pauseMs != 0L) shiftSegmentStarts(session.id, pauseMs)
    }

    /**
     * Fin d'un triathlon (ticket 085-e, défauts D2 et D3 de la QA), en une transaction : débuts de segment confirmés
     * décalés de la pause finale [finalPauseMs] (arrêt en pause), prises [missedIntakeIds] encore en attente ou
     * notifiées passées `MISSED` (les autres prises restent telles quelles, BUG-208), puis la séance terminée
     * ([session]).
     */
    @Transaction
    open suspend fun finishTriathlon(session: SessionEntity, finalPauseMs: Long, missedIntakeIds: List<Long>) {
        if (finalPauseMs != 0L) shiftSegmentStarts(session.id, finalPauseMs)
        if (missedIntakeIds.isNotEmpty()) markIntakesMissed(session.id, missedIntakeIds)
        updateSession(session)
    }

    /** Comme [markMissed], limité aux prises [intakeIds] de la séance. */
    @Query(
        "UPDATE scheduled_intake SET status = 'MISSED' WHERE sessionId = :sessionId AND id IN (:intakeIds) " +
            "AND status IN ('PENDING', 'FIRED')"
    )
    abstract suspend fun markIntakesMissed(sessionId: Long, intakeIds: List<Long>): Int

    /** Efface l'heure de début de tous les segments de la séance (aucun segment confirmé). */
    @Query("UPDATE session_segment SET startedAt = NULL WHERE sessionId = :sessionId")
    abstract suspend fun clearSegmentStarts(sessionId: Long): Int

    /**
     * Réglages des rappels figés au démarrage d'un triathlon (ticket 085-e, comme I1 du ticket 015 pour une séance
     * simple) : intervalle et rythme effectifs de chaque segment ([schedules] : position → réglages), en une transaction.
     */
    @Transaction
    open suspend fun freezeSegmentSchedules(sessionId: Long, schedules: Map<Int, SegmentSchedule>) {
        schedules.forEach { (position, settings) ->
            updateSegmentSchedule(sessionId, position, settings.intakeIntervalMin, settings.hydrationRhythmMin)
        }
    }

    @Query(
        "UPDATE session_segment SET intakeIntervalMin = :intervalMinutes, hydrationRhythmMin = :rhythmMinutes " +
            "WHERE sessionId = :sessionId AND position = :position"
    )
    protected abstract suspend fun updateSegmentSchedule(
        sessionId: Long,
        position: Int,
        intervalMinutes: Int?,
        rhythmMinutes: Int?
    ): Int

    /**
     * Horaires d'un triathlon (ticket 085-d3, revue de l'architecte du 085-d § 6), **dans une même transaction** : comme
     * [replaceSchedule], mais l'intervalle et le rythme de chaque segment vont dans son segment ([segmentSchedules] :
     * position → réglages) ; ceux de la séance restent `null`. Seulement pour une séance `MULTISPORT` encore
     * `DRAFT`/`PLANNED` (BUG-052) ; `false` sinon, rien n'est écrit.
     */
    @Transaction
    open suspend fun replaceMultisportSchedule(
        sessionId: Long,
        items: List<SessionItemEntity>,
        intakes: List<Pair<Int?, ScheduledIntakeEntity>>,
        segmentSchedules: Map<Int, SegmentSchedule>
    ): Boolean {
        val session = getSession(sessionId) ?: return false
        if (session.status !in EDITABLE_SESSION_STATUSES || session.format != SessionFormat.MULTISPORT) return false
        replacePlan(sessionId, items, intakes)
        updateIntakeInterval(sessionId, null)
        updateHydrationRhythm(sessionId, null)
        segmentSchedules.forEach { (position, settings) ->
            updateSegmentSchedule(sessionId, position, settings.intakeIntervalMin, settings.hydrationRhythmMin)
        }
        return true
    }

    /**
     * Crée une séance multisport avec ses segments, ses éléments et son échéancier, **dans une même transaction** ;
     * retourne son identifiant. Les `id`/`sessionId` des [segments] sont ignorés. Une contrainte violée (deux segments
     * à la même position…) annule tout : ni séance, ni segment, ni plan.
     */
    @Transaction
    open suspend fun insertMultisportSessionWithPlan(
        session: SessionEntity,
        segments: List<SessionSegmentEntity>,
        items: List<SessionItemEntity>,
        intakes: List<Pair<Int?, ScheduledIntakeEntity>>
    ): Long {
        val id = insertSessionWithPlan(session, items, intakes)
        insertSegments(segments.map { it.copy(id = 0, sessionId = id) })
        return id
    }

    // --- Ressenti ---

    @Upsert
    abstract suspend fun upsertFeedback(feedback: FeedbackEntity)

    @Query("DELETE FROM feedback WHERE sessionId = :sessionId")
    abstract suspend fun deleteFeedback(sessionId: Long)

    private companion object {
        const val MS_PER_MINUTE = 60_000L
    }
}

package app.fuel.feature.history

import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import app.fuel.engine.schedule.HydrationTrack
import java.time.Clock
import java.time.LocalDate

/** Situation d'une séance de l'historique. */
enum class RecordKind {
    /** Terminée (mode « Séance en cours » ou enregistrée a posteriori). */
    DONE,

    /** Interrompue (séance restaurée d'un autre appareil, ticket 015). */
    ABANDONED,

    /** Prévue, heure de fin passée, jamais démarrée : à enregistrer a posteriori (HIS-1 CA1). */
    NOT_STARTED
}

/**
 * Prévu et réalisé d'un nutriment pour une séance (HIS-3 CA2).
 *
 * @property planned plan de la séance : toutes les prises + boisson prévue (piste du 028).
 * @property realized réalisé : prises « Pris » ([taken], déclaratif) + [estimatedDrink].
 * @property estimatedDrink part de la boisson **estimée** au rythme prévu sur la durée réelle (décision du porteur du
 * 29/11 : l'appli prescrit, elle ne contrôle pas ; pas de confirmation de boisson). À libeller « estimé ».
 * @property byThirst aucun plan pour ce nutriment (sortie courte, « à la soif », ticket 028) : ni prévu ni écart.
 */
data class NutrientRecord(
    val planned: Double,
    val taken: Double,
    val estimatedDrink: Double,
    val byThirst: Boolean = false
) {
    val realized: Double get() = taken + estimatedDrink
}

/**
 * Fiche d'une séance de l'historique (HIS-1, HIS-3) : prévu vs réalisé, calculé à chaque lecture (jamais stocké,
 * architecture §5.2).
 *
 * @property actualMinutes durée réelle hors pauses ; durée prévue si la séance n'a pas de début et de fin connus.
 * @property hasPlan la séance a des prises ou une boisson prévue.
 * @property drinkPlanned une boisson est prévue en continu (piste du 028) : le réalisé en contient une estimation.
 */
data class SessionRecord(
    val session: SessionEntity,
    val kind: RecordKind,
    val actualMinutes: Double,
    val intakes: List<ScheduledIntakeEntity>,
    val carbs: NutrientRecord,
    val water: NutrientRecord,
    val sodium: NutrientRecord,
    val hasPlan: Boolean,
    val drinkPlanned: Boolean,
    val feedback: FeedbackEntity?
) {
    val takenCount: Int get() = intakes.count { it.status == IntakeStatus.TAKEN }

    /** Prises à corriger depuis la fiche : séance terminée ou interrompue seulement (jamais en cours). */
    val correctable: Boolean get() = kind != RecordKind.NOT_STARTED

    /** Glucides réalisés par heure de séance réelle ; `null` si la durée est nulle. */
    val realizedCarbsPerHour: Double?
        get() = if (actualMinutes > 0) carbs.realized / (actualMinutes / MINUTES_PER_HOUR) else null

    /** Départ réel, sinon prévu (epoch ms). */
    val startMs: Long get() = session.startedAt ?: session.plannedStartAt

    private companion object {
        const val MINUTES_PER_HOUR = 60.0
    }
}

/** Calculs de l'historique, purs et testés en JVM. */
object HistoryModel {
    private const val MS_PER_MINUTE = 60_000.0

    fun kindOf(session: SessionEntity): RecordKind = when (session.status) {
        SessionStatus.DONE -> RecordKind.DONE
        SessionStatus.ABANDONED -> RecordKind.ABANDONED
        else -> RecordKind.NOT_STARTED
    }

    /** Durée réelle (min) hors pauses ; durée prévue sans début ou sans fin connus. */
    fun actualMinutes(session: SessionEntity): Double {
        val started = session.startedAt
        val ended = session.endedAt
        if (started == null || ended == null) return session.durationMin.toDouble()
        return ((ended - started - session.pausedTotalMs) / MS_PER_MINUTE).coerceAtLeast(0.0)
    }

    /**
     * Prévu vs réalisé (HIS-1 CA2, HIS-3 CA2). Réalisé = somme des lignes `TAKEN` (totaux **de chaque ligne**, jamais
     * via `sessionItemId`, note du ticket 014) + boisson prévue au prorata de la durée réelle (bornée à la durée
     * prévue), marquée comme estimation. Une séance non démarrée n'a aucun réalisé.
     *
     * @param hydration piste hydratation de la séance (`LiveReminders.hydrationOf`) ; non prévue ⇒ ignorée.
     */
    fun recordOf(details: SessionDetails, hydration: HydrationTrack?): SessionRecord {
        val session = details.session
        val kind = kindOf(session)
        val intakes = details.orderedIntakes()
        val track = hydration?.takeIf { it.planned }
        val minutes = actualMinutes(session)
        val fraction = when {
            kind == RecordKind.NOT_STARTED -> 0.0
            session.durationMin > 0 -> (minutes / session.durationMin).coerceIn(0.0, 1.0)
            else -> 0.0
        }
        // Séance non démarrée : aucun réalisé, quels que soient les statuts (à enregistrer d'abord comme faite).
        val taken = when (kind) {
            RecordKind.NOT_STARTED -> emptyList()
            else -> intakes.filter { it.status == IntakeStatus.TAKEN }
        }
        fun nutrient(of: (ScheduledIntakeEntity) -> Double, drink: Double, canBeByThirst: Boolean): NutrientRecord {
            val planned = intakes.sumOf(of) + drink
            return NutrientRecord(
                planned = planned,
                taken = taken.sumOf(of),
                estimatedDrink = drink * fraction,
                // Même règle que la séance en cours (décision du 29/11) : sans boisson prévue ni prise qui en apporte,
                // l'eau et le sodium sont « à la soif ».
                byThirst = canBeByThirst && track == null && intakes.none { of(it) > 0.0 }
            )
        }
        return SessionRecord(
            session = session,
            kind = kind,
            actualMinutes = minutes,
            intakes = intakes,
            carbs = nutrient({ it.carbsG }, track?.carbsGrams ?: 0.0, canBeByThirst = false),
            water = nutrient({ it.waterMl }, track?.totalMl ?: 0.0, canBeByThirst = true),
            sodium = nutrient({ it.sodiumMg }, track?.sodiumMg ?: 0.0, canBeByThirst = true),
            hasPlan = intakes.isNotEmpty() || track != null,
            drinkPlanned = track != null,
            feedback = details.feedback
        )
    }
}

/** Période du filtre de l'historique (HIS-3 CA1), comptée en jours entiers jusqu'à aujourd'hui inclus. */
enum class HistoryPeriod {
    WEEK,
    MONTH,
    QUARTER,
    YEAR,
    ALL;

    /** Début de la période (epoch ms) dans le fuseau de [clock] ; 0 pour [ALL]. */
    fun fromMs(clock: Clock): Long {
        val today = LocalDate.now(clock)
        val first = when (this) {
            WEEK -> today.minusDays(6)
            MONTH -> today.minusDays(29)
            QUARTER -> today.minusMonths(3)
            YEAR -> today.minusYears(1)
            ALL -> return 0L
        }
        return first.atStartOfDay(clock.zone).toInstant().toEpochMilli()
    }
}

/** Filtres de l'historique : [sport] `null` = tous les sports. */
data class HistoryFilters(val sport: Sport? = null, val period: HistoryPeriod = HistoryPeriod.ALL)

/**
 * Saisie du ressenti (HIS-2 CA1) : énergie et confort digestif de 1 à 5, symptômes cochés, note libre facultative.
 * Pensé pour ≤ 30 s (CA2) : deux appuis suffisent pour enregistrer, aucun clavier obligatoire.
 */
data class FeedbackForm(
    val energy: Int? = null,
    val digestiveComfort: Int? = null,
    val symptoms: Set<Symptom> = emptySet(),
    val comment: String = ""
) {
    /** Les deux notes sont choisies et la note libre ne dépasse pas [COMMENT_MAX_LENGTH]. */
    val canSave: Boolean
        get() = energy in SCALE && digestiveComfort in SCALE && comment.length <= COMMENT_MAX_LENGTH

    fun toggle(symptom: Symptom): FeedbackForm =
        copy(symptoms = if (symptom in symptoms) symptoms - symptom else symptoms + symptom)

    /** Ressenti à enregistrer, `null` si incomplet ; note vide ⇒ `null` ; [createdAt] conservé à la modification. */
    fun toEntity(sessionId: Long, createdAt: Long): FeedbackEntity? {
        if (!canSave) return null
        return FeedbackEntity(
            sessionId = sessionId,
            energy = energy ?: return null,
            digestiveComfort = digestiveComfort ?: return null,
            symptoms = symptoms,
            comment = comment.trim().takeIf { it.isNotEmpty() },
            createdAt = createdAt
        )
    }

    companion object {
        val SCALE: IntRange = 1..5
        const val COMMENT_MAX_LENGTH: Int = 500

        /** Formulaire pré-rempli depuis un ressenti enregistré (modification) ; vide sinon. */
        fun of(feedback: FeedbackEntity?): FeedbackForm = feedback?.let {
            FeedbackForm(
                energy = it.energy.takeIf { value -> value in SCALE },
                digestiveComfort = it.digestiveComfort.takeIf { value -> value in SCALE },
                symptoms = it.symptoms,
                comment = it.comment.orEmpty()
            )
        } ?: FeedbackForm()
    }
}

package app.fuel.feature.history

import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.CompanionStop
import app.fuel.engine.Sport
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.session.AfterAdvice
import app.fuel.reminders.LiveSegment
import app.fuel.reminders.SegmentTimeline
import java.time.Clock
import java.time.LocalDate
import kotlin.math.roundToLong

/** Situation d'une séance de l'historique. */
enum class RecordKind {
    /**
     * Terminée (mode « Séance en cours » ou enregistrée a posteriori) ; aussi une séance prévue passée d'un sport sans
     * rappel pendant l'effort (natation, BUG-208) : rien n'était à démarrer, l'appli prescrit sans contrôler.
     */
    DONE,

    /** Interrompue (séance restaurée d'un autre appareil, ticket 015) : fin réelle inconnue. */
    ABANDONED,

    /**
     * Prévue, heure de fin passée, jamais démarrée : à enregistrer a posteriori (HIS-1 CA1). Jamais pour un sport sans
     * rappel pendant l'effort (BUG-208).
     */
    NOT_STARTED,

    /**
     * En cours ou en pause (BUG-039) : fiche ouverte avant le démarrage depuis l'accueil. Ni correction, ni
     * enregistrement a posteriori, ni suppression : elle se suit sur l'écran « Séance en cours ».
     */
    IN_PROGRESS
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
    val feedback: FeedbackEntity?,
    /** Aucune prise pendant la séance (ticket 084-f, CA6) ; renseigné pour la fiche seulement. */
    val nothingDuring: Boolean = false,
    /** Conseils « Après » du moteur (BUG-208, maquette 084-a § 5) ; renseignés pour la fiche seulement. */
    val afterAdvice: List<AfterAdvice> = emptyList(),
    /** Récupération CAL-3 lue dans le calcul refait (« 24 à 30 g de glucides ») ; fiche seulement. */
    val recovery: RecoveryAdvice? = null,
    /**
     * Arrêts du plan d'un sport sans rappel (ticket 084-j, note du 084-g) : contenu de chaque prise lu dans ses
     * produits (« 125 mL de boisson + 1 gel »), dans l'ordre de [intakes] ; vide pour un sport dont les prises sont
     * suivies.
     */
    val stops: List<CompanionStop> = emptyList()
) {
    val takenCount: Int get() = intakes.count { it.status == IntakeStatus.TAKEN }

    /** Prises et ressenti gérables depuis la fiche : séance terminée ou interrompue seulement (jamais en cours). */
    val correctable: Boolean get() = kind == RecordKind.DONE || kind == RecordKind.ABANDONED

    /**
     * Prises suivies pendant l'effort (« Pris » / « Sauté », réalisé) : faux pour un sport sans rappel (ticket 084-g,
     * CA9 : natation) ; la fiche montre alors le prévu, sans « Marquer pris » ni jauges réalisé / prévu.
     */
    val tracksIntakes: Boolean get() = session.sport.remindersDuringEffort

    /** « Marquer pris » proposé : séance terminée ou interrompue dont les prises sont suivies. */
    val intakesCorrectable: Boolean get() = correctable && tracksIntakes

    /** Suppression proposée par la fiche : jamais pour une séance en cours (BUG-039). */
    val deletable: Boolean get() = kind != RecordKind.IN_PROGRESS

    /**
     * Glucides réalisés par heure de séance réelle, seulement pour une séance terminée de durée non nulle : `null` pour
     * une séance interrompue (fin réelle inconnue, BUG-038), non démarrée ou en cours.
     */
    val realizedCarbsPerHour: Double?
        get() = if (kind == RecordKind.DONE && actualMinutes > 0) {
            carbs.realized / (actualMinutes / MINUTES_PER_HOUR)
        } else {
            null
        }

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

        SessionStatus.RUNNING, SessionStatus.PAUSED -> RecordKind.IN_PROGRESS

        // BUG-208 : sport sans rappel pendant l'effort (natation), rien n'était à démarrer ni à cocher.
        SessionStatus.DRAFT, SessionStatus.PLANNED ->
            if (session.sport.remindersDuringEffort) RecordKind.NOT_STARTED else RecordKind.DONE
    }

    /**
     * Durée réelle (min) hors pauses ; durée prévue sans début ou sans fin connus. Séance interrompue (BUG-038) : sa
     * fin enregistrée est l'heure de la restauration, pas celle de l'activité ; la durée est bornée à la durée prévue.
     */
    fun actualMinutes(session: SessionEntity): Double {
        val started = session.startedAt
        val ended = session.endedAt
        if (started == null || ended == null) return session.durationMin.toDouble()
        val minutes = ((ended - started - session.pausedTotalMs) / MS_PER_MINUTE).coerceAtLeast(0.0)
        return if (session.status == SessionStatus.ABANDONED) {
            minutes.coerceAtMost(session.durationMin.toDouble())
        } else {
            minutes
        }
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
        val minutes = actualMinutes(session)
        val drinks = listOfNotNull(
            hydration?.takeIf { it.planned }?.let { DrinkShare(it, sessionFraction(session, kind, minutes)) }
        )
        return recordOf(details, kind, minutes, drinks)
    }

    /**
     * Prévu vs réalisé d'un triathlon (BUG-216) : même règle que [recordOf] pour une séance simple, avec la boisson
     * prévue de **chaque segment** ([hydrationByLeg], position → piste, `LiveReminders.triathlonHydrationOf`) dans le
     * prévu, et dans le réalisé estimée au rythme prévu du segment sur le temps réellement passé dans ce segment (axe
     * [SegmentTimeline] de la séance en cours : appuis « Je pars à vélo » / « Je pars courir », passages automatiques,
     * pauses), bornée à sa durée prévue. Segment introuvable sur l'axe : part de la séance entière, comme une séance
     * simple. Piste non prévue (segment court, sans boisson) ignorée, comme pour une séance simple.
     */
    fun triathlonRecordOf(details: SessionDetails, hydrationByLeg: Map<Int, HydrationTrack>): SessionRecord {
        val session = details.session
        val kind = kindOf(session)
        val minutes = actualMinutes(session)
        val whole = sessionFraction(session, kind, minutes)
        val timeline = SegmentTimeline.of(session, details.segments)
        val elapsedMs = (minutes * MS_PER_MINUTE).roundToLong()
        val drinks = hydrationByLeg.entries.sortedBy { it.key }.filter { it.value.planned }.map { (position, track) ->
            val segment = timeline?.segment(position)
            val fraction = when {
                !finished(kind) -> 0.0
                segment == null -> whole
                else -> segmentFraction(segment, elapsedMs)
            }
            DrinkShare(track, fraction)
        }
        return recordOf(details, kind, minutes, drinks)
    }

    /** Boisson prévue en continu d'une partie de la séance ([track]) et part faite de cette partie (0 à 1). */
    private data class DrinkShare(val track: HydrationTrack, val fraction: Double)

    /** Séance terminée ou interrompue : la boisson s'estime seulement après la fin. */
    private fun finished(kind: RecordKind) = kind != RecordKind.NOT_STARTED && kind != RecordKind.IN_PROGRESS

    /** Part faite de la séance : durée réelle sur durée prévue, bornée ; 0 avant la fin de la séance. */
    private fun sessionFraction(session: SessionEntity, kind: RecordKind, minutes: Double): Double = when {
        // Pas d'estimation de boisson avant la fin de la séance.
        !finished(kind) -> 0.0

        session.durationMin > 0 -> (minutes / session.durationMin).coerceIn(0.0, 1.0)

        else -> 0.0
    }

    /** Part faite d'un segment : temps passé dedans jusqu'à [elapsedMs] (fin de la séance), sur sa durée prévue. */
    private fun segmentFraction(segment: LiveSegment, elapsedMs: Long): Double {
        if (segment.durationMs <= 0L) return 0.0
        val spent = (minOf(elapsedMs, segment.endMs) - segment.startMs).coerceAtLeast(0L)
        return (spent.toDouble() / segment.durationMs).coerceIn(0.0, 1.0)
    }

    private fun recordOf(
        details: SessionDetails,
        kind: RecordKind,
        minutes: Double,
        drinks: List<DrinkShare>
    ): SessionRecord {
        val session = details.session
        val intakes = details.orderedIntakes()
        // Séance non démarrée : aucun réalisé, quels que soient les statuts (à enregistrer d'abord comme faite).
        val taken = when (kind) {
            RecordKind.NOT_STARTED -> emptyList()
            else -> intakes.filter { it.status == IntakeStatus.TAKEN }
        }
        fun nutrient(
            of: (ScheduledIntakeEntity) -> Double,
            drink: (HydrationTrack) -> Double,
            canBeByThirst: Boolean
        ): NutrientRecord = NutrientRecord(
            planned = intakes.sumOf(of) + drinks.sumOf { drink(it.track) },
            taken = taken.sumOf(of),
            estimatedDrink = drinks.sumOf { drink(it.track) * it.fraction },
            // Même règle que la séance en cours (décision du 29/11) : sans boisson prévue ni prise qui en apporte,
            // l'eau et le sodium sont « à la soif ».
            byThirst = canBeByThirst && drinks.isEmpty() && intakes.none { of(it) > 0.0 }
        )
        return SessionRecord(
            session = session,
            kind = kind,
            actualMinutes = minutes,
            intakes = intakes,
            carbs = nutrient({ it.carbsG }, { it.carbsGrams }, canBeByThirst = false),
            water = nutrient({ it.waterMl }, { it.totalMl }, canBeByThirst = true),
            sodium = nutrient({ it.sodiumMg }, { it.sodiumMg }, canBeByThirst = true),
            hasPlan = intakes.isNotEmpty() || drinks.isNotEmpty(),
            drinkPlanned = drinks.isNotEmpty(),
            feedback = details.feedback,
            stops = if (session.sport.remindersDuringEffort) emptyList() else CompanionPlanModel.stops(details)
        )
    }
}

/** Ligne « Après » de la fiche (BUG-208) : conseil du moteur ou récupération CAL-3 (grammes lus dans le calcul). */
sealed interface RecordAfterRow {
    data class Advice(val advice: AfterAdvice) : RecordAfterRow

    data class Recovery(val recovery: RecoveryAdvice) : RecordAfterRow
}

/** Lignes « Après » de la fiche, dans l'ordre du résultat (`ResultScreenModel.afterRows`) ; pur, testé en JVM. */
object RecordAfterAdvice {
    /**
     * Conseils « Après » du moteur, la récupération placée avant le repas habituel (sinon à la fin) quand ses grammes
     * sont connus ; vide si le moteur ne rend aucun conseil « après » (règles communes : vélo, course, trail).
     */
    fun rows(record: SessionRecord): List<RecordAfterRow> {
        if (record.afterAdvice.isEmpty()) return emptyList()
        val recovery = record.recovery?.let(RecordAfterRow::Recovery)
        val rows = record.afterAdvice.flatMap { advice ->
            if (advice == AfterAdvice.USUAL_MEAL) {
                listOfNotNull(recovery, RecordAfterRow.Advice(advice))
            } else {
                listOf(RecordAfterRow.Advice(advice))
            }
        }
        return if (recovery == null || recovery in rows) rows else rows + recovery
    }
}

/**
 * Période du filtre de l'historique (HIS-3 CA1), en jours entiers jusqu'à aujourd'hui inclus. Toutes les périodes
 * suivent la même règle : « 7 jours » commence à aujourd'hui − 6, « 3 mois » au lendemain du même jour il y a 3 mois
 * (`minusMonths(3).plusDays(1)`), « 1 an » au lendemain du même jour il y a un an.
 */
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
            QUARTER -> today.minusMonths(3).plusDays(1)
            YEAR -> today.minusYears(1).plusDays(1)
            ALL -> return 0L
        }
        return first.atStartOfDay(clock.zone).toInstant().toEpochMilli()
    }
}

/**
 * Filtres de l'historique : [sport] `null` = tous les sports ; [triathlon] (ticket 085-f) = les seuls triathlons,
 * [sport] alors `null`. Un sport ne retient que les séances simples : un triathlon (dont `session.sport` = vélo)
 * n'apparaît pas sous « Vélo ».
 */
data class HistoryFilters(
    val sport: Sport? = null,
    val period: HistoryPeriod = HistoryPeriod.ALL,
    val triathlon: Boolean = false
) {
    /** Option choisie dans la rangée des sports. */
    val sportChoice: HistorySportChoice get() = HistorySportChoice(sport.takeUnless { triathlon }, triathlon)

    /** Sport demandé à la requête (`null` = tous). */
    val querySport: Sport? get() = sport.takeUnless { triathlon }

    /** Format demandé à la requête : `MULTISPORT` pour « Triathlon », `SINGLE` pour un sport, `null` pour « Tous ». */
    val queryFormat: SessionFormat?
        get() = when {
            triathlon -> SessionFormat.MULTISPORT
            sport != null -> SessionFormat.SINGLE
            else -> null
        }
}

/** Option de la rangée des sports de l'historique : « Tous », un sport, ou « Triathlon » (ticket 085-f). */
data class HistorySportChoice(val sport: Sport? = null, val triathlon: Boolean = false)

/**
 * Saisie du ressenti (HIS-2 CA1, ticket 034) : effort perçu (1–5), forme à la fin (1–5), digestion (1–4), symptômes
 * cochés, note libre facultative. Aucune présélection : une digestion « Rien à signaler » par défaut enregistrerait un
 * « aucun trouble » jamais déclaré. Pensé pour ≤ 30 s (CA5) : 3 choix + « Enregistrer », aucun clavier obligatoire.
 * Ticket 099 : chaque question est facultative ; une question sans réponse s'enregistre vide (`null`), jamais devinée.
 *
 * @property legacyDigestiveComfort ancien confort digestif 1–5 d'un ressenti saisi avant le ticket 034, montré pour
 * mémoire sous la question « digestion » ; jamais converti, remplacé par la nouvelle réponse à l'enregistrement.
 */
data class FeedbackForm(
    val effort: Int? = null,
    val form: Int? = null,
    val digestion: Int? = null,
    val legacyDigestiveComfort: Int? = null,
    val symptoms: Set<Symptom> = emptySet(),
    val comment: String = ""
) {
    /**
     * Au moins une information donnée (ticket 099) : une réponse dans l'échelle d'une question, un symptôme coché ou
     * une note non vide. L'ancien confort digestif seul n'en est pas une (ce n'est pas une saisie).
     */
    val hasAnswer: Boolean
        get() = FeedbackScale.entries.any { it.accepts(valueOf(it)) } ||
            symptoms.isNotEmpty() ||
            comment.isNotBlank()

    /** Au moins une information ([hasAnswer]) et une note libre qui ne dépasse pas [COMMENT_MAX_LENGTH]. */
    val canSave: Boolean
        get() = hasAnswer && comment.length <= COMMENT_MAX_LENGTH

    /** Réponse choisie pour [scale]. */
    fun valueOf(scale: FeedbackScale): Int? = when (scale) {
        FeedbackScale.EFFORT -> effort
        FeedbackScale.FORM -> form
        FeedbackScale.DIGESTION -> digestion
    }

    /** Réponse [value] à [scale] ; hors échelle ⇒ aucune réponse. */
    fun with(scale: FeedbackScale, value: Int): FeedbackForm {
        val checked = value.takeIf { scale.accepts(it) }
        return when (scale) {
            FeedbackScale.EFFORT -> copy(effort = checked)
            FeedbackScale.FORM -> copy(form = checked)
            FeedbackScale.DIGESTION -> copy(digestion = checked)
        }
    }

    /**
     * Toucher la réponse [value] de [scale] (ticket 104) : la réponse déjà choisie est retirée (question de nouveau
     * sans réponse), une autre la remplace. L'ancien confort digestif n'est pas touché : sans réponse à la digestion,
     * il reste gardé comme avant ([toEntity]).
     */
    fun choose(scale: FeedbackScale, value: Int): FeedbackForm =
        if (scale.accepts(value) && valueOf(scale) == value) clear(scale) else with(scale, value)

    /** [scale] de nouveau sans réponse. */
    fun clear(scale: FeedbackScale): FeedbackForm = when (scale) {
        FeedbackScale.EFFORT -> copy(effort = null)
        FeedbackScale.FORM -> copy(form = null)
        FeedbackScale.DIGESTION -> copy(digestion = null)
    }

    fun toggle(symptom: Symptom): FeedbackForm =
        copy(symptoms = if (symptom in symptoms) symptoms - symptom else symptoms + symptom)

    /**
     * Ressenti à enregistrer, `null` sans aucune information ([canSave]) ; question sans réponse (ou hors échelle) ⇒
     * `null` (ticket 099) ; note vide ⇒ `null` ; [createdAt] conservé à la modification. L'ancien confort digestif est
     * remplacé par la réponse à la nouvelle question (décision PO du 30/11) ; sans réponse à la digestion, il est gardé
     * tel quel plutôt que perdu.
     */
    fun toEntity(sessionId: Long, createdAt: Long): FeedbackEntity? {
        if (!canSave) return null
        val answeredDigestion = digestion?.takeIf { FeedbackScale.DIGESTION.accepts(it) }
        return FeedbackEntity(
            sessionId = sessionId,
            effort = effort?.takeIf { FeedbackScale.EFFORT.accepts(it) },
            form = form?.takeIf { FeedbackScale.FORM.accepts(it) },
            digestion = answeredDigestion,
            digestiveComfortLegacy = if (answeredDigestion == null) legacyDigestiveComfort else null,
            symptoms = symptoms,
            comment = comment.trim().takeIf { it.isNotEmpty() },
            createdAt = createdAt
        )
    }

    companion object {
        const val COMMENT_MAX_LENGTH: Int = 500

        /**
         * Formulaire pré-rempli depuis un ressenti enregistré (modification) ; vide sinon. Une note hors échelle
         * (valeur abîmée) reste sans réponse ; un ancien ressenti garde sa forme (ex-énergie) et montre son ancien
         * confort digestif, effort et digestion restent à choisir.
         */
        fun of(feedback: FeedbackEntity?): FeedbackForm = feedback?.let {
            FeedbackForm(
                effort = it.effort?.takeIf { value -> FeedbackScale.EFFORT.accepts(value) },
                form = it.form?.takeIf { value -> FeedbackScale.FORM.accepts(value) },
                digestion = it.digestion?.takeIf { value -> FeedbackScale.DIGESTION.accepts(value) },
                legacyDigestiveComfort = it.digestiveComfortLegacy?.takeIf { value ->
                    value in FeedbackEntity.LEGACY_COMFORT_RANGE
                },
                symptoms = it.symptoms,
                comment = it.comment.orEmpty()
            )
        } ?: FeedbackForm()
    }
}

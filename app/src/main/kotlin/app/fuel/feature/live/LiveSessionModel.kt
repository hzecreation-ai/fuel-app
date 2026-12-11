package app.fuel.feature.live

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.domain.CompanionStop
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.reminders.ReminderPlan
import app.fuel.reminders.SegmentTimeline
import kotlin.math.roundToLong

/**
 * État d'un cumul par rapport à la cible du moment (design 015, SEC-5 : toujours doublé d'un mot). [BY_THIRST] :
 * aucun plan de boisson (sortie courte, « à la soif ») : ni cible ni état, l'écran affiche « À la soif ».
 * [NOT_YET] (BUG-156) : tout début de séance, cible cumulée encore sous le pas d'affichage et rien de pris : état
 * neutre « À venir », barre vide, jamais « OK ».
 * [NOT_PLANNED] (BUG-157) : nutriment sans débit dans la séance (0 g/h : séance courte ou facile) : « Pas prévu »,
 * ni cible ni barre ni jugement, même si une prise réelle en apporte (l'appli prescrit, elle ne contrôle pas).
 */
enum class ProgressState { OK, BEHIND, AHEAD, BY_THIRST, NOT_YET, NOT_PLANNED }

private const val UI_MS_PER_MINUTE = 60_000L

/**
 * État de la carte du haut (ticket 037) : [DUE] dès qu'une prise est notifiée (ou son heure atteinte) et tant que
 * l'athlète n'a pas répondu, même en pause (l'écart est alors figé) ; sinon [SUSPENDED] en pause, [UPCOMING] avant la
 * prochaine prise, [NONE] s'il n'y en a plus.
 */
enum class IntakeCardState { UPCOMING, DUE, SUSPENDED, NONE }

/** Réalisé et cible à l'instant pour un nutriment. */
data class NutrientProgress(val realized: Double, val target: Double, val state: ProgressState) {
    /** Remplissage de la barre (BUG-156) : vide en état neutre, sinon [LiveSessionModel.barLevel]. */
    val barLevel: Float
        get() = when (state) {
            ProgressState.NOT_YET, ProgressState.BY_THIRST, ProgressState.NOT_PLANNED -> 0f
            else -> LiveSessionModel.barLevel(realized, target)
        }
}

/** Cumuls « réalisé / cible à cet instant » : glucides (g), eau (mL), sodium (mg). */
data class LiveProgress(val carbs: NutrientProgress, val water: NutrientProgress, val sodium: NutrientProgress)

/**
 * État de l'écran « Séance en cours » (ticket 015).
 *
 * @property products instantané du produit principal de chaque élément de la séance (`SessionItemEntity.id`), pour
 * l'icône de la prise (ticket 032, CA3).
 * @property hydration piste hydratation de la séance (ticket 028) : boissons bues en continu, hors des prises.
 * @property degraded rappels exposés à des retards (alarmes exactes ou notifications refusées) : bandeau « Vérifier ».
 */
data class LiveSessionUi(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val session: SessionEntity? = null,
    val intakes: List<ScheduledIntakeEntity> = emptyList(),
    val products: Map<Long, ProductSnapshot> = emptyMap(),
    val hydration: HydrationTrack? = null,
    val degraded: Boolean = false,
    val intervalMin: Int = UserProfile.DEFAULT_REMINDER_INTERVAL_MIN,
    /** Arrêts du plan d'une séance sans rappel (ticket 084-g), lus avec la séance ; vide sinon. */
    val stops: List<CompanionStop> = emptyList(),
    /**
     * Axe des segments d'un triathlon (ticket 085-e) ; `null` pour une séance simple. [intakes] sont alors à leur heure
     * effective (écart réel / prévu du début de leur segment).
     */
    val timeline: SegmentTimeline? = null
) {
    /** Triathlon en cours ou prêt (ticket 085-e). */
    val triathlon: Boolean get() = timeline != null

    /**
     * Durée prévue de la séance (ms) à l'instant [nowMs] : fin des segments d'un triathlon recalée sur les appuis, sans la
     * marge d'un sport en cours qui n'a pas dépassé sa durée prévue (`SegmentTimeline.projectedEndMs`) ; sinon la durée
     * de la séance.
     */
    fun plannedDurationMs(nowMs: Long): Long {
        val timeline = timeline ?: return (session?.durationMin ?: 0) * UI_MS_PER_MINUTE
        return timeline.projectedEndMs(session?.let { LiveSessionModel.elapsedMs(it, nowMs) } ?: 0)
    }

    val paused: Boolean get() = session?.status == SessionStatus.PAUSED

    val active: Boolean get() = session?.status == SessionStatus.RUNNING || paused

    /**
     * Mode « prête » (ticket 040, décision du porteur du 30/11) : séance prévue, pas encore démarrée, ouverte depuis
     * « lecture » de l'accueil ; même écran, chrono à 0, « Démarrer » à la place de Pause / Terminer.
     */
    val ready: Boolean get() = session?.status == SessionStatus.PLANNED

    /**
     * Séance sans rappel pendant l'effort (ticket 084-g, CA5 ; `Sport.remindersDuringEffort` faux, natation) : ni
     * « Pris » / « Sauté », ni cumuls ; la prochaine prise à l'heure réelle, la liste de toutes les prises.
     */
    val silent: Boolean get() = session?.sport?.remindersDuringEffort == false

    /**
     * Prise sur laquelle agissent « Pris » / « Sauté », sans tenir compte de l'heure : celle d'une séance simple
     * (inchangée). Un triathlon passe par [currentAt].
     */
    val current: ScheduledIntakeEntity? get() = ReminderPlan.current(intakes)

    /**
     * Prise sur laquelle agissent « Pris » / « Sauté » à [nowMs] : [current] pour une séance simple ; pour un
     * triathlon (BUG-221), sans les prises d'un sport dépassé (`SegmentTimeline.currentIntake`) : après le départ de la
     * course, jamais une prise du vélo.
     */
    fun currentAt(nowMs: Long): ScheduledIntakeEntity? {
        val timeline = timeline ?: return current
        val session = session ?: return current
        return timeline.currentIntake(intakes, LiveSessionModel.elapsedMs(session, nowMs))
    }

    /**
     * Prises notifiées restées sans réponse, hors la prise courante (« +N en attente » de la carte « À prendre »,
     * ticket 037, CA4). Les prises `MISSED` n'en font pas partie. Séance simple ; un triathlon passe par [unansweredAt].
     */
    val unanswered: Int get() = intakes.count { it.status == IntakeStatus.FIRED } -
        if (current?.status == IntakeStatus.FIRED) 1 else 0

    /**
     * [unanswered] à [nowMs] : pour un triathlon (BUG-221), sans les prises d'un sport dépassé (une prise du vélo restée
     * sans réponse ne compte pas « en attente » pendant la course : on ne la compense pas).
     */
    fun unansweredAt(nowMs: Long): Int {
        val timeline = timeline ?: return unanswered
        val session = session ?: return unanswered
        val elapsedMs = LiveSessionModel.elapsedMs(session, nowMs)
        val current = timeline.currentIntake(intakes, elapsedMs)
        return intakes.count { it.status == IntakeStatus.FIRED && !timeline.isPassed(it, elapsedMs) } -
            if (current?.status == IntakeStatus.FIRED) 1 else 0
    }

    /**
     * Prises manquées (rattrapage refusé après plus de 5 min, recette PO point 2) : « N prises manquées — ne pas
     * rattraper, reprenez au rythme prévu ».
     */
    val missed: Int get() = intakes.count { it.status == IntakeStatus.MISSED }

    /**
     * BUG-219 : triathlon dans un segment sans prise (natation, T1, T2 : `LiveSegment.remindersDuringEffort` faux) à
     * [nowMs] : ni « Pris » ni « Sauté », la prochaine prise en une ligne sobre au lieu de la carte ambre. Une prise
     * **due** (rappel parti, sans réponse, carte « À prendre ») garde carte et boutons : elle attend une réponse. Séance
     * simple, natation seule et mode « prête » : toujours faux (inchangés).
     */
    fun quietSegment(nowMs: Long): Boolean {
        val timeline = timeline ?: return false
        val session = session ?: return false
        if (ready) return false
        // BUG-222 : même règle que la notification de séance en cours (`SegmentTimeline.quiet`).
        return timeline.quiet(LiveSessionModel.elapsedMs(session, nowMs), currentAt(nowMs))
    }

    /** État de la carte du haut à [nowMs] (ticket 037). */
    fun cardState(nowMs: Long): IntakeCardState {
        val session = session ?: return IntakeCardState.NONE
        val current = currentAt(nowMs)
        return when {
            // Pas encore démarrée (ticket 040) : rien n'est dû, même une prise prévue au départ.
            ready -> if (current == null) IntakeCardState.NONE else IntakeCardState.UPCOMING

            current != null && LiveSessionModel.isDue(session, current, nowMs) -> IntakeCardState.DUE

            paused -> IntakeCardState.SUSPENDED

            current == null -> IntakeCardState.NONE

            else -> IntakeCardState.UPCOMING
        }
    }
}

/** Calculs de l'écran « Séance en cours », purs et testés en JVM. */
object LiveSessionModel {
    private const val MS_PER_MINUTE = 60_000.0
    private const val MINUTES_PER_HOUR = 60.0
    private const val MS_PER_SECOND = 1_000L
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3_600L

    /**
     * Pas d'affichage des cumuls (BUG-156) : sous ce seuil, la cible cumulée ne se lit pas encore (« 0 / 0 g »,
     * « 1 / 1 mL » au bout de quelques secondes). Glucides en g, eau en mL, sodium en mg.
     */
    const val CARBS_STEP_G = 1.0
    const val WATER_STEP_ML = 10.0
    const val SODIUM_STEP_MG = 10.0

    /** Signe moins typographique (U+2212), plus lisible que le trait d'union. */
    const val MINUS = "−"

    fun elapsedMs(session: SessionEntity, nowMs: Long): Long = ReminderPlan.elapsedMs(session, nowMs)

    /** Temps restant avant la prise [intake] (ms, négatif si échue). */
    fun countdownMs(session: SessionEntity, intake: ScheduledIntakeEntity, nowMs: Long): Long =
        intake.plannedOffsetSec * 1_000L - elapsedMs(session, nowMs)

    /**
     * Temps écoulé depuis l'heure prévue de [intake] (ms, 0 si elle n'est pas encore échue), en temps de séance : figé
     * pendant une pause (ticket 037, CA2).
     */
    fun overdueMs(session: SessionEntity, intake: ScheduledIntakeEntity, nowMs: Long): Long =
        (-countdownMs(session, intake, nowMs)).coerceAtLeast(0)

    /**
     * Compte à rebours négatif de la carte « À prendre » : « −0:45 », « −2:10 », « −1:02:03 » au-delà d'une heure
     * (secondes entières écoulées ; signe moins typographique U+2212 toujours présent, CA5).
     */
    fun formatOverdue(ms: Long): String {
        val totalSeconds = ms.coerceAtLeast(0) / MS_PER_SECOND
        val hours = totalSeconds / SECONDS_PER_HOUR
        val minutes = totalSeconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
        val seconds = totalSeconds % SECONDS_PER_MINUTE
        val time = if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
        return MINUS + time
    }

    /** Prise à faire maintenant : notifiée, ou heure atteinte. */
    fun isDue(session: SessionEntity, intake: ScheduledIntakeEntity, nowMs: Long): Boolean =
        intake.status == IntakeStatus.FIRED || countdownMs(session, intake, nowMs) <= 0

    /**
     * Heure murale de fin prévue (pause en cours comprise) ; [durationMs] : durée prévue (triathlon : fin effective de
     * ses segments, ticket 085-e).
     */
    fun plannedEndMs(
        session: SessionEntity,
        nowMs: Long,
        durationMs: Long = (session.durationMin * MS_PER_MINUTE).toLong()
    ): Long = nowMs + durationMs - elapsedMs(session, nowMs)

    /**
     * Remplissage de la barre d'un cumul (BUG-156, CA3) : réalisé ÷ cible, borné à [0, 1], calculé sur les valeurs
     * **affichées** (arrondies à l'unité) pour que la barre dise la même chose que le texte : « 0 / 1 g » laisse la
     * barre vide. Rien de réalisé : vide ; cible nulle (nutriment sans débit) : pleine dès qu'il y a quelque chose.
     */
    fun barLevel(realized: Double, target: Double): Float {
        if (realized.isNaN() || target.isNaN()) return 0f
        val shownRealized = realized.roundToLong()
        val shownTarget = target.roundToLong()
        return when {
            shownRealized <= 0L -> 0f
            shownTarget <= 0L -> 1f
            else -> (shownRealized.toDouble() / shownTarget).coerceIn(0.0, 1.0).toFloat()
        }
    }

    /**
     * Réalisé vs cible à l'instant (design 015, zone 5) :
     * - réalisé = prises `TAKEN` (HIS-1 CA2) + piste hydratation au prorata du temps écoulé (les boissons sont bues en
     *   continu depuis le ticket 028 et ne sont plus dans les prises) ;
     * - cible = débit de la séance × temps écoulé (borné à la durée prévue) ;
     * - « OK » à plus ou moins une prise près : tolérance = débit × intervalle des prises (les prises sont espacées,
     *   on est normalement « en retard » d'une prise juste avant la suivante) ;
     * - « À venir » (BUG-156) : tant que la cible cumulée est sous le pas d'affichage ([CARBS_STEP_G],
     *   [WATER_STEP_ML], [SODIUM_STEP_MG]) et qu'aucune prise réelle n'apporte ce nutriment, ni « OK » ni barre ;
     * - « Pas prévu » (BUG-157) : débit nul (ou invalide) pour ce nutriment, quoi qu'il ait été pris.
     */
    fun progress(
        session: SessionEntity,
        intakes: List<ScheduledIntakeEntity>,
        hydration: HydrationTrack?,
        nowMs: Long,
        intervalMin: Int = session.intakeIntervalMin ?: UserProfile.DEFAULT_REMINDER_INTERVAL_MIN
    ): LiveProgress {
        val minutes = (elapsedMs(session, nowMs) / MS_PER_MINUTE).coerceAtMost(session.durationMin.toDouble())
        val hours = minutes / MINUTES_PER_HOUR
        val fraction = if (session.durationMin > 0) (minutes / session.durationMin).coerceIn(0.0, 1.0) else 0.0
        val track = hydration?.takeIf { it.planned }
        val taken = intakes.filter { it.status == IntakeStatus.TAKEN }
        // M3 : même intervalle que les rappels (`LiveReminders.intervalOf`, figé au démarrage).
        val intervalHours = intervalMin / MINUTES_PER_HOUR
        // Décision du porteur (29/11) : sans plan de boisson, l'eau est « à la soif » (ni cible ni retard) ; de même
        // pour le sodium quand aucune prise n'en apporte (il ne viendrait que de la boisson).
        val byThirst = NutrientProgress(0.0, 0.0, ProgressState.BY_THIRST)
        val noDrinkPlan = track == null
        val sodiumByThirst = noDrinkPlan && intakes.none { it.sodiumMg > 0.0 }
        fun of(fromIntakes: Double, fromTrack: Double, ratePerHour: Double, step: Double): NutrientProgress {
            val realized = fromIntakes + fromTrack
            val target = ratePerHour * hours
            val tolerance = ratePerHour * intervalHours
            val state = when {
                !(ratePerHour > 0.0) -> ProgressState.NOT_PLANNED
                target < step && !(fromIntakes > 0.0) -> ProgressState.NOT_YET
                realized < target - tolerance -> ProgressState.BEHIND
                realized > target + tolerance -> ProgressState.AHEAD
                else -> ProgressState.OK
            }
            return NutrientProgress(realized, target, state)
        }
        return LiveProgress(
            carbs = of(
                taken.sumOf { it.carbsG },
                (track?.carbsGrams ?: 0.0) * fraction,
                session.targetCarbsGph,
                CARBS_STEP_G
            ),
            water = if (noDrinkPlan) {
                byThirst
            } else {
                of(taken.sumOf { it.waterMl }, track.totalMl * fraction, session.targetWaterMlph, WATER_STEP_ML)
            },
            sodium = if (sodiumByThirst) {
                byThirst
            } else {
                of(
                    taken.sumOf { it.sodiumMg },
                    (track?.sodiumMg ?: 0.0) * fraction,
                    session.targetSodiumMgph,
                    SODIUM_STEP_MG
                )
            }
        )
    }
}

package app.fuel.feature.live

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.reminders.ReminderPlan

/**
 * État d'un cumul par rapport à la cible du moment (design 015, SEC-5 : toujours doublé d'un mot). [BY_THIRST] :
 * aucun plan de boisson (sortie courte, « à la soif ») : ni cible ni état, l'écran affiche « À la soif ».
 */
enum class ProgressState { OK, BEHIND, AHEAD, BY_THIRST }

/** Réalisé et cible à l'instant pour un nutriment. */
data class NutrientProgress(val realized: Double, val target: Double, val state: ProgressState)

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
    val intervalMin: Int = UserProfile.DEFAULT_REMINDER_INTERVAL_MIN
) {
    val paused: Boolean get() = session?.status == SessionStatus.PAUSED

    val active: Boolean get() = session?.status == SessionStatus.RUNNING || paused

    /** Prise sur laquelle agissent « Pris » / « Sauté ». */
    val current: ScheduledIntakeEntity? get() = ReminderPlan.current(intakes)

    /** Prises notifiées restées sans réponse, hors la prise courante (ligne « 1 prise sans réponse »). */
    val unanswered: Int get() = intakes.count { it.status == IntakeStatus.FIRED } -
        if (current?.status == IntakeStatus.FIRED) 1 else 0

    /**
     * Prises manquées (rattrapage refusé après plus de 5 min, recette PO point 2) : « N prises manquées — ne pas
     * rattraper, reprenez au rythme prévu ».
     */
    val missed: Int get() = intakes.count { it.status == IntakeStatus.MISSED }
}

/** Calculs de l'écran « Séance en cours », purs et testés en JVM. */
object LiveSessionModel {
    private const val MS_PER_MINUTE = 60_000.0
    private const val MINUTES_PER_HOUR = 60.0

    fun elapsedMs(session: SessionEntity, nowMs: Long): Long = ReminderPlan.elapsedMs(session, nowMs)

    /** Temps restant avant la prise [intake] (ms, négatif si échue). */
    fun countdownMs(session: SessionEntity, intake: ScheduledIntakeEntity, nowMs: Long): Long =
        intake.plannedOffsetSec * 1_000L - elapsedMs(session, nowMs)

    /** Prise à faire maintenant : notifiée, ou heure atteinte. */
    fun isDue(session: SessionEntity, intake: ScheduledIntakeEntity, nowMs: Long): Boolean =
        intake.status == IntakeStatus.FIRED || countdownMs(session, intake, nowMs) <= 0

    /** Heure murale de fin prévue (pause en cours comprise). */
    fun plannedEndMs(session: SessionEntity, nowMs: Long): Long =
        nowMs + (session.durationMin * MS_PER_MINUTE).toLong() - elapsedMs(session, nowMs)

    /**
     * Réalisé vs cible à l'instant (design 015, zone 5) :
     * - réalisé = prises `TAKEN` (HIS-1 CA2) + piste hydratation au prorata du temps écoulé (les boissons sont bues en
     *   continu depuis le ticket 028 et ne sont plus dans les prises) ;
     * - cible = débit de la séance × temps écoulé (borné à la durée prévue) ;
     * - « OK » à plus ou moins une prise près : tolérance = débit × intervalle des prises (les prises sont espacées,
     *   on est normalement « en retard » d'une prise juste avant la suivante).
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
        fun of(realized: Double, ratePerHour: Double): NutrientProgress {
            val target = ratePerHour * hours
            val tolerance = ratePerHour * intervalHours
            val state = when {
                !(ratePerHour > 0.0) -> ProgressState.OK
                realized < target - tolerance -> ProgressState.BEHIND
                realized > target + tolerance -> ProgressState.AHEAD
                else -> ProgressState.OK
            }
            return NutrientProgress(realized, target, state)
        }
        return LiveProgress(
            carbs = of(taken.sumOf { it.carbsG } + (track?.carbsGrams ?: 0.0) * fraction, session.targetCarbsGph),
            water = if (noDrinkPlan) {
                byThirst
            } else {
                of(taken.sumOf { it.waterMl } + track.totalMl * fraction, session.targetWaterMlph)
            },
            sodium = if (sodiumByThirst) {
                byThirst
            } else {
                of(taken.sumOf { it.sodiumMg } + (track?.sodiumMg ?: 0.0) * fraction, session.targetSodiumMgph)
            }
        )
    }
}

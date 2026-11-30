package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import kotlin.math.roundToInt

/**
 * Règles de l'échéancier par défaut d'une séance (ticket 014), partagées par l'écran « Horaires des prises »
 * ([ScheduleViewModel]) et le démarrage depuis la carte de l'accueil ([DefaultScheduleWriter], ticket 040, CA3).
 */
object DefaultSchedule {
    /** Paramètres du moteur figés dans la séance ; valeurs par défaut s'ils sont illisibles. */
    fun parametersOf(session: SessionEntity): EngineParameters = runCatching {
        PersistenceJson.decodeFromString(EngineParameters.serializer(), session.paramsJson)
    }.getOrNull() ?: EngineParameters.DEFAULT

    /** Intervalle de départ : celui de la séance s'il est dans les bornes (BUG-026), sinon celui du profil. */
    fun intervalOf(session: SessionEntity, parameters: EngineParameters, profileInterval: Int): Int =
        session.intakeIntervalMin?.takeIf { inIntervalRange(it, parameters) } ?: profileInterval

    /** Rythme de la piste hydratation : celui de la séance s'il est proposé, sinon celui du profil (ticket 028, CA3). */
    fun rhythmOf(session: SessionEntity, profile: UserProfile): Int =
        session.hydrationRhythmMin?.takeIf { it in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN }
            ?: profile.hydrationRhythmMin

    /**
     * Horaires déjà enregistrés : des prises, ou un rythme enregistré pour un plan fait seulement de boissons (aucune
     * prise : le rythme vaut horaires enregistrés).
     */
    fun hasSaved(details: SessionDetails, lines: List<PlanItem>): Boolean = details.intakes.isNotEmpty() ||
        (details.session.hydrationRhythmMin != null && lines.all { it.drinkVolumeMl != null })

    /** Échéancier des prises du plan ; les boissons sortent des créneaux (piste hydratation, ticket 028, CA2). */
    fun compute(
        scheduler: IntakeScheduler,
        lines: List<PlanItem>,
        durationMinutes: Double,
        intervalMinutes: Int
    ): EngineResult<IntakeSchedule> = scheduler.schedule(
        lines = lines.filter { it.drinkVolumeMl == null }.map { it.line },
        durationMinutes = durationMinutes,
        names = lines.associate { it.key to it.snapshot.name },
        intervalMinutes = intervalMinutes.toDouble()
    )

    /** Piste hydratation des boissons du plan ; `null` si le moteur la refuse (durée hors bornes). */
    fun hydrationOf(
        hydrationRhythm: HydrationRhythm,
        lines: List<PlanItem>,
        durationMinutes: Double,
        rhythm: Int
    ): HydrationTrack? =
        (hydrationRhythm.plan(lines.map { it.line }, durationMinutes, rhythm.toDouble()) as? EngineResult.Success)
            ?.value

    /** Quelque chose à enregistrer : des prises, ou au moins une piste hydratation. */
    fun hasSomethingToSave(schedule: IntakeSchedule?, hydration: HydrationTrack?): Boolean =
        schedule?.intakes?.isNotEmpty() == true || hydration?.planned == true
}

/** Issue de [DefaultScheduleWriter.ensureSaved]. */
enum class ScheduleReadiness {
    /** Horaires enregistrés (déjà, ou à l'instant) : la séance peut démarrer. */
    READY,

    /**
     * La séance n'est plus `PLANNED` (démarrée entre-temps par un autre appui, BUG-052) : rien n'est écrit, le
     * démarrage décide (séance rouverte, autre séance en cours, ou séance non démarrable).
     */
    NOT_PLANNED,

    /** Séance introuvable, sans plan, ou échéancier refusé par le moteur (l'écran Horaires en montrerait la raison). */
    REFUSED
}

/**
 * Ticket 040, CA3 : avant un démarrage depuis l'accueil, enregistre l'échéancier **par défaut** d'une séance prévue
 * qui a un plan mais pas encore d'horaires, exactement comme l'écran « Horaires des prises » à son ouverture suivie
 * de « Enregistrer » (même intervalle, même rythme, mêmes prises). Des horaires déjà enregistrés sont gardés tels quels.
 */
class DefaultScheduleWriter(
    private val sessionRepository: SessionRepository,
    private val profileRepository: ProfileRepository
) {
    suspend fun ensureSaved(sessionId: Long): ScheduleReadiness {
        val details = sessionRepository.getDetails(sessionId) ?: return ScheduleReadiness.REFUSED
        val session = details.session
        if (session.status != SessionStatus.PLANNED) return ScheduleReadiness.NOT_PLANNED
        if (details.items.isEmpty()) return ScheduleReadiness.REFUSED
        val lines = FuelingPlanOps.fromSession(details.items)
        if (DefaultSchedule.hasSaved(details, lines)) return ScheduleReadiness.READY
        val parameters = DefaultSchedule.parametersOf(session)
        val profile = runCatching { profileRepository.current() }.getOrDefault(UserProfile())
        val interval = DefaultSchedule.intervalOf(session, parameters, profile.reminderIntervalMin)
        val rhythm = DefaultSchedule.rhythmOf(session, profile)
        val duration = session.durationMin.toDouble()
        val schedule = (
            DefaultSchedule.compute(IntakeScheduler(parameters.schedule), lines, duration, interval)
                as? EngineResult.Success
            )?.value ?: return ScheduleReadiness.REFUSED
        val hydration = DefaultSchedule.hydrationOf(HydrationRhythm(parameters.schedule), lines, duration, rhythm)
        if (!DefaultSchedule.hasSomethingToSave(schedule, hydration)) return ScheduleReadiness.REFUSED
        // BUG-052 : la transaction revérifie le statut ; une séance démarrée entre la lecture et l'écriture (double
        // appui) garde ses prises, sur lesquelles ses rappels sont déjà programmés.
        val saved = sessionRepository.replaceSchedule(
            sessionId,
            lines.map { it.toPlannedItem() },
            ScheduleMapping.toPlannedIntakes(schedule, lines),
            schedule.intervalMinutes.roundToInt(),
            rhythm
        )
        return if (saved) ScheduleReadiness.READY else ScheduleReadiness.NOT_PLANNED
    }
}

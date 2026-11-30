package app.fuel.feature.home

import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.fueling.DefaultScheduleWriter
import app.fuel.feature.fueling.ScheduleReadiness
import app.fuel.reminders.StartResult
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Démarrage d'une séance prévue depuis sa carte de l'accueil (ticket 040). */
object PlannedSessionStart {
    /**
     * CA1 et CA5 : icône « lecture » seulement pour une séance `PLANNED` (pas en cours, pas terminée) dont le plan
     * de ravito est défini, prévue aujourd'hui ou plus tard (une séance d'un jour passé n'en a pas).
     */
    fun canStart(item: PlannedSession, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val session = item.session
        if (!item.hasPlan || session.status != SessionStatus.PLANNED) return false
        return !Instant.ofEpochMilli(session.plannedStartAt).atZone(zone).toLocalDate().isBefore(today)
    }
}

/**
 * Ticket 040 : démarrage depuis l'accueil, par le même chemin que « Démarrer la séance » des horaires (CA2 :
 * [startLive] = `LiveSessionController.start`, appelé après l'autorisation des notifications).
 *
 * - CA4 : une autre séance déjà en cours ou en pause ⇒ [StartResult.OtherActive], sans rien écrire ni démarrer ;
 * - CA3 : horaires des prises absents ⇒ échéancier par défaut enregistré d'abord ([DefaultScheduleWriter], même
 *   calcul que l'écran Horaires), sinon horaires enregistrés gardés ; refus du moteur ⇒ [StartResult.NotStartable] ;
 * - BUG-052 (double appui) : l'écriture des horaires revérifie le statut dans sa transaction ; une séance démarrée
 *   entre-temps n'est pas réécrite et le contrôleur décide (même séance ⇒ rouverte, sans message d'échec).
 */
class PlannedSessionStarter(
    private val sessions: SessionRepository,
    private val schedules: DefaultScheduleWriter,
    private val startLive: suspend (Long) -> StartResult
) {
    suspend fun start(sessionId: Long): StartResult {
        val active = sessions.activeSession()
        if (active != null) {
            // Séance déjà démarrée (double appui) : le contrôleur la rouvre simplement.
            return if (active.id == sessionId) startLive(sessionId) else StartResult.OtherActive(active.id)
        }
        return when (schedules.ensureSaved(sessionId)) {
            ScheduleReadiness.REFUSED -> StartResult.NotStartable

            // Démarrée entre-temps (ou par un autre appui) : `start` la rouvre si c'est elle, sous son verrou.
            ScheduleReadiness.READY, ScheduleReadiness.NOT_PLANNED -> startLive(sessionId)
        }
    }
}

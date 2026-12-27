package app.fuel.feature.home

import app.fuel.domain.PlannedSessionReadiness
import app.fuel.domain.SessionReadiness
import java.time.LocalDate
import java.time.ZoneId

/** Démarrage d'une séance prévue depuis sa carte de l'accueil (ticket 040). */
object PlannedSessionStart {
    /**
     * Icône « lecture » seulement pour une séance **prête** : prédicat de domaine `PlannedSessionReadiness.isReady`
     * (extrait au ticket 126 pour être partagé avec le rappel de départ, ADR 015 § 3.2 ; règle inchangée).
     */
    fun canStart(item: PlannedSession, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        PlannedSessionReadiness.isReady(item.session, item.readiness, today, zone)
}

/** État de préparation de la séance affichée, pour le prédicat de domaine (ticket 126). */
val PlannedSession.readiness: SessionReadiness
    get() = SessionReadiness(
        hasPlan = hasPlan,
        hasSchedule = hasSchedule,
        scheduleOutdated = scheduleOutdated,
        nothingDuring = nothingDuring
    )

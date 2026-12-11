package app.fuel.feature.home

import app.fuel.data.model.SessionStatus
import app.fuel.domain.SessionCapabilities
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Démarrage d'une séance prévue depuis sa carte de l'accueil (ticket 040). */
object PlannedSessionStart {
    /**
     * CA1, CA3 et CA5 (décision du porteur du 30/11/2026) : icône « lecture » seulement pour une séance **prête**,
     * c'est-à-dire avec un plan de ravito **et** des horaires des prises enregistrés et à jour (pas « à recalculer »,
     * ticket 023) ; au statut `PLANNED` (pas en cours, pas terminée) ; prévue aujourd'hui ou plus tard (une séance du
     * jour à l'heure dépassée garde « lecture », un jour passé non).
     */
    fun canStart(item: PlannedSession, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val session = item.session
        // Ticket 085-d1 (architecte § 7) : prédicat unique des séances qui se démarrent.
        if (!SessionCapabilities.canStart(session)) return false
        if (session.status != SessionStatus.PLANNED) return false
        // Ticket 085-e (décision du porteur du 11/12/2026) : un triathlon sans glucides se démarre sans ravito ni
        // horaires (il n'y a rien à placer) ; on suit ses segments.
        if (!SessionCapabilities.startsWithoutSchedule(session)) {
            // Même règle que la coche de « Horaires » (ticket 047).
            if (PlannedSessionSteps.schedule(item) != StepState.DONE) return false
            // Ticket 084-g (CA5 bis, CA9) : rien à démarrer sans prise pendant.
            if (item.nothingDuring) return false
        }
        return !Instant.ofEpochMilli(session.plannedStartAt).atZone(zone).toLocalDate().isBefore(today)
    }
}

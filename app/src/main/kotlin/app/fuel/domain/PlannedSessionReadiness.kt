package app.fuel.domain

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * État de préparation d'une séance prévue, lu dans ses détails (tickets 040, 047, 023 et 084-g).
 *
 * [hasPlan] : au moins un produit dans le plan ; [hasSchedule] : horaires des prises enregistrés (`hasSavedSchedule`) ;
 * [scheduleOutdated] : horaires déjà calculés une fois puis effacés (« à recalculer », ticket 023) ; [nothingDuring] :
 * aucune prise pendant la séance (ticket 084-g).
 */
data class SessionReadiness(
    val hasPlan: Boolean,
    val hasSchedule: Boolean,
    val scheduleOutdated: Boolean,
    val nothingDuring: Boolean
) {
    /** Coche « Horaires » (ticket 047) : plan, horaires enregistrés et à jour. */
    val scheduleDone: Boolean
        get() = hasPlan && hasSchedule && !scheduleOutdated
}

/**
 * Prédicat unique « séance prête à démarrer » (ticket 040, icône « lecture » de l'accueil), extrait de l'accueil au
 * ticket 126 (ADR 015 § 3.2) pour être lu aussi par le rappel de départ : aucun second prédicat.
 */
object PlannedSessionReadiness {
    /**
     * Faits de préparation de [session] d'après ses [details] (même lecture que l'accueil depuis le ticket 040).
     * [nothingDuring] vient du calcul refait (`SavedSessionIntakes.outlook`) : l'accueil le calcule déjà pour ses
     * conseils et le passe pour ne pas refaire le calcul.
     */
    fun readiness(
        session: SessionEntity,
        details: SessionDetails?,
        nothingDuring: Boolean = SavedSessionIntakes.outlook(session).nothingDuring
    ): SessionReadiness {
        val hasPlan = details?.items?.isNotEmpty() == true
        // Ticket 040 : même règle que l'écran Horaires (plan de boissons seules : rythme).
        val hasSchedule = hasPlan && details != null && runCatching {
            hasSavedSchedule(details, FuelingPlanOps.fromSession(details.items))
        }.getOrDefault(details.intakes.isNotEmpty())
        return SessionReadiness(
            hasPlan = hasPlan,
            hasSchedule = hasSchedule,
            // Horaires déjà calculés une fois (intervalle connu), puis effacés (ticket 023).
            scheduleOutdated = hasPlan && !hasSchedule && details?.session?.intakeIntervalMin != null,
            nothingDuring = nothingDuring
        )
    }

    /**
     * CA1, CA3 et CA5 du ticket 040 (décision du porteur du 30/11/2026) : séance **prête**, c'est-à-dire avec un plan de
     * ravito **et** des horaires des prises enregistrés et à jour (pas « à recalculer », ticket 023) ; au statut
     * `PLANNED` (pas en cours, pas terminée) ; prévue aujourd'hui ou plus tard (une séance du jour à l'heure dépassée
     * reste prête, un jour passé non).
     */
    fun isReady(
        session: SessionEntity,
        readiness: SessionReadiness,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        // Ticket 085-d1 (architecte § 7) : prédicat unique des séances qui se démarrent.
        if (!SessionCapabilities.canStart(session)) return false
        if (session.status != SessionStatus.PLANNED) return false
        // Ticket 085-e (décision du porteur du 11/12/2026) : un triathlon sans glucides se démarre sans ravito ni
        // horaires (il n'y a rien à placer) ; on suit ses segments.
        if (!SessionCapabilities.startsWithoutSchedule(session)) {
            // Même règle que la coche de « Horaires » (ticket 047).
            if (!readiness.scheduleDone) return false
            // Ticket 084-g (CA5 bis, CA9) : rien à démarrer sans prise pendant.
            if (readiness.nothingDuring) return false
        }
        return !Instant.ofEpochMilli(session.plannedStartAt).atZone(zone).toLocalDate().isBefore(today)
    }

    /**
     * Rappel de départ (ticket 126, D1 et D3) : séance **prête** ([isReady]), **simple** (pas de triathlon) et d'un sport
     * avec rappels pendant l'effort (vélo, course, trail ; pas de natation, piscine ni eau libre). Le calcul refait
     * (`outlook`) n'est lancé que pour une séance qui passe les conditions simples.
     */
    fun hasDepartureReminder(details: SessionDetails, today: LocalDate, zone: ZoneId): Boolean {
        val session = details.session
        if (!departureKind(session)) return false
        if (session.status != SessionStatus.PLANNED || details.items.isEmpty()) return false
        return isReady(session, readiness(session, details), today, zone)
    }

    /** Séance simple d'un sport avec rappels pendant l'effort : la seule sorte qui a un rappel de départ (D3). */
    fun departureKind(session: SessionEntity): Boolean =
        session.format == SessionFormat.SINGLE && session.sport.remindersDuringEffort
}

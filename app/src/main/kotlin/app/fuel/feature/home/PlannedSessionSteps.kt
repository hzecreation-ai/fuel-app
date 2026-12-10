package app.fuel.feature.home

import app.fuel.domain.SessionCapabilities

/** État d'une étape de préparation d'une séance prévue (ticket 047) : coche verte si faite, sablier sinon. */
enum class StepState { DONE, PENDING }

/**
 * Étapes « Ravito » et « Horaires » de la carte d'une séance prévue (ticket 047, CA3 et CA4).
 * - « Ravito » est fait quand le plan contient au moins un produit ([PlannedSession.hasPlan]).
 * - « Horaires » est fait avec la même règle que « lecture » du ticket 040 : plan, horaires enregistrés
 *   (`hasSavedSchedule`) et pas « à recalculer » (ticket 023).
 * - « Horaires » n'est utilisable qu'avec un plan (sans plan, rien à planifier).
 */
object PlannedSessionSteps {
    fun plan(item: PlannedSession): StepState = if (item.hasPlan) StepState.DONE else StepState.PENDING

    fun schedule(item: PlannedSession): StepState =
        if (item.hasPlan && item.hasSchedule && !item.scheduleOutdated) StepState.DONE else StepState.PENDING

    /** Ticket 084-g (CA1) : jamais pour une séance sans prise pendant (rien à placer). */
    fun scheduleEnabled(item: PlannedSession): Boolean =
        item.hasPlan && !item.nothingDuring && SessionCapabilities.canSchedule(item.session)
}

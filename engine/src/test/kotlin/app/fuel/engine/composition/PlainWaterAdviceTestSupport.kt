package app.fuel.engine.composition

/**
 * Vrai pour l'une des trois variantes du conseil « eau plate » (ticket 055). Ticket 089 : prédicat lu seulement par
 * les tests, déplacé ici depuis `ProposalIssue`.
 */
internal val ProposalIssue.isPlainWaterAdvice: Boolean
    get() = this == ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS_AND_SODIUM ||
        this == ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS ||
        this == ProposalIssue.ADD_PLAIN_WATER_FOR_SODIUM

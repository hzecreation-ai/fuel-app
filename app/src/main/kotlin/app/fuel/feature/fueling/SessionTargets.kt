package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionEntity
import app.fuel.engine.composition.CompositionTargets
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.storedParameters
import app.fuel.feature.session.storedParametersOrNull
import app.fuel.feature.session.storedRequestOrNull
import kotlin.math.abs

/** D'où viennent les cibles affichées (revue 013, M1). */
enum class TargetsSource {
    /** Recalculées depuis l'instantané de la séance, identiques aux cibles enregistrées. */
    RECALCULATED,

    /** Cibles enregistrées : paramètres illisibles ou calcul actuel différent (évolution du moteur). */
    SAVED,

    /** Instantané illisible : cible glucides enregistrée seule (pas d'eau ni de sodium). */
    SAVED_CARBS_ONLY
}

/** Cibles d'une séance enregistrée et leur origine ([source]). */
data class SessionTargets(val targets: CompositionTargets, val source: TargetsSource) {
    companion object {
        /** Écarts tolérés entre cibles recalculées et enregistrées (arrondis d'affichage). */
        const val CARBS_TOLERANCE = 0.5
        const val WATER_TOLERANCE = 1.0
        const val SODIUM_TOLERANCE = 1.0
        private const val MINUTES_PER_HOUR = 60.0

        /**
         * Cibles de la séance (R5, revue 013 M1, ticket 087). Le calcul est refait depuis l'entrée et les paramètres
         * enregistrés (ticket 010, ENF-13), ce qui redonne l'estimation eau + sodium nécessaire aux jauges. Il doit
         * retrouver les cibles enregistrées (écart ≤ 0,5 g/h, 1 mL/h, 1 mg/h) ; sinon, ou si les paramètres sont
         * illisibles, ce sont les cibles **enregistrées** qui comptent (l'estimation recalculée ne sert plus qu'aux
         * plafonds). Entrée illisible ou calcul en échec : cible glucides enregistrée seule.
         *
         * Pur : ne lit que [session] (aucune base, aucun profil).
         */
        fun of(session: SessionEntity): SessionTargets {
            val storedParameters = session.storedParametersOrNull()
            val parameters = session.storedParameters()
            val outcome = session.storedRequestOrNull()?.let { request ->
                // Instantané ancien ou incohérent : le calcul ne doit jamais faire échouer l'écran.
                runCatching { SessionCalculator(parameters).calculate(request) }.getOrNull()
            }
            if (outcome !is SessionOutcome.Success) {
                return SessionTargets(
                    CompositionTargets(session.durationMin / MINUTES_PER_HOUR, session.targetCarbsGph),
                    TargetsSource.SAVED_CARBS_ONLY
                )
            }
            val calculation = outcome.calculation
            val hours = calculation.durationMinutes / MINUTES_PER_HOUR
            val values = calculation.hydration.values
            val carbs = calculation.carbs.values.targetGramsPerHour
            val same = abs(carbs - session.targetCarbsGph) <= CARBS_TOLERANCE &&
                abs(values.waterMlPerHour - session.targetWaterMlph) <= WATER_TOLERANCE &&
                abs(values.sodiumMgPerHour - session.targetSodiumMgph) <= SODIUM_TOLERANCE
            if (storedParameters != null && same) {
                return SessionTargets(
                    CompositionTargets(hours, carbs, calculation.hydration),
                    TargetsSource.RECALCULATED
                )
            }
            val savedHydration = calculation.hydration.copy(
                values = values.copy(
                    waterMlPerHour = session.targetWaterMlph,
                    waterTotalMl = session.targetWaterMlph * hours,
                    sodiumMgPerHour = session.targetSodiumMgph,
                    sodiumTotalMg = session.targetSodiumMgph * hours
                )
            )
            return SessionTargets(
                CompositionTargets(hours, session.targetCarbsGph, savedHydration),
                TargetsSource.SAVED
            )
        }
    }
}

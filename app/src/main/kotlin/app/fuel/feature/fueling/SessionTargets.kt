package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionFormat
import app.fuel.domain.SavedSessionIntakes
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.storedParameters
import app.fuel.domain.storedParametersOrNull
import app.fuel.domain.storedRequestOrNull
import app.fuel.domain.toResult
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.compositionTargets

/** D'où viennent les cibles affichées (revue 013, M1). */
enum class TargetsSource {
    /** Recalculées depuis l'instantané de la séance, identiques aux cibles enregistrées. */
    RECALCULATED,

    /** Cibles enregistrées : paramètres illisibles ou calcul actuel différent (évolution du moteur). */
    SAVED,

    /** Instantané illisible : cible glucides enregistrée seule (pas d'eau ni de sodium). */
    SAVED_CARBS_ONLY
}

/**
 * Cibles d'une séance enregistrée et leur origine ([source]).
 *
 * @property nothingDuring aucune prise pendant la séance (ticket 084-f, CA6) : décision du moteur (`intakesDuring` =
 * `None`) dans le calcul refait ; si seules les cibles enregistrées comptent ([TargetsSource.SAVED],
 * [TargetsSource.SAVED_CARBS_ONLY]), des cibles enregistrées toutes nulles (glucides, eau, sodium).
 */
data class SessionTargets(
    val targets: CompositionTargets,
    val source: TargetsSource,
    val nothingDuring: Boolean = false
) {
    companion object {
        /** Écarts tolérés entre cibles recalculées et enregistrées (arrondis d'affichage). */
        const val CARBS_TOLERANCE = SavedSessionIntakes.CARBS_TOLERANCE
        const val WATER_TOLERANCE = SavedSessionIntakes.WATER_TOLERANCE
        const val SODIUM_TOLERANCE = SavedSessionIntakes.SODIUM_TOLERANCE
        private const val MINUTES_PER_HOUR = 60.0

        /**
         * BUG-172 : première version du moteur dont les séances portent un plafond des glucides propre à la séance
         * (plafond selon la durée du ticket 097). Une séance plus ancienne garde l'alerte du plan à 120 g/h.
         */
        const val SESSION_SOFT_CAP_MIN_ENGINE_VERSION = 7

        /**
         * Cibles de la séance (R5, revue 013 M1, ticket 087). Le calcul est refait depuis l'entrée et les paramètres
         * enregistrés (ticket 010, ENF-13), ce qui redonne l'estimation eau + sodium nécessaire aux jauges. Il doit
         * retrouver les cibles enregistrées (écart ≤ 0,5 g/h, 1 mL/h, 1 mg/h) ; sinon, ou si les paramètres sont
         * illisibles, ce sont les cibles **enregistrées** qui comptent (l'estimation recalculée ne sert plus qu'aux
         * plafonds). Entrée illisible ou calcul en échec : cible glucides enregistrée seule.
         *
         * Plafond des glucides de la séance (BUG-172) : fourni seulement si les paramètres enregistrés sont lisibles et
         * que la séance date de la version [SESSION_SOFT_CAP_MIN_ENGINE_VERSION] du moteur ou après ; sinon `null`
         * (alerte du plan à 120 g/h, comme à l'enregistrement).
         * Limite par arrêt (BUG-209) : celle du calcul refait, si les paramètres enregistrés sont lisibles, aussi en
         * [TargetsSource.SAVED] ; `null` en [TargetsSource.SAVED_CARBS_ONLY].
         *
         * Pur : ne lit que [session] (aucune base, aucun profil).
         */
        fun of(session: SessionEntity): SessionTargets {
            // Ticket 085-d1 (architecte § 7) : cibles d'une séance simple ; un triathlon a ses cibles par segment (085-d2).
            require(session.format == SessionFormat.SINGLE) { "séance simple attendue : ${session.format}" }
            val storedParameters = session.storedParametersOrNull()
            val parameters = session.storedParameters()
            val outcome = session.storedRequestOrNull()?.let { request ->
                // Instantané ancien ou incohérent : le calcul ne doit jamais faire échouer l'écran.
                runCatching { SessionCalculator(parameters).calculate(request) }.getOrNull()
            }
            if (outcome !is SessionOutcome.Success) {
                return SessionTargets(
                    CompositionTargets(session.durationMin / MINUTES_PER_HOUR, session.targetCarbsGph),
                    TargetsSource.SAVED_CARBS_ONLY,
                    nothingDuring = SavedSessionIntakes.savedTargetsAllZero(session)
                )
            }
            // Cibles du calcul refait, construites par le moteur (ticket 110).
            val calculation = outcome.calculation
            val recalculated = calculation.toResult().compositionTargets()
            val hours = recalculated.durationHours
            val hydration = calculation.hydration
            val values = hydration.values
            val carbs = recalculated.carbsGramsPerHour
            // BUG-172 : plafond de la séance = étape « Plafond » du calcul refait avec les paramètres enregistrés
            // (vélo avec puissance : selon la durée et l'intestin ; course, trail, vélo sans capteur : 90 g/h).
            val sessionCap = recalculated.sessionCarbsSoftCapGramsPerHour.takeIf {
                storedParameters != null && session.engineVersion >= SESSION_SOFT_CAP_MIN_ENGINE_VERSION
            }
            // BUG-209 (ticket 119) : limite par arrêt du calcul refait, si les paramètres enregistrés sont lisibles (séance
            // v8 : `null`, proposition inchangée) ; elle vaut aussi quand les cibles enregistrées priment.
            val stopLimits = recalculated.stopLimits.takeIf { storedParameters != null }
            // Même règle que « rien pendant » à l'accueil et dans l'historique (`SavedSessionIntakes`, ticket 084-f).
            val same = SavedSessionIntakes.matchesSaved(
                session,
                carbs,
                values.waterMlPerHour,
                values.sodiumMgPerHour
            )
            if (storedParameters != null && same) {
                return SessionTargets(
                    recalculated.copy(sessionCarbsSoftCapGramsPerHour = sessionCap),
                    TargetsSource.RECALCULATED,
                    nothingDuring = calculation.intakesDuring is IntakesDuringEffort.None
                )
            }
            val savedHydration = hydration.copy(
                values = values.copy(
                    waterMlPerHour = session.targetWaterMlph,
                    waterTotalMl = session.targetWaterMlph * hours,
                    sodiumMgPerHour = session.targetSodiumMgph,
                    sodiumTotalMg = session.targetSodiumMgph * hours
                )
            )
            return SessionTargets(
                CompositionTargets(hours, session.targetCarbsGph, savedHydration, sessionCap, stopLimits),
                TargetsSource.SAVED,
                nothingDuring = SavedSessionIntakes.savedTargetsAllZero(session)
            )
        }
    }
}

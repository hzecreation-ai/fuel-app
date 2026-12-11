package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.SessionFormat
import app.fuel.domain.CalcDetailsSnapshot
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.SavedSessionIntakes
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.storedMultisportDetailsOrNull
import app.fuel.domain.storedMultisportRequestOrNull
import app.fuel.domain.storedParameters
import app.fuel.domain.storedParametersOrNull
import app.fuel.domain.storedRequestOrNull
import app.fuel.domain.toResult
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.multisport.MultisportSegmentResult
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.compositionTargets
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
            // Ticket 085-d1 (architecte § 7) : cibles d'une séance simple ; un triathlon a ses cibles par segment
            // ([SegmentTargets], 085-d2).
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

/**
 * Cibles des segments d'un triathlon enregistré (ticket 085-d2, architecte du 085-d § 5), segment par segment, avec la
 * même règle que [SessionTargets.of] pour une séance simple :
 * - calcul refait par `MultisportEngine` depuis la saisie (`inputsJson`) et les paramètres (`paramsJson`) enregistrés,
 *   cibles du segment construites par le moteur (`MultisportSegmentResult.compositionTargets()`) ;
 * - comparées aux cibles **enregistrées** du segment ([CalcDetailsSnapshot] du `MultisportDetailsSnapshot`) aux
 *   tolérances de [SavedSessionIntakes] : si elles diffèrent, ou si les paramètres sont illisibles, ce sont les cibles
 *   enregistrées qui comptent ([TargetsSource.SAVED]) ;
 * - calcul impossible : cible glucides enregistrée seule ([TargetsSource.SAVED_CARBS_ONLY]), sur la durée du segment
 *   enregistré ([segments], `session_segment.durationMin`).
 *
 * Saisie illisible (ou séance simple) : aucune cible (carte vide), le triathlon se lit alors en lecture seule. Pur : ne
 * lit que [session] et [segments].
 */
object SegmentTargets {
    /** Segments où l'on emporte un ravito, dans l'ordre : vélo puis course (jamais la natation ni les transitions). */
    val LEGS: List<MultisportLeg> = listOf(MultisportLeg.BIKE, MultisportLeg.RUN)

    private const val MINUTES_PER_HOUR = 60.0

    fun of(session: SessionEntity, segments: List<SessionSegmentEntity>): Map<MultisportLeg, SessionTargets> {
        if (session.format != SessionFormat.MULTISPORT) return emptyMap()
        val request = session.storedMultisportRequestOrNull() ?: return emptyMap()
        val storedParameters = session.storedParametersOrNull()
        val saved = session.storedMultisportDetailsOrNull()
        val calculation = runCatching {
            (MultisportCalculator(session.storedParameters()).calculate(request) as? MultisportOutcome.Success)
                ?.calculation
        }.getOrNull()
        return LEGS.mapNotNull { leg ->
            val savedLeg = when (leg) {
                MultisportLeg.BIKE -> saved?.bike
                else -> saved?.run
            }
            val segment = calculation?.segment(leg)
            val targets = if (segment != null) {
                recalculated(segment, savedLeg, readableParameters = storedParameters != null)
            } else {
                savedOnly(leg, savedLeg, segments)
            }
            targets?.let { leg to it }
        }.toMap()
    }

    private fun recalculated(
        segment: MultisportSegmentResult,
        savedLeg: CalcDetailsSnapshot?,
        readableParameters: Boolean
    ): SessionTargets {
        val recalculated = segment.compositionTargets()
        val result = segment.result
        val values = result.hydration.values
        val carbs = recalculated.carbsGramsPerHour
        // Sans instantané (ne devrait pas arriver : le 085-d1 l'écrit toujours), le calcul refait est la seule source.
        val same = savedLeg == null || (
            abs(carbs - savedLeg.carbsGramsPerHour) <= SavedSessionIntakes.CARBS_TOLERANCE &&
                abs(values.waterMlPerHour - savedLeg.waterMlPerHour) <= SavedSessionIntakes.WATER_TOLERANCE &&
                abs(values.sodiumMgPerHour - savedLeg.sodiumMgPerHour) <= SavedSessionIntakes.SODIUM_TOLERANCE
            )
        // Plafond de la séance : étape « Plafond » du segment refait, s'il en porte un (un segment sans glucides du
        // triathlon court n'en a pas de positif).
        val cap = recalculated.sessionCarbsSoftCapGramsPerHour?.takeIf { readableParameters && it > 0.0 }
        if (savedLeg == null || (readableParameters && same)) {
            return SessionTargets(
                recalculated.copy(sessionCarbsSoftCapGramsPerHour = cap),
                TargetsSource.RECALCULATED,
                nothingDuring = result.intakesDuring is IntakesDuringEffort.None
            )
        }
        val hours = recalculated.durationHours
        val savedHydration = result.hydration.copy(
            values = values.copy(
                waterMlPerHour = savedLeg.waterMlPerHour,
                waterTotalMl = savedLeg.waterMlPerHour * hours,
                sodiumMgPerHour = savedLeg.sodiumMgPerHour,
                sodiumTotalMg = savedLeg.sodiumMgPerHour * hours
            )
        )
        return SessionTargets(
            CompositionTargets(
                hours,
                savedLeg.carbsGramsPerHour,
                savedHydration,
                cap,
                recalculated.stopLimits.takeIf { readableParameters }
            ),
            TargetsSource.SAVED,
            nothingDuring = savedLeg.allZero()
        )
    }

    private fun savedOnly(
        leg: MultisportLeg,
        savedLeg: CalcDetailsSnapshot?,
        segments: List<SessionSegmentEntity>
    ): SessionTargets? {
        savedLeg ?: return null
        val minutes = segments.firstOrNull { it.position == leg.position }?.durationMin?.toDouble()
            ?: savedLeg.durationMinutes
        if (!(minutes > 0.0)) return null
        return SessionTargets(
            CompositionTargets(minutes / MINUTES_PER_HOUR, savedLeg.carbsGramsPerHour),
            TargetsSource.SAVED_CARBS_ONLY,
            nothingDuring = savedLeg.allZero()
        )
    }

    private fun CalcDetailsSnapshot.allZero(): Boolean =
        carbsGramsPerHour == 0.0 && waterMlPerHour == 0.0 && sodiumMgPerHour == 0.0
}

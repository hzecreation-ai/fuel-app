package app.fuel.domain

import app.fuel.data.db.entity.SessionEntity
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.SessionAdvice
import app.fuel.engine.session.compositionTargets
import kotlin.math.abs

/**
 * Ce qu'une séance enregistrée prescrit autour de l'effort (ticket 084-g) : [nothingDuring] (aucune prise pendant) et
 * les conseils avant / après du moteur ([advice], [SessionAdvice.NONE] pour les règles communes ou sans calcul refait),
 * avec les grammes de la récupération CAL-3 ([recovery], `null` sans calcul refait) pour la fiche de l'historique
 * (BUG-208).
 */
data class SavedSessionOutlook(
    val nothingDuring: Boolean,
    val advice: SessionAdvice,
    val recovery: RecoveryAdvice? = null
)

/**
 * « Rien pendant » d'une séance enregistrée (ticket 084-f, CA6), pour l'accueil et la fiche de l'historique : même
 * règle que les cibles de « Composer le ravito » (`feature/fueling/SessionTargets`, qui reprend d'ici ses tolérances et
 * le test des cibles nulles) ; dans `domain/` pour que `feature/home` et `feature/history` n'importent pas
 * `feature/fueling` (ADR 011, `PackageDependencyGuardTest`).
 *
 * Pur : ne lit que la séance (aucune base, aucun profil).
 */
object SavedSessionIntakes {
    /** Écarts tolérés entre cibles recalculées et enregistrées (arrondis d'affichage, revue 013 M1). */
    const val CARBS_TOLERANCE = 0.5
    const val WATER_TOLERANCE = 1.0
    const val SODIUM_TOLERANCE = 1.0

    /**
     * Aucune prise pendant la séance : décision du moteur (`intakesDuring` = `None`) dans le calcul refait avec les
     * paramètres enregistrés quand il retrouve les cibles enregistrées ; sinon (paramètres ou entrée illisibles, calcul
     * en échec ou différent) cibles enregistrées toutes nulles.
     */
    fun nothingDuring(session: SessionEntity): Boolean = outlook(session).nothingDuring

    /**
     * « Rien pendant » ([nothingDuring]) et conseils avant / après du moteur (ticket 084-g : heures des conseils sur la
     * carte de l'accueil d'une séance sans prise), en un seul calcul refait. Conseils [SessionAdvice.NONE] quand le
     * calcul refait ne compte pas (même règle que « rien pendant »).
     */
    fun outlook(session: SessionEntity): SavedSessionOutlook {
        val fallback = SavedSessionOutlook(savedTargetsAllZero(session), SessionAdvice.NONE)
        val parameters = session.storedParametersOrNull() ?: return fallback
        val outcome = session.storedRequestOrNull()?.let { request ->
            // Instantané ancien ou incohérent : le calcul ne doit jamais faire échouer l'écran.
            runCatching { SessionCalculator(parameters).calculate(request) }.getOrNull()
        }
        if (outcome !is SessionOutcome.Success) return fallback
        val calculation = outcome.calculation
        val values = calculation.hydration.values
        val carbs = calculation.toResult().compositionTargets().carbsGramsPerHour
        return if (matchesSaved(session, carbs, values.waterMlPerHour, values.sodiumMgPerHour)) {
            SavedSessionOutlook(
                calculation.intakesDuring is IntakesDuringEffort.None,
                calculation.advice,
                calculation.carbs.recovery
            )
        } else {
            fallback
        }
    }

    /** Cibles recalculées égales aux cibles enregistrées, aux tolérances près. */
    fun matchesSaved(session: SessionEntity, carbsGph: Double, waterMlph: Double, sodiumMgph: Double): Boolean =
        abs(carbsGph - session.targetCarbsGph) <= CARBS_TOLERANCE &&
            abs(waterMlph - session.targetWaterMlph) <= WATER_TOLERANCE &&
            abs(sodiumMgph - session.targetSodiumMgph) <= SODIUM_TOLERANCE

    /** Cibles enregistrées toutes nulles (glucides, eau, sodium) : « rien pendant » quand le calcul refait ne compte pas. */
    fun savedTargetsAllZero(session: SessionEntity): Boolean =
        session.targetCarbsGph == 0.0 && session.targetWaterMlph == 0.0 && session.targetSodiumMgph == 0.0
}

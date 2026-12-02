package app.fuel.feature.session

import app.fuel.engine.CalcStep
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.components.InfoBlockVariant

/** Étapes du calcul d'un nutriment, pour une section du détail (ticket 065, §3.6). */
data class NutrientSteps(val nutrient: Nutrient, val steps: List<CalcStep>)

/** Ce que l'écran « Action du bas » du résultat propose (ticket 065, §3.5). */
enum class ResultPrimaryAction {
    /** « Enregistrer la séance », « Mettre à jour la séance » ou « Séance enregistrée » (désactivé). */
    Save,

    /** Séance enregistrée et ravito accessible : « Composer le ravito » (ambre). */
    Compose
}

/**
 * Règles d'affichage du résultat et du détail du calcul (ticket 065). Pures, testées en JVM (ADR 009 R3) : le
 * composable ne décide que de l'apparence.
 */
object ResultScreenModel {
    /**
     * Avertissements de santé : eau limitée par la sueur (hyponatrémie) ou perte de poids au-delà du toléré.
     * Hypothèse du développeur (à confirmer par le PO) : bloc `Safety` (corail) ; les autres avertissements du
     * résultat (chaleur, plafonds, bornes) en `Warning` (jaune), comme le demande le ticket.
     */
    private val SAFETY_WARNINGS = setOf(WarningCode.WATER_LIMITED_BY_SWEAT_LOSS, WarningCode.EXPECTED_LOSS_ABOVE_TARGET)

    fun warningVariant(code: WarningCode): InfoBlockVariant =
        if (code in SAFETY_WARNINGS) InfoBlockVariant.Safety else InfoBlockVariant.Warning

    /** Étapes propres au sodium dans le calcul « eau et sodium » (le reste concerne l'eau). */
    private val SODIUM_STEPS = setOf(
        StepId.SWEAT_SODIUM_CONCENTRATION,
        StepId.SODIUM_NEEDED_PER_HOUR,
        StepId.SODIUM_FLOOR,
        StepId.SODIUM_TARGET_PER_HOUR,
        StepId.SODIUM_TOTAL
    )

    /**
     * Une section par nutriment (§3.6), dans l'ordre glucides, eau, sodium, sans section vide. Les étapes du calcul
     * « eau et sodium » sont réparties : celles du sodium d'un côté, toutes les autres (conditions, sueur, eau) de
     * l'autre ; l'ordre du moteur est conservé dans chaque section.
     */
    fun detailSections(carbSteps: List<CalcStep>, hydrationSteps: List<CalcStep>): List<NutrientSteps> {
        val (sodium, water) = hydrationSteps.partition { it.id in SODIUM_STEPS }
        return listOf(
            NutrientSteps(Nutrient.CARBS, carbSteps),
            NutrientSteps(Nutrient.WATER, water),
            NutrientSteps(Nutrient.SODIUM, sodium)
        ).filter { it.steps.isNotEmpty() }
    }

    /** Action principale : « Composer le ravito » dès que la séance enregistrée le permet, sinon l'enregistrement. */
    fun primaryAction(saveStatus: SaveStatus, canCompose: Boolean): ResultPrimaryAction =
        if (canCompose && saveStatus == SaveStatus.SAVED) ResultPrimaryAction.Compose else ResultPrimaryAction.Save

    /** Le bouton d'enregistrement n'est actif que s'il y a quelque chose à enregistrer et rien en cours. */
    fun saveEnabled(saveStatus: SaveStatus, saving: Boolean): Boolean = saveStatus != SaveStatus.SAVED && !saving
}

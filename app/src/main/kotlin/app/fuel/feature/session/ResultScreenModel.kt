package app.fuel.feature.session

import app.fuel.domain.blocksAveragePowerWatts
import app.fuel.engine.CalcStep
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.components.InfoBlockVariant

/** Étapes du calcul d'un nutriment, pour une section du détail (ticket 065, §3.6). */
data class NutrientSteps(val nutrient: Nutrient, val steps: List<CalcStep>)

/** Ligne du détail du calcul : étape du moteur, ou donnée d'entrée propre à l'appli (ticket 096). */
sealed interface DetailRow {
    data class Engine(val step: CalcStep) : DetailRow

    /** Puissance moyenne déduite des blocs de la séance Intervals.icu (ticket 096), en watts. */
    data class BlocksAveragePower(val watts: Double) : DetailRow
}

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
     * Décision du PO (02/12/2026) : corail (`Safety`) = un risque pour la santé demeure même en suivant le conseil,
     * c'est-à-dire la perte de poids au-delà du toléré seulement ; jaune (`Warning`) pour tous les autres (valeur bornée
     * ou ajustée par le moteur, conseil de prudence sur une valeur déjà sûre : eau limitée par la sueur, chaleur…).
     */
    private val SAFETY_WARNINGS = setOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET)

    fun warningVariant(code: WarningCode): InfoBlockVariant =
        if (code in SAFETY_WARNINGS) InfoBlockVariant.Safety else InfoBlockVariant.Warning

    /**
     * Avertissement de santé (BUG-117) : affiché entre l'en-tête et le totem, lu avant les chiffres. Ce sont les
     * avertissements `Safety` et la forte chaleur (qui reste jaune et ne change que de place).
     */
    fun isHealthWarning(code: WarningCode): Boolean = code in SAFETY_WARNINGS || code == WarningCode.HEAT_STRESS

    /** Avertissements de santé dans l'ordre d'affichage : `Safety` d'abord, puis l'ordre du moteur. */
    fun healthWarnings(warnings: List<WarningCode>): List<WarningCode> =
        warnings.filter(::isHealthWarning).sortedBy { if (warningVariant(it) == InfoBlockVariant.Safety) 0 else 1 }

    /** Autres avertissements, sous le totem et au-dessus du conseil, dans l'ordre du moteur. */
    fun otherWarnings(warnings: List<WarningCode>): List<WarningCode> = warnings.filterNot(::isHealthWarning)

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

    /**
     * Lignes d'une section du détail : les étapes du moteur, et pour les glucides la puissance moyenne déduite des
     * blocs de la séance Intervals.icu (ticket 096), placée juste avant le travail par heure qui en découle.
     */
    fun detailRows(section: NutrientSteps, blocksAveragePowerWatts: Double?): List<DetailRow> {
        val rows: List<DetailRow> = section.steps.map(DetailRow::Engine)
        if (section.nutrient != Nutrient.CARBS || blocksAveragePowerWatts == null) return rows
        val index = section.steps.indexOfFirst { it.id == StepId.WORK_PER_HOUR_FROM_PLANNED_WORK }
        if (index < 0) return rows
        return rows.toMutableList().apply { add(index, DetailRow.BlocksAveragePower(blocksAveragePowerWatts)) }
    }

    /** Action principale : « Composer le ravito » dès que la séance enregistrée le permet, sinon l'enregistrement. */
    fun primaryAction(saveStatus: SaveStatus, canCompose: Boolean): ResultPrimaryAction =
        if (canCompose && saveStatus == SaveStatus.SAVED) ResultPrimaryAction.Compose else ResultPrimaryAction.Save

    /** Le bouton d'enregistrement n'est actif que s'il y a quelque chose à enregistrer et rien en cours. */
    fun saveEnabled(saveStatus: SaveStatus, saving: Boolean): Boolean = saveStatus != SaveStatus.SAVED && !saving
}

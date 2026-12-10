package app.fuel.feature.fueling

import app.fuel.domain.gaugeDecimals
import app.fuel.engine.CompositionParameters
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.NutrientGauge
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.GaugeState
import app.fuel.ui.components.NutrientKit
import java.math.BigDecimal
import java.math.RoundingMode

/** Sens de la phrase d'état d'une jauge du ravito (ticket 066) : « Dans la cible », « Manque 500 mL »… */
enum class GaugePhrase {
    /** « Dans la cible ». */
    IN_TARGET,

    /** « Manque 500 mL » : [GaugeDisplay.gap] = cible − prévu. */
    MISSING,

    /** « 150 mg de trop » : [GaugeDisplay.gap] = prévu − cible. */
    EXCESS,

    /** Écart trop petit pour s'écrire (cible minuscule) : le mot d'état seul (« Sous la cible »). */
    BELOW_WORD,

    /** Écart trop petit pour s'écrire : « Au-dessus de la cible ». */
    ABOVE_WORD,

    /** Effort trop court pour une portion de boisson (BUG-082) : « Bois selon ta soif ». */
    BY_THIRST
}

/**
 * Ce qu'affiche une jauge du ravito : état du kit (couleur + icône), phrase d'état, prévu et cible mis en forme,
 * écart mis en forme (`null` si la phrase n'en a pas).
 */
data class GaugeDisplay(
    val nutrient: Nutrient,
    val state: GaugeState,
    val phrase: GaugePhrase,
    val planned: String,
    val target: String,
    val gap: String?
)

/**
 * Phrase d'état et état visuel des jauges de « Composer le ravito » (ticket 066), à partir des états **déjà calculés
 * par le moteur** (`GaugeStatus`) : aucune tolérance nouvelle. Pure, testée en JVM (ADR 009, R3).
 *
 * L'écart est calculé entre les valeurs **affichées** (prévu avec les décimales de [gaugeDecimals], cible arrondie à
 * l'unité) : « 1 000 / 1 500 mL » donne toujours « Manque 500 mL ».
 */
object FuelingGaugeModel {
    /**
     * BUG-200 : hauteur de fenêtre minimale (dp) pour épingler les jauges, limite de la classe de hauteur « compacte »
     * de Material 3. Un téléphone en paysage (≈ 360 dp de haut) est dessous ; tout téléphone en portrait au-dessus.
     */
    const val PIN_MIN_WINDOW_HEIGHT_DP: Float = 480f

    /**
     * Les jauges restent épinglées en tête (hors du défilement) tant qu'elles sont trois de front **et** que la
     * fenêtre est assez haute. Dès qu'elles passent en lignes (police ≥ 115 %, [NutrientKit.usesGaugeInlineLayout]),
     * ou si la fenêtre fait moins de [PIN_MIN_WINDOW_HEIGHT_DP] de haut (paysage, BUG-200), elles défilent avec le
     * plan : épinglées, elles prendraient tout ou presque tout l'écran et ne laisseraient plus de place au plan.
     *
     * [windowHeightDp] ≤ 0 : hauteur pas encore mesurée (première composition) ; seule la police décide.
     */
    fun pinGauges(fontScale: Float, windowHeightDp: Float): Boolean = !NutrientKit.usesGaugeInlineLayout(fontScale) &&
        (windowHeightDp <= 0f || windowHeightDp >= PIN_MIN_WINDOW_HEIGHT_DP)

    /**
     * État du kit : plan vide → `Empty` (piste seule) ; `BY_THIRST` → `Empty` (état neutre, pas une alerte) ;
     * sinon l'état du moteur (sous → `Below`, dans → `InTarget`, au-dessus → `Above`).
     */
    fun state(status: GaugeStatus, planEmpty: Boolean): GaugeState = when {
        planEmpty -> GaugeState.Empty
        status == GaugeStatus.BELOW -> GaugeState.Below
        status == GaugeStatus.IN_RANGE -> GaugeState.InTarget
        status == GaugeStatus.ABOVE -> GaugeState.Above
        else -> GaugeState.Empty
    }

    /** Décimales du prévu, tolérances du moteur comprises (sodium : borne basse propre, BUG-042). */
    fun plannedDecimals(gauge: NutrientGauge, parameters: CompositionParameters): Int {
        val tolerance = parameters.inRangeTolerance
        val lower = if (gauge.nutrient == Nutrient.SODIUM) parameters.sodiumLowerTolerance else tolerance
        return gaugeDecimals(gauge.plannedTotal, gauge.targetTotal, gauge.status, tolerance, lower)
    }

    fun display(gauge: NutrientGauge, parameters: CompositionParameters, planEmpty: Boolean): GaugeDisplay {
        val decimals = plannedDecimals(gauge, parameters)
        // Arrondi au demi supérieur avant mise en forme (NumberFormat arrondit au pair), comme `gaugeDecimals`.
        val shownPlanned = round(gauge.plannedTotal, decimals)
        val shownTarget = round(gauge.targetTotal, 0)
        val gapValue = round(
            when (gauge.status) {
                GaugeStatus.BELOW -> shownTarget - shownPlanned
                GaugeStatus.ABOVE -> shownPlanned - shownTarget
                else -> 0.0
            },
            decimals
        )
        val phrase = when (gauge.status) {
            GaugeStatus.IN_RANGE -> GaugePhrase.IN_TARGET
            GaugeStatus.BY_THIRST -> GaugePhrase.BY_THIRST
            GaugeStatus.BELOW -> if (gapValue > 0.0) GaugePhrase.MISSING else GaugePhrase.BELOW_WORD
            GaugeStatus.ABOVE -> if (gapValue > 0.0) GaugePhrase.EXCESS else GaugePhrase.ABOVE_WORD
        }
        return GaugeDisplay(
            nutrient = gauge.nutrient,
            state = state(gauge.status, planEmpty),
            phrase = phrase,
            planned = SessionFormat.number(shownPlanned, decimals),
            target = SessionFormat.number(shownTarget),
            gap = if (phrase == GaugePhrase.MISSING || phrase == GaugePhrase.EXCESS) {
                SessionFormat.number(gapValue, decimals)
            } else {
                null
            }
        )
    }

    private fun round(value: Double, decimals: Int): Double =
        BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).toDouble()
}

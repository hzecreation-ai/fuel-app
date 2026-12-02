package app.fuel.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.ShapeGauge
import app.fuel.ui.components.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

/*
 * Jauges « réalisé sur prévu » d'une séance, communes à la fiche (ticket 071) et au résumé de fin de séance (ticket
 * 072) : mêmes écarts (`RecordComparisonModel`), mêmes phrases et même lecture.
 */

/** Les trois jauges de front ; en lignes dès que la police agrandie fait passer la jauge en ligne (CA7). */
@Composable
internal fun RecordGaugesRow(comparison: RecordComparison) {
    if (NutrientKit.usesGaugeInlineLayout(LocalDensity.current.fontScale)) {
        Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
            comparison.nutrients.forEach { RecordNutrientGauge(it, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            comparison.nutrients.forEach { RecordNutrientGauge(it, Modifier.width(FuelDimens.gauge)) }
        }
    }
}

/** Unité affichée d'un nutriment. */
@Composable
internal fun unitOf(nutrient: Nutrient): String = stringResource(
    when (nutrient) {
        Nutrient.CARBS -> R.string.history_j_unit_g
        Nutrient.WATER -> R.string.history_j_unit_ml
        Nutrient.SODIUM -> R.string.history_j_unit_mg
    }
)

/** Phrase d'état courte (affichée) et longue (lue) d'un écart au plan (D2). */
internal data class GapTexts(val short: String, val long: String)

@Composable
internal fun gapTexts(comparison: NutrientComparison): GapTexts {
    val unit = unitOf(comparison.nutrient)
    val amount = NutrientKit.widenThousands(SessionFormat.number(comparison.amount))
    return when (comparison.gap) {
        PlanGap.AS_PLANNED -> stringResource(R.string.history_j_gap_as_planned).let { GapTexts(it, it) }

        PlanGap.LESS -> GapTexts(
            stringResource(R.string.history_j_gap_less, amount, unit),
            stringResource(R.string.history_j_gap_less_description, amount, unit)
        )

        PlanGap.MORE -> GapTexts(
            stringResource(R.string.history_j_gap_more, amount, unit),
            stringResource(R.string.history_j_gap_more_description, amount, unit)
        )

        PlanGap.OFF_PLAN -> GapTexts(
            stringResource(R.string.history_j_gap_off_plan, amount, unit),
            stringResource(R.string.history_j_gap_off_plan_description, amount, unit)
        )

        PlanGap.NOT_PLANNED -> stringResource(R.string.history_j_gap_not_planned).let { GapTexts(it, it) }

        PlanGap.BY_THIRST -> GapTexts(
            stringResource(R.string.history_j_gap_by_thirst),
            stringResource(R.string.history_j_gap_by_thirst_description)
        )
    }
}

/**
 * Jauge d'un nutriment : réalisé sur prévu, phrase d'état, mention « dont ≈ 400 mL estimés » (CA4 : l'estimé est
 * distingué du confirmé par un texte). Lue d'un seul tenant (« Eau : 1 000 mL réalisés sur 1 500 mL prévus, Comme
 * prévu, dont ≈ 400 mL estimés »).
 */
@Composable
internal fun RecordNutrientGauge(comparison: NutrientComparison, modifier: Modifier) {
    val palette = LocalFuelPalette.current
    val unit = unitOf(comparison.nutrient)
    val label = stringResource(comparison.nutrient.labelRes())
    val realized = SessionFormat.number(comparison.realized)
    val planned = SessionFormat.number(comparison.planned)
    val byThirst = comparison.gap == PlanGap.BY_THIRST
    val texts = gapTexts(comparison)
    val estimate = comparison.estimated.takeIf { it > 0.0 }?.let {
        stringResource(R.string.history_j_estimated, NutrientKit.widenThousands(SessionFormat.number(it)), unit)
    }
    val values = if (byThirst) {
        stringResource(R.string.history_j_gauge_description_by_thirst, label, realized, unit)
    } else {
        stringResource(R.string.history_j_gauge_description, label, realized, planned, unit)
    }
    val description = listOfNotNull(values, texts.long, estimate).joinToString(", ")
    val inline = NutrientKit.usesGaugeInlineLayout(LocalDensity.current.fontScale)
    Column(
        horizontalAlignment = if (inline) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = modifier.clearAndSetSemantics { contentDescription = description }
    ) {
        ShapeGauge(
            nutrient = comparison.nutrient,
            realized = comparison.realized,
            target = comparison.planned,
            state = comparison.gap.gaugeState,
            value = realized,
            targetValue = if (byThirst) null else planned,
            unit = unit,
            statusText = texts.short,
            modifier = if (inline) Modifier.fillMaxWidth() else Modifier
        )
        if (estimate != null) {
            Text(
                estimate,
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                textAlign = if (inline) TextAlign.Start else TextAlign.Center,
                // En ligne : sous le nom, à droite de la petite forme.
                modifier = if (inline) {
                    Modifier.padding(start = FuelDimens.nutrientBadgeMedium + FuelDimens.blockGap)
                } else {
                    Modifier.widthIn(min = FuelDimens.gauge)
                }
            )
        }
    }
}

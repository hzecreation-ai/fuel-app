package app.fuel.feature.session

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.domain.MultisportCalculation
import app.fuel.engine.StepId
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.multisport.MultisportSegmentResult
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.NutrientBadge
import app.fuel.ui.components.NutrientBadgeSize
import app.fuel.ui.components.NutrientBadgeVariant
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.components.SubScreen
import app.fuel.ui.iconRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import app.fuel.ui.triathlonDefaultName
import app.fuel.ui.triathlonLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------------------------------------------------------------------------------------------------------
// Résultat et détail d'un triathlon (ticket 085-d1, maquette 085-triathlon.md § 2, textes corrigés du PO)
// ---------------------------------------------------------------------------------------------------------

private val SegmentBadgeSize = 40.dp
private val SegmentIconSize = 22.dp
private val NothingBadgeSize = 56.dp
private val NothingIconSize = 28.dp
private val TIME = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Résultat d'un triathlon : en-tête « Triathlon · M · 2 h 45 », bloc « Sur tout le triathlon » (totaux, sans valeur par
 * heure) ou « Rien à prendre » (≤ 1 h 15), avertissements (une fois chacun), une carte par segment dans l'ordre, listes
 * « Avant » / « Après » une seule fois, lien vers le détail. Jamais de carte accompagnateur. Ticket 085-d2 : une fois
 * enregistré, « Composer le ravito » ([onCompose]) si le triathlon a des glucides à prendre
 * ([TriathlonResultModel.canCompose]), sinon « Modifier » seul. [startAtMillis] : départ, pour les heures des segments
 * (`null` : heures non affichées).
 */
@Composable
fun TriathlonResultContent(
    calculation: MultisportCalculation,
    saveStatus: SaveStatus,
    saving: Boolean,
    onBack: () -> Unit,
    onDetail: () -> Unit,
    onSave: () -> Unit,
    onEditParameters: () -> Unit,
    startAtMillis: Long?,
    scheduleReset: Boolean = false,
    onCompose: (() -> Unit)? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    scrollState: ScrollState = rememberScrollState()
) {
    val resources = LocalResources.current
    val primary = TriathlonResultModel.primaryAction(saveStatus, canComposeHere = onCompose != null, calculation)
    SubScreen(
        titleRes = R.string.result_title,
        onBack = onBack,
        scrollState = scrollState,
        floatingAction = {
            ResultActions(
                primary = primary,
                saveStatus = saveStatus,
                saving = saving,
                onSave = onSave,
                onCompose = { onCompose?.invoke() },
                onEdit = onEditParameters
            )
        }
    ) {
        TriathlonHeader(calculation)
        if (saveStatus == SaveStatus.SAVED) {
            StatusPill(
                StatusPillState.Ready,
                stringResource(R.string.result_saved),
                Modifier.padding(top = FuelDimens.targetGap)
            )
        }
        if (TriathlonResultModel.noCarbsAtAll(calculation)) {
            ShortTotalBlock(calculation, Modifier.padding(top = FuelDimens.blockGap))
        }
        // Eau d'un triathlon de 1 h 15 ou moins : le total reste montré, somme des cartes (revue PO, point 1).
        if (!TriathlonResultModel.noCarbsAtAll(calculation) || TriathlonResultModel.shortTotalWithWater(calculation)) {
            TotalsBlock(calculation, Modifier.padding(top = FuelDimens.blockGap))
        }
        val adviceCalculation = TriathlonResultModel.adviceCalculation(calculation)
        TriathlonResultModel.surplus(calculation)?.let { surplus ->
            InfoBlock(
                variant = InfoBlockVariant.Warning,
                title = stringResource(R.string.result_tri_surplus_title),
                text = stringResource(
                    R.string.result_tri_surplus_text,
                    SessionFormat.number(surplus.addedGrams),
                    SessionFormat.number(surplus.deficitGrams),
                    SessionFormat.number(surplus.bikeCapGramsPerHour),
                    SessionFormat.number(surplus.droppedGrams)
                ),
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
        // Avertissements des segments (chaleur…) une seule fois, avec les valeurs du segment qui les émet d'abord.
        val bike = calculation.legCalculation(MultisportLeg.BIKE)
        TriathlonResultModel.warnings(calculation).forEach { code ->
            InfoBlock(
                variant = ResultScreenModel.warningVariant(code),
                text = TriathlonResultModel.warningTextRes(code)
                    ?.let { resources.getString(it, *code.formatArgs(bike.parameters).toTypedArray()) }
                    ?: code.text(resources, bike),
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
        if (scheduleReset) {
            InfoBlock(
                variant = InfoBlockVariant.Warning,
                title = stringResource(R.string.home_schedule_outdated),
                text = stringResource(R.string.session_schedule_to_recalculate),
                modifier = Modifier
                    .padding(top = FuelDimens.blockGap)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        SectionHeader(stringResource(R.string.result_tri_segments_title))
        SegmentCards(calculation, startAtMillis, zone)
        AdviceSections(adviceCalculation)
        InfoBlock(
            variant = InfoBlockVariant.Info,
            title = stringResource(R.string.result_warnings),
            text = stringResource(R.string.result_estimate_note),
            linkLabel = stringResource(R.string.result_j_more),
            onLink = onDetail,
            modifier = Modifier.padding(top = FuelDimens.blockGap, bottom = FuelDimens.blockGap)
        )
    }
}

/** Nom par défaut (« Triathlon M ») puis « Triathlon · M · 2 h 45 » (« Triathlon · 2 h 45 » en Libre). */
@Composable
private fun TriathlonHeader(calculation: MultisportCalculation) {
    val resources = LocalResources.current
    val preset = calculation.request.preset
    Text(
        triathlonDefaultName(resources, preset),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier
            .padding(top = FuelDimens.gridUnit)
            .semantics { heading() }
    )
    Text(
        stringResource(
            R.string.history_item_sport_duration,
            triathlonLabel(resources, preset),
            SessionFormat.duration(resources, calculation.result.totalDurationMinutes)
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/** « Sur tout le triathlon » : trois totaux dans leur forme, sans valeur par heure (elle diffère par segment). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TotalsBlock(calculation: MultisportCalculation, modifier: Modifier = Modifier) {
    val totals = calculation.result.totals
    val palette = LocalFuelPalette.current
    SegmentedGroup(modifier) {
        SegmentedBlock(SegmentPosition.Single, hero = true, modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                Text(
                    stringResource(R.string.result_tri_totals_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    NutrientBadge(
                        nutrient = Nutrient.CARBS,
                        variant = NutrientBadgeVariant.Hero,
                        size = NutrientBadgeSize.Large,
                        value = SessionFormat.number(totals.carbsGrams),
                        unit = stringResource(R.string.result_j_unit_g)
                    )
                    NutrientBadge(
                        nutrient = Nutrient.WATER,
                        size = NutrientBadgeSize.Large,
                        value = SessionFormat.number(totals.waterMl),
                        unit = stringResource(R.string.result_j_unit_ml)
                    )
                    NutrientBadge(
                        nutrient = Nutrient.SODIUM,
                        size = NutrientBadgeSize.Large,
                        value = SessionFormat.number(totals.sodiumMg),
                        unit = stringResource(R.string.result_j_unit_mg)
                    )
                }
                Text(
                    stringResource(R.string.result_tri_nothing_in_swim),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Triathlon de 1 h 15 ou moins (maquette § 2.4, revue PO des points du 085-d1) : « Pas de glucides » et sa raison en
 * tête si de l'eau est prévue (le total suit), sinon « Rien à prendre ».
 */
@Composable
private fun ShortTotalBlock(calculation: MultisportCalculation, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val limit = calculation.parameters.multisport.shortFormatNoCarbsMaxTotalMinutes
    val withWater = TriathlonResultModel.shortTotalWithWater(calculation)
    SegmentedGroup(modifier) {
        SegmentedBlock(SegmentPosition.Single, hero = true, modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockPadding),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                TonalBadge(R.drawable.ic_sport_triathlon, NothingBadgeSize, NothingIconSize)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                    Text(
                        stringResource(R.string.result_during_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )
                    Text(
                        stringResource(
                            if (withWater) R.string.result_tri_no_carbs_pill else R.string.result_nothing_during
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        stringResource(
                            if (withWater) R.string.result_tri_short_total else R.string.result_tri_short_total_nothing,
                            SessionFormat.duration(resources, limit, wholeHours = true)
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}

/** Une carte par segment, ordre fixe Natation, T1, Vélo, T2, Course ; heures de début et de fin si le départ est connu. */
@Composable
private fun SegmentCards(calculation: MultisportCalculation, startAtMillis: Long?, zone: ZoneId) {
    val resources = LocalResources.current
    val ranges = TriathlonResultModel.legStarts(calculation)
    SegmentedGroup {
        ranges.forEachIndexed { index, (leg, range) ->
            val minutes = range.endInclusive - range.start
            val duration = SessionFormat.duration(resources, minutes)
            val times = startAtMillis?.let { start ->
                stringResource(
                    R.string.result_tri_segment_times,
                    duration,
                    clock(start, range.start, zone),
                    clock(start, range.endInclusive, zone)
                )
            } ?: duration
            val position = SegmentPosition.of(index, ranges.size)
            val segment = calculation.segment(leg)
            if (segment == null) {
                TransitionCard(leg, times, position)
            } else {
                SportCard(segment, calculation, times, position)
            }
        }
    }
}

private fun clock(startAtMillis: Long, offsetMinutes: Double, zone: ZoneId): String =
    TIME.format(Instant.ofEpochMilli(startAtMillis + (offsetMinutes * 60_000).toLong()).atZone(zone))

@Composable
private fun TransitionCard(leg: MultisportLeg, times: String, position: SegmentPosition) {
    SegmentedItem(
        title = stringResource(leg.titleRes()),
        subtitle = times,
        position = position,
        modifier = Modifier.semantics(mergeDescendants = true) {},
        leading = { TonalBadge(R.drawable.ic_sport_triathlon, SegmentBadgeSize, SegmentIconSize) },
        trailing = { StatusPill(StatusPillState.Neutral, stringResource(R.string.result_tri_nothing_during)) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SportCard(
    segment: MultisportSegmentResult,
    calculation: MultisportCalculation,
    times: String,
    position: SegmentPosition
) {
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val display = TriathlonResultModel.display(segment)
    val lines = TriathlonResultModel.lines(segment, calculation)
    SegmentedBlock(position, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            modifier = Modifier
                .fillMaxWidth()
                .padding(FuelDimens.blockPadding)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)
            ) {
                TonalBadge(segment.leg.iconRes(), SegmentBadgeSize, SegmentIconSize)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(segment.leg.titleRes()), style = MaterialTheme.typography.titleSmall)
                    Text(times, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                }
            }
            when (display) {
                TriathlonSegmentDisplay.SWIM -> {
                    StatusPill(StatusPillState.Neutral, stringResource(R.string.result_tri_nothing_during))
                    BodyLine(stringResource(R.string.result_tri_swim_text))
                }

                TriathlonSegmentDisplay.NOTHING -> {
                    StatusPill(StatusPillState.Neutral, stringResource(R.string.result_tri_nothing_to_take))
                    val reason = lines.filterIsInstance<TriathlonSegmentLine.ShortSegment>().firstOrNull()
                    BodyLine(reason?.text(resources) ?: stringResource(R.string.result_tri_drink_to_thirst))
                }

                TriathlonSegmentDisplay.NO_CARBS, TriathlonSegmentDisplay.FULL -> {
                    if (display == TriathlonSegmentDisplay.NO_CARBS) {
                        StatusPill(StatusPillState.Neutral, stringResource(R.string.result_tri_no_carbs_pill))
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
                    ) {
                        if (display == TriathlonSegmentDisplay.FULL) {
                            SegmentBadge(
                                Nutrient.CARBS,
                                segment.result.carbs.values.targetGramsPerHour,
                                R.string.result_j_unit_g_per_hour,
                                segment.result.carbs.values.totalGrams,
                                R.string.result_j_unit_g
                            )
                        }
                        val hydration = segment.result.hydration.values
                        SegmentBadge(
                            Nutrient.WATER,
                            hydration.waterMlPerHour,
                            R.string.result_j_unit_ml_per_hour,
                            hydration.waterTotalMl,
                            R.string.result_j_unit_ml
                        )
                        SegmentBadge(
                            Nutrient.SODIUM,
                            hydration.sodiumMgPerHour,
                            R.string.result_j_unit_mg_per_hour,
                            hydration.sodiumTotalMg,
                            R.string.result_j_unit_mg
                        )
                    }
                    TriathlonResultModel.cappedCaption(segment)?.let {
                        Text(
                            stringResource(R.string.result_capped_caption, SessionFormat.number(it)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant
                        )
                    }
                    val reason = lines.filterIsInstance<TriathlonSegmentLine.ShortSegment>().firstOrNull()
                    if (display == TriathlonSegmentDisplay.NO_CARBS) {
                        BodyLine(reason?.text(resources) ?: stringResource(R.string.result_tri_no_carbs_segment))
                    }
                    lines.filterNot { it is TriathlonSegmentLine.ShortSegment }.forEach { BodyLine(it.text(resources)) }
                }
            }
        }
    }
}

@Composable
private fun SegmentBadge(
    nutrient: Nutrient,
    perHour: Double,
    @StringRes perHourUnit: Int,
    total: Double,
    @StringRes totalUnit: Int
) {
    NutrientBadge(
        nutrient = nutrient,
        variant = if (nutrient == Nutrient.CARBS) NutrientBadgeVariant.Hero else NutrientBadgeVariant.Tonal,
        size = NutrientBadgeSize.Large,
        value = SessionFormat.number(perHour),
        unit = stringResource(perHourUnit),
        caption = stringResource(R.string.result_j_total, SessionFormat.number(total), stringResource(totalUnit))
    )
}

@Composable
private fun BodyLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

/** Texte d'une ligne d'explication (textes corrigés du PO). */
fun TriathlonSegmentLine.text(resources: Resources): String = when (this) {
    is TriathlonSegmentLine.CatchUp -> resources.getString(R.string.result_tri_catch_up, SessionFormat.number(grams, 1))

    is TriathlonSegmentLine.BikeWindow -> resources.getString(
        R.string.result_tri_bike_window,
        SessionFormat.number(firstMinutes)
    )

    is TriathlonSegmentLine.RunWindow -> resources.getString(
        R.string.result_tri_run_window,
        SessionFormat.number(firstMinutes),
        SessionFormat.number(lastMinutes)
    )

    is TriathlonSegmentLine.RunCap -> resources.getString(
        if (trained) R.string.result_tri_run_cap_trained else R.string.result_tri_run_cap,
        SessionFormat.number(gramsPerHour)
    )

    is TriathlonSegmentLine.ShortFormat -> resources.getString(
        R.string.result_tri_short_format,
        SessionFormat.duration(resources, maxTotalMinutes, wholeHours = true),
        SessionFormat.number(minGramsPerHour),
        SessionFormat.number(maxGramsPerHour)
    )

    is TriathlonSegmentLine.ShortSegment -> resources.getString(
        when {
            leg == MultisportLeg.BIKE && withWater -> R.string.result_tri_short_segment_bike
            leg == MultisportLeg.BIKE -> R.string.result_tri_short_segment_bike_nothing
            withWater -> R.string.result_tri_short_segment_run
            else -> R.string.result_tri_short_segment_run_nothing
        },
        SessionFormat.number(maxMinutes)
    )
}

/** Titre d'un segment : « Natation », « T1 », « Vélo », « T2 », « Course à pied ». */
@StringRes
fun MultisportLeg.titleRes(): Int = when (this) {
    MultisportLeg.SWIM -> R.string.session_tri_swim
    MultisportLeg.T1 -> R.string.session_tri_t1
    MultisportLeg.BIKE -> R.string.session_tri_bike
    MultisportLeg.T2 -> R.string.session_tri_t2
    MultisportLeg.RUN -> R.string.session_tri_run
}

/** Icône d'un segment : celle du sport ; transitions : celle du triathlon. */
@DrawableRes
fun MultisportLeg.iconRes(): Int = sport?.iconRes() ?: R.drawable.ic_sport_triathlon

// ---------------------------------------------------------------------------------------------------------
// Détail (maquette § 2.8, architecte § 2)
// ---------------------------------------------------------------------------------------------------------

/**
 * Détail d'un triathlon : récupération, une section par segment sportif (étapes du segment ; origine du plafond par
 * [TriathlonResultModel.capOrigin]), puis « Tout le triathlon » (report de la natation, plafond total, besoin de la nage).
 */
@Composable
fun TriathlonDetailContent(
    calculation: MultisportCalculation,
    onBack: () -> Unit,
    scrollState: ScrollState = rememberScrollState()
) {
    val resources = LocalResources.current
    SubScreen(titleRes = R.string.detail_title, onBack = onBack, scrollState = scrollState) {
        val recovery = calculation.result.recovery
        InfoBlock(
            variant = InfoBlockVariant.Info,
            title = stringResource(R.string.result_recovery),
            text = stringResource(
                R.string.result_recovery_text,
                SessionFormat.number(recovery.minCarbGrams),
                SessionFormat.number(recovery.maxCarbGrams),
                SessionFormat.number(recovery.withinMinutes)
            ),
            modifier = Modifier.padding(top = FuelDimens.targetGap)
        )
        listOf(MultisportLeg.SWIM, MultisportLeg.BIKE, MultisportLeg.RUN).forEach { leg ->
            val segment = requireNotNull(calculation.segment(leg))
            val legCalculation = calculation.legCalculation(leg)
            val sections = ResultScreenModel.detailSections(legCalculation)
            if (sections.isEmpty()) return@forEach
            SectionHeader(stringResource(R.string.detail_tri_section_leg, stringResource(leg.titleRes())))
            val origin = TriathlonResultModel.capOrigin(segment, calculation)
            sections.forEach { section ->
                NutrientSectionHeader(section.nutrient)
                val rows = ResultScreenModel.detailRows(section, legCalculation).map { row ->
                    if (origin != null && row is DetailRow.Engine &&
                        row.step.id == StepId.SOFT_CAP
                    ) {
                        row.copy(note = origin)
                    } else {
                        row
                    }
                }
                StepList(rows, legCalculation)
            }
        }
        SectionHeader(stringResource(R.string.detail_tri_section_total))
        TotalRows(calculation, resources)
        Text(
            stringResource(R.string.detail_engine_version, calculation.engineVersion),
            style = MaterialTheme.typography.bodySmall,
            color = LocalFuelPalette.current.onSurfaceVariant,
            modifier = Modifier.padding(top = FuelDimens.blockGap, bottom = FuelDimens.sectionGap)
        )
    }
}

@Composable
private fun TotalRows(calculation: MultisportCalculation, resources: Resources) {
    val result = calculation.result
    val catchUp = result.catchUp
    val cap = result.totalCarbsCap
    val unit = stringResource(R.string.result_j_unit_g)
    val g = { value: Double -> resources.getString(R.string.result_j_total, SessionFormat.number(value, 1), unit) }
    val rows = listOf(
        Triple(
            stringResource(R.string.detail_tri_catch_up),
            "+ " + g(catchUp.addedGrams),
            stringResource(
                R.string.detail_tri_catch_up_note,
                SessionFormat.number(catchUp.deficitGrams, 1),
                SessionFormat.number(catchUp.addedGrams, 1),
                SessionFormat.number(catchUp.droppedGrams, 1)
            ) + "\n" + stringResource(R.string.detail_tri_catch_up_water)
        ),
        Triple(
            stringResource(R.string.detail_tri_total_cap),
            g(cap.grams),
            stringResource(
                if (TriathlonResultModel.totalCapApplied(calculation)) {
                    R.string.detail_tri_total_cap_applied
                } else {
                    R.string.detail_tri_total_cap_note
                },
                SessionFormat.number(cap.gramsPerHour),
                SessionFormat.duration(resources, result.totalDurationMinutes)
            )
        ),
        Triple(
            stringResource(R.string.detail_tri_swim_need),
            g(catchUp.deficitGrams),
            stringResource(R.string.detail_tri_swim_need_note)
        )
    )
    SegmentedGroup {
        rows.forEachIndexed { index, (title, value, note) ->
            SegmentedItem(
                title = title,
                subtitle = note,
                position = SegmentPosition.of(index, rows.size),
                modifier = Modifier.semantics(mergeDescendants = true) {},
                trailing = { Text(value, style = FuelTheme.textStyles.figureXSmall, textAlign = TextAlign.End) }
            )
        }
    }
}

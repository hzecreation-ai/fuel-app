package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.engine.Sport
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.schedule.ContainerMilestone
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.ContainerUi
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.NutrientShape
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.mainNutrient
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import app.fuel.ui.ui

/**
 * Rangée « Frise / Liste » + « Ajouter » (ticket 070, §3.8) : choix en groupe connecté du kit et bouton tonal sur la
 * même rangée. Au-delà de 130 % de police ([timelineAvailable] faux), la frise est grisée, la liste choisie, le bouton
 * passe sous le choix en pleine largeur et une phrase explique la bascule. [onAdd] `null` : pas d'ajout possible.
 */
@Composable
internal fun ScheduleViewToggle(
    view: ScheduleView,
    onView: (ScheduleView) -> Unit,
    timelineAvailable: Boolean = true,
    onAdd: (() -> Unit)? = null
) {
    val options = listOf(
        ChoiceOption(
            ScheduleView.TIMELINE,
            stringResource(R.string.timeline_view_timeline),
            enabled = timelineAvailable
        ),
        ChoiceOption(ScheduleView.LIST, stringResource(R.string.timeline_view_list))
    )
    val addDescription = stringResource(R.string.schedule_add)
    val addLabel = stringResource(R.string.timeline_add)
    val addButton: @Composable (Modifier) -> Unit = { modifier ->
        if (onAdd != null) {
            FuelButton(
                text = addLabel,
                onClick = onAdd,
                variant = FuelButtonVariant.Tonal,
                size = FuelButtonSize.Medium,
                icon = R.drawable.ic_add,
                modifier = modifier.semantics { contentDescription = addDescription }
            )
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.blockGap)
    ) {
        if (timelineAvailable) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
            ) {
                ChoiceGroup(options, view, onView, Modifier.weight(1f))
                addButton(Modifier)
            }
        } else {
            ChoiceGroup(options, view, onView, Modifier.fillMaxWidth())
            addButton(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.timeline_list_only),
                style = MaterialTheme.typography.bodySmall,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
        }
    }
}

// Géométrie verticale de la frise (dp), du haut vers le bas : deux rangées de badges, ligne du temps, graduations,
// heures (de séance puis réelles, hauteur suivant la police), puis ligne de boisson. Les horizontales (écartement,
// regroupement) restent celles du ticket 030 (`TimelineGeometry`).
private val POINT = FuelDimens.minTouchTarget
private val LANE_STEP = POINT + FuelDimens.gridUnit
private val BASELINE_GAP = FuelDimens.blockPadding
private val LABEL_GAP = FuelDimens.targetGap
private val MARKER = FuelDimens.icon
private val LABEL_WIDTH = 64.dp
private val CHIP_ROOM = FuelDimens.targetGap
private val AXIS_STROKE = FuelDimens.gridUnit
private val STEM_STROKE = 1.5.dp
private val TICK_STROKE = FuelDimens.iconStroke
private val TICK_HALF = 5.dp
private val TICK_HALF_END = FuelDimens.targetGap
private val DRINK_BAND = 6.dp
private val CHIP_OFFSET_X = 10.dp
private val CHIP_OFFSET_Y = (-6).dp

/** Fenêtre (min) où un repère de boisson est rattaché au détail d'une prise (fusion des rappels, ticket 028). */
private const val MARKER_WINDOW_MINUTES = 3.0

private const val EPSILON = 1e-9

/**
 * Frise des prises (`IntakeTimeline`, ticket 070 ; placement du ticket 030) dans un bloc : badges ambre des prises
 * (forme du nutriment principal) au-dessus de l'axe, graduations en temps de séance et en heures réelles
 * ([startAtMs]), ligne de boisson dessous avec un repère en arche par bidon fini et une phrase ; défilable. Toucher
 * un badge choisit la prise ([selected] : index de la prise touchée, 0 = aucune), détaillée dans un bloc connecté
 * dessous (heure de course, heure d'horloge, contenu, « Déplacer » + « Supprimer »).
 */
@Composable
internal fun ScheduleTimelineSection(
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    hydration: HydrationTrack?,
    sport: Sport,
    startAtMs: Long,
    selected: Int,
    onSelect: (Int) -> Unit,
    editable: Boolean,
    onMove: (ScheduledIntake) -> Unit,
    onRemove: (ScheduledIntake) -> Unit,
    /** Ticket 085-d3 : segments d'un triathlon, en bandes sous l'axe ; vide pour une séance simple. */
    segments: List<LegSpan> = emptyList(),
    /** Segments « rien pendant » (bandes hachurées). */
    nothingLegs: Set<MultisportLeg> = emptySet()
) {
    val palette = LocalFuelPalette.current
    val drinkPlanned = hydration != null && hydration.planned && !hydration.shortSession
    val containers = if (drinkPlanned) hydration.containers else emptyList()
    // Mots du contenant ; `null` pour un sport sans contenant (natation, 084-c) : aucun repère de contenant.
    val words = sport.ui.container
    val intakes = remember(schedule) { schedule.intakes.map { TimelineIntake(it.index, it.atMinutes) } }
    val description = pluralStringResource(
        R.plurals.timeline_description,
        schedule.intakes.size,
        ScheduleFormat.relative(schedule.durationMinutes),
        schedule.intakes.size
    )

    // Largeur de la frise = largeur du bloc (l'axe défile d'un bord à l'autre du bloc, sans marge latérale).
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.blockGap)
    ) {
        val available = maxWidth.value
        val layout = remember(schedule, containers, available) {
            ScheduleTimeline.layout(
                durationMinutes = schedule.durationMinutes,
                intakes = intakes,
                availableWidthDp = available,
                markers = containers.map { it.finishAtMinutes }
            )
        }
        // Prise choisie : sa prise, ou toutes les prises regroupées dans ce badge.
        val point = layout.points.firstOrNull { selected in it.intakeIndices }
        val selectedIntakes = schedule.intakes.filter { point != null && it.index in point.intakeIndices }
        Column {
            SegmentedBlock(SegmentPosition.Single) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                    modifier = Modifier.padding(vertical = FuelDimens.blockPadding)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = description }
                            .horizontalScroll(rememberScrollState())
                    ) {
                        TimelineTrack(
                            layout = layout,
                            schedule = schedule,
                            products = products,
                            restoredKeys = restoredKeys,
                            containers = containers,
                            words = words,
                            startAtMs = startAtMs,
                            drinkPlanned = drinkPlanned,
                            selected = selected,
                            onSelect = onSelect,
                            segments = segments,
                            nothingLegs = nothingLegs
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                        modifier = Modifier.padding(horizontal = FuelDimens.blockPadding)
                    ) {
                        if (containers.isNotEmpty() && hydration != null && words != null) {
                            DrinkSummary(containers, hydration, words)
                        }
                        if (point == null || selectedIntakes.isEmpty()) {
                            Text(
                                stringResource(R.string.timeline_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            if (point != null && selectedIntakes.isNotEmpty()) {
                val near = ScheduleTimeline.markersNear(point, intakes, layout.markers, MARKER_WINDOW_MINUTES)
                IntakeDetailBlock(
                    intakes = selectedIntakes,
                    schedule = schedule,
                    products = products,
                    restoredKeys = restoredKeys,
                    hydration = hydration?.takeIf { drinkPlanned },
                    nearContainers = near.mapNotNull { containers.getOrNull(it.index) },
                    words = words,
                    startAtMs = startAtMs,
                    editable = editable,
                    onClose = { onSelect(0) },
                    onMove = onMove,
                    onRemove = onRemove
                )
            }
        }
    }
}

/** Phrase de la ligne de boisson (CA3) : nombre de bidons, heure du premier fini, puis le rythme des gorgées. */
@Composable
private fun DrinkSummary(containers: List<ContainerMilestone>, hydration: HydrationTrack, words: ContainerUi) {
    val first = containers.minBy { it.finishAtMinutes }
    Text(
        pluralStringResource(
            if (ScheduleTimeline.drinkIsPlainWater(hydration.drinks)) words.timelinePlainWater else words.timelineMix,
            containers.size,
            containers.size,
            ScheduleFormat.relative(first.finishAtMinutes)
        ) + " " + stringResource(
            R.string.timeline_drink_rhythm,
            SessionFormat.number(hydration.sipMl),
            SessionFormat.number(hydration.rhythmMinutes)
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/** Hauteurs de la frise qui suivent la police (heures sous l'axe), en dp. */
private data class TrackMetrics(
    val labelLine: Dp,
    val shift: Dp,
    val hasDrink: Boolean,
    val hasBands: Boolean = false
) {
    val baseline: Dp get() = LANE_STEP + POINT + BASELINE_GAP - shift
    val labelTop: Dp get() = baseline + LABEL_GAP
    val labelsBottom: Dp get() = labelTop + labelLine * 2

    /** Bandes des segments d'un triathlon (ticket 085-d3), sous les heures. */
    val bandTop: Dp get() = labelsBottom + LABEL_GAP
    private val aboveDrink: Dp get() = if (hasBands) bandTop + BAND_HEIGHT else labelsBottom
    val drinkTop: Dp get() = aboveDrink + LABEL_GAP
    val height: Dp get() = if (hasDrink) drinkTop + MARKER + FuelDimens.gridUnit else aboveDrink + FuelDimens.gridUnit
}

/** Ligne du temps dessinée à la largeur de la frise : tiges, axe, graduations, heures, ligne de boisson, badges. */
@Composable
private fun TimelineTrack(
    layout: TimelineLayout,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    containers: List<ContainerMilestone>,
    words: ContainerUi?,
    startAtMs: Long,
    drinkPlanned: Boolean,
    selected: Int,
    onSelect: (Int) -> Unit,
    segments: List<LegSpan> = emptyList(),
    nothingLegs: Set<MultisportLeg> = emptySet()
) {
    val palette = LocalFuelPalette.current
    val edge = TimelineGeometry().edgeDp
    val bands = TriathlonScheduleModel.bands(segments, nothingLegs) { layout.xOf(it, edge) }
    // Rangée du haut réservée seulement si une prise y est décalée (sinon, pas de vide au-dessus des badges).
    // CHIP_ROOM : place du « +N » au-dessus des badges (la frise défilante coupe ce qui dépasse).
    val shift = (if (layout.points.any { it.lane == 1 }) 0.dp else LANE_STEP) - CHIP_ROOM
    val labelLine = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    val metrics = TrackMetrics(labelLine, shift, containers.isNotEmpty(), hasBands = bands.isNotEmpty())
    Box(
        Modifier
            .width(layout.widthDp.dp)
            .height(metrics.height)
    ) {
        Canvas(Modifier.matchParentSize()) {
            val baseline = metrics.baseline.toPx()
            val left = layout.xOf(0.0, edge).dp.toPx()
            val right = layout.xOf(layout.durationMinutes, edge).dp.toPx()
            // Tiges ambre des badges vers l'axe.
            layout.points.forEach { point ->
                val x = point.xDp.dp.toPx()
                val bottom = (laneTop(point.lane) - shift + POINT / 2).toPx()
                drawLine(palette.tertiary, Offset(x, bottom), Offset(x, baseline), strokeWidth = STEM_STROKE.toPx())
            }
            // Axe (épais, bouts ronds) et graduations (plus longues au départ et à l'arrivée).
            drawLine(
                palette.onSurfaceVariant,
                Offset(left, baseline),
                Offset(right, baseline),
                strokeWidth = AXIS_STROKE.toPx(),
                cap = StrokeCap.Round
            )
            layout.ticks.forEach { tick ->
                val x = tick.xDp.dp.toPx()
                val half = (if (tick.end || tick.minutes == 0.0) TICK_HALF_END else TICK_HALF).toPx()
                drawLine(
                    palette.onSurfaceVariant,
                    Offset(x, baseline - half),
                    Offset(x, baseline + half),
                    strokeWidth = TICK_STROKE.toPx()
                )
            }
            // Ticket 085-d3 : bandes des segments ; « rien pendant » hachurées (décoratif, le mot de la section porte le sens).
            drawBands(bands, metrics.bandTop.toPx(), palette)
            // Ligne de boisson : piste continue de 0:00 à la fin (boire en continu, ticket 028).
            if (containers.isNotEmpty()) {
                val band = DRINK_BAND.toPx()
                val y = (metrics.drinkTop + MARKER / 2).toPx() - band / 2
                drawRoundRect(
                    palette.surfaceContainerHighest,
                    topLeft = Offset(left, y),
                    size = Size(right - left, band),
                    cornerRadius = CornerRadius(band / 2)
                )
            }
        }
        layout.ticks.forEach { tick -> TickLabels(tick, startAtMs, metrics) }
        // Nom court d'une bande seulement si elle fait au moins 40 dp (T1, T2 : la section dessous les nomme).
        bands.filter { it.labeled }.forEach { band ->
            Text(
                stringResource(band.leg.bandLabelRes()),
                style = MaterialTheme.typography.labelSmall,
                color = palette.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .offset(x = band.startXDp.dp, y = metrics.bandTop)
                    .width((band.endXDp - band.startXDp).dp)
                    .height(BAND_HEIGHT)
                    .wrapContentHeight(Alignment.CenterVertically)
            )
        }
        layout.markers.forEach { marker ->
            val container = containers.getOrNull(marker.index) ?: return@forEach
            val markerText = words?.timelineMarker ?: return@forEach
            ContainerMarker(
                number = container.number,
                xDp = marker.xDp,
                top = metrics.drinkTop,
                product = products[container.itemId],
                text = stringResource(
                    markerText,
                    container.number,
                    ScheduleFormat.relative(container.finishAtMinutes),
                    ScheduleFormat.clock(startAtMs, container.finishAtMinutes)
                )
            )
        }
        layout.points.forEach { point ->
            TimelinePointView(
                point = point,
                shift = shift,
                intakes = schedule.intakes.filter { it.index in point.intakeIndices },
                products = products,
                restoredKeys = restoredKeys,
                startAtMs = startAtMs,
                drinkPlanned = drinkPlanned,
                selected = selected in point.intakeIndices,
                onClick = { onSelect(if (selected in point.intakeIndices) 0 else point.intakeIndices.first()) }
            )
        }
    }
}

private fun laneTop(lane: Int): Dp = if (lane == 0) LANE_STEP else 0.dp

/** Heure de séance (« 1:00 ») et heure réelle (« 11:45 ») sous une graduation ; l'arrivée en gras. */
@Composable
private fun TickLabels(tick: TimelineTick, startAtMs: Long, metrics: TrackMetrics) {
    val weight = if (tick.end) FontWeight.Bold else FontWeight.Normal
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .offset(x = tick.xDp.dp - LABEL_WIDTH / 2, y = metrics.labelTop)
            .width(LABEL_WIDTH)
    ) {
        Text(
            ScheduleFormat.relative(tick.minutes),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = weight,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
        Text(
            ScheduleFormat.clock(startAtMs, tick.minutes),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = weight,
            color = LocalFuelPalette.current.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Repère « bidon / flasque n fini » sur la ligne de boisson : arche (forme de l'eau) et numéro (non cliquable). */
@Composable
private fun ContainerMarker(number: Int, xDp: Float, top: Dp, product: ProductSnapshot?, text: String) {
    val palette = LocalFuelPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .offset(x = xDp.dp - MARKER / 2, y = top)
            .clearAndSetSemantics { contentDescription = text }
    ) {
        ProductIconBadge(
            icon = product?.displayIcon ?: ProductIcon.BOTTLE,
            accent = product?.accent,
            contentDescription = null,
            size = MARKER,
            nutrient = Nutrient.WATER,
            modifier = Modifier.background(palette.surfaceContainer, NutrientShape.of(Nutrient.WATER))
        )
        Text(
            number.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = palette.onSurface,
            modifier = Modifier.padding(start = FuelDimens.gridUnit / 2)
        )
    }
}

/**
 * Badge d'une prise (ou de prises regroupées) : forme du nutriment principal du produit principal, conteneur ambre ;
 * choisi : ambre plein et plus grand (repérable sans la couleur, CA2). Cible de 48 dp ; pastille « +N » ou quantité.
 */
@Composable
private fun TimelinePointView(
    point: TimelinePoint,
    shift: Dp,
    intakes: List<ScheduledIntake>,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    startAtMs: Long,
    drinkPlanned: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalFuelPalette.current
    val first = intakes.firstOrNull() ?: return
    val keys = intakes.flatMap { intakeProducts(it, restoredKeys) }
    val distinct = keys.map { it.key }.distinct()
    val main = distinct.firstOrNull()?.let { products[it] }
    val quantity = keys.singleOrNull()?.quantity?.takeIf { it > 1.0 + EPSILON }
    val chip = when {
        distinct.size > 1 -> stringResource(R.string.timeline_more_products, distinct.size - 1)
        point.grouped -> stringResource(R.string.timeline_more_products, intakes.size - 1)
        quantity != null -> stringResource(R.string.timeline_quantity, SessionFormat.number(quantity, 1))
        else -> null
    }
    val relative = ScheduleFormat.relative(first.atMinutes)
    val clock = ScheduleFormat.clock(startAtMs, first.atMinutes)
    val drink = if (drinkPlanned) " " + stringResource(R.string.timeline_detail_drink) else ""
    val label = intakes.joinToString(" · ") { it.label } + drink
    val description = if (point.grouped) {
        stringResource(R.string.timeline_point_grouped, intakes.size, relative, clock, label)
    } else {
        stringResource(R.string.timeline_point, relative, clock, label)
    }
    val selectedText = stringResource(R.string.timeline_point_selected)
    val nutrient = main?.mainNutrient ?: Nutrient.CARBS
    val badge = if (selected) FuelDimens.nutrientBadgeSmall else FuelDimens.nutrientBadgeXSmall
    val container = if (selected) palette.tertiary else palette.tertiaryContainer
    val content = if (selected) palette.onTertiary else palette.onTertiaryContainer
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset(x = point.xDp.dp - POINT / 2, y = laneTop(point.lane) - shift)
            .size(POINT)
            // Un seul nœud lu d'un tenant (le clic fusionne le badge et le « +N », sans description propre).
            .semantics {
                contentDescription = description
                if (selected) stateDescription = selectedText
            }
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        ProductIconBadge(
            icon = main?.displayIcon ?: ProductIcon.BAG,
            accent = main?.accent,
            contentDescription = null,
            size = badge,
            tint = content,
            nutrient = nutrient,
            modifier = Modifier.background(container, NutrientShape.of(nutrient))
        )
        if (chip != null) {
            Text(
                chip,
                style = MaterialTheme.typography.labelLarge,
                color = palette.inverseOnSurface,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = CHIP_OFFSET_X, y = CHIP_OFFSET_Y)
                    .background(palette.inverseSurface, FuelShapes.full)
                    .padding(horizontal = FuelDimens.gridUnit)
            )
        }
    }
}

/**
 * Prise choisie (CA2) en bloc connecté : une ligne par prise du badge (heure de course, heure d'horloge, contenu,
 * « Déplacer » + « Supprimer », mêmes actions que la liste), puis la boisson (gorgées, bidons finis à côté), puis
 * « Fermer le détail ».
 */
@Composable
private fun IntakeDetailBlock(
    intakes: List<ScheduledIntake>,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    hydration: HydrationTrack?,
    nearContainers: List<ContainerMilestone>,
    words: ContainerUi?,
    startAtMs: Long,
    editable: Boolean,
    onClose: () -> Unit,
    onMove: (ScheduledIntake) -> Unit,
    onRemove: (ScheduledIntake) -> Unit
) {
    val count = intakes.size + if (hydration != null) 1 else 0
    Column(Modifier.padding(top = FuelDimens.blockGap)) {
        SegmentedGroup {
            intakes.forEachIndexed { i, intake ->
                SegmentedBlock(SegmentPosition.of(i, count)) {
                    IntakeDetail(
                        intake = intake,
                        schedule = schedule,
                        products = products,
                        restoredKeys = restoredKeys,
                        drink = hydration != null,
                        startAtMs = startAtMs,
                        editable = editable,
                        onMove = onMove,
                        onRemove = onRemove
                    )
                }
            }
            if (hydration != null) {
                SegmentedBlock(SegmentPosition.of(count - 1, count)) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                        modifier = Modifier.padding(FuelDimens.blockPadding)
                    ) {
                        Text(
                            stringResource(R.string.timeline_detail_sip, SessionFormat.number(hydration.sipMl)),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        nearContainers.forEach { container ->
                            val detailText = words?.timelineDetailDone ?: return@forEach
                            Text(
                                stringResource(
                                    detailText,
                                    container.number,
                                    SessionFormat.number(container.volumeMl),
                                    ScheduleFormat.relative(container.finishAtMinutes)
                                ),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
        FuelButton(
            text = stringResource(R.string.timeline_detail_close),
            onClick = onClose,
            variant = FuelButtonVariant.Text,
            size = FuelButtonSize.Medium,
            modifier = Modifier.align(Alignment.End)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntakeDetail(
    intake: ScheduledIntake,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    drink: Boolean,
    startAtMs: Long,
    editable: Boolean,
    onMove: (ScheduledIntake) -> Unit,
    onRemove: (ScheduledIntake) -> Unit
) {
    val palette = LocalFuelPalette.current
    val relative = ScheduleFormat.relative(intake.atMinutes)
    val clock = ScheduleFormat.clock(startAtMs, intake.atMinutes)
    val label = intake.label + if (drink) " " + stringResource(R.string.timeline_detail_drink) else ""
    val title = stringResource(R.string.timeline_detail_title, relative, clock, label)
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier.padding(FuelDimens.blockPadding)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockPadding)) {
            // Heures et libellé lus d'un tenant : « 1:00 · 10:30 : Gel 25 g + boire ».
            Column(Modifier.clearAndSetSemantics { text = AnnotatedString(title) }) {
                Text(relative, style = FuelTheme.textStyles.figureSmall, maxLines = 1, softWrap = false)
                Text(
                    stringResource(R.string.schedule_intake_clock, clock),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.clearAndSetSemantics { }
                )
                Text(
                    stringResource(
                        R.string.schedule_intake_values,
                        SessionFormat.number(intake.carbsGrams),
                        SessionFormat.number(intake.waterMl),
                        SessionFormat.number(intake.sodiumMg)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                    verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
                ) {
                    intakeProducts(intake, restoredKeys).forEach { product ->
                        val snapshot = products[product.key] ?: return@forEach
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProductIconBadge(
                                icon = snapshot.displayIcon,
                                accent = snapshot.accent,
                                contentDescription = null, // le nom suit en texte
                                size = FuelDimens.nutrientBadgeXSmall,
                                nutrient = snapshot.mainNutrient
                            )
                            val quantity = product.quantity?.takeIf { it > 1.0 + EPSILON }?.let {
                                " " + stringResource(R.string.timeline_quantity, SessionFormat.number(it, 1))
                            }.orEmpty()
                            Text(
                                snapshot.name + quantity,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = FuelDimens.gridUnit)
                            )
                        }
                    }
                }
                if (ScheduleMapping.inNoCarbWindow(intake, schedule)) {
                    Text(
                        schedule.parameters.outsideWindowLineText(LocalResources.current),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.error
                    )
                }
                // Ticket 119 (T5a) : repère « grosse prise d'un coup ».
                schedule.largeIntakeLineText(LocalResources.current, intake)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = palette.error)
                }
            }
        }
        if (editable) {
            val moveFor = stringResource(R.string.schedule_move_for, relative, intake.label)
            val removeFor = stringResource(R.string.schedule_remove_for, relative, intake.label)
            Row(horizontalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected)) {
                FuelButton(
                    text = stringResource(R.string.schedule_move),
                    onClick = { onMove(intake) },
                    variant = FuelButtonVariant.Tonal,
                    size = FuelButtonSize.Medium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = moveFor }
                )
                FuelButton(
                    text = stringResource(R.string.schedule_remove),
                    onClick = { onRemove(intake) },
                    variant = FuelButtonVariant.Danger,
                    size = FuelButtonSize.Medium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = removeFor }
                )
            }
        }
    }
}

/** Bandes des segments d'un triathlon (ticket 085-d3, maquette 085 § 4) : fond, hachures « rien pendant », filet. */
private fun DrawScope.drawBands(bands: List<TimelineBand>, top: Float, palette: FuelPalette) {
    val height = BAND_HEIGHT.toPx()
    val stroke = HATCH_STROKE.toPx()
    bands.forEach { band ->
        val x = band.startXDp.dp.toPx()
        val width = (band.endXDp - band.startXDp).dp.toPx()
        drawRect(
            if (band.nothingDuring) palette.surfaceContainerHighest else palette.surfaceContainer,
            topLeft = Offset(x, top),
            size = Size(width, height)
        )
        if (band.nothingDuring) {
            val step = HATCH_STEP.toPx()
            clipRect(x, top, x + width, top + height) {
                var start = x - height
                while (start < x + width) {
                    drawLine(palette.outlineVariant, Offset(start, top + height), Offset(start + height, top), stroke)
                    start += step
                }
            }
        }
        drawRect(palette.outlineVariant, Offset(x, top), Size(width, height), style = Stroke(width = stroke))
    }
}

/** Nom court d'un segment sur sa bande : « Nat. », « T1 », « Vélo », « T2 », « Course ». */
@StringRes
internal fun MultisportLeg.bandLabelRes(): Int = when (this) {
    MultisportLeg.SWIM -> R.string.schedule_tri_band_swim
    MultisportLeg.T1 -> R.string.schedule_tri_band_t1
    MultisportLeg.BIKE -> R.string.schedule_tri_band_bike
    MultisportLeg.T2 -> R.string.schedule_tri_band_t2
    MultisportLeg.RUN -> R.string.schedule_tri_band_run
}

private val BAND_HEIGHT = FuelDimens.icon
private val HATCH_STEP = 6.dp
private val HATCH_STROKE = 1.dp

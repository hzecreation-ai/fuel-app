package app.fuel.feature.fueling

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.Sport
import app.fuel.engine.schedule.ContainerMilestone
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.theme.LocalFuelPalette

/** Présentation des prises (ticket 030, CA3) : frise dans le temps ou liste détaillée du ticket 014. */
enum class ScheduleView { TIMELINE, LIST }

/** Bascule « Frise / Liste » (boutons segmentés, ≥ 48 dp). */
@Composable
internal fun ScheduleViewToggle(view: ScheduleView, onView: (ScheduleView) -> Unit) {
    // Palette validée (vert sapin) plutôt que les couleurs Material par défaut ; la coche double la couleur.
    val palette = LocalFuelPalette.current
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = palette.primaryContainer,
        activeContentColor = palette.onPrimaryContainer,
        activeBorderColor = palette.primary,
        inactiveContainerColor = palette.surface,
        inactiveContentColor = palette.onSurface,
        inactiveBorderColor = palette.primary
    )
    SingleChoiceSegmentedButtonRow(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        val choices = ScheduleView.entries
        choices.forEachIndexed { i, choice ->
            SegmentedButton(
                selected = view == choice,
                onClick = { onView(choice) },
                shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                colors = colors,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(
                        if (choice == ScheduleView.TIMELINE) {
                            R.string.timeline_view_timeline
                        } else {
                            R.string.timeline_view_list
                        }
                    )
                )
            }
        }
    }
}

// Géométrie verticale de la frise (dp), du haut vers le bas : deux rangées de points, ligne du temps, graduations,
// heures (de séance puis réelles), puis piste hydratation discrète.
private val POINT = 48.dp
private val LANE_STEP = 52.dp
private val BASELINE_Y = 116.dp
private val LABEL_Y = 126.dp
private val LABEL_HEIGHT = 20.dp
private val CLOCK_Y = 146.dp
private val HYDRATION_Y = 176.dp
private val MARKER = 24.dp
private val LABEL_WIDTH = 64.dp
private val CHIP_ROOM = 8.dp

/** Opacité de la bande hydratation : discrète, sous les prises. */
private const val HYDRATION_BAND_ALPHA = 0.3f

/** Fenêtre (min) où un repère de boisson est rattaché au détail d'une prise (fusion des rappels, ticket 028). */
private const val MARKER_WINDOW_MINUTES = 3.0

private const val EPSILON = 1e-9

/**
 * Frise du plan de ravito (ticket 030, CA1–CA2) : ligne du temps de 0:00 à la fin, graduée en temps de séance et en
 * heures réelles ([startAtMs]), défilable ; un point par prise (icône du produit principal, « +N » ou quantité) ;
 * piste hydratation continue en bande discrète avec les repères « bidon / flasque fini » ; toucher un point affiche
 * son détail sous la frise ([selected] : index de la prise touchée, 0 = aucune).
 */
@Composable
internal fun ScheduleTimelineSection(
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    hydration: HydrationTrack?,
    sport: Sport,
    startAtMs: Long?,
    selected: Int,
    onSelect: (Int) -> Unit,
    editable: Boolean,
    onMove: (ScheduledIntake) -> Unit,
    onRemove: (ScheduledIntake) -> Unit
) {
    val drinkPlanned = hydration != null && hydration.planned && !hydration.shortSession
    val containers = if (drinkPlanned) hydration.containers else emptyList()
    val cycling = sport == Sport.CYCLING
    val intakes = remember(schedule) { schedule.intakes.map { TimelineIntake(it.index, it.atMinutes) } }
    val description = pluralStringResource(
        R.plurals.timeline_description,
        schedule.intakes.size,
        ScheduleFormat.relative(schedule.durationMinutes),
        schedule.intakes.size
    )

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = maxWidth.value
        val layout = remember(schedule, containers, available) {
            ScheduleTimeline.layout(
                durationMinutes = schedule.durationMinutes,
                intakes = intakes,
                availableWidthDp = available,
                markers = containers.map { it.finishAtMinutes }
            )
        }
        Column {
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
                    cycling = cycling,
                    startAtMs = startAtMs,
                    drinkPlanned = drinkPlanned,
                    selected = selected,
                    onSelect = onSelect
                )
            }
            if (containers.isNotEmpty() && hydration != null) {
                Text(
                    stringResource(
                        if (cycling) R.string.timeline_legend_bottle else R.string.timeline_legend_flask,
                        SessionFormat.number(hydration.sipMl),
                        SessionFormat.number(hydration.rhythmMinutes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // Point touché : sa prise, ou toutes les prises regroupées dans ce point.
            val point = layout.points.firstOrNull { selected in it.intakeIndices }
            val selectedIntakes = schedule.intakes.filter { point != null && it.index in point.intakeIndices }
            if (point == null || selectedIntakes.isEmpty()) {
                Text(
                    stringResource(R.string.timeline_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else {
                val near = ScheduleTimeline.markersNear(point, intakes, layout.markers, MARKER_WINDOW_MINUTES)
                IntakeDetailCard(
                    intakes = selectedIntakes,
                    schedule = schedule,
                    products = products,
                    restoredKeys = restoredKeys,
                    hydration = hydration?.takeIf { drinkPlanned },
                    nearContainers = near.mapNotNull { containers.getOrNull(it.index) },
                    cycling = cycling,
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

/** Ligne du temps dessinée à la largeur de la frise : tiges, ligne, graduations, heures, piste hydratation, points. */
@Composable
private fun TimelineTrack(
    layout: TimelineLayout,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    containers: List<ContainerMilestone>,
    cycling: Boolean,
    startAtMs: Long?,
    drinkPlanned: Boolean,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val palette = LocalFuelPalette.current
    val edge = TimelineGeometry().edgeDp
    val labelsBottom = if (startAtMs != null) CLOCK_Y + LABEL_HEIGHT else LABEL_Y + LABEL_HEIGHT
    val fullHeight = if (containers.isNotEmpty()) HYDRATION_Y + MARKER + 4.dp else labelsBottom + 4.dp
    // Rangée du haut réservée seulement si une prise y est décalée (sinon, pas de vide au-dessus des points).
    // CHIP_ROOM : place du « +N » au-dessus des points (la frise défilante coupe ce qui dépasse).
    val shift = (if (layout.points.any { it.lane == 1 }) 0.dp else LANE_STEP) - CHIP_ROOM
    val height = fullHeight - shift
    Box(
        Modifier
            .width(layout.widthDp.dp)
            .height(height)
    ) {
        Canvas(Modifier.matchParentSize()) {
            val baseline = (BASELINE_Y - shift).toPx()
            val left = layout.xOf(0.0, edge).dp.toPx()
            val right = layout.xOf(layout.durationMinutes, edge).dp.toPx()
            // Tiges des points vers la ligne du temps.
            layout.points.forEach { point ->
                val x = point.xDp.dp.toPx()
                val bottom = (laneTop(point.lane) - shift + POINT).toPx()
                drawLine(palette.onSurfaceVariant, Offset(x, bottom), Offset(x, baseline), strokeWidth = 1.5.dp.toPx())
            }
            // Ligne du temps (épaisse, bouts ronds) et graduations (plus longues au départ et à l'arrivée).
            drawLine(
                palette.onSurfaceVariant,
                Offset(left, baseline),
                Offset(right, baseline),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
            layout.ticks.forEach { tick ->
                val x = tick.xDp.dp.toPx()
                val half = if (tick.end || tick.minutes == 0.0) 8.dp.toPx() else 5.dp.toPx()
                drawLine(
                    palette.onSurfaceVariant,
                    Offset(x, baseline - half),
                    Offset(x, baseline + half),
                    strokeWidth = 2.dp.toPx()
                )
            }
            // Piste hydratation : bande claire continue de 0:00 à la fin (boire en continu, ticket 028).
            if (containers.isNotEmpty()) {
                val band = 6.dp.toPx()
                val y = (HYDRATION_Y - shift + MARKER / 2).toPx() - band / 2
                drawRoundRect(
                    palette.primary.copy(alpha = HYDRATION_BAND_ALPHA),
                    topLeft = Offset(left, y),
                    size = Size(right - left, band),
                    cornerRadius = CornerRadius(band / 2)
                )
            }
        }
        layout.ticks.forEach { tick -> TickLabels(tick, startAtMs, shift) }
        layout.markers.forEach { marker ->
            val container = containers.getOrNull(marker.index) ?: return@forEach
            ContainerMarker(
                number = container.number,
                xDp = marker.xDp,
                shift = shift,
                product = products[container.itemId],
                text = stringResource(
                    if (cycling) R.string.timeline_bottle_marker else R.string.timeline_flask_marker,
                    container.number,
                    ScheduleFormat.relative(container.finishAtMinutes)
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
private fun TickLabels(tick: TimelineTick, startAtMs: Long?, shift: Dp) {
    val weight = if (tick.end) FontWeight.Bold else FontWeight.Normal
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .offset(x = tick.xDp.dp - LABEL_WIDTH / 2, y = LABEL_Y - shift)
            .width(LABEL_WIDTH)
    ) {
        Text(
            ScheduleFormat.relative(tick.minutes),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = weight,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.height(LABEL_HEIGHT)
        )
        if (startAtMs != null) {
            Text(
                ScheduleFormat.clock(startAtMs, tick.minutes),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = weight,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.height(LABEL_HEIGHT)
            )
        }
    }
}

/** Repère « bidon / flasque n fini » sur la bande hydratation : pastille du produit et numéro (non cliquable). */
@Composable
private fun ContainerMarker(number: Int, xDp: Float, shift: Dp, product: ProductSnapshot?, text: String) {
    val palette = LocalFuelPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .offset(x = xDp.dp - MARKER / 2, y = HYDRATION_Y - shift)
            .clearAndSetSemantics { contentDescription = text }
    ) {
        Box(
            Modifier
                .size(MARKER)
                .background(palette.surface, CircleShape)
        ) {
            ProductIconBadge(
                icon = product?.displayIcon ?: ProductIcon.BOTTLE,
                accent = product?.accent,
                contentDescription = null,
                size = MARKER
            )
        }
        Text(
            number.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = palette.primary,
            modifier = Modifier.padding(start = 2.dp)
        )
    }
}

/** Point d'une prise (ou de prises regroupées) : icône du produit principal, pastille « +N » ou quantité. */
@Composable
private fun TimelinePointView(
    point: TimelinePoint,
    shift: Dp,
    intakes: List<ScheduledIntake>,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    startAtMs: Long?,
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
    val clock = startAtMs?.let { ScheduleFormat.clock(it, first.atMinutes) } ?: relative
    val drink = if (drinkPlanned) " " + stringResource(R.string.timeline_detail_drink) else ""
    val label = intakes.joinToString(" · ") { it.label } + drink
    val description = if (point.grouped) {
        stringResource(R.string.timeline_point_grouped, intakes.size, relative, clock, label)
    } else {
        stringResource(R.string.timeline_point, relative, clock, label)
    }
    val selectedText = stringResource(R.string.timeline_point_selected)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset(x = point.xDp.dp - POINT / 2, y = laneTop(point.lane) - shift)
            .size(POINT)
            .background(palette.surface, CircleShape)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) palette.primary else palette.onSurfaceVariant,
                shape = CircleShape
            )
            // Un seul nœud lu d'un tenant (le clic fusionne la pastille et le « +N », sans description propre).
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
            size = 40.dp
        )
        if (chip != null) {
            Text(
                chip,
                style = MaterialTheme.typography.labelMedium,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = palette.onPrimary,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 10.dp, y = (-6).dp)
                    .background(palette.primary, RoundedCornerShape(10.dp))
                    .padding(horizontal = 5.dp)
            )
        }
    }
}

/** Détail d'un point touché (CA2) : « 0:40 · 11:25 : gel + boire », produits, glucides, eau, sodium, repères. */
@Composable
private fun IntakeDetailCard(
    intakes: List<ScheduledIntake>,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    hydration: HydrationTrack?,
    nearContainers: List<ContainerMilestone>,
    cycling: Boolean,
    startAtMs: Long?,
    editable: Boolean,
    onClose: () -> Unit,
    onMove: (ScheduledIntake) -> Unit,
    onRemove: (ScheduledIntake) -> Unit
) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            intakes.forEach { intake ->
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
            if (hydration != null) {
                Text(
                    stringResource(R.string.timeline_detail_sip, SessionFormat.number(hydration.sipMl)),
                    style = MaterialTheme.typography.bodyMedium
                )
                nearContainers.forEach { container ->
                    Text(
                        stringResource(
                            if (cycling) R.string.timeline_detail_bottle_done else R.string.timeline_detail_flask_done,
                            container.number,
                            SessionFormat.number(container.volumeMl),
                            ScheduleFormat.relative(container.finishAtMinutes)
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            TextButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.End)
                    .heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.timeline_detail_close)) }
        }
    }
}

@Composable
private fun IntakeDetail(
    intake: ScheduledIntake,
    schedule: IntakeSchedule,
    products: Map<String, ProductSnapshot>,
    restoredKeys: Map<String, String?>,
    drink: Boolean,
    startAtMs: Long?,
    editable: Boolean,
    onMove: (ScheduledIntake) -> Unit,
    onRemove: (ScheduledIntake) -> Unit
) {
    val relative = ScheduleFormat.relative(intake.atMinutes)
    val clock = startAtMs?.let { ScheduleFormat.clock(it, intake.atMinutes) } ?: relative
    val label = intake.label + if (drink) " " + stringResource(R.string.timeline_detail_drink) else ""
    Text(
        stringResource(R.string.timeline_detail_title, relative, clock, label),
        style = MaterialTheme.typography.titleMedium
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        intakeProducts(intake, restoredKeys).forEach { product ->
            val snapshot = products[product.key] ?: return@forEach
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProductIconBadge(
                    icon = snapshot.displayIcon,
                    accent = snapshot.accent,
                    contentDescription = null, // le nom suit en texte
                    size = 32.dp
                )
                val quantity = product.quantity?.takeIf { it > 1.0 + EPSILON }?.let {
                    " " + stringResource(R.string.timeline_quantity, SessionFormat.number(it, 1))
                }.orEmpty()
                Text(
                    snapshot.name + quantity,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }
    Text(
        stringResource(
            R.string.schedule_intake_values,
            SessionFormat.number(intake.carbsGrams),
            SessionFormat.number(intake.waterMl),
            SessionFormat.number(intake.sodiumMg)
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (ScheduleMapping.inNoCarbWindow(intake, schedule)) {
        Text(
            stringResource(R.string.schedule_intake_no_carb_window),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
    if (editable) {
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            val moveFor = stringResource(R.string.schedule_move_for, relative, intake.label)
            val removeFor = stringResource(R.string.schedule_remove_for, relative, intake.label)
            TextButton(
                onClick = { onMove(intake) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = moveFor }
            ) { Text(stringResource(R.string.schedule_move)) }
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = { onRemove(intake) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = removeFor }
            ) { Text(stringResource(R.string.schedule_remove)) }
        }
    }
}

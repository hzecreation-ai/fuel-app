package app.fuel.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.CompanionStop
import app.fuel.domain.StopState
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.KeepScreenOn
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

/** Étiquette de test de la carte « Prochaine prise à » d'une séance sans rappel. */
const val LIVE_SILENT_CARD_TAG = "live_silent_card"

private val SILENT_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Contour clair de l'état « Maintenant » (maquette 084-a § 5 : 4 dp). */
private val NOW_BORDER = FuelDimens.gridUnit

/** Marge intérieure de la carte (comme `NextIntakeCard` : 20 dp). */
private val SILENT_CARD_PADDING = FuelDimens.gridUnit * 5

private const val MS_PER_MINUTE = 60_000L

/**
 * Séance en cours **sans rappel** (ticket 084-g, CA5, CA5 bis, CA9 ; maquette 084-a § 5, écran 3) : chrono, frise
 * d'après l'heure, carte ambre « Prochaine prise à » (heure réelle, pauses comprises) qui passe à « Maintenant » pendant
 * 5 min puis avance seule, « Toutes les prises » en lecture seule avec « Aucun rappel ». Ni « Pris » / « Sauté », ni
 * cumuls, ni bandeau des rappels. En bas : Pause + Terminer (ou « Démarrer » d'une séance prête) ; menu « ⋮ » :
 * « Carte accompagnateur ». Écran maintenu allumé pendant la séance démarrée.
 */
@Composable
internal fun SilentContent(
    ui: LiveSessionUi,
    session: SessionEntity,
    nowMs: Long,
    actions: LiveScreenActions,
    palette: FuelPalette
) {
    KeepScreenOn(enabled = ui.active)
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    // Séance prête : heures « si tu pars maintenant », comme le mode « prête » des autres sports (ticket 040).
    val shown = if (ui.ready) session.copy(startedAt = nowMs, pausedAt = null, pausedTotalMs = 0) else session
    val states = CompanionPlanModel.states(shown, ui.stops, nowMs)
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) { StatusRow(session, ui.paused, nowMs, palette, ready = ui.ready) }
        SilentMenu(actions.onCompanionCard, palette)
        if (ui.active) CancelButton(onClick = { confirmCancel = true }, palette = palette)
    }
    if (confirmCancel) {
        CancelDialog(
            onConfirm = {
                confirmCancel = false
                actions.onCancel()
            },
            onKeep = { confirmCancel = false }
        )
    }
    Chrono(session, ui.paused, nowMs, palette)
    WavyTimeline(
        WavyTimelineModel.silent(shown, ui.stops, states, nowMs),
        ui.paused,
        description = timelineDescription(shown, ui.stops, states)
    )
    SilentNextCard(shown, ui.stops, states, nowMs, palette)
    SilentStopList(shown, ui.stops, states, palette)
    if (ui.ready) {
        val startFor = stringResource(R.string.live_start_for, sessionName(session))
        Button(
            onClick = actions.onStart,
            shape = FuelShapes.full,
            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FuelDimens.intakeAction)
                .semantics { contentDescription = startFor }
        ) { Text(stringResource(R.string.live_start), style = MaterialTheme.typography.titleLarge) }
    } else {
        BottomBar(ui.paused, actions, palette, showIntakes = false)
    }
}

/** Menu « ⋮ » : « Carte accompagnateur » (cible de 48 dp, libellé). */
@Composable
private fun SilentMenu(onCompanionCard: () -> Unit, palette: FuelPalette) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(FuelDimens.minTouchTarget)) {
            Icon(
                painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.live_menu),
                tint = palette.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.schedule_companion_card)) },
                onClick = {
                    open = false
                    onCompanionCard()
                }
            )
        }
    }
}

/** Carte ambre : prochaine prise à l'heure réelle, « Maintenant » pendant 5 min, ou « Plus de prise prévue ». */
@Composable
private fun SilentNextCard(
    session: SessionEntity,
    stops: List<CompanionStop>,
    states: List<StopState>,
    nowMs: Long,
    palette: FuelPalette
) {
    val ink = palette.onTertiary
    val index = CompanionPlanModel.current(states)
    val now = index != null && states[index] == StopState.NOW
    val base = Modifier
        .fillMaxWidth()
        .clip(FuelShapes.hero)
        .background(palette.tertiary)
    val modifier = (if (now) base.border(NOW_BORDER, palette.onSurface, FuelShapes.hero) else base)
        .padding(SILENT_CARD_PADDING)
        .testTag(LIVE_SILENT_CARD_TAG)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        if (index == null) {
            Text(stringResource(R.string.live_silent_done), style = MaterialTheme.typography.headlineSmall, color = ink)
            val left = session.durationMin * MS_PER_MINUTE - LiveSessionModel.elapsedMs(session, nowMs)
            if (left > 0) {
                Text(
                    stringResource(R.string.live_silent_end_in, minutes(ceilMinutes(left))),
                    style = MaterialTheme.typography.bodyLarge,
                    color = ink
                )
            }
            return@Column
        }
        val stop = stops[index]
        val until = CompanionPlanModel.untilMs(session, stop, nowMs)
        val countdown = if (now) {
            stringResource(R.string.live_silent_since, minutes((-until / MS_PER_MINUTE).toInt()))
        } else {
            stringResource(R.string.live_silent_in, minutes(ceilMinutes(until)))
        }
        // Police agrandie : « dans N min » passe sous l'heure, qui garde toute la largeur.
        val inline = NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (now) R.string.live_silent_now else R.string.live_silent_next),
                    style = MaterialTheme.typography.titleMedium,
                    color = ink,
                    modifier = Modifier.semantics { heading() }
                )
                GiantFigure(
                    clockOf(CompanionPlanModel.wallMs(session, stop.offsetSec)),
                    FuelTheme.textStyles.displayCountdown,
                    FuelTheme.textStyles.displayCountdownMinSize,
                    ink
                )
                if (inline) Text(countdown, style = MaterialTheme.typography.titleMedium, color = ink)
            }
            if (!inline) Text(countdown, style = MaterialTheme.typography.titleMedium, color = ink)
        }
        SilentStopDetail(stop, ink)
    }
}

/** Contenu d'un arrêt sur la carte : quantité puis mode (« 180 mL de boisson » / « tendue par l'accompagnateur »). */
@Composable
private fun SilentStopDetail(stop: CompanionStop, ink: androidx.compose.ui.graphics.Color) {
    val title = MaterialTheme.typography.titleLarge
    val body = MaterialTheme.typography.bodyMedium
    if (!stop.described) Text(stop.label, style = title, color = ink)
    if (stop.drinkMl > 0.0) {
        Column {
            Text(
                stringResource(
                    R.string.live_silent_drink,
                    SessionFormat.number(CompanionPlanModel.shownDrink(stop.drinkMl))
                ),
                style = title,
                color = ink
            )
            Text(stringResource(R.string.live_silent_drink_by), style = body, color = ink)
        }
    }
    if (stop.gels > 0.0) {
        Column {
            Text(
                pluralStringResource(
                    R.plurals.companion_gels,
                    ceil(stop.gels).toInt(),
                    SessionFormat.number(stop.gels, 1)
                ),
                style = title,
                color = ink
            )
            Text(stringResource(R.string.live_silent_gel_in), style = body, color = ink)
        }
    }
    stop.others.forEach { other ->
        Text(
            CompanionTexts.other(LocalResources.current, other),
            style = title,
            color = ink
        )
    }
    Text(
        "${CompanionTexts.carbs(LocalResources.current, stop.carbsG)} " +
            stringResource(R.string.companion_carbs_label),
        style = body,
        color = ink
    )
}

/** « Toutes les prises » en lecture seule, « Aucun rappel » ; « heure passée » (gris) / « prochaine » (ambre). */
@Composable
private fun SilentStopList(
    session: SessionEntity,
    stops: List<CompanionStop>,
    states: List<StopState>,
    palette: FuelPalette
) {
    if (stops.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.live_silent_all),
                style = MaterialTheme.typography.titleMedium,
                color = palette.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
            Text(
                stringResource(R.string.live_silent_no_reminder),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        stops.forEachIndexed { index, stop ->
            val state = states[index]
            val passed = state == StopState.PASSED
            val color = if (passed) palette.onSurfaceVariant else palette.onSurface
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = FuelDimens.minTouchTarget)
                    .semantics(mergeDescendants = true) {}
            ) {
                Text(
                    clockOf(CompanionPlanModel.wallMs(session, stop.offsetSec)),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (state == StopState.NOW || state == StopState.NEXT) palette.tertiary else color
                )
                Text(
                    summaryOf(stop),
                    style = MaterialTheme.typography.bodyLarge,
                    color = color,
                    modifier = Modifier.weight(1f)
                )
                when (state) {
                    StopState.PASSED -> Text(
                        stringResource(R.string.live_silent_passed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )

                    // L'arrêt « Maintenant » est déjà sur la carte ambre : pas de « prochaine » (BUG-207).
                    StopState.NEXT -> Text(
                        stringResource(R.string.live_silent_upcoming),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.tertiary
                    )

                    StopState.NOW, StopState.LATER -> Unit
                }
            }
        }
    }
}

/** Contenu court d'un arrêt : « 180 mL · 1 gel · 45 g ». */
@Composable
private fun summaryOf(stop: CompanionStop): String = buildList {
    if (!stop.described) add(stop.label)
    if (stop.drinkMl > 0.0) add(CompanionTexts.drink(LocalResources.current, stop.drinkMl))
    if (stop.gels > 0.0) {
        add(pluralStringResource(R.plurals.companion_gels, ceil(stop.gels).toInt(), SessionFormat.number(stop.gels, 1)))
    }
    stop.others.forEach { add(CompanionTexts.other(LocalResources.current, it)) }
    add(CompanionTexts.carbs(LocalResources.current, stop.carbsG))
}.joinToString(" · ")

@Composable
private fun minutes(value: Int): String = CompanionTexts.countdown(LocalResources.current, value)

private fun ceilMinutes(ms: Long): Int = ceil(ms.coerceAtLeast(0).toDouble() / MS_PER_MINUTE).toInt()

private fun clockOf(epochMs: Long): String =
    SILENT_CLOCK.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

/**
 * Description de la frise sans vocabulaire de suivi (BUG-207) : « 4 arrêts, prochain à 09:34 » (heure d'horloge),
 * « 4 arrêts » après le dernier.
 */
@Composable
private fun timelineDescription(session: SessionEntity, stops: List<CompanionStop>, states: List<StopState>): String {
    if (stops.isEmpty()) return stringResource(R.string.live_timeline_empty)
    val count = pluralStringResource(R.plurals.companion_stops, stops.size, stops.size)
    val index = CompanionPlanModel.current(states) ?: return count
    return stringResource(
        R.string.live_silent_timeline_next,
        count,
        clockOf(CompanionPlanModel.wallMs(session, stops[index].offsetSec))
    )
}

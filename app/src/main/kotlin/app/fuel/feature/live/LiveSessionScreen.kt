package app.fuel.feature.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.ReminderPlan
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.LiveSessionPalette
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Actions de l'écran « Séance en cours ». */
data class LiveScreenActions(
    val onTaken: () -> Unit = {},
    val onSkipped: () -> Unit = {},
    val onUndo: (LiveDecision) -> Unit = {},
    val onDecisionShown: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onResume: () -> Unit = {},
    /** Appelé après l'appui long de 1 s sur « Terminer » (SEC-6). */
    val onFinish: () -> Unit = {},
    /** « Prises » : liste des horaires de la séance (lecture seule). */
    val onOpenIntakes: () -> Unit = {},
    /** Bandeau « Rappels peut-être en retard — Vérifier » : écran Rappels & batterie. */
    val onCheckReminders: () -> Unit = {},
    val onBack: () -> Unit = {},
    /** « Démarrer » du mode « prête » (ticket 040) : chemin de démarrage habituel (autorisation, rappels). */
    val onStart: () -> Unit = {}
)

/** Durée de l'appui long sur « Terminer » (principes.md, décision du porteur). */
const val FINISH_HOLD_MS: Int = 1_000

/** Durée du message « Annuler » après Pris / Sauté (principes.md, règle 5). */
const val UNDO_DELAY_MS: Long = 5_000

/** Étiquettes de test de la carte du haut : en attente, ou « À prendre » (ticket 037). */
const val LIVE_CARD_TAG = "live_card"
const val LIVE_CARD_DUE_TAG = "live_card_due"
private val DUE_BORDER = 4.dp

/** Étiquette de test de la racine (fond noir vérifié par SEC-1). */
const val LIVE_ROOT_TAG = "live_root"

private val TNUM = TextStyle(fontFeatureSettings = "tnum")
private val CARD_SHAPE = RoundedCornerShape(20.dp)
private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Séance en cours, sans état (maquette `docs/design/015-seance-en-cours.svg`) : toujours sur fond noir, chrono,
 * prochaine prise (compte à rebours, quoi prendre, icône du produit), Pris / Sauté ≥ 72 dp, cumuls réalisé / cible,
 * Pause / Prises / Terminer (appui long 1 s). [nowMs] : heure murale courante (fournie par la route, toutes les s).
 */
@Composable
fun LiveSessionContent(
    ui: LiveSessionUi,
    nowMs: Long,
    actions: LiveScreenActions,
    decision: LiveDecision? = null,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    // Même schéma que BUG-023 : affiché dans une portée indépendante de la clé, puis consommé.
    LaunchedEffect(decision) {
        val shown = decision ?: return@LaunchedEffect
        val message = resources.getString(
            if (shown.status == IntakeStatus.TAKEN) R.string.live_noted else R.string.live_skipped_noted
        )
        val undo = resources.getString(R.string.live_undo)
        scope.launch {
            val dismiss: Job = launch {
                delay(UNDO_DELAY_MS)
                snackbar.currentSnackbarData?.dismiss()
            }
            val result = snackbar.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Indefinite)
            dismiss.cancel()
            if (result == SnackbarResult.ActionPerformed) actions.onUndo(shown)
        }
        actions.onDecisionShown()
    }
    CompositionLocalProvider(LocalFuelPalette provides LiveSessionPalette) {
        val palette = LiveSessionPalette
        Scaffold(
            containerColor = palette.background,
            contentColor = palette.onSurface,
            snackbarHost = { SnackbarHost(snackbar) },
            modifier = Modifier.testTag(LIVE_ROOT_TAG)
        ) { padding ->
            val session = ui.session
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background)
                    .padding(padding)
                    // SEC-10 : à 200 % de police, l'écran défile au lieu de tronquer.
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                when {
                    ui.loading -> Unit
                    session != null && ui.ready -> ReadyContent(ui, session, nowMs, actions, palette)
                    session == null || !ui.active -> NotActive(actions.onBack)
                    else -> ActiveContent(ui, session, nowMs, actions, palette)
                }
            }
        }
    }
}

@Composable
private fun NotActive(onBack: () -> Unit) {
    val palette = LocalFuelPalette.current
    Text(stringResource(R.string.live_not_active), fontSize = 18.sp, color = palette.onSurface)
    Button(
        onClick = onBack,
        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) { Text(stringResource(R.string.live_back_home)) }
}

@Composable
private fun ActiveContent(
    ui: LiveSessionUi,
    session: SessionEntity,
    nowMs: Long,
    actions: LiveScreenActions,
    palette: FuelPalette
) {
    if (ui.degraded) DegradedBanner(actions.onCheckReminders, palette)
    StatusRow(session, ui.paused, nowMs, palette)
    Chrono(session, ui.paused, nowMs, palette)
    val current = ui.current
    val cardState = ui.cardState(nowMs)
    NextIntakeCard(ui, session, current, cardState, nowMs)
    if (ui.missed > 0) {
        // Recette PO point 2 : après des prises manquées, ne pas rattraper.
        Text(
            pluralStringResource(R.plurals.live_missed, ui.missed, ui.missed),
            fontSize = 16.sp,
            color = palette.belowTarget
        )
    }
    DecisionButtons(current, ui.paused, cardState == IntakeCardState.DUE, actions, palette)
    ProgressSection(ui, session, nowMs, palette)
    BottomBar(ui.paused, actions, palette)
}

/**
 * Mode « prête » (ticket 040, décision du porteur du 30/11) : même mise en page que la séance en cours, chrono à 0 et
 * fin prévue si l'on part maintenant, première prise à son heure prévue ; pas de Pris / Sauté tant que la séance n'est
 * pas démarrée ; en bas, un grand « Démarrer » à la place de Pause / Terminer. Une fois démarrée (séance `RUNNING`
 * lue dans Room), l'écran passe en mode « en cours » sans changer de page.
 */
@Composable
private fun ReadyContent(
    ui: LiveSessionUi,
    session: SessionEntity,
    nowMs: Long,
    actions: LiveScreenActions,
    palette: FuelPalette
) {
    StatusRow(session, paused = false, nowMs = nowMs, palette = palette, ready = true)
    Chrono(session, paused = false, nowMs = nowMs, palette = palette)
    NextIntakeCard(ui, session, ui.current, ui.cardState(nowMs), nowMs)
    Text(stringResource(R.string.live_ready_hint), fontSize = 16.sp, color = palette.onSurfaceVariant)
    ProgressSection(ui, session, nowMs, palette)
    val haptic = LocalHapticFeedback.current
    val startFor = stringResource(R.string.live_start_for, sessionName(session))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.onStart()
            },
            shape = CARD_SHAPE,
            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 76.dp)
                .semantics { contentDescription = startFor }
        ) { Text(stringResource(R.string.live_start), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        TextButton(
            onClick = actions.onOpenIntakes,
            colors = ButtonDefaults.textButtonColors(contentColor = palette.primary),
            modifier = Modifier.heightIn(min = 56.dp)
        ) { Text(stringResource(R.string.live_intakes), fontSize = 16.sp) }
    }
}

@Composable
private fun DegradedBanner(onCheck: () -> Unit, palette: FuelPalette) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .border(2.dp, palette.error, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            stringResource(R.string.live_degraded_banner),
            color = palette.error,
            fontSize = 16.sp,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onCheck,
            colors = ButtonDefaults.textButtonColors(contentColor = palette.error),
            modifier = Modifier.heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.live_degraded_check), fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun StatusRow(
    session: SessionEntity,
    paused: Boolean,
    nowMs: Long,
    palette: FuelPalette,
    ready: Boolean = false
) {
    val pill = when {
        ready -> stringResource(R.string.live_status_ready)

        paused -> {
            val pauseMs = (nowMs - (session.pausedAt ?: nowMs)).coerceAtLeast(0)
            stringResource(R.string.live_status_paused, ReminderPlan.formatCountdown(pauseMs))
        }

        else -> stringResource(R.string.live_status_running)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            pill,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (paused) palette.onTertiary else palette.onPrimary,
            style = TNUM,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (paused) palette.belowTarget else palette.primary)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
        Text(
            sessionName(session),
            fontSize = 16.sp,
            color = palette.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.semantics { heading() }
        )
    }
}

@Composable
private fun sessionName(session: SessionEntity): String =
    session.originName?.takeIf { it.isNotBlank() } ?: stringResource(session.sport.labelRes())

@Composable
private fun Chrono(session: SessionEntity, paused: Boolean, nowMs: Long, palette: FuelPalette) {
    val resources = LocalResources.current
    val elapsed = LiveSessionModel.elapsedMs(session, nowMs)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        // SEC-2 : chrono 72 sp, chiffres tabulaires ; figé et grisé en pause (SEC-7).
        Text(
            ReminderPlan.formatChrono(elapsed),
            fontSize = 72.sp,
            fontWeight = FontWeight.Bold,
            style = TNUM,
            color = if (paused) palette.onSurfaceVariant else palette.onSurface,
            textAlign = TextAlign.Center
        )
        val end = Instant.ofEpochMilli(LiveSessionModel.plannedEndMs(session, nowMs)).atZone(ZoneId.systemDefault())
        Text(
            stringResource(
                R.string.live_subline,
                SessionFormat.duration(resources, session.durationMin.toDouble()),
                CLOCK_FORMAT.format(end)
            ),
            fontSize = 16.sp,
            color = palette.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Carte du haut (design 015, zone 3 ; ticket 037) : « Prochaine prise dans … » en attente, puis « À prendre » avec un
 * compte à rebours négatif dès que la prise est notifiée, jusqu'à « Pris » ou « Sauté ». La couleur n'est jamais le
 * seul signal (CA5) : titre « À prendre » et signe « − » toujours présents, bordure claire en plus de l'ambre.
 */
@Composable
private fun NextIntakeCard(
    ui: LiveSessionUi,
    session: SessionEntity,
    current: ScheduledIntakeEntity?,
    state: IntakeCardState,
    nowMs: Long
) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val ink = palette.onTertiary
    val due = state == IntakeCardState.DUE
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CARD_SHAPE)
            .background(palette.tertiary)
            .then(if (due) Modifier.border(DUE_BORDER, palette.onSurface, CARD_SHAPE) else Modifier)
            .testTag(if (due) LIVE_CARD_DUE_TAG else LIVE_CARD_TAG)
            .padding(20.dp)
    ) {
        when (state) {
            IntakeCardState.SUSPENDED -> Text(stringResource(R.string.live_suspended), fontSize = 24.sp, color = ink)

            IntakeCardState.NONE -> {
                Text(
                    stringResource(R.string.live_no_more),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    color = ink
                )
                val remaining = (LiveSessionModel.plannedEndMs(session, nowMs) - nowMs).coerceAtLeast(0)
                Text(
                    stringResource(
                        R.string.live_end_in,
                        SessionFormat.duration(resources, (remaining / 60_000).toDouble())
                    ),
                    fontSize = 16.sp,
                    color = ink
                )
            }

            IntakeCardState.UPCOMING -> if (current != null) {
                Text(stringResource(R.string.live_next_in), fontSize = 16.sp, color = ink)
                // SEC-2 : compte à rebours 64 sp, chiffres tabulaires.
                BigFigure(ReminderPlan.formatCountdown(LiveSessionModel.countdownMs(session, current, nowMs)), ink)
                IntakeWhat(ui, current, ink)
            }

            IntakeCardState.DUE -> if (current != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.live_to_take),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )
                    // CA4 : la carte montre la plus ancienne prise sans réponse, les suivantes sont comptées.
                    if (ui.unanswered > 0) {
                        Text(
                            stringResource(R.string.live_waiting, ui.unanswered),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.tertiary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(ink)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                // CA2 : temps écoulé depuis l'heure prévue, en temps de séance (figé en pause).
                BigFigure(LiveSessionModel.formatOverdue(LiveSessionModel.overdueMs(session, current, nowMs)), ink)
                IntakeWhat(ui, current, ink)
                if (ui.paused) Text(stringResource(R.string.live_suspended), fontSize = 16.sp, color = ink)
            }
        }
    }
}

@Composable
private fun BigFigure(text: String, ink: Color) {
    Text(text, fontSize = 64.sp, fontWeight = FontWeight.Bold, style = TNUM, color = ink)
}

/** Quoi prendre : icône du produit principal (ticket 032, CA3), libellé et apports. */
@Composable
private fun IntakeWhat(ui: LiveSessionUi, current: ScheduledIntakeEntity, ink: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        current.sessionItemId?.let { ui.products[it] }?.let { product ->
            ProductIconBadge(
                icon = product.displayIcon,
                accent = product.accent,
                contentDescription = null,
                size = 48.dp,
                tint = ink
            )
        }
        Text(current.label, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = ink, maxLines = 2)
    }
    Text(supply(current), fontSize = 14.sp, color = ink)
}

@Composable
private fun supply(intake: ScheduledIntakeEntity): String {
    val parts = buildList {
        if (intake.carbsG > 0) add(stringResource(R.string.live_supply_carbs, intake.carbsG.roundToLong().toString()))
        if (intake.waterMl > 0) add(stringResource(R.string.live_supply_water, intake.waterMl.roundToLong().toString()))
        if (intake.sodiumMg > 0) {
            add(stringResource(R.string.live_supply_sodium, intake.sodiumMg.roundToLong().toString()))
        }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun DecisionButtons(
    current: ScheduledIntakeEntity?,
    paused: Boolean,
    due: Boolean,
    actions: LiveScreenActions,
    palette: FuelPalette
) {
    val haptic = LocalHapticFeedback.current
    val label = current?.label.orEmpty()
    val takenFor = stringResource(R.string.live_taken_for, label)
    val skippedFor = stringResource(R.string.live_skipped_for, label)
    // Actifs aussi en pause (décision du porteur, 30/11) : comme l'action « Pris » de la notification.
    val enabled = current != null
    // SEC-3 : ≥ 72 dp de haut, demi-largeur, 12 dp d'écart ; plus hauts et contour de « Sauté » plus marqué quand une
    // prise est à prendre (ticket 037, CA1).
    val height = if (due) 88.dp else 76.dp
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.onTaken()
            },
            enabled = enabled,
            shape = CARD_SHAPE,
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primary,
                contentColor = palette.onPrimary,
                disabledContainerColor = palette.skeleton,
                disabledContentColor = palette.onSurfaceVariant
            ),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = height)
                .semantics { contentDescription = takenFor }
        ) { Text(stringResource(R.string.live_taken), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.onSkipped()
            },
            enabled = enabled,
            shape = CARD_SHAPE,
            border = BorderStroke(2.dp, if (due && enabled) palette.onSurface else palette.onSurfaceVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = palette.onSurface,
                disabledContentColor = palette.onSurfaceVariant
            ),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = height)
                .semantics { contentDescription = skippedFor }
        ) { Text(stringResource(R.string.live_skipped), fontSize = 24.sp, fontWeight = FontWeight.Medium) }
    }
}

@Composable
private fun ProgressSection(ui: LiveSessionUi, session: SessionEntity, nowMs: Long, palette: FuelPalette) {
    val progress = LiveSessionModel.progress(session, ui.intakes, ui.hydration, nowMs, ui.intervalMin)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(
                R.string.live_progress_title,
                ReminderPlan.formatSessionTime(LiveSessionModel.elapsedMs(session, nowMs))
            ),
            fontSize = 14.sp,
            color = palette.onSurfaceVariant
        )
        ProgressBar(stringResource(R.string.live_carbs), R.string.live_value_g, progress.carbs, palette)
        ProgressBar(stringResource(R.string.live_water), R.string.live_value_ml, progress.water, palette)
        ProgressBar(stringResource(R.string.live_sodium), R.string.live_value_mg, progress.sodium, palette)
    }
}

@Composable
private fun ProgressBar(label: String, valueRes: Int, value: NutrientProgress, palette: FuelPalette) {
    if (value.state == ProgressState.BY_THIRST) {
        ByThirstRow(label, palette)
        return
    }
    val (stateRes, color) = when (value.state) {
        ProgressState.OK -> R.string.live_state_ok to Color(0xFF7DD99A)
        ProgressState.BEHIND -> R.string.live_state_behind to palette.belowTarget
        ProgressState.AHEAD -> R.string.live_state_ahead to palette.onSurfaceVariant
        ProgressState.BY_THIRST -> R.string.live_by_thirst to palette.onSurfaceVariant
    }
    val valueText =
        stringResource(valueRes, value.realized.roundToLong().toString(), value.target.roundToLong().toString())
    val stateText = stringResource(stateRes)
    // SEC-5 : l'état est toujours écrit (« OK », « En retard », « En avance ») ; la couleur ne fait que le doubler.
    Column(Modifier.clearAndSetSemantics { contentDescription = "$label, $valueText, $stateText" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 18.sp, color = palette.onSurface, modifier = Modifier.weight(1f))
            Text(valueText, fontSize = 20.sp, fontWeight = FontWeight.Bold, style = TNUM, color = palette.onSurface)
            Spacer(Modifier.width(12.dp))
            Text(stateText, fontSize = 14.sp, color = color)
        }
        val fraction = if (value.target > 0) (value.realized / value.target).coerceIn(0.0, 1.0).toFloat() else 1f
        Box(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(palette.skeleton)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun BottomBar(paused: Boolean, actions: LiveScreenActions, palette: FuelPalette) {
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        val onPauseClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (paused) actions.onResume() else actions.onPause()
        }
        if (paused) {
            // SEC-7 : en pause, « Reprendre » devient le bouton plein principal.
            Button(
                onClick = onPauseClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = palette.onPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
            ) { Text(stringResource(R.string.live_resume), fontSize = 18.sp, fontWeight = FontWeight.Medium) }
        } else {
            FilledTonalButton(
                onClick = onPauseClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = palette.skeleton,
                    contentColor = palette.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
            ) { Text(stringResource(R.string.live_pause), fontSize = 18.sp, fontWeight = FontWeight.Medium) }
        }
        TextButton(
            onClick = actions.onOpenIntakes,
            colors = ButtonDefaults.textButtonColors(contentColor = palette.primary),
            modifier = Modifier.heightIn(min = 56.dp)
        ) { Text(stringResource(R.string.live_intakes), fontSize = 16.sp) }
        HoldToFinish(actions.onFinish, palette, Modifier.weight(1f))
    }
}

/**
 * « Terminer » protégé par un appui long de [FINISH_HOLD_MS] avec anneau de progression (SEC-6) ; un appui court
 * affiche « Maintenez pour terminer la séance ». Action d'accessibilité équivalente (appui long sémantique).
 */
@Composable
private fun HoldToFinish(onFinish: () -> Unit, palette: FuelPalette, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var showHelp by remember { mutableStateOf(false) }
    val label = stringResource(R.string.live_finish)
    val action = stringResource(R.string.live_finish_action)
    val help = stringResource(R.string.live_finish_help)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(28.dp))
                .border(2.dp, palette.error, RoundedCornerShape(28.dp))
                .pointerInput(onFinish) {
                    detectTapGestures(
                        onPress = {
                            val hold = scope.launch {
                                progress.snapTo(0f)
                                progress.animateTo(1f, tween(FINISH_HOLD_MS, easing = LinearEasing))
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onFinish()
                            }
                            tryAwaitRelease()
                            if (progress.value < 1f) {
                                hold.cancel()
                                scope.launch { progress.snapTo(0f) }
                                showHelp = true
                            }
                        }
                    )
                }
                .semantics {
                    role = Role.Button
                    contentDescription = "$label. $help"
                    onClick(label = help) {
                        showHelp = true
                        true
                    }
                    onLongClick(label = action) {
                        onFinish()
                        true
                    }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (progress.value > 0f) {
                    CircularProgressIndicator(
                        progress = { progress.value },
                        color = palette.error,
                        trackColor = palette.skeleton,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(label, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = palette.error)
            }
        }
        Text(
            if (showHelp) help else stringResource(R.string.live_finish_hint),
            fontSize = 12.sp,
            color = palette.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    if (showHelp) {
        LaunchedEffect(Unit) {
            delay(HELP_DELAY_MS)
            showHelp = false
        }
    }
}

private const val HELP_DELAY_MS = 3_000L

/** Sans plan de boisson (décision du porteur, 29/11) : « À la soif », sans cible, sans état ni barre. */
@Composable
private fun ByThirstRow(label: String, palette: FuelPalette) {
    val byThirst = stringResource(R.string.live_by_thirst)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clearAndSetSemantics { contentDescription = "$label, $byThirst" }
    ) {
        Text(label, fontSize = 18.sp, color = palette.onSurface, modifier = Modifier.weight(1f))
        Text(byThirst, fontSize = 18.sp, color = palette.onSurfaceVariant)
    }
}

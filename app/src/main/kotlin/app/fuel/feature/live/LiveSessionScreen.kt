package app.fuel.feature.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.ReminderPlan
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.GaugeState
import app.fuel.ui.components.NutrientBadge
import app.fuel.ui.components.NutrientBadgeSize
import app.fuel.ui.components.NutrientBadgeVariant
import app.fuel.ui.components.labelRes
import app.fuel.ui.components.stateColor
import app.fuel.ui.displayName
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LiveSessionPalette
import app.fuel.ui.theme.LocalFuelPalette
import app.fuel.ui.theme.TABULAR_FIGURES
import app.fuel.ui.theme.toColorScheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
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
    val onStart: () -> Unit = {},
    /** « Annuler la séance » confirmé dans la boîte de la croix (BUG-155). */
    val onCancel: () -> Unit = {},
    /** Ticket 084-g : « Carte accompagnateur » du menu « ⋮ » d'une séance sans rappel. */
    val onCompanionCard: () -> Unit = {},
    /** Ticket 085-e : bouton d'un triathlon qui démarre le sport suivant (« Je pars à vélo », « Je pars courir »). */
    val onNextSegment: () -> Unit = {}
)

/** Durée de l'appui long sur « Terminer » (principes.md, décision du porteur). */
const val FINISH_HOLD_MS: Int = 1_000

/** Durée du message « Annuler » après Pris / Sauté (principes.md, règle 5). */
const val UNDO_DELAY_MS: Long = 5_000

/** Étiquette de test de la racine (fond noir vérifié par SEC-1). */
const val LIVE_ROOT_TAG = "live_root"

/** Opacité du chrono en pause (§3.9 : 60 %). */
internal const val PAUSED_CHRONO_ALPHA = 0.6f

/** Hauteur de « Pris » / « Sauté » quand une prise est à prendre (ticket 037, CA1) : 88 dp. */
private val DUE_ACTION_HEIGHT = FuelDimens.intakeAction + FuelDimens.blockGap

/** Hauteur de la barre de cumul (sous le mot d'état, ticket 068). */
private val PROGRESS_BAR_HEIGHT = FuelDimens.gridUnit * 2

/** Marge intérieure des boutons de la rangée du bas et des pastilles. */
private val ROW_BUTTON_PADDING = PaddingValues(horizontal = FuelDimens.gridUnit * 3, vertical = FuelDimens.targetGap)

private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private const val MS_PER_MINUTE = 60_000L

/**
 * Séance en cours, sans état (design 015, refonte J du ticket 067, `024-j-specs.md` §3.9) : toujours sur fond noir
 * avec la palette fixe [LiveSessionPalette] quel que soit le mode du téléphone, chrono géant, carte ambre de la
 * prochaine prise ([NextIntakeCard]), « Pris » citron / « Sauté » ≥ 72 dp, cumuls réalisé / cible, Pause / Prises /
 * Terminer (appui long 1 s). Aucune animation continue : seule la seconde du chrono change. [nowMs] : heure murale
 * courante (fournie par la route, toutes les s).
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
    val palette = LiveSessionPalette
    // Palette fixe aussi pour les composants Material (message « Annuler », boutons) : sombre même en thème clair.
    CompositionLocalProvider(LocalFuelPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(dark = true),
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes
        ) {
            Scaffold(
                containerColor = palette.background,
                contentColor = palette.onSurface,
                snackbarHost = { SnackbarHost(snackbar) },
                modifier = Modifier.testTag(LIVE_ROOT_TAG)
            ) { padding ->
                val session = ui.session
                Column(
                    verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.background)
                        .padding(padding)
                        // SEC-10 : à 200 % de police, l'écran défile au lieu de tronquer.
                        .verticalScroll(rememberScrollState())
                        .padding(FuelDimens.screenMargin)
                ) {
                    when {
                        ui.loading -> Unit

                        // Ticket 084-g : séance sans rappel (natation), prête ou en cours.
                        session != null && ui.silent && (ui.ready || ui.active) ->
                            SilentContent(ui, session, nowMs, actions, palette)

                        session != null && ui.ready -> ReadyContent(ui, session, nowMs, actions, palette)

                        session == null || !ui.active -> NotActive(actions.onBack, palette)

                        else -> ActiveContent(ui, session, nowMs, actions, palette)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotActive(onBack: () -> Unit, palette: FuelPalette) {
    Text(
        stringResource(R.string.live_not_active),
        style = MaterialTheme.typography.bodyLarge,
        color = palette.onSurface
    )
    FuelButton(text = stringResource(R.string.live_back_home), onClick = onBack, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ActiveContent(
    ui: LiveSessionUi,
    session: SessionEntity,
    nowMs: Long,
    actions: LiveScreenActions,
    palette: FuelPalette
) {
    // BUG-155 : boîte de confirmation gardée à la rotation et après la mort du processus (rien n'est annulé sans elle).
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    if (ui.degraded) DegradedBanner(actions.onCheckReminders, palette)
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) { StatusRow(session, ui.paused, nowMs, palette) }
        CancelButton(onClick = { confirmCancel = true }, palette = palette)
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
    Chrono(session, ui.paused, nowMs, palette, ui.plannedDurationMs(nowMs))
    // Ticket 085-e : segment en cours d'un triathlon et bouton qui démarre le suivant.
    ui.timeline?.let { TriathlonSegmentBlock(it, session, nowMs, ui.intakes, actions.onNextSegment, palette) }
    WavyTimeline(WavyTimelineModel.of(session, ui.intakes, nowMs, ui.currentAt(nowMs)), ui.paused)
    val current = ui.currentAt(nowMs)
    val cardState = ui.cardState(nowMs)
    // BUG-219 : natation, T1 et T2 d'un triathlon : rien à prendre, la prochaine prise en une ligne, sans Pris / Sauté.
    val quiet = ui.quietSegment(nowMs)
    if (quiet && cardState == IntakeCardState.UPCOMING && current != null) {
        QuietNextIntake(session, current, nowMs, palette)
    } else {
        NextIntakeCard(ui, session, current, cardState, nowMs)
    }
    if (ui.missed > 0) {
        // Recette PO point 2 : après des prises manquées, ne pas rattraper.
        Text(
            pluralStringResource(R.plurals.live_missed, ui.missed, ui.missed),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.below
        )
    }
    if (!quiet) DecisionButtons(current, cardState == IntakeCardState.DUE, actions, palette)
    // Ticket 085-e : pas de cumuls « réalisé / cible » d'un triathlon (débits par segment, rien pendant la natation) :
    // l'appli prescrit la prochaine prise, elle ne mesure pas un retard sur une moyenne de toute la séance.
    if (!ui.triathlon) ProgressSection(ui, session, nowMs, palette)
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
    Chrono(session, paused = false, nowMs = nowMs, palette = palette, durationMs = ui.plannedDurationMs(nowMs))
    WavyTimeline(WavyTimelineModel.of(session, ui.intakes, nowMs), paused = false)
    NextIntakeCard(ui, session, ui.current, ui.cardState(nowMs), nowMs)
    Text(
        stringResource(R.string.live_ready_hint),
        style = MaterialTheme.typography.bodyLarge,
        color = palette.onSurfaceVariant
    )
    // Ticket 085-e : un triathlon n'a pas un débit unique (cibles par segment, voir son résultat).
    if (!ui.triathlon) TargetSection(ui, session, nowMs, palette)
    val haptic = LocalHapticFeedback.current
    val startFor = stringResource(R.string.live_start_for, sessionName(session))
    AdaptiveRow(weights = listOf(2f, 1f), centered = true) {
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.onStart()
            },
            shape = FuelShapes.full,
            colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary),
            contentPadding = ROW_BUTTON_PADDING,
            modifier = Modifier
                .heightIn(min = FuelDimens.intakeAction)
                .semantics { contentDescription = startFor }
        ) { Text(stringResource(R.string.live_start), style = MaterialTheme.typography.titleLarge) }
        RowButton(stringResource(R.string.live_intakes), actions.onOpenIntakes, palette)
    }
}

/**
 * Croix « Annuler la séance » (BUG-155) : en haut à droite, discrète (gris clair sur noir, contraste ≥ 3:1), cible de
 * 48 dp ; elle n'ouvre que la boîte de confirmation.
 */
@Composable
internal fun CancelButton(onClick: () -> Unit, palette: FuelPalette) {
    val label = stringResource(R.string.live_cancel)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(FuelDimens.minTouchTarget)
            .clip(FuelShapes.full)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        Icon(
            painterResource(R.drawable.ic_live_close),
            contentDescription = null,
            tint = palette.onSurfaceVariant,
            modifier = Modifier.size(FuelDimens.icon)
        )
    }
}

/**
 * Boîte « Annuler la séance ? » (BUG-155) : deux boutons texte de même poids ; l'action efface le chrono et les
 * prises notées, elle est écrite en corail (BUG-163). « Continuer » ou un appui hors de la boîte ne change rien.
 */
@Composable
internal fun CancelDialog(onConfirm: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.live_cancel_title)) },
        text = { Text(stringResource(R.string.live_cancel_text)) },
        confirmButton = {
            DialogButtons(
                confirmText = stringResource(R.string.live_cancel_confirm),
                onConfirm = onConfirm,
                dismissText = stringResource(R.string.live_cancel_keep),
                onDismiss = onKeep,
                destructive = true
            )
        }
    )
}

/** Rappels dégradés : bandeau corail en haut (§3.9) ; « Vérifier » passe sous la phrase si la place manque. */
@Composable
private fun DegradedBanner(onCheck: () -> Unit, palette: FuelPalette) {
    FlowRow(
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier
            .fillMaxWidth()
            .clip(FuelShapes.badge)
            .background(palette.errorContainer)
            .border(FuelDimens.iconStroke, palette.error, FuelShapes.badge)
            .padding(start = FuelDimens.blockPadding, end = FuelDimens.gridUnit)
    ) {
        Text(
            stringResource(R.string.live_degraded_banner),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.onErrorContainer,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = FuelDimens.targetGap)
        )
        TextButton(
            onClick = onCheck,
            colors = ButtonDefaults.textButtonColors(contentColor = palette.error),
            modifier = Modifier.heightIn(min = FuelDimens.minTouchTarget)
        ) { Text(stringResource(R.string.live_degraded_check), style = MaterialTheme.typography.titleSmall) }
    }
}

/** Pastille d'état (« En cours » citron, « En pause · 3:10 » jaune, « Prête » ambre) et nom de la séance. */
@Composable
internal fun StatusRow(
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
    val (container, content) = when {
        ready -> palette.tertiary to palette.onTertiary
        paused -> palette.below to palette.onPrimary
        else -> palette.primary to palette.onPrimary
    }
    FlowRow(
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(FuelShapes.full)
                .background(container)
                .heightIn(min = FuelDimens.statusPillHeight)
                .padding(horizontal = FuelDimens.gridUnit * 3, vertical = FuelDimens.gridUnit)
        ) {
            Text(
                pill,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = content
            )
        }
        Text(
            sessionName(session),
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
            modifier = Modifier.semantics { heading() }
        )
    }
}

/** Nom de la séance : son nom, sinon son sport, ou « Triathlon M » pour un triathlon (jamais « Vélo », ticket 085-e). */
@Composable
internal fun sessionName(session: SessionEntity): String = session.displayName()

@Composable
internal fun Chrono(
    session: SessionEntity,
    paused: Boolean,
    nowMs: Long,
    palette: FuelPalette,
    durationMs: Long = session.durationMin * MS_PER_MINUTE
) {
    val resources = LocalResources.current
    val elapsed = LiveSessionModel.elapsedMs(session, nowMs)
    val styles = FuelTheme.textStyles
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        // SEC-2 : chrono géant (78 sp réduit jusqu'à 56), chiffres tabulaires ; figé et à 60 % en pause (SEC-7).
        GiantFigure(
            text = ReminderPlan.formatChrono(elapsed),
            style = styles.displayChrono,
            minSize = styles.displayChronoMinSize,
            color = if (paused) palette.onSurface.copy(alpha = PAUSED_CHRONO_ALPHA) else palette.onSurface
        )
        // Ticket 085-e : fin d'un triathlon recalée sur les segments confirmés (écart réel / prévu).
        val end = Instant.ofEpochMilli(LiveSessionModel.plannedEndMs(session, nowMs, durationMs))
            .atZone(ZoneId.systemDefault())
        Text(
            stringResource(
                R.string.live_subline,
                SessionFormat.duration(resources, session.durationMin.toDouble()),
                CLOCK_FORMAT.format(end)
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** Étiquette de test de la ligne « Prochaine prise dans … » d'un segment sans prise d'un triathlon (BUG-219). */
const val LIVE_QUIET_NEXT_TAG = "live_quiet_next"

/**
 * BUG-219 : prochaine prise annoncée sobrement pendant la natation, T1 et T2 d'un triathlon, sur le modèle de « Puis T1
 * dans … » du bloc segment : « Prochaine prise dans 1:11:18 · Pastille de sel », texte secondaire, chiffres tabulaires.
 */
@Composable
private fun QuietNextIntake(session: SessionEntity, current: ScheduledIntakeEntity, nowMs: Long, palette: FuelPalette) {
    Text(
        stringResource(
            R.string.live_tri_next_intake,
            ReminderPlan.formatCountdown(LiveSessionModel.countdownMs(session, current, nowMs)),
            current.label
        ),
        style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
        color = palette.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().testTag(LIVE_QUIET_NEXT_TAG)
    )
}

/**
 * « Pris » en pilule citron et « Sauté » en carré arrondi à contour (§3.9), écart de 8 dp, ≥ 72 dp de haut (SEC-3),
 * plus hauts quand une prise est à prendre (ticket 037, CA1). Formes fixes : ni la taille ni la place ne changent à
 * l'appui (CA2 du 067). Actifs aussi en pause (décision du porteur, 30/11). BUG-219 : absents pendant la natation,
 * T1 et T2 d'un triathlon ([LiveSessionUi.quietSegment]).
 */
@Composable
private fun DecisionButtons(
    current: ScheduledIntakeEntity?,
    due: Boolean,
    actions: LiveScreenActions,
    palette: FuelPalette
) {
    val haptic = LocalHapticFeedback.current
    val label = current?.label.orEmpty()
    val takenFor = stringResource(R.string.live_taken_for, label)
    val skippedFor = stringResource(R.string.live_skipped_for, label)
    val enabled = current != null
    val height = if (due) DUE_ACTION_HEIGHT else FuelDimens.intakeAction
    Row(horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.onTaken()
            },
            enabled = enabled,
            shape = FuelShapes.full,
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primary,
                contentColor = palette.onPrimary,
                disabledContainerColor = palette.surfaceContainerHigh,
                disabledContentColor = palette.onSurfaceVariant
            ),
            elevation = null,
            contentPadding = ROW_BUTTON_PADDING,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = height)
                .semantics { contentDescription = takenFor }
        ) { Text(stringResource(R.string.live_taken), style = MaterialTheme.typography.titleLarge) }
        OutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.onSkipped()
            },
            enabled = enabled,
            shape = FuelShapes.outer,
            border = BorderStroke(
                FuelDimens.iconStroke,
                if (due && enabled) palette.onSurface else palette.onSurfaceVariant
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = palette.onSurface,
                disabledContentColor = palette.onSurfaceVariant
            ),
            contentPadding = ROW_BUTTON_PADDING,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = height)
                .semantics { contentDescription = skippedFor }
        ) { Text(stringResource(R.string.live_skipped), style = MaterialTheme.typography.titleLarge) }
    }
}

/**
 * Cumuls réalisé / cible (design 015, ticket 068) : chaque ligne porte la forme de son nutriment, l'icône et le mot
 * de son état (CA3). Ticket 067 : libellé, valeur et état passent à la ligne au lieu de couper « Glucides » à 200 %
 * (BUG-100). L'appli prescrit, elle ne contrôle pas : « En avance » reste neutre, « À la soif » n'a ni cible ni barre.
 */
@Composable
private fun ProgressSection(ui: LiveSessionUi, session: SessionEntity, nowMs: Long, palette: FuelPalette) {
    val progress = LiveSessionModel.progress(session, ui.intakes, ui.hydration, nowMs, ui.intervalMin)
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
        Text(
            stringResource(
                R.string.live_progress_title,
                ReminderPlan.formatSessionTime(LiveSessionModel.elapsedMs(session, nowMs))
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
        ProgressRow(Nutrient.CARBS, CumulUnits.CARBS, session.targetCarbsGph, progress.carbs, palette)
        ProgressRow(Nutrient.WATER, CumulUnits.WATER, session.targetWaterMlph, progress.water, palette)
        ProgressRow(Nutrient.SODIUM, CumulUnits.SODIUM, session.targetSodiumMgph, progress.sodium, palette)
    }
}

/**
 * Mode « prête » (QA du 067) : rien n'est encore réalisé, « 0 / 0 g OK » ne voulait rien dire. Avant le départ, la
 * section donne la cible de la séance (débits), sans état ni barre ; « À la soif » reste tel quel.
 */
@Composable
private fun TargetSection(ui: LiveSessionUi, session: SessionEntity, nowMs: Long, palette: FuelPalette) {
    val progress = LiveSessionModel.progress(session, ui.intakes, ui.hydration, nowMs, ui.intervalMin)
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
        Text(
            stringResource(R.string.live_target_title),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
        TargetRow(Nutrient.CARBS, R.string.live_rate_g, session.targetCarbsGph, progress.carbs.state, palette)
        TargetRow(Nutrient.WATER, R.string.live_rate_ml, session.targetWaterMlph, progress.water.state, palette)
        TargetRow(Nutrient.SODIUM, R.string.live_rate_mg, session.targetSodiumMgph, progress.sodium.state, palette)
    }
}

@Composable
private fun TargetRow(nutrient: Nutrient, rateRes: Int, rate: Double, state: ProgressState, palette: FuelPalette) {
    if (state == ProgressState.BY_THIRST || state == ProgressState.NOT_PLANNED) {
        WordRow(nutrient, state.look().word, palette)
        return
    }
    val label = stringResource(nutrient.labelRes())
    val valueText = stringResource(rateRes, SessionFormat.number(rate))
    CumulRow(nutrient, NutrientBadgeVariant.Neutral, null, "$label, $valueText") {
        CumulTexts(label, valueText, null, palette.onSurfaceVariant, palette)
    }
}

/** Rendu d'un état de cumul : variante et état du badge, mot et couleur du mot et de la barre. */
private data class CumulLook(val variant: NutrientBadgeVariant, val gauge: GaugeState, val word: Int)

private fun ProgressState.look(): CumulLook = when (this) {
    ProgressState.OK -> CumulLook(NutrientBadgeVariant.State, GaugeState.InTarget, R.string.live_state_ok)
    ProgressState.BEHIND -> CumulLook(NutrientBadgeVariant.State, GaugeState.Below, R.string.live_state_behind)
    ProgressState.AHEAD -> CumulLook(NutrientBadgeVariant.Neutral, GaugeState.Above, R.string.live_state_ahead)
    ProgressState.BY_THIRST -> CumulLook(NutrientBadgeVariant.Neutral, GaugeState.Empty, R.string.live_by_thirst)
    ProgressState.NOT_YET -> CumulLook(NutrientBadgeVariant.Neutral, GaugeState.Empty, R.string.live_state_not_yet)
    ProgressState.NOT_PLANNED -> CumulLook(NutrientBadgeVariant.Neutral, GaugeState.Empty, R.string.live_not_planned)
}

/** Textes d'un cumul : « réalisé / cible » et débit de la séance (état « À venir », BUG-156). */
private enum class CumulUnits(val valueRes: Int, val rateRes: Int) {
    CARBS(R.string.live_value_g, R.string.live_rate_g),
    WATER(R.string.live_value_ml, R.string.live_rate_ml),
    SODIUM(R.string.live_value_mg, R.string.live_rate_mg)
}

/**
 * Ligne de cumul. BUG-156 : au tout début (état « À venir »), la ligne donne le débit de la séance et le mot neutre
 * « À venir », barre vide ; ensuite la barre suit [NutrientProgress.barLevel] (réalisé ÷ cible affichés, borné).
 */
@Composable
private fun ProgressRow(
    nutrient: Nutrient,
    units: CumulUnits,
    ratePerHour: Double,
    value: NutrientProgress,
    palette: FuelPalette
) {
    if (value.state == ProgressState.BY_THIRST || value.state == ProgressState.NOT_PLANNED) {
        WordRow(nutrient, value.state.look().word, palette)
        return
    }
    if (value.state == ProgressState.NOT_YET) {
        NotYetRow(nutrient, stringResource(units.rateRes, SessionFormat.number(ratePerHour)), palette)
        return
    }
    val valueRes = units.valueRes
    val look = value.state.look()
    val color = if (look.variant ==
        NutrientBadgeVariant.State
    ) {
        stateColor(palette, look.gauge)
    } else {
        palette.onSurfaceVariant
    }
    val label = stringResource(nutrient.labelRes())
    val valueText =
        stringResource(valueRes, SessionFormat.number(value.realized), SessionFormat.number(value.target))
    val stateText = stringResource(look.word)
    // SEC-5 : l'état est toujours écrit (« OK », « En retard », « En avance ») ; forme, icône et couleur le doublent.
    CumulRow(nutrient, look.variant, look.gauge, "$label, $valueText, $stateText") {
        CumulTexts(label, valueText, stateText, color, palette)
        ProgressBar(value.barLevel, color, palette)
    }
}

/** Barre de cumul : piste pleine largeur, remplissage [level] (0 à 1) ; rien n'est dessiné à 0. */
@Composable
private fun ProgressBar(level: Float, color: Color, palette: FuelPalette) {
    Box(
        Modifier
            .padding(top = FuelDimens.targetGap)
            .fillMaxWidth()
            .height(PROGRESS_BAR_HEIGHT)
            .clip(FuelShapes.full)
            .background(palette.surfaceContainerHighest)
    ) {
        if (level > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(level.coerceIn(0f, 1f))
                    .height(PROGRESS_BAR_HEIGHT)
                    .clip(FuelShapes.full)
                    .background(color)
            )
        }
    }
}

/** Début de séance (BUG-156) : badge neutre, débit de la séance, « À venir », barre vide ; aucun jugement. */
@Composable
private fun NotYetRow(nutrient: Nutrient, rateText: String, palette: FuelPalette) {
    val label = stringResource(nutrient.labelRes())
    val notYet = stringResource(R.string.live_state_not_yet)
    CumulRow(nutrient, NutrientBadgeVariant.Neutral, null, "$label, $rateText, $notYet") {
        CumulTexts(label, rateText, notYet, palette.onSurfaceVariant, palette)
        ProgressBar(0f, palette.onSurfaceVariant, palette)
    }
}

/**
 * Ligne sans cible ni état ni barre, un mot à la place de la valeur : « À la soif » sans plan de boisson (décision du
 * porteur, 29/11), « Pas prévu » pour un nutriment sans débit (BUG-157 : séance courte ou facile, 0 g/h). Badge neutre.
 */
@Composable
private fun WordRow(nutrient: Nutrient, wordRes: Int, palette: FuelPalette) {
    val label = stringResource(nutrient.labelRes())
    val word = stringResource(wordRes)
    CumulRow(nutrient, NutrientBadgeVariant.Neutral, null, "$label, $word") {
        CumulTexts(label, word, null, palette.onSurfaceVariant, palette, valueIsWord = true)
    }
}

/** Ligne de cumul : badge du nutriment (36 dp) devant, puis le contenu ; une seule description pour la ligne. */
@Composable
private fun CumulRow(
    nutrient: Nutrient,
    variant: NutrientBadgeVariant,
    state: GaugeState?,
    description: String,
    content: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description }
    ) {
        NutrientBadge(
            nutrient = nutrient,
            variant = variant,
            size = NutrientBadgeSize.XSmall,
            state = state,
            showName = false,
            showStateWord = false
        )
        Column(Modifier.weight(1f)) { content() }
    }
}

/** Libellé, valeur et mot d'état, qui passent à la ligne plutôt que de couper un mot (BUG-100). */
@Composable
private fun CumulTexts(
    label: String,
    value: String,
    word: String?,
    wordColor: Color,
    palette: FuelPalette,
    valueIsWord: Boolean = false
) {
    FlowRow(
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (valueIsWord) {
            Text(value, style = MaterialTheme.typography.bodyLarge, color = palette.onSurfaceVariant)
        } else {
            Text(value, style = FuelTheme.textStyles.figureDay, color = palette.onSurface)
        }
        if (word != null) Text(word, style = MaterialTheme.typography.labelLarge, color = wordColor)
    }
}

/**
 * Rangée du bas (§3.9) : « Pause » (ou « Reprendre » citron en pause, SEC-7), « Prises », « Terminer » ; trois boutons
 * de 56 dp, écart de 8 dp. Quand un libellé ne tient pas dans son tiers (police agrandie), les boutons s'empilent en
 * pleine largeur au lieu de couper le mot (BUG-100).
 */
@Composable
internal fun BottomBar(
    paused: Boolean,
    actions: LiveScreenActions,
    palette: FuelPalette,
    // Ticket 084-g : séance sans rappel, Pause + Terminer seulement (pas de « Prises » à cocher).
    showIntakes: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val onPauseClick = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (paused) actions.onResume() else actions.onPause()
    }
    AdaptiveRow(weights = if (showIntakes) listOf(1f, 1f, 1f) else listOf(1f, 1f), centered = false) {
        if (paused) {
            Button(
                onClick = onPauseClick,
                shape = FuelShapes.full,
                contentPadding = ROW_BUTTON_PADDING,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = palette.onPrimary
                ),
                modifier = Modifier.heightIn(min = FuelDimens.buttonLarge)
            ) {
                Text(
                    stringResource(R.string.live_resume),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            RowButton(stringResource(R.string.live_pause), onPauseClick, palette)
        }
        if (showIntakes) RowButton(stringResource(R.string.live_intakes), actions.onOpenIntakes, palette)
        HoldToFinish(actions.onFinish, palette)
    }
}

/** Bouton secondaire de la rangée du bas : fond « pause » (#1E2329 de la palette fixe), texte clair. */
@Composable
internal fun RowButton(text: String, onClick: () -> Unit, palette: FuelPalette) {
    Button(
        onClick = onClick,
        shape = FuelShapes.full,
        contentPadding = ROW_BUTTON_PADDING,
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.surfaceContainerHigh,
            contentColor = palette.onSurface
        ),
        modifier = Modifier.heightIn(min = FuelDimens.buttonLarge)
    ) { Text(text, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
}

/**
 * Partage de la largeur d'une rangée de boutons (BUG-113, décision du chef de projet par délégation du porteur,
 * 02/12/2026) : parts proportionnelles aux poids ; un bouton dont le plus long mot ne tient pas dans sa part prend la
 * largeur qu'il lui faut et les autres se partagent le reste, toujours selon leurs poids. Logique pure, testée en JVM.
 */
internal object RowSplit {
    /**
     * Largeurs des cellules pour une place libre [free] (écarts déjà retirés), largeurs minimales [mins] (plus long
     * mot et marges, déjà portées à la cible tactile) et [weights] ; `null` si les minimums ne tiennent pas ensemble
     * (il faut alors empiler). La somme des largeurs vaut [free].
     */
    fun widths(free: Int, mins: List<Int>, weights: List<Float>): List<Int>? {
        require(mins.size == weights.size && mins.isNotEmpty())
        if (mins.sum() > free) return null
        val fixed = BooleanArray(mins.size)
        var cells: List<Int>
        do {
            val rest = free - mins.indices.filter { fixed[it] }.sumOf { mins[it] }
            val total = weights.indices.filter { !fixed[it] }.sumOf { weights[it].toDouble() }
            cells = mins.indices.map { i -> if (fixed[i]) mins[i] else (rest * weights[i] / total).toInt() }
            val tooSmall = mins.indices.filter { !fixed[it] && cells[it] < mins[it] }
            tooSmall.forEach { fixed[it] = true }
        } while (tooSmall.isNotEmpty())
        // Pixels perdus à l'arrondi : donnés à la dernière cellule libre (ou à la dernière).
        val last = mins.indices.lastOrNull { !fixed[it] } ?: mins.lastIndex
        return cells.mapIndexed { i, w -> if (i == last) w + free - cells.sum() else w }
    }
}

/**
 * Rangée de boutons partagée par [RowSplit] (aucun mot coupé, cible ≥ 48 dp) ; colonne de boutons en pleine largeur
 * seulement en dernier recours, quand les largeurs minimales ne tiennent pas ensemble (police très agrandie, BUG-100).
 * [centered] : alignement vertical des boutons de hauteurs différentes dans la rangée (sinon en haut).
 */
@Composable
internal fun AdaptiveRow(weights: List<Float>, centered: Boolean, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = FuelDimens.targetGap.roundToPx()
        val width = constraints.maxWidth
        val free = (width - gap * (measurables.size - 1)).coerceAtLeast(0)
        val touch = FuelDimens.minTouchTarget.roundToPx()
        val mins = measurables.map { maxOf(it.minIntrinsicWidth(Constraints.Infinity), touch) }
        val cells = RowSplit.widths(free, mins, weights.take(measurables.size))
        if (cells != null) {
            val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(cells[i])) }
            val height = placeables.maxOf { it.height }
            layout(width, height) {
                var x = 0
                placeables.forEach {
                    it.placeRelative(x, if (centered) (height - it.height) / 2 else 0)
                    x += it.width + gap
                }
            }
        } else {
            val placeables = measurables.map { it.measure(Constraints.fixedWidth(width)) }
            val height = placeables.sumOf { it.height } + gap * (placeables.size - 1)
            layout(width, height) {
                var y = 0
                placeables.forEach {
                    it.placeRelative(0, y)
                    y += it.height + gap
                }
            }
        }
    }
}

/**
 * « Terminer » protégé par un appui long de [FINISH_HOLD_MS] avec anneau de progression (SEC-6) ; un appui court
 * affiche « Maintiens pour terminer la séance ». Action d'accessibilité équivalente (appui long sémantique).
 * L'anneau n'avance que pendant l'appui (aucune animation continue).
 */
@Composable
internal fun HoldToFinish(onFinish: () -> Unit, palette: FuelPalette) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var showHelp by remember { mutableStateOf(false) }
    val label = stringResource(R.string.live_finish)
    val action = stringResource(R.string.live_finish_action)
    val help = stringResource(R.string.live_finish_help)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FuelDimens.buttonLarge)
                .clip(FuelShapes.full)
                .border(FuelDimens.iconStroke, palette.error, FuelShapes.full)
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
                .padding(ROW_BUTTON_PADDING)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
            ) {
                if (progress.value > 0f) {
                    CircularProgressIndicator(
                        progress = { progress.value },
                        color = palette.error,
                        trackColor = palette.surfaceContainerHigh,
                        strokeWidth = FuelDimens.iconStroke,
                        modifier = Modifier.size(FuelDimens.iconInBadge)
                    )
                }
                Text(label, style = MaterialTheme.typography.titleSmall, color = palette.error)
            }
        }
        Text(
            if (showHelp) help else stringResource(R.string.live_finish_hint),
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = FuelDimens.gridUnit)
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

package app.fuel.feature.history

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.max
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Symptom
import app.fuel.data.model.WeatherSource
import app.fuel.domain.CompanionStop
import app.fuel.domain.SessionCapabilities
import app.fuel.engine.Sport
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.session.AfterAdvice
import app.fuel.feature.home.IntervalsLogo
import app.fuel.feature.live.CompanionTexts
import app.fuel.feature.profile.SPORTS
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.ReminderPlan
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceGroupLayout
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.EmptyState
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.GaugeState
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.NutrientShape
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedFooterAction
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.components.SubScreen
import app.fuel.ui.components.iconRes
import app.fuel.ui.components.labelRes
import app.fuel.ui.components.stateColor
import app.fuel.ui.displayName
import app.fuel.ui.iconRes
import app.fuel.ui.labelRes
import app.fuel.ui.sportLabel
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WHEN_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy · HH:mm", Locale.FRANCE)
private val DAY_NAME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.FRANCE)
private val DAY_NUMBER_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d", Locale.FRANCE)

/** Date et heure de départ (« sam. 28 nov. 2026 · 09:30 »), dans le fuseau du téléphone. */
internal fun formatWhen(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    WHEN_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zone))

@StringRes
internal fun HistoryPeriod.labelRes(): Int = when (this) {
    HistoryPeriod.WEEK -> R.string.history_period_week
    HistoryPeriod.MONTH -> R.string.history_period_month
    HistoryPeriod.QUARTER -> R.string.history_period_quarter
    HistoryPeriod.YEAR -> R.string.history_period_year
    HistoryPeriod.ALL -> R.string.history_period_all
}

@StringRes
internal fun Symptom.labelRes(): Int = when (this) {
    Symptom.NAUSEA -> R.string.symptom_nausea
    Symptom.BLOATING -> R.string.symptom_bloating
    Symptom.CRAMPS -> R.string.symptom_cramps
    Symptom.BONK -> R.string.symptom_bonk
    Symptom.URGENCY -> R.string.symptom_urgency
}

/** Durée affichée (« 2 h 30 ») sans retour à la ligne à l'intérieur (police à 200 %, CA7). */
internal fun durationText(resources: Resources, minutes: Double): String =
    SessionFormat.duration(resources, minutes).replace(' ', NutrientKit.NO_BREAK_SPACE)

/** Titre d'une séance : nom de la séance Intervals.icu, sinon le sport. */
@Composable
internal fun recordTitle(record: SessionRecord): String = record.session.displayName()

/** Actions de la liste de l'historique. */
data class HistoryActions(
    val onSelectSport: (Sport?) -> Unit = {},
    /** Ticket 085-f : option « Triathlon » du filtre. */
    val onSelectTriathlon: () -> Unit = {},
    val onSelectPeriod: (HistoryPeriod) -> Unit = {},
    val onOpen: (Long) -> Unit = {},
    /** Filtres sans résultat : « Tout afficher » (tous les sports, toute la période). */
    val onShowAll: () -> Unit = {}
)

/**
 * Onglet « Historique » (HIS-3 CA1, ticket 071, §3.11) : titre et compteur, filtres sport et période en choix
 * groupés défilants (coche sur le filtre actif), puis une ligne haute par séance, plus récentes d'abord.
 */
@Composable
fun HistoryContent(ui: HistoryUi, actions: HistoryActions = HistoryActions()) {
    val palette = LocalFuelPalette.current
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected),
        // Ticket 062 : la dernière ligne n'est jamais cachée par la barre flottante (CA3).
        contentPadding = PaddingValues(
            start = FuelDimens.screenMargin,
            top = FuelDimens.screenMargin,
            end = FuelDimens.screenMargin,
            bottom = max(FuelDimens.screenMargin, LocalBottomBarClearance.current)
        ),
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        item { HistoryTitle(ui) }
        item { HistoryFilters(ui.filters, ui.showTriathlonFilter, actions) }
        when {
            ui.loading -> item { LoadingBlock() }

            ui.records.isEmpty() -> item {
                if (ui.filters != HistoryFilters()) {
                    EmptyState(
                        message = stringResource(R.string.history_j_empty_filtered),
                        icon = R.drawable.ic_tab_history,
                        actionLabel = stringResource(R.string.history_j_show_all),
                        onAction = actions.onShowAll
                    )
                } else {
                    EmptyState(message = stringResource(R.string.history_j_empty), icon = R.drawable.ic_tab_history)
                }
            }

            else -> itemsIndexed(ui.records, key = { _, record -> record.session.id }) { index, record ->
                HistoryRow(record, SegmentPosition.of(index, ui.records.size), actions.onOpen)
            }
        }
    }
}

@Composable
private fun HistoryTitle(ui: HistoryUi) {
    val palette = LocalFuelPalette.current
    Column(Modifier.padding(bottom = FuelDimens.blockGap)) {
        Text(
            stringResource(R.string.history_screen_title),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        if (!ui.loading) {
            val count = ui.records.size
            Text(
                if (ui.filters.period == HistoryPeriod.ALL) {
                    pluralStringResource(R.plurals.history_j_count_all, count, count)
                } else {
                    pluralStringResource(
                        R.plurals.history_j_count,
                        count,
                        count,
                        stringResource(ui.filters.period.labelRes())
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
    }
}

/**
 * Filtres sport et période (CA2) : deux rangées défilantes ; chaque option est lue « Sport : Tous ». Option
 * « Triathlon » en fin de rangée dès qu'un triathlon est enregistré ([showTriathlon], ticket 085-f).
 */
@Composable
private fun HistoryFilters(filters: HistoryFilters, showTriathlon: Boolean, actions: HistoryActions) {
    val sportTitle = stringResource(R.string.history_filter_sport)
    val periodTitle = stringResource(R.string.history_filter_period)
    val singles = (listOf<Sport?>(null) + SPORTS).map { sport ->
        val label = stringResource(sport?.labelRes() ?: R.string.history_sport_all)
        ChoiceOption(HistorySportChoice(sport), label, description = "$sportTitle : $label")
    }
    val triathlonLabel = stringResource(R.string.history_filter_triathlon)
    val sports = if (showTriathlon) {
        singles + ChoiceOption(
            HistorySportChoice(triathlon = true),
            triathlonLabel,
            description = "$sportTitle : $triathlonLabel"
        )
    } else {
        singles
    }
    val onSelectSport: (HistorySportChoice) -> Unit = { choice ->
        if (choice.triathlon) actions.onSelectTriathlon() else actions.onSelectSport(choice.sport)
    }
    val periods = HistoryPeriod.entries.map { period ->
        val label = stringResource(period.labelRes())
        ChoiceOption(period, label, description = "$periodTitle : $label")
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier.padding(bottom = FuelDimens.blockGap)
    ) {
        ChoiceGroup(sports, filters.sportChoice, onSelectSport, layout = ChoiceGroupLayout.Scroll)
        ChoiceGroup(periods, filters.period, actions.onSelectPeriod, layout = ChoiceGroupLayout.Scroll)
    }
}

/**
 * Une séance de la liste (CA1) : ligne entière cliquable (≥ 56 dp). Jour, nom, sport et durée, mini-jauge fleur des
 * glucides (état de D1, D4), ressenti en trois mots, pastille d'état.
 */
@Composable
private fun HistoryRow(record: SessionRecord, position: SegmentPosition, onOpen: (Long) -> Unit) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val session = record.session
    val start = Instant.ofEpochMilli(record.startMs).atZone(ZoneId.systemDefault())
    // BUG-123 : à grande police, la colonne centrale est trop étroite pour « Interrompue » : la pastille passe sous
    // la ligne, sur toute sa largeur.
    val pillBelow = NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)
    SegmentedBlock(position = position, onClick = { onOpen(session.id) }) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = FuelDimens.listItemMin)
                .padding(FuelDimens.blockPadding)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        DAY_NAME_FORMAT.format(start),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )
                    Text(DAY_NUMBER_FORMAT.format(start), style = FuelTheme.textStyles.figureDay)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            recordTitle(record),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (session.origin == SessionOrigin.INTERVALS) {
                            IntervalsLogo(
                                Modifier
                                    .padding(start = FuelDimens.targetGap)
                                    .heightIn(max = FuelDimens.iconInBadge)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
                    ) {
                        Icon(
                            painterResource(session.iconRes()),
                            contentDescription = null,
                            tint = palette.onSurfaceVariant,
                            modifier = Modifier.size(FuelDimens.iconInPill)
                        )
                        Text(
                            stringResource(
                                R.string.history_item_sport_duration,
                                session.sportLabel(),
                                durationText(resources, record.actualMinutes)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant
                        )
                    }
                    if (record.correctable) {
                        CarbsLine(record)
                        val feedback = record.feedback
                        if (feedback != null) {
                            // Ticket 034 : libellés en mots, jamais de note chiffrée.
                            FeelingStrip(feedback)
                        } else {
                            Text(
                                stringResource(R.string.history_item_no_feedback),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.onSurfaceVariant
                            )
                        }
                    }
                    if (!pillBelow) KindPill(record.kind, Modifier.padding(top = FuelDimens.gridUnit))
                }
                Icon(
                    painterResource(R.drawable.ic_kit_chevron_right),
                    contentDescription = null,
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .size(FuelDimens.icon)
                )
            }
            if (pillBelow) KindPill(record.kind, Modifier.padding(top = FuelDimens.targetGap))
        }
    }
}

/** Mini-jauge fleur « 140 / 190 g de glucides » : forme à la couleur de l'état, icône de l'état dedans (D4). */
@Composable
private fun CarbsLine(record: SessionRecord) {
    val palette = LocalFuelPalette.current
    if (!record.tracksIntakes) {
        // Ticket 084-g (CA9) : sport sans rappel, « Prévu : X g » ou « Rien pendant », jamais réalisé / prévu.
        Text(
            if (record.hasPlan) {
                stringResource(R.string.history_planned_carbs, SessionFormat.number(record.carbs.planned))
            } else {
                stringResource(R.string.history_nothing_during)
            },
            style = MaterialTheme.typography.bodyMedium
        )
        return
    }
    if (!record.hasPlan) {
        Text(
            stringResource(R.string.history_item_carbs_no_plan, SessionFormat.number(record.carbs.realized)),
            style = MaterialTheme.typography.bodyMedium
        )
        return
    }
    val carbs = remember(record) { RecordComparisonModel.carbsOf(record) }
    val realized = SessionFormat.number(carbs.realized)
    val planned = SessionFormat.number(carbs.planned)
    val description = stringResource(
        R.string.history_j_item_carbs_description,
        realized,
        planned,
        gapTexts(carbs).short
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier.clearAndSetSemantics { contentDescription = description }
    ) {
        val state = carbs.gap.gaugeState
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(FuelDimens.icon)
                .clip(NutrientShape.Flower)
                .background(stateColor(palette, state))
        ) {
            // BUG-123 : « Non prévu » (`Empty`) n'a pas d'icône, comme dans le kit : piste seule.
            if (state != GaugeState.Empty) {
                Icon(
                    painterResource(state.iconRes()),
                    contentDescription = null,
                    tint = palette.gaugeFillText,
                    modifier = Modifier.size(FuelDimens.iconInPill)
                )
            }
        }
        Text(
            stringResource(R.string.history_j_item_carbs, realized, planned),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** Pastille d'état d'une séance (couleur + icône + mot) : « Terminée », « Pas démarrée », « Interrompue », « En cours ». */
@Composable
private fun KindPill(kind: RecordKind, modifier: Modifier = Modifier) {
    when (kind) {
        RecordKind.DONE -> StatusPill(StatusPillState.Done, stringResource(R.string.history_j_status_done), modifier)

        RecordKind.NOT_STARTED -> StatusPill(
            StatusPillState.NotStarted,
            stringResource(R.string.history_kind_not_started),
            modifier
        )

        RecordKind.ABANDONED -> StatusPill(
            StatusPillState.Neutral,
            stringResource(R.string.history_kind_abandoned),
            modifier
        )

        RecordKind.IN_PROGRESS -> StatusPill(
            StatusPillState.Neutral,
            stringResource(R.string.history_kind_in_progress),
            modifier
        )
    }
}

/** Actions de la fiche d'une séance. */
data class SessionRecordActions(
    val onBack: () -> Unit = {},
    val onSetTaken: (Long, Boolean) -> Unit = { _, _ -> },
    val onMarkAllTaken: () -> Unit = {},
    val onRecordAsDone: () -> Unit = {},
    val onFeedback: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** « Supprimer le ressenti » de la fiche, après confirmation (ticket 106, CA8) : la séance reste. */
    val onDeleteFeedback: () -> Unit = {},
    /** Séance en cours (BUG-039) : ouvrir l'écran « Séance en cours ». */
    val onOpenLive: () -> Unit = {}
)

/**
 * Fiche d'une séance (HIS-3 CA2, ticket 071, §3.12) : « réalisé sur prévu » en trois jauges et phrase de bilan,
 * ressenti, prises corrigeables, suppression après confirmation (HIS-1 CA3). Séance « Pas démarrée » : pas de jauges,
 * « Replanifier » + « Enregistrer comme faite » (053). Séance en cours (BUG-039) : lecture seule, lien vers son écran.
 */
@Composable
fun SessionRecordContent(
    ui: SessionRecordUi,
    actions: SessionRecordActions = SessionRecordActions(),
    replan: ReplanUi = ReplanUi(),
    replanActions: ReplanActions = ReplanActions()
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    if (confirmDelete && ui.record?.deletable == true) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.record_delete_title)) },
            text = { Text(stringResource(R.string.record_delete_text)) },
            confirmButton = {
                DialogButtons(
                    confirmText = stringResource(R.string.record_delete_confirm),
                    onConfirm = {
                        confirmDelete = false
                        actions.onDelete()
                    },
                    dismissText = stringResource(R.string.record_delete_cancel),
                    onDismiss = { confirmDelete = false },
                    destructive = true
                )
            }
        )
    }
    // Ticket 106 (CA8) : même boîte que l'écran de modification du ressenti ; survit à la mort du processus.
    var confirmFeedbackDelete by rememberSaveable { mutableStateOf(false) }
    val feedbackDeletable = ui.record?.let { it.correctable && it.feedback != null } == true
    // Ticket 107 (CA3) : si le ressenti disparaît boîte ouverte (supprimé ailleurs, import), la demande est oubliée ;
    // un ressenti revenu ensuite sur la fiche ne rouvre pas la boîte. Pas pendant le chargement : après la mort du
    // processus, la fiche recharge d'abord sans séance et la boîte restaurée doit rester.
    LaunchedEffect(ui.loading, feedbackDeletable) {
        if (!ui.loading && !feedbackDeletable) confirmFeedbackDelete = false
    }
    if (confirmFeedbackDelete && feedbackDeletable) {
        FeedbackDeleteDialog(
            onDelete = {
                confirmFeedbackDelete = false
                actions.onDeleteFeedback()
            },
            onCancel = { confirmFeedbackDelete = false }
        )
    }
    SubScreen(titleRes = R.string.record_title, onBack = actions.onBack) {
        val record = ui.record
        when {
            ui.loading -> LoadingBlock(Modifier.padding(vertical = FuelDimens.blockPadding))

            record == null -> Text(
                stringResource(R.string.record_not_found),
                Modifier.padding(vertical = FuelDimens.blockPadding)
            )

            else -> Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.padding(top = FuelDimens.gridUnit, bottom = FuelDimens.sectionGap)
            ) {
                RecordHeader(record)
                when (record.kind) {
                    RecordKind.NOT_STARTED -> NotStartedBlock(record, actions.onRecordAsDone, replan, replanActions)

                    RecordKind.IN_PROGRESS -> InProgressBlock(actions.onOpenLive)

                    RecordKind.ABANDONED -> InfoBlock(
                        InfoBlockVariant.Info,
                        stringResource(R.string.record_abandoned_text)
                    )

                    RecordKind.DONE -> Unit
                }
                RealizedSection(record)
                if (record.correctable) {
                    FeedbackSection(record.feedback, actions.onFeedback) { confirmFeedbackDelete = true }
                }
                IntakesSection(record, actions)
                AfterSection(record)
                if (record.deletable) {
                    FuelButton(
                        text = stringResource(R.string.record_delete),
                        onClick = { confirmDelete = true },
                        variant = FuelButtonVariant.Danger,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = FuelDimens.sectionGap)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordHeader(record: SessionRecord) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val session = record.session
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
        Text(
            recordTitle(record),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(R.string.record_when, formatWhen(record.startMs), session.sportLabel()),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
        Text(
            stringResource(
                R.string.record_duration,
                durationText(resources, record.actualMinutes),
                durationText(resources, session.durationMin.toDouble())
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            val fromIntervals = session.origin == SessionOrigin.INTERVALS
            val name = session.originName?.takeIf { it.isNotBlank() }
            Text(
                when {
                    !fromIntervals -> stringResource(R.string.record_origin_manual)
                    name != null -> stringResource(R.string.record_origin_intervals, name)
                    else -> stringResource(R.string.record_origin_intervals_unnamed)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (fromIntervals) {
                IntervalsLogo(
                    Modifier
                        .padding(start = FuelDimens.targetGap)
                        .heightIn(max = FuelDimens.iconInBadge)
                )
            }
        }
        KindPill(record.kind, Modifier.padding(top = FuelDimens.gridUnit))
    }
}

/**
 * Séance « Pas démarrée » (053) : explication, puis « Replanifier » + « Enregistrer comme faite » au pouce (≥ 56 dp,
 * CA5) ; le panneau de replanification prend la place de la paire quand il est ouvert.
 */
@Composable
private fun NotStartedBlock(
    record: SessionRecord,
    onRecordAsDone: () -> Unit,
    replan: ReplanUi,
    replanActions: ReplanActions
) {
    if (replan.open) {
        // Ticket 053 (CA2) : choix du nouveau départ à la place des actions.
        ReplanPanel(
            replan,
            autoWeather = record.session.weatherSource == WeatherSource.AUTO,
            fromIntervals = record.session.origin == SessionOrigin.INTERVALS,
            actions = replanActions
        )
        return
    }
    InfoBlock(InfoBlockVariant.Info, stringResource(R.string.record_not_started_text))
    if (!SessionCapabilities.canReplan(record.session)) {
        // BUG-213 : un triathlon ne se replanifie pas (le replanificateur le refuse) ; « Enregistrer comme faite » seul.
        FuelButton(
            text = stringResource(R.string.record_mark_done),
            onClick = onRecordAsDone,
            modifier = Modifier.fillMaxWidth()
        )
        return
    }
    ActionPair(
        primaryText = stringResource(R.string.record_mark_done),
        onPrimary = onRecordAsDone,
        secondaryText = stringResource(R.string.replan_action),
        onSecondary = { replanActions.onOpen(record.session.plannedStartAt) },
        // Ticket 053 (CA1) : « Replanifier la séance : Sortie Z2 ».
        secondaryDescription = stringResource(R.string.replan_action_for, recordTitle(record))
    )
}

/** Séance démarrée depuis l'accueil pendant que sa fiche était ouverte (BUG-039) : elle se suit sur son écran. */
@Composable
private fun InProgressBlock(onOpenLive: () -> Unit) {
    InfoBlock(InfoBlockVariant.Info, stringResource(R.string.record_in_progress_text))
    FuelButton(
        text = stringResource(R.string.record_open_live),
        onClick = onOpenLive,
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * « Réalisé sur prévu » (CA4, D1 à D3) : trois jauges en forme de nutriment, phrase de bilan, prises confirmées et
 * rappel que le réalisé est déclaratif. Rien pour une séance pas démarrée ou en cours ; une phrase sans plan.
 */
@Composable
private fun RealizedSection(record: SessionRecord) {
    val palette = LocalFuelPalette.current
    val comparison = remember(record) { RecordComparisonModel.of(record) }
    if (!comparison.showsGauges && !comparison.noPlan && !comparison.plannedOnly) return
    if (comparison.plannedOnly) {
        // Ticket 084-g (CA9) : sport sans rappel, le prévu seul (rien n'est suivi pendant l'effort).
        Text(
            stringResource(R.string.history_planned_carbs, SessionFormat.number(record.carbs.planned)),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = FuelDimens.blockGap)
        )
        return
    }
    SectionHeader(stringResource(R.string.history_j_realized_on_planned))
    if (comparison.noPlan) {
        // Ticket 084-f (CA6) : séance sans prise pendant, rien n'était prévu (et non « pas de plan »).
        val text = if (record.nothingDuring) R.string.home_nothing_during else R.string.history_j_no_plan
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
        return
    }
    RecordGaugesRow(comparison)
    comparison.summary?.let { summary ->
        Text(summaryText(summary), style = MaterialTheme.typography.bodyMedium)
    }
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
        if (record.intakes.isNotEmpty()) {
            Text(
                stringResource(R.string.record_intakes_count, record.takenCount, record.intakes.size),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        record.realizedCarbsPerHour?.let { rate ->
            Text(
                stringResource(
                    R.string.record_carbs_rate,
                    SessionFormat.number(rate),
                    SessionFormat.number(record.session.targetCarbsGph)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        Text(
            stringResource(R.string.record_declarative_note),
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant
        )
    }
}

/** Phrase de bilan (D3) : comme prévu ou nutriments en écart, séance plus courte, fin inconnue. */
@Composable
private fun summaryText(summary: RecordSummary): String {
    val resources = LocalResources.current
    val names = summary.gaps.map {
        stringResource(
            when (it) {
                Nutrient.CARBS -> R.string.history_j_nutrient_carbs
                Nutrient.WATER -> R.string.history_j_nutrient_water
                Nutrient.SODIUM -> R.string.history_j_nutrient_sodium
            }
        )
    }
    return buildList {
        when (names.size) {
            0 -> if (summary.asPlanned) add(stringResource(R.string.history_j_summary_as_planned))
            1 -> add(stringResource(R.string.history_j_summary_gaps_1, names[0]))
            2 -> add(stringResource(R.string.history_j_summary_gaps_2, names[0], names[1]))
            else -> add(stringResource(R.string.history_j_summary_gaps_3, names[0], names[1], names[2]))
        }
        summary.shorter?.let {
            add(
                stringResource(
                    R.string.history_j_summary_shorter,
                    durationText(resources, it.actualMinutes),
                    durationText(resources, it.plannedMinutes)
                )
            )
        }
        if (summary.unknownEnd) add(stringResource(R.string.history_j_summary_unknown_end))
    }.joinToString(" ")
}

/**
 * Ressenti (§3.12) : trois tuiles connectées, symptômes et note ; lien « Modifier » dans l'en-tête de section (lu
 * « Modifier le ressenti »). Sans ressenti : tuile tonale « Ajoute ton ressenti ». Ticket 099 : tuiles et carte des
 * symptômes ouvrent aussi la modification ; une question sans réponse affiche « — ». Ticket 106 (CA8) : avec un
 * ressenti, « Supprimer le ressenti » en corail à gauche de « Modifier » (confirmation par la fiche).
 */
@Composable
private fun FeedbackSection(feedback: FeedbackEntity?, onFeedback: () -> Unit, onDeleteFeedback: () -> Unit) {
    SectionHeader(
        title = stringResource(R.string.record_feedback_title),
        actionLabel = feedback?.let { stringResource(R.string.history_j_feedback_edit_link) },
        actionDescription = stringResource(R.string.record_feedback_edit),
        onAction = onFeedback,
        dangerActionLabel = feedback?.let { stringResource(R.string.feedback_delete) },
        onDangerAction = onDeleteFeedback
    )
    if (feedback == null) {
        SegmentedGroup {
            SegmentedFooterAction(
                text = stringResource(R.string.history_j_feedback_add),
                onClick = onFeedback,
                icon = R.drawable.ic_kit_add_circle,
                position = SegmentPosition.Single
            )
        }
        return
    }
    SegmentedGroup {
        FeelingTiles(feedback, onEdit = onFeedback)
        val symptoms = Symptom.entries.filter { it in feedback.symptoms }.map { stringResource(it.labelRes()) }
        val editLabel = stringResource(R.string.record_feedback_edit)
        // Ticket 099 : la carte des symptômes et de la note ouvre aussi la modification (action « Modifier le
        // ressenti », posée en tête pour remplacer l'action sans libellé de la surface cliquable).
        SegmentedBlock(
            position = SegmentPosition.Single,
            onClick = onFeedback,
            modifier = Modifier.semantics {
                onClick(label = editLabel) {
                    onFeedback()
                    true
                }
            }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                Text(
                    if (symptoms.isEmpty()) {
                        stringResource(R.string.record_no_symptoms)
                    } else {
                        stringResource(R.string.record_symptoms, symptoms.joinToString(", "))
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                feedback.comment?.let {
                    Text(
                        "« $it »",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalFuelPalette.current.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@StringRes
private fun IntakeStatus.labelRes(): Int = when (this) {
    IntakeStatus.TAKEN -> R.string.record_intake_status_taken
    IntakeStatus.SKIPPED -> R.string.record_intake_status_skipped
    IntakeStatus.MISSED -> R.string.record_intake_status_missed
    IntakeStatus.PENDING, IntakeStatus.FIRED -> R.string.record_intake_status_pending
}

/** Prises en liste segmentée : heure, produit, statut ; pastille-bascule « Pris » / « Marquer pris » (cible 48). */
@Composable
private fun IntakesSection(record: SessionRecord, actions: SessionRecordActions) {
    SectionHeader(stringResource(R.string.record_intakes_title))
    if (record.intakes.isEmpty()) {
        Text(stringResource(R.string.record_intakes_none), style = MaterialTheme.typography.bodyMedium)
        return
    }
    // Ticket 084-g (CA9) : sport sans rappel, jamais « Marquer pris ».
    val markAll = record.intakesCorrectable && record.intakes.any { it.status != IntakeStatus.TAKEN }
    val count = record.intakes.size + if (markAll) 1 else 0
    SegmentedGroup {
        record.intakes.forEachIndexed { index, intake ->
            IntakeRow(
                intake,
                SegmentPosition.of(index, count),
                record.intakesCorrectable,
                actions.onSetTaken,
                showStatus = record.tracksIntakes,
                stop = record.stops.firstOrNull { it.intakeId == intake.id }
            )
        }
        if (markAll) {
            SegmentedFooterAction(
                text = stringResource(R.string.record_mark_all_taken),
                onClick = actions.onMarkAllTaken,
                position = SegmentPosition.Last
            )
        }
    }
}

@Composable
private fun IntakeRow(
    intake: ScheduledIntakeEntity,
    position: SegmentPosition,
    correctable: Boolean,
    onSetTaken: (Long, Boolean) -> Unit,
    showStatus: Boolean = true,
    stop: CompanionStop? = null
) {
    val time = ReminderPlan.formatSessionTime(intake.plannedOffsetSec * 1_000L)
    val taken = intake.status == IntakeStatus.TAKEN
    val resources = LocalResources.current
    SegmentedItem(
        // Sport sans rappel (084-j, note du 084-g) : contenu de l'arrêt (« 125 mL de boisson + 1 gel »), pas le nom du
        // produit (« Bidon… »), puis ses glucides.
        title = stop?.let { CompanionTexts.content(resources, it) } ?: intake.label,
        // BUG-208 : sport sans rappel (natation), aucun statut de suivi (« Non confirmé »), l'heure et le contenu.
        subtitle = when {
            showStatus -> stringResource(intake.status.labelRes())

            stop != null ->
                CompanionTexts.carbs(resources, stop.carbsG) + " " + stringResource(R.string.companion_carbs_label)

            else -> null
        },
        position = position,
        leading = { Text(time, style = FuelTheme.textStyles.figureDay) },
        trailing = if (correctable) {
            { TakenToggle(intake, time, taken, onSetTaken) }
        } else {
            null
        }
    )
}

/**
 * Conseils « Après » de la séance (BUG-208, maquette 084-a § 5 « Fin et historique ») : moment puis action, mêmes
 * textes que le résultat ; rien si le moteur n'en rend pas (vélo, course, trail).
 */
@Composable
private fun AfterSection(record: SessionRecord) {
    val rows = RecordAfterAdvice.rows(record)
    if (rows.isEmpty()) return
    SectionHeader(stringResource(R.string.result_advice_after))
    SegmentedGroup {
        rows.forEachIndexed { index, row ->
            val (moment, action) = when (row) {
                is RecordAfterRow.Advice -> when (row.advice) {
                    AfterAdvice.DRINK_TO_THIRST -> stringResource(R.string.result_advice_drink_to_thirst_moment) to
                        stringResource(R.string.result_advice_drink_to_thirst_action)

                    AfterAdvice.USUAL_MEAL -> stringResource(R.string.result_advice_usual_meal_moment) to
                        stringResource(R.string.result_advice_usual_meal_action)
                }

                is RecordAfterRow.Recovery -> stringResource(
                    R.string.result_advice_recovery_moment,
                    SessionFormat.number(row.recovery.withinMinutes)
                ) to stringResource(
                    R.string.result_advice_recovery_action,
                    SessionFormat.number(row.recovery.minCarbGrams),
                    SessionFormat.number(row.recovery.maxCarbGrams)
                )
            }
            SegmentedItem(title = moment, subtitle = action, position = SegmentPosition.of(index, rows.size))
        }
    }
}

/** Pastille-bascule d'une prise : « Pris » (verte, coche) ou « Marquer pris » (tonale) ; cible ≥ 48 dp. */
@Composable
private fun TakenToggle(
    intake: ScheduledIntakeEntity,
    time: String,
    taken: Boolean,
    onSetTaken: (Long, Boolean) -> Unit
) {
    val palette = LocalFuelPalette.current
    val description = stringResource(
        if (taken) R.string.record_intake_mark_not_taken_for else R.string.record_intake_mark_taken_for,
        intake.label,
        time
    )
    val (container, content) = if (taken) {
        palette.inTargetContainer to palette.inTarget
    } else {
        palette.primaryContainer to palette.onContainerAccent
    }
    Surface(
        onClick = { onSetTaken(intake.id, !taken) },
        shape = FuelShapes.full,
        color = container,
        contentColor = content,
        modifier = Modifier
            .heightIn(min = FuelDimens.minTouchTarget)
            .widthIn(min = FuelDimens.minTouchTarget)
            .semantics { contentDescription = description }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
            modifier = Modifier.padding(horizontal = FuelDimens.blockGap, vertical = FuelDimens.targetGap)
        ) {
            if (taken) {
                Icon(
                    painterResource(R.drawable.ic_kit_check),
                    contentDescription = null,
                    modifier = Modifier.size(FuelDimens.iconInPill)
                )
            }
            Text(
                stringResource(if (taken) R.string.record_intake_status_taken else R.string.record_intake_mark_taken),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

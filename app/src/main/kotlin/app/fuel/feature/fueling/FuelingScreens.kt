package app.fuel.feature.fueling

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.domain.PlanItem
import app.fuel.domain.SessionCapabilities
import app.fuel.domain.isShortSession
import app.fuel.engine.CompositionParameters
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.NutrientGauge
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.feature.products.ProductTypeDialog
import app.fuel.feature.products.labelRes
import app.fuel.feature.products.productSummary
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.planWarningText
import app.fuel.feature.session.text
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.EmptyState
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.FuelTextField
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.QuantityStepper
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedFooterAction
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.ShapeGauge
import app.fuel.ui.components.SubScreen
import app.fuel.ui.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import kotlinx.coroutines.launch

/**
 * Écran relié à son ViewModel. [onCreateProduct] ouvre la création d'un produit du type choisi, à partir de son
 * modèle (ticket 029, CA5). [onClose] (BUG-138) : croix « Fermer », retour à la racine de l'onglet d'origine.
 */
@Composable
fun FuelingRoute(
    viewModel: FuelingViewModel,
    onExit: () -> Unit,
    onSchedule: (() -> Unit)? = null,
    onCreateProduct: ((ProductType, ProductEntity?) -> Unit)? = null,
    onClose: (() -> Unit)? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FuelingContent(
        state = state,
        onBack = onExit,
        onPropose = viewModel::propose,
        onAdjust = viewModel::adjust,
        onAddProduct = viewModel::addProduct,
        onSave = viewModel::savePlan,
        onSaveTemplate = viewModel::saveTemplate,
        onApplyTemplate = viewModel::applyTemplate,
        onMessageShown = viewModel::onMessageShown,
        onSchedule = onSchedule,
        onCreateProduct = onCreateProduct,
        onReset = viewModel::reset,
        onClose = onClose,
        onSelectLeg = viewModel::selectLeg
    )
}

/**
 * Composer le ravito, sans état (direction J, ticket 066) : trois jauges en forme de nutriment en tête, hors du
 * défilement (RAV-2 CA1) ; plan en liste segmentée avec un compteur « − × n + » par produit ; « Proposer un plan »
 * (CA2) en pied de liste, qui devient « Réinitialiser » une fois le plan proposé ([onReset], ticket 046) ;
 * avertissements du moteur en blocs ; modèles (CA3) ; bibliothèque ; « Enregistrer le plan » en bouton géant.
 */
@Composable
fun FuelingContent(
    state: FuelingUiState,
    onBack: () -> Unit,
    onPropose: () -> Unit,
    onAdjust: (String, Boolean) -> Unit,
    onAddProduct: (ProductEntity) -> Unit,
    onSave: () -> Unit,
    onSaveTemplate: (String) -> Unit,
    onApplyTemplate: (PlanTemplateWithItems) -> Unit,
    onMessageShown: () -> Unit,
    onSchedule: (() -> Unit)? = null,
    onCreateProduct: ((ProductType, ProductEntity?) -> Unit)? = null,
    onReset: () -> Unit = {},
    onClose: (() -> Unit)? = null,
    onSelectLeg: (MultisportLeg) -> Unit = {}
) {
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    // BUG-023 : l'affichage tourne dans une portée qui ne dépend pas du message. Consommer le message ne relance
    // donc plus l'effet et n'annule plus le snackbar ; une rotation ne le réaffiche pas.
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        val text = messageText(resources, message, state.messageCount, state.messageSkipped)
        scope.launch { snackbar.showSnackbar(text) }
        onMessageShown()
    }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var confirmExcess by rememberSaveable { mutableStateOf(false) }
    var confirmSchedule by rememberSaveable { mutableStateOf(false) }
    // Horaires enregistrés (revue 014) : réenregistrer le plan les efface ; confirmation avant d'enregistrer.
    val saveAfterScheduleCheck = { if (state.hasPendingSchedule) confirmSchedule = true else onSave() }
    // Dépassements (R5, revue I2) : confirmation listant les avertissements avant d'enregistrer.
    val requestSave = {
        focusManager.clearFocus()
        if (state.excessWarnings.isNotEmpty()) confirmExcess = true else saveAfterScheduleCheck()
    }
    if (confirmSchedule && state.hasPendingSchedule) {
        AlertDialog(
            onDismissRequest = { confirmSchedule = false },
            title = { Text(stringResource(R.string.fueling_schedule_reset_title)) },
            text = { Text(stringResource(R.string.fueling_schedule_reset_text)) },
            confirmButton = {
                DialogButtons(
                    confirmText = stringResource(R.string.fueling_schedule_reset_confirm),
                    onConfirm = {
                        confirmSchedule = false
                        onSave()
                    },
                    dismissText = stringResource(R.string.fueling_cancel),
                    onDismiss = { confirmSchedule = false },
                    // BUG-163 : les horaires retouchés à la main sont remplacés sans retour.
                    destructive = true
                )
            }
        )
    }
    if (confirmExcess && state.excessWarnings.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirmExcess = false },
            title = { Text(stringResource(R.string.fueling_excess_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.fueling_excess_text))
                    // Ticket 085-d2 : dépassements des deux segments d'un triathlon, chacun précédé de son segment.
                    state.excessDetails.forEach { warning ->
                        val text = warning.code.planWarningText(resources, warning.evaluation, state.parameters)
                        val line = warning.leg?.let { leg ->
                            resources.getString(
                                R.string.fueling_tri_excess_item,
                                resources.getString(leg.fuelingLabelRes()),
                                text
                            )
                        } ?: text
                        Text("• " + line)
                    }
                }
            },
            confirmButton = {
                DialogButtons(
                    confirmText = stringResource(R.string.fueling_excess_confirm),
                    onConfirm = {
                        confirmExcess = false
                        saveAfterScheduleCheck()
                    },
                    dismissText = stringResource(R.string.fueling_excess_cancel),
                    onDismiss = { confirmExcess = false }
                )
            }
        )
    }
    // BUG-138 : la même confirmation protège la flèche (écran précédent) et la croix (tout le parcours) ; on retient
    // laquelle l'a ouverte pour sortir du bon côté.
    var leaveByClose by rememberSaveable { mutableStateOf(false) }
    val requestLeave = { byClose: Boolean ->
        leaveByClose = byClose
        if (state.hasUnsavedChanges) {
            confirmLeave = true
        } else if (byClose) {
            onClose?.invoke()
        } else {
            onBack()
        }
    }
    BackHandler(enabled = state.hasUnsavedChanges) { requestLeave(false) }
    if (confirmLeave && state.hasUnsavedChanges) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.fueling_unsaved_title)) },
            text = { Text(stringResource(R.string.fueling_unsaved_text)) },
            confirmButton = {
                DialogButtons(
                    confirmText = stringResource(R.string.fueling_unsaved_discard),
                    onConfirm = {
                        confirmLeave = false
                        if (leaveByClose) onClose?.invoke() else onBack()
                    },
                    dismissText = stringResource(R.string.fueling_cancel),
                    onDismiss = { confirmLeave = false }
                )
            }
        )
    }

    // Jauges épinglées hors du défilement, sauf en grande police (jauges en lignes) ou en fenêtre basse (paysage,
    // BUG-200) : elles prendraient l'écran.
    val pinGauges = FuelingGaugeModel.pinGauges(LocalDensity.current.fontScale, windowHeightDp())
    // Ticket 085-d2 : triathlon, segment affiché ; un segment sans glucides n'a ni jauges ni plan à composer.
    val segment = state.selectedSegment.takeIf { !state.notFound }
    val nothingToCompose = segment?.nothingToCompose == true
    val showGauges = !state.notFound && state.targets != null && state.evaluation != null && !nothingToCompose
    val selector: @Composable () -> Unit = {
        SegmentSelector(state.segments, state.selectedLeg, onSelectLeg)
    }
    SubScreen(
        titleRes = R.string.fueling_title,
        onBack = { requestLeave(false) },
        onClose = onClose?.let { { requestLeave(true) } },
        snackbar = snackbar,
        // Le sélecteur des segments reste sous la barre avec les jauges épinglées (maquette 085 § 3).
        header = when {
            segment != null && pinGauges -> {
                {
                    Column {
                        selector()
                        if (showGauges) GaugesBlock(state, pinned = true)
                    }
                }
            }

            pinGauges && showGauges -> {
                { GaugesBlock(state, pinned = true) }
            }

            else -> null
        },
        floatingAction = if (state.session != null) {
            { BottomAction(state, onSchedule, requestSave) }
        } else {
            null
        }
    ) {
        if (state.notFound) {
            Text(
                stringResource(R.string.fueling_not_found),
                modifier = Modifier.padding(vertical = FuelDimens.blockPadding)
            )
            return@SubScreen
        }
        val targets = state.targets ?: return@SubScreen
        if (segment != null) {
            if (!pinGauges) selector()
            CarryText(segment)
            if (nothingToCompose) {
                NothingToCompose(segment)
                // Produits restés d'un plan antérieur : on peut encore les retirer.
                if (state.lines.isNotEmpty()) PlanSection(state, onPropose, onReset, onAdjust)
                Spacer(Modifier.height(FuelDimens.sectionGap))
                return@SubScreen
            }
        }
        TargetsText(state)
        // Ticket 084-g (CA4, CA22 du 084) : sport d'eau, conseil de choix des produits au ravitaillement.
        if (state.session?.sport?.waterVenues?.isNotEmpty() == true) {
            WaterFeedHint(Modifier.padding(top = FuelDimens.blockGap))
        }
        // BUG-031 : produits modifiés depuis l'enregistrement du plan ; le plan affiché suit déjà les nouvelles valeurs.
        if (state.savedPlanOutdated) {
            InfoBlock(
                variant = InfoBlockVariant.Warning,
                text = stringResource(R.string.fueling_products_changed),
                linkLabel = stringResource(R.string.fueling_products_update).takeIf { state.canSave },
                onLink = requestSave,
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
        val evaluation = state.evaluation
        if (evaluation != null) {
            if (!pinGauges) GaugesBlock(state, pinned = false)
            if (evaluation.gauge(Nutrient.WATER) == null) {
                Text(
                    stringResource(R.string.gauge_no_hydration),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = FuelDimens.targetGap)
                )
            }
            // Ticket 028, CA5 : sortie courte, pas de plan de boisson imposé. Depuis BUG-082, seulement pour une séance
            // enregistrée en version 5 ou avant (seuil 60 min), dont la proposition ne propose pas d'eau.
            if (isShortSession(targets.durationHours, evaluation.parameters)) {
                Text(
                    stringResource(R.string.fueling_short_session_drink),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = FuelDimens.targetGap)
                )
            }
        }

        PlanSection(state, onPropose, onReset, onAdjust)
        WarningsBlock(state)
        TemplatesSection(state, onSaveTemplate, onApplyTemplate)

        SectionHeader(R.string.fueling_add_title)
        Text(
            stringResource(R.string.fueling_add_help),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFuelPalette.current.onSurfaceVariant,
            modifier = Modifier.padding(bottom = FuelDimens.targetGap)
        )
        // Ticket 029 : seuls les produits de l'utilisateur s'ajoutent ; sans produit, création à partir des modèles.
        if (state.ownProducts.isEmpty()) {
            FirstProduct(state.library, onCreateProduct)
        } else {
            SegmentedGroup {
                val own = state.ownProducts
                own.forEachIndexed { index, product ->
                    LibraryRow(product, SegmentPosition.of(index, own.size), onAddProduct)
                }
            }
        }

        Spacer(Modifier.height(FuelDimens.sectionGap))
    }
}

/** Cibles de la séance en une phrase, et d'où elles viennent (cibles enregistrées, glucides seuls). */
@Composable
private fun TargetsText(state: FuelingUiState) {
    val targets = state.targets ?: return
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val duration = SessionFormat.duration(resources, targets.durationHours * 60)
    val hydration = targets.hydration
    Text(
        if (hydration == null) {
            stringResource(
                R.string.fueling_targets,
                duration,
                SessionFormat.number(targets.carbsGramsPerHour * targets.durationHours)
            )
        } else {
            stringResource(
                R.string.fueling_targets_hydration,
                duration,
                SessionFormat.number(targets.carbsGramsPerHour * targets.durationHours),
                SessionFormat.number(hydration.values.waterTotalMl),
                SessionFormat.number(hydration.values.sodiumTotalMg)
            )
        },
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = FuelDimens.targetGap)
    )
    val source = when (state.targetsSource) {
        TargetsSource.RECALCULATED -> null
        TargetsSource.SAVED -> R.string.fueling_targets_saved
        TargetsSource.SAVED_CARBS_ONLY -> R.string.fueling_targets_carbs_only
    }
    if (source != null) {
        Text(stringResource(source), style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
    }
}

/** Hauteur de la fenêtre en dp (BUG-200), sans bibliothèque de classes de taille ; 0 tant qu'elle n'est pas mesurée. */
@Composable
private fun windowHeightDp(): Float {
    val height = LocalWindowInfo.current.containerSize.height
    return with(LocalDensity.current) { height.toDp().value }
}

/**
 * Titre « Où en est le plan », rappel « forme pleine = cible atteinte » et les jauges : trois de front, ou une par
 * ligne quand la police est agrandie (CA5). [pinned] : bloc épinglé sous la barre du haut, sinon dans le défilement
 * (grande police, ou fenêtre basse en paysage, BUG-200 : elles y restent trois de front à 100 %).
 */
@Composable
private fun GaugesBlock(state: FuelingUiState, pinned: Boolean) {
    val evaluation = state.evaluation ?: return
    val gauges = Nutrient.entries.mapNotNull { evaluation.gauge(it) }
    val planEmpty = state.lines.isEmpty()
    val inline = NutrientKit.usesGaugeInlineLayout(LocalDensity.current.fontScale)
    // Épinglées : collées à la barre du haut ; dans le défilement : un titre de section comme les autres.
    val top = if (pinned) FuelDimens.targetGap else FuelDimens.sectionGap
    Column(Modifier.fillMaxWidth().padding(top = top, bottom = FuelDimens.blockGap)) {
        Text(
            stringResource(R.string.fueling_gauges),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(R.string.fueling_j_gauges_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFuelPalette.current.onSurfaceVariant
        )
        Spacer(Modifier.height(FuelDimens.blockGap))
        if (!inline) {
            FlowRow(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.fillMaxWidth()
            ) {
                gauges.forEach { FuelingGauge(it, evaluation.parameters, planEmpty) }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
                gauges.forEach { FuelingGauge(it, evaluation.parameters, planEmpty) }
            }
        }
    }
}

/**
 * Jauge d'un nutriment (CA1) : prévu, cible, icône d'état et phrase (« Manque 500 mL »), lue d'un seul tenant :
 * « Glucides, 0 g sur 90 g, Sous la cible, Manque 90 g ».
 */
@Composable
private fun FuelingGauge(gauge: NutrientGauge, parameters: CompositionParameters, planEmpty: Boolean) {
    val display = FuelingGaugeModel.display(gauge, parameters, planEmpty)
    val (label, format, unitRes) = when (gauge.nutrient) {
        Nutrient.CARBS -> Triple(R.string.gauge_carbs, R.string.gauge_value_g, R.string.fueling_j_unit_g)
        Nutrient.WATER -> Triple(R.string.gauge_water, R.string.gauge_value_ml, R.string.fueling_j_unit_ml)
        Nutrient.SODIUM -> Triple(R.string.gauge_sodium, R.string.gauge_value_mg, R.string.fueling_j_unit_mg)
    }
    val unit = stringResource(unitRes)
    // BUG-101 : séparateur des milliers élargi, comme les chiffres du kit.
    val gap = NutrientKit.widenThousands(display.gap.orEmpty())
    val phrase = when (display.phrase) {
        GaugePhrase.IN_TARGET -> stringResource(R.string.gauge_state_in_target)
        GaugePhrase.MISSING -> stringResource(R.string.fueling_j_gauge_missing, gap, unit)
        GaugePhrase.EXCESS -> stringResource(R.string.fueling_j_gauge_excess, gap, unit)
        GaugePhrase.BELOW_WORD -> stringResource(R.string.gauge_state_below)
        GaugePhrase.ABOVE_WORD -> stringResource(R.string.gauge_state_above)
        GaugePhrase.BY_THIRST -> stringResource(R.string.gauge_by_thirst)
    }
    // Mot d'état d'avant J, tolérance comprise (« Dans la cible (± 10 %) »), gardé dans la description.
    val tolerance = parameters.inRangeTolerance
    val statusWord = when (gauge.status) {
        GaugeStatus.BELOW -> stringResource(R.string.gauge_below)

        GaugeStatus.IN_RANGE -> if (gauge.nutrient == Nutrient.SODIUM) {
            stringResource(
                R.string.gauge_in_range_sodium,
                SessionFormat.number(parameters.sodiumLowerTolerance * PERCENT),
                SessionFormat.number(tolerance * PERCENT)
            )
        } else {
            stringResource(R.string.gauge_in_range)
        }

        GaugeStatus.ABOVE -> stringResource(R.string.gauge_above)

        GaugeStatus.BY_THIRST -> stringResource(R.string.gauge_by_thirst)
    }
    val description = buildList {
        add(stringResource(label))
        add(stringResource(format, display.planned, display.target))
        add(statusWord)
        if (phrase != statusWord) add(phrase)
    }.joinToString(", ")
    ShapeGauge(
        nutrient = gauge.nutrient,
        realized = gauge.plannedTotal,
        target = gauge.targetTotal,
        state = display.state,
        value = display.planned,
        targetValue = display.target,
        unit = unit,
        statusText = phrase,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description }
    )
}

/**
 * « Ton plan » : propositions incomplètes, plan vide (`EmptyState`), lignes du plan avec leur compteur, puis
 * « Proposer un plan » / « Réinitialiser » (ticket 046) en pied de liste et son aide.
 */
@Composable
private fun PlanSection(
    state: FuelingUiState,
    onPropose: () -> Unit,
    onReset: () -> Unit,
    onAdjust: (String, Boolean) -> Unit
) {
    val resources = LocalResources.current
    SectionHeader(R.string.fueling_plan)
    if (state.issues.isNotEmpty()) {
        InfoBlock(
            variant = InfoBlockVariant.Warning,
            title = stringResource(R.string.fueling_issues),
            // BUG-218 : triathlon, plafond du segment affiché.
            text = state.issues.joinToString("\n") {
                "• " + it.text(resources, state.parameters, state.issueCarbsCapGramsPerHour)
            },
            modifier = Modifier.padding(bottom = FuelDimens.blockGap)
        )
    }
    if (state.lines.isEmpty()) EmptyState(message = stringResource(R.string.fueling_j_plan_empty))
    // Ticket 046 : plan proposé (même retouché) ⇒ « Réinitialiser », qui vide le plan sans confirmation.
    val reset = state.showReset
    val modelLines = state.modelLineKeys
    val count = state.lines.size + 1
    SegmentedGroup {
        state.lines.forEachIndexed { index, line ->
            PlanLineRow(line, SegmentPosition.of(index, count), onAdjust, isModel = line.key in modelLines)
        }
        SegmentedFooterAction(
            text = stringResource(if (reset) R.string.fueling_reset else R.string.fueling_propose),
            onClick = if (reset) onReset else onPropose,
            icon = if (reset) R.drawable.ic_restart else null,
            position = SegmentPosition.of(count - 1, count)
        )
    }
    Text(
        stringResource(if (reset) R.string.fueling_reset_help else R.string.fueling_propose_help),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant,
        modifier = Modifier.padding(top = FuelDimens.targetGap)
    )
}

/** Ligne du plan : pastille à la forme du nutriment principal, nom, valeurs, compteur « − × n + » (CA4). */
@Composable
private fun PlanLineRow(
    line: PlanItem,
    position: SegmentPosition,
    onAdjust: (String, Boolean) -> Unit,
    isModel: Boolean
) {
    val palette = LocalFuelPalette.current
    // Ticket 028, CA1 : une boisson s'affiche en volume (« 750 mL »), jamais « × 1,5 ».
    val ml = line.drinkMl
    val quantity = if (ml != null) {
        stringResource(R.string.fueling_quantity_ml, SessionFormat.number(ml.toDouble()))
    } else {
        stringResource(R.string.fueling_quantity, SessionFormat.number(line.quantity, 2))
    }
    SegmentedItem(
        position = position,
        leading = { ProductIconBadge(line.snapshot, size = FuelDimens.nutrientBadgeSmall) },
        trailing = {
            QuantityStepper(
                countText = quantity,
                canDecrement = line.quantity > 0.0,
                onDecrement = { onAdjust(line.key, false) },
                onIncrement = { onAdjust(line.key, true) },
                decrementDescription = stringResource(R.string.fueling_decrease, line.snapshot.name),
                incrementDescription = stringResource(R.string.fueling_increase, line.snapshot.name)
            )
        }
    ) {
        Text(line.snapshot.name, style = MaterialTheme.typography.titleSmall)
        // Ticket 029, CA4 : un modèle dans le plan (ancien plan) est signalé, sans bloquer.
        if (isModel) {
            Text(
                stringResource(R.string.fueling_model_line_warning),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.error
            )
        }
        // Ticket 027, CA1 : valeurs par unité (deux produits de même nom restent distinguables), puis total.
        Text(
            productSummary(line.snapshot),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
        Text(
            stringResource(
                R.string.fueling_line_values,
                SessionFormat.number(line.snapshot.carbsG * line.quantity)
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant
        )
    }
}

/**
 * Erreurs du moteur (enregistrement impossible) ou avertissements, ceux d'un produit précédés de son nom (revue 013,
 * M6), en bloc sous le plan : il n'en déplace pas les lignes sous le doigt (M2).
 */
@Composable
private fun WarningsBlock(state: FuelingUiState) {
    val resources = LocalResources.current
    if (state.planErrors.isNotEmpty()) {
        InfoBlock(
            variant = InfoBlockVariant.Safety,
            title = stringResource(R.string.fueling_cannot_save),
            text = state.planErrors.joinToString("\n") { "• " + it.text(resources, state.parameters) },
            modifier = Modifier.padding(top = FuelDimens.blockGap)
        )
        return
    }
    val texts = warningTexts(state, resources)
    if (texts.isEmpty()) return
    InfoBlock(
        variant = InfoBlockVariant.Warning,
        title = stringResource(R.string.fueling_warnings_count, texts.size),
        text = texts.joinToString("\n") { "• $it" },
        modifier = Modifier.padding(top = FuelDimens.blockGap)
    )
}

/** Avertissements du moteur sur le plan, sans doublon ; ceux d'un produit précédés de son nom. */
private fun warningTexts(state: FuelingUiState, resources: Resources): List<String> {
    val evaluation = state.evaluation ?: return emptyList()
    val names = state.lines.associate { it.key to it.snapshot.name }
    return (
        evaluation.warnings.map { it.planWarningText(resources, evaluation, state.parameters) } +
            evaluation.itemWarnings.map { warning ->
                val text = warning.code.text(resources, state.parameters)
                names[warning.itemId]?.let { resources.getString(R.string.fueling_item_warning, it, text) } ?: text
            }
        ).distinct()
}

/**
 * Action du bas (bouton géant) : « Enregistrer le plan » (chargement pendant l'enregistrement), ou « Horaires des
 * prises » quand le plan est enregistré et inchangé (ticket 014). Au-dessus, un rappel d'une ligne des erreurs ou
 * avertissements, visible pendant l'ajustement du plan (revue I2).
 */
@Composable
private fun BottomAction(state: FuelingUiState, onSchedule: (() -> Unit)?, requestSave: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        SaveReminder(state)
        // Ticket 085-d3 : « Horaires » d'un triathlon dès qu'un segment a un plan enregistré (`canSchedule`).
        val scheduleAction = onSchedule.takeIf {
            !state.hasUnsavedChanges && state.hasSavedPlan && !state.saving &&
                state.session?.let(SessionCapabilities::canSchedule) == true
        }
        if (scheduleAction != null) {
            FuelButton(
                text = stringResource(R.string.fueling_open_schedule),
                onClick = scheduleAction,
                size = FuelButtonSize.Giant,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            FuelButton(
                text = stringResource(R.string.fueling_save),
                onClick = requestSave,
                size = FuelButtonSize.Giant,
                enabled = state.canSave,
                loading = state.saving,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Rappel d'une ligne (icône + phrase) : le détail est dans le bloc sous le plan. */
@Composable
private fun SaveReminder(state: FuelingUiState) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val (icon, tint, text) = when {
        state.planErrors.isNotEmpty() -> Triple(
            R.drawable.ic_kit_error,
            palette.error,
            stringResource(R.string.fueling_j_reminder_errors)
        )

        else -> {
            val count = warningTexts(state, resources).size
            if (count == 0) return
            Triple(
                R.drawable.ic_kit_warning,
                palette.below,
                pluralStringResource(R.plurals.fueling_j_reminder_warnings, count, count)
            )
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
    ) {
        // Décorative : la phrase dit tout.
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(FuelDimens.icon))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = palette.onSurface)
    }
}

/** Texte du message ponctuel (snackbar). */
private fun messageText(resources: Resources, message: FuelingMessage, count: Int, skipped: Int): String =
    when (message) {
        FuelingMessage.PLAN_SAVED -> resources.getString(R.string.fueling_saved)

        FuelingMessage.TEMPLATE_SAVED -> resources.getString(R.string.fueling_template_saved)

        FuelingMessage.WRITE_FAILED -> resources.getString(R.string.fueling_write_failed)

        FuelingMessage.NO_FAVORITE -> resources.getString(R.string.fueling_no_favorite)

        FuelingMessage.TEMPLATE_APPLIED -> buildList {
            add(resources.getString(R.string.fueling_template_applied))
            if (skipped > 0) add(resources.getQuantityString(R.plurals.fueling_template_skipped, skipped, skipped))
        }.joinToString(" ")
    }

/** CA5 (ticket 029) : aucun produit à soi, la composition propose d'en créer un à partir des modèles. */
@Composable
private fun FirstProduct(library: List<ProductEntity>, onCreateProduct: ((ProductType, ProductEntity?) -> Unit)?) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    EmptyState(
        message = stringResource(R.string.fueling_no_own_product),
        icon = R.drawable.ic_add,
        actionLabel = stringResource(R.string.fueling_create_first_product).takeIf { onCreateProduct != null },
        onAction = { choosing = true }
    )
    if (choosing && onCreateProduct != null) {
        ProductTypeDialog(
            products = library,
            onPick = { type, model ->
                choosing = false
                onCreateProduct(type, model)
            },
            onDismiss = { choosing = false }
        )
    }
}

@Composable
private fun LibraryRow(product: ProductEntity, position: SegmentPosition, onAdd: (ProductEntity) -> Unit) {
    val star = if (product.isFavorite) "★ " else ""
    val addLabel = stringResource(R.string.fueling_add_product, product.name)
    SegmentedItem(
        title = star + product.name,
        position = position,
        subtitle = stringResource(product.type.labelRes()) + " · " + productSummary(product),
        leading = { ProductIconBadge(product, size = FuelDimens.nutrientBadgeSmall) },
        trailing = {
            FuelButton(
                text = stringResource(R.string.fueling_add),
                onClick = { onAdd(product) },
                variant = FuelButtonVariant.Tonal,
                size = FuelButtonSize.Medium,
                // Lu « Ajouter Gel 25 g au plan » plutôt qu'un « Ajouter » ambigu.
                modifier = Modifier.semantics { contentDescription = addLabel }
            )
        }
    )
}

@Composable
private fun TemplatesSection(
    state: FuelingUiState,
    onSaveTemplate: (String) -> Unit,
    onApplyTemplate: (PlanTemplateWithItems) -> Unit
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    // M9 : le focus est retiré avant d'ouvrir un dialogue, sinon il revient au dernier champ (clavier rouvert).
    val focusManager = LocalFocusManager.current
    SectionHeader(R.string.fueling_templates)
    SegmentedGroup {
        TemplateRow(
            title = R.string.fueling_save_template,
            position = SegmentPosition.First,
            enabled = state.lines.any { it.productId != null } && !state.saving
        ) {
            focusManager.clearFocus()
            naming = true
        }
        TemplateRow(
            title = R.string.fueling_apply_template,
            position = SegmentPosition.Last,
            enabled = state.templates.isNotEmpty()
        ) {
            focusManager.clearFocus()
            choosing = true
        }
    }
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.fueling_save_template)) },
            text = {
                Column {
                    FuelTextField(
                        value = name,
                        onValueChange = { name = it.take(TEMPLATE_NAME_MAX) },
                        label = stringResource(R.string.fueling_template_name),
                        placeholder = stringResource(R.string.fueling_template_name_hint)
                    )
                    if (state.lines.any { it.productId == null }) {
                        Text(
                            stringResource(R.string.fueling_template_orphan_note),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = FuelDimens.targetGap)
                        )
                    }
                }
            },
            confirmButton = {
                DialogButtons(
                    confirmText = stringResource(R.string.fueling_confirm),
                    onConfirm = {
                        naming = false
                        onSaveTemplate(name)
                        name = ""
                    },
                    dismissText = stringResource(R.string.fueling_cancel),
                    onDismiss = { naming = false },
                    confirmEnabled = name.isNotBlank()
                )
            }
        )
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.fueling_apply_template)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.fueling_template_no_scaling),
                        style = MaterialTheme.typography.bodySmall
                    )
                    state.templates.forEach { template ->
                        FuelButton(
                            text = stringResource(
                                R.string.fueling_template_item,
                                template.template.name,
                                stringResource(template.template.sport.labelRes()),
                                SessionFormat.duration(LocalResources.current, template.template.durationMin.toDouble())
                            ),
                            onClick = {
                                choosing = false
                                onApplyTemplate(template)
                            },
                            variant = FuelButtonVariant.Text,
                            size = FuelButtonSize.Medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                DialogButtons(
                    confirmText = null,
                    onConfirm = {},
                    dismissText = stringResource(R.string.fueling_cancel),
                    onDismiss = { choosing = false }
                )
            }
        )
    }
}

/** Ligne cliquable de la section « Modèles », chevron décoratif. */
@Composable
private fun TemplateRow(@StringRes title: Int, position: SegmentPosition, enabled: Boolean, onClick: () -> Unit) {
    SegmentedItem(
        title = stringResource(title),
        position = position,
        enabled = enabled,
        onClick = onClick,
        trailing = {
            Icon(
                painterResource(R.drawable.ic_kit_chevron_right),
                contentDescription = null,
                modifier = Modifier.size(FuelDimens.icon)
            )
        }
    )
}

private const val TEMPLATE_NAME_MAX = 40

/** Fraction → pourcentage (zone de la jauge sodium). */
private const val PERCENT = 100.0

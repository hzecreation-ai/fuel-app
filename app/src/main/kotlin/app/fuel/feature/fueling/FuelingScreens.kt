package app.fuel.feature.fueling

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.engine.CompositionParameters
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.NutrientGauge
import app.fuel.feature.products.ProductTypeDialog
import app.fuel.feature.products.labelRes
import app.fuel.feature.products.productSummary
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.text
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.SubScreen
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.launch

/**
 * Écran relié à son ViewModel. [onCreateProduct] ouvre la création d'un produit du type choisi, à partir de son
 * modèle (ticket 029, CA5).
 */
@Composable
fun FuelingRoute(
    viewModel: FuelingViewModel,
    onExit: () -> Unit,
    onSchedule: (() -> Unit)? = null,
    onCreateProduct: ((ProductType, ProductEntity?) -> Unit)? = null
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
        onReset = viewModel::reset
    )
}

/**
 * Composer le ravito, sans état : cibles, trois jauges en direct (RAV-2 CA1), avertissements, plan (+ / −),
 * « Proposer un plan » (CA2), qui devient « Réinitialiser » une fois le plan proposé ([onReset], ticket 046), ajout
 * depuis la bibliothèque, modèles (CA3), enregistrement.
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
    onReset: () -> Unit = {}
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
                TextButton(onClick = {
                    confirmSchedule = false
                    onSave()
                }) { Text(stringResource(R.string.fueling_schedule_reset_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSchedule = false }) { Text(stringResource(R.string.fueling_cancel)) }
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
                    state.excessWarnings.forEach { Text("• " + it.text(resources, state.parameters)) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExcess = false
                    saveAfterScheduleCheck()
                }) { Text(stringResource(R.string.fueling_excess_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExcess = false }) { Text(stringResource(R.string.fueling_excess_cancel)) }
            }
        )
    }
    val requestBack = { if (state.hasUnsavedChanges) confirmLeave = true else onBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { confirmLeave = true }
    if (confirmLeave && state.hasUnsavedChanges) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.fueling_unsaved_title)) },
            text = { Text(stringResource(R.string.fueling_unsaved_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onBack()
                }) { Text(stringResource(R.string.fueling_unsaved_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.fueling_cancel)) }
            }
        )
    }

    SubScreen(
        titleRes = R.string.fueling_title,
        onBack = requestBack,
        snackbar = snackbar,
        bottomBar = {
            if (state.session != null) {
                // Rappel compact des avertissements près du bouton, visible pendant l'ajustement du plan (I2), et
                // hors de la zone défilante : il n'en déplace pas les lignes sous le doigt (M2).
                Surface(tonalElevation = 3.dp) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.ime)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        WarningsReminder(state)
                        // Plan enregistré et inchangé : le bouton mène aux horaires des prises (ticket 014).
                        val scheduleAction = onSchedule.takeIf {
                            !state.hasUnsavedChanges && state.savedLines.isNotEmpty() && !state.saving
                        }
                        if (scheduleAction != null) {
                            Button(
                                onClick = scheduleAction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .heightIn(min = 48.dp)
                            ) { Text(stringResource(R.string.fueling_open_schedule)) }
                        } else {
                            Button(
                                onClick = requestSave,
                                enabled = state.canSave,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .heightIn(min = 48.dp)
                            ) { Text(stringResource(R.string.fueling_save)) }
                        }
                    }
                }
            }
        }
    ) {
        if (state.notFound) {
            Text(stringResource(R.string.fueling_not_found), modifier = Modifier.padding(vertical = 16.dp))
            return@SubScreen
        }
        val targets = state.targets ?: return@SubScreen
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
            modifier = Modifier.padding(top = 8.dp)
        )
        when (state.targetsSource) {
            TargetsSource.RECALCULATED -> Unit

            TargetsSource.SAVED -> Text(
                stringResource(R.string.fueling_targets_saved),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            TargetsSource.SAVED_CARBS_ONLY -> Text(
                stringResource(R.string.fueling_targets_carbs_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // BUG-031 : produits modifiés depuis l'enregistrement du plan ; le plan affiché suit déjà les nouvelles valeurs.
        if (state.savedPlanOutdated) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.fueling_products_changed))
                    Button(
                        onClick = requestSave,
                        enabled = state.canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .heightIn(min = 48.dp)
                    ) { Text(stringResource(R.string.fueling_products_update)) }
                }
            }
        }

        Section(R.string.fueling_gauges)
        val evaluation = state.evaluation
        if (evaluation != null) {
            val parameters = evaluation.parameters
            Nutrient.entries.forEach { nutrient -> evaluation.gauge(nutrient)?.let { Gauge(it, parameters) } }
            if (evaluation.gauge(Nutrient.WATER) == null) {
                Text(stringResource(R.string.gauge_no_hydration), style = MaterialTheme.typography.bodyMedium)
            }
            // Ticket 028, CA5 : sortie courte, pas de plan de boisson imposé. Depuis BUG-082, seulement pour une séance
            // enregistrée en version 5 ou avant (seuil 60 min), dont la proposition ne propose pas d'eau.
            if (isShortSession(targets.durationHours, evaluation.parameters)) {
                Text(stringResource(R.string.fueling_short_session_drink), style = MaterialTheme.typography.bodyMedium)
            }
        }

        Section(R.string.fueling_plan)
        // Ticket 046 : plan proposé (même retouché) ⇒ « Réinitialiser », qui vide le plan sans confirmation.
        val reset = state.showReset
        OutlinedButton(
            onClick = if (reset) onReset else onPropose,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            if (reset) {
                // Décoratif : le libellé du bouton suffit.
                Icon(painterResource(R.drawable.ic_restart), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
            }
            Text(stringResource(if (reset) R.string.fueling_reset else R.string.fueling_propose))
        }
        Text(
            stringResource(if (reset) R.string.fueling_reset_help else R.string.fueling_propose_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.issues.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.fueling_issues), style = MaterialTheme.typography.titleSmall)
                    state.issues.forEach {
                        Text("• " + it.text(resources, state.parameters))
                    }
                }
            }
        }
        if (state.lines.isEmpty()) {
            Text(stringResource(R.string.fueling_plan_empty), modifier = Modifier.padding(vertical = 8.dp))
        }
        val modelLines = state.modelLineKeys
        state.lines.forEach { line -> PlanLineRow(line, onAdjust, isModel = line.key in modelLines) }

        TemplatesSection(state, onSaveTemplate, onApplyTemplate)

        Section(R.string.fueling_add_title)
        Text(
            stringResource(R.string.fueling_add_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Ticket 029 : seuls les produits de l'utilisateur s'ajoutent ; sans produit, création à partir des modèles.
        if (state.ownProducts.isEmpty()) {
            FirstProductCard(state.library, onCreateProduct)
        } else {
            state.ownProducts.forEach { product -> LibraryRow(product, onAddProduct) }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Section(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .padding(top = 20.dp, bottom = 4.dp)
            .semantics { heading() }
    )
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

/**
 * Rappel près du bouton « Enregistrer le plan » : erreurs du moteur (enregistrement impossible) ou avertissements,
 * ceux d'un produit précédés de son nom (revue 013, M6). Deux lignes au plus par avertissement.
 */
@Composable
private fun WarningsReminder(state: FuelingUiState) {
    val resources = LocalResources.current
    if (state.planErrors.isNotEmpty()) {
        Text(
            stringResource(R.string.fueling_cannot_save),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
        state.planErrors.forEach {
            Text(
                "• " + it.text(resources, state.parameters),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }
    val evaluation = state.evaluation ?: return
    val names = state.lines.associate { it.key to it.snapshot.name }
    val texts = evaluation.warnings.map { it.text(resources, state.parameters) } +
        evaluation.itemWarnings.map { warning ->
            val text = warning.code.text(resources, state.parameters)
            names[warning.itemId]?.let { stringResource(R.string.fueling_item_warning, it, text) } ?: text
        }
    val distinct = texts.distinct()
    if (distinct.isEmpty()) return
    Text(
        stringResource(R.string.fueling_warnings_count, distinct.size),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.semantics { heading() }
    )
    distinct.forEach {
        Text("• $it", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Jauge : libellé, prévu / cible, barre, état en texte (pas seulement en couleur), lue d'un seul tenant. */
@Composable
private fun Gauge(gauge: NutrientGauge, parameters: CompositionParameters) {
    val (label, format) = when (gauge.nutrient) {
        Nutrient.CARBS -> R.string.gauge_carbs to R.string.gauge_value_g
        Nutrient.WATER -> R.string.gauge_water to R.string.gauge_value_ml
        Nutrient.SODIUM -> R.string.gauge_sodium to R.string.gauge_value_mg
    }
    val (statusText, color) = when (gauge.status) {
        GaugeStatus.BELOW -> R.string.gauge_below to MaterialTheme.colorScheme.tertiary

        GaugeStatus.IN_RANGE -> R.string.gauge_in_range to MaterialTheme.colorScheme.primary

        GaugeStatus.ABOVE -> R.string.gauge_above to MaterialTheme.colorScheme.error

        // BUG-082 : effort trop court pour une portion de boisson, état neutre (pas une alerte).
        GaugeStatus.BY_THIRST -> R.string.gauge_by_thirst to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val labelText = stringResource(label)
    // M5 : assez de décimales pour que la valeur affichée soit cohérente avec l'état écrit.
    val tolerance = parameters.inRangeTolerance
    // BUG-042 : zone du sodium élargie vers le bas (− 20 % / + 10 %).
    val lowerTolerance = if (gauge.nutrient == Nutrient.SODIUM) parameters.sodiumLowerTolerance else tolerance
    val decimals = gaugeDecimals(gauge.plannedTotal, gauge.targetTotal, gauge.status, tolerance, lowerTolerance)
    val valueText = stringResource(
        format,
        // Arrondi au demi supérieur avant mise en forme, comme `gaugeDecimals` (NumberFormat arrondit au pair).
        SessionFormat.number(
            BigDecimal.valueOf(gauge.plannedTotal).setScale(decimals, RoundingMode.HALF_UP).toDouble(),
            decimals
        ),
        SessionFormat.number(gauge.targetTotal)
    )
    val status = if (gauge.status == GaugeStatus.IN_RANGE && gauge.nutrient == Nutrient.SODIUM) {
        stringResource(
            R.string.gauge_in_range_sodium,
            SessionFormat.number(lowerTolerance * PERCENT),
            SessionFormat.number(tolerance * PERCENT)
        )
    } else {
        stringResource(statusText)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = "$labelText, $valueText, $status" }
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labelText, style = MaterialTheme.typography.bodyLarge)
            Text(valueText, style = MaterialTheme.typography.bodyLarge)
        }
        LinearProgressIndicator(
            progress = { (gauge.ratio ?: 0.0).coerceIn(0.0, 1.0).toFloat() },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .height(8.dp)
        )
        Text(status, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

/** CA5 (ticket 029) : aucun produit à soi, la composition propose d'en créer un à partir des modèles. */
@Composable
private fun FirstProductCard(library: List<ProductEntity>, onCreateProduct: ((ProductType, ProductEntity?) -> Unit)?) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.fueling_no_own_product))
            if (onCreateProduct != null) {
                Button(
                    onClick = { choosing = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.fueling_create_first_product)) }
            }
        }
    }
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
private fun PlanLineRow(line: PlanItem, onAdjust: (String, Boolean) -> Unit, isModel: Boolean = false) {
    // Ticket 028, CA1 : une boisson s'affiche en volume (« 750 mL »), jamais « × 1,5 ».
    val ml = line.drinkMl
    val quantity = if (ml != null) {
        stringResource(R.string.fueling_quantity_ml, SessionFormat.number(ml.toDouble()))
    } else {
        stringResource(R.string.fueling_quantity, SessionFormat.number(line.quantity, 2))
    }
    val type = stringResource(line.snapshot.type.labelRes())
    ListItem(
        leadingContent = { ProductIconBadge(line.snapshot) },
        overlineContent = { Text(type) },
        headlineContent = { Text(line.snapshot.name) },
        supportingContent = {
            // Ticket 027, CA1 : valeurs par unité (deux produits de même nom restent distinguables), puis total.
            Column {
                // Ticket 029, CA4 : un modèle dans le plan (ancien plan) est signalé, sans bloquer.
                if (isModel) {
                    Text(stringResource(R.string.fueling_model_line_warning), color = MaterialTheme.colorScheme.error)
                }
                Text(productSummary(line.snapshot))
                Text(
                    stringResource(
                        R.string.fueling_line_values,
                        SessionFormat.number(line.snapshot.carbsG * line.quantity)
                    )
                )
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton("−", stringResource(R.string.fueling_decrease, line.snapshot.name)) {
                    onAdjust(line.key, false)
                }
                Text(quantity, style = MaterialTheme.typography.titleMedium)
                StepButton("+", stringResource(R.string.fueling_increase, line.snapshot.name)) {
                    onAdjust(line.key, true)
                }
            }
        }
    )
    HorizontalDivider()
}

/** Bouton + / − de 48 dp, libellé complet pour TalkBack (« Ajouter Gel 25 g »). */
@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) {
        Text(symbol, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun LibraryRow(product: ProductEntity, onAdd: (ProductEntity) -> Unit) {
    val star = if (product.isFavorite) "★ " else ""
    val addLabel = stringResource(R.string.fueling_add_product, product.name)
    ListItem(
        leadingContent = { ProductIconBadge(product) },
        headlineContent = { Text(star + product.name) },
        supportingContent = {
            Text(stringResource(product.type.labelRes()) + " · " + productSummary(product))
        },
        trailingContent = {
            TextButton(
                onClick = { onAdd(product) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    // TalkBack lit « Ajouter Gel 25 g au plan » plutôt qu'un « Ajouter » ambigu.
                    .semantics { contentDescription = addLabel }
            ) { Text(stringResource(R.string.fueling_add)) }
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
    Section(R.string.fueling_templates)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = {
                focusManager.clearFocus()
                naming = true
            },
            enabled = state.lines.any { it.productId != null } && !state.saving,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.fueling_save_template)) }
        OutlinedButton(
            onClick = {
                focusManager.clearFocus()
                choosing = true
            },
            enabled = state.templates.isNotEmpty(),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.fueling_apply_template)) }
    }
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.fueling_save_template)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(TEMPLATE_NAME_MAX) },
                        label = { Text(stringResource(R.string.fueling_template_name)) },
                        placeholder = { Text(stringResource(R.string.fueling_template_name_hint)) },
                        singleLine = true
                    )
                    if (state.lines.any { it.productId == null }) {
                        Text(
                            stringResource(R.string.fueling_template_orphan_note),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    naming = false
                    onSaveTemplate(name)
                    name = ""
                }) { Text(stringResource(R.string.fueling_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { naming = false }) { Text(stringResource(R.string.fueling_cancel)) }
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
                        TextButton(
                            onClick = {
                                choosing = false
                                onApplyTemplate(template)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                stringResource(
                                    R.string.fueling_template_item,
                                    template.template.name,
                                    stringResource(template.template.sport.labelRes()),
                                    SessionFormat.duration(
                                        LocalResources.current,
                                        template.template.durationMin.toDouble()
                                    )
                                )
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.fueling_cancel)) }
            }
        )
    }
}

private const val TEMPLATE_NAME_MAX = 40

/** Fraction → pourcentage (zone de la jauge sodium). */
private const val PERCENT = 100.0

package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.CalcStep
import app.fuel.engine.SweatProfile
import app.fuel.engine.composition.Nutrient
import app.fuel.feature.profile.labelRes
import app.fuel.ui.components.BodyParagraph
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.NutrientBadge
import app.fuel.ui.components.NutrientBadgeSize
import app.fuel.ui.components.NutrientBadgeVariant
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette

// ---------------------------------------------------------------------------------------------------------
// Résultat (ticket 010, direction J : ticket 065, `docs/design/024-j-specs.md` §3.5)
// ---------------------------------------------------------------------------------------------------------

/**
 * Résultat d'un calcul : titre (nom ou sport, durée), « totem » des trois besoins (besoin par heure dans la forme du
 * nutriment, total à droite), avertissements, conseil « À savoir » avec le lien vers le détail, paire flottante
 * « Modifier » + « Enregistrer la séance » (ou « Composer le ravito » une fois la séance enregistrée).
 * [source] : séance venue d'Intervals.icu (ticket 022), bandeaux de source et de météo en tête.
 */
@Composable
fun ResultContent(
    calculation: SessionCalculation,
    saveStatus: SaveStatus,
    saving: Boolean,
    onBack: () -> Unit,
    onDetail: () -> Unit,
    onSave: () -> Unit,
    onCompose: (() -> Unit)? = null,
    source: ResultSource? = null,
    onEditParameters: () -> Unit = {},
    scheduleReset: Boolean = false
) {
    val resources = LocalResources.current
    val params = calculation.parameters
    // Ticket 013 : séance enregistrée à l'identique ⇒ l'action principale mène à « Composer le ravito ».
    val primary = ResultScreenModel.primaryAction(saveStatus, canCompose = onCompose != null)
    val snackbar = remember { SnackbarHostState() }
    if (source != null) SavedSnackbar(saveStatus, snackbar)
    SubScreen(
        titleRes = R.string.result_title,
        onBack = onBack,
        snackbar = snackbar.takeIf { source != null },
        floatingAction = {
            ResultActions(
                primary = primary,
                saveStatus = saveStatus,
                saving = saving,
                onSave = onSave,
                onCompose = onCompose ?: {},
                onEdit = onEditParameters
            )
        }
    ) {
        ResultHeader(calculation, source)
        if (source != null) {
            ResultSourceBanners(source, calculation)
        } else if (primary == ResultPrimaryAction.Compose) {
            StatusPill(
                StatusPillState.Ready,
                stringResource(R.string.result_saved),
                Modifier.padding(top = FuelDimens.targetGap)
            )
        }
        // BUG-117 : avertissements de santé (`Safety`, puis forte chaleur) avant les chiffres, sur tous les résultats.
        ResultScreenModel.healthWarnings(calculation.warnings).forEach { code ->
            InfoBlock(
                variant = ResultScreenModel.warningVariant(code),
                text = code.text(resources, params),
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
        ResultTotem(calculation, Modifier.padding(top = FuelDimens.blockGap))
        // CA3 : autres avertissements (plafonds, bornes…) sous le totem et au-dessus du conseil, icône et texte.
        ResultScreenModel.otherWarnings(calculation.warnings).forEach { code ->
            InfoBlock(
                variant = ResultScreenModel.warningVariant(code),
                text = code.text(resources, params),
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
        // Ticket 023, CA3 : besoins modifiés, horaires des prises effacés ⇒ à recalculer.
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
        // Conseil : conditions retenues (HYD-1 CA3) et rappel « estimations », lien vers le détail (§3.6).
        val conditions = calculation.hydration.conditions
        val conditionsText = stringResource(
            R.string.result_conditions,
            SessionFormat.number(conditions.temperatureCelsius, 1),
            SessionFormat.number(conditions.relativeHumidityPercent),
            stringResource(conditions.sweatProfile.lowerLabelRes())
        )
        InfoBlock(
            variant = InfoBlockVariant.Info,
            title = stringResource(R.string.result_warnings),
            text = stringResource(
                R.string.result_j_advice,
                conditionsText,
                stringResource(R.string.result_estimate_note)
            ),
            linkLabel = stringResource(R.string.result_j_more),
            onLink = onDetail,
            modifier = Modifier.padding(top = FuelDimens.blockGap, bottom = FuelDimens.blockGap)
        )
    }
}

/**
 * Titre en `headlineSmall` et sous-titre : nom de la séance Intervals.icu puis « Vélo · 2 h 30 » ; séance saisie à la
 * main ou Intervals.icu sans nom : le sport puis la durée seule (pas de sport répété).
 */
@Composable
private fun ResultHeader(calculation: SessionCalculation, source: ResultSource?) {
    val resources = LocalResources.current
    val sport = stringResource(calculation.request.sport.labelRes())
    // BUG-118 : le nom n'est écrit qu'ici ; sans nom (ou saisie manuelle), le sport.
    val title = source?.name?.takeIf { it.isNotBlank() } ?: sport
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier
            .padding(top = FuelDimens.gridUnit)
            .semantics { heading() }
    )
    val duration = SessionFormat.duration(resources, calculation.durationMinutes)
    Text(
        if (title == sport) duration else stringResource(R.string.result_j_subtitle, sport, duration),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/** Besoin d'un nutriment : par heure (dans la forme) et total, déjà mis en forme, avec leurs unités. */
private data class TotemValue(
    val nutrient: Nutrient,
    val perHour: String,
    @StringRes val perHourUnit: Int,
    val total: String,
    @StringRes val totalUnit: Int
)

/**
 * « Totem » (§3.5) : trois segments connectés, glucides (fleur citron, seul aplat citron hors bouton), eau (arche) et
 * sodium (gemme) en tonal. Chaque segment est lu d'un bloc.
 */
@Composable
private fun ResultTotem(calculation: SessionCalculation, modifier: Modifier = Modifier) {
    val carbs = calculation.carbs.values
    val hydration = calculation.hydration.values
    val values = listOf(
        TotemValue(
            Nutrient.CARBS,
            SessionFormat.number(carbs.targetGramsPerHour),
            R.string.result_j_unit_g_per_hour,
            SessionFormat.number(carbs.totalGrams),
            R.string.result_j_unit_g
        ),
        TotemValue(
            Nutrient.WATER,
            SessionFormat.number(hydration.waterMlPerHour),
            R.string.result_j_unit_ml_per_hour,
            SessionFormat.number(hydration.waterTotalMl),
            R.string.result_j_unit_ml
        ),
        TotemValue(
            Nutrient.SODIUM,
            SessionFormat.number(hydration.sodiumMgPerHour),
            R.string.result_j_unit_mg_per_hour,
            SessionFormat.number(hydration.sodiumTotalMg),
            R.string.result_j_unit_mg
        )
    )
    SegmentedGroup(modifier) {
        values.forEachIndexed { index, value ->
            TotemSegment(value, SegmentPosition.of(index, values.size))
        }
    }
}

@Composable
private fun TotemSegment(value: TotemValue, position: SegmentPosition) {
    val variant = if (value.nutrient == Nutrient.CARBS) NutrientBadgeVariant.Hero else NutrientBadgeVariant.Tonal
    val total = NutrientKit.widenThousands(value.total)
    val totalUnit = stringResource(value.totalUnit)
    val inline = NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)
    SegmentedBlock(position = position, hero = true, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        val badge: @Composable () -> Unit = {
            NutrientBadge(
                nutrient = value.nutrient,
                variant = variant,
                size = NutrientBadgeSize.Large,
                value = value.perHour,
                unit = stringResource(value.perHourUnit)
            )
        }
        if (inline) {
            // CA4 : police agrandie, forme de 36 dp et valeurs en lignes (« Glucides — 50 g/h », puis le total).
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                badge()
                Text(
                    stringResource(R.string.result_j_total_inline, total, totalUnit),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockPadding),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                badge()
                Column(Modifier.weight(1f)) {
                    TotalFigure(total, totalUnit)
                    Text(
                        stringResource(R.string.result_j_total_caption),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalFuelPalette.current.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Total en `figureLarge`, unité plus petite (graisse 600, `onSurfaceVariant`, §1.3). Un seul texte « 1 380 mL » ;
 * réduit jusqu'à `figureDay` plutôt que coupé si la place manque (§2 : aucune ellipse sur un nombre).
 */
@Composable
private fun TotalFigure(total: String, unit: String) {
    val full = stringResource(R.string.result_j_total, total, unit)
    val unitStart = full.lastIndexOf(unit).coerceAtLeast(0)
    val unitStyle = SpanStyle(
        fontSize = MaterialTheme.typography.titleMedium.fontSize,
        fontWeight = FontWeight.SemiBold,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
    val text = AnnotatedString.Builder().apply {
        append(full.substring(0, unitStart))
        withStyle(unitStyle) { append(full.substring(unitStart)) }
    }.toAnnotatedString()
    Text(
        text,
        style = FuelTheme.textStyles.figureLarge,
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(
            minFontSize = FuelTheme.textStyles.figureDay.fontSize,
            maxFontSize = FuelTheme.textStyles.figureLarge.fontSize
        )
    )
}

@StringRes
private fun SweatProfile.lowerLabelRes(): Int = when (this) {
    SweatProfile.LIGHT -> R.string.sweat_light_lower
    SweatProfile.MEDIUM -> R.string.sweat_medium_lower
    SweatProfile.HEAVY -> R.string.sweat_heavy_lower
}

/**
 * Carte de messages du formulaire de saisie (erreurs du moteur). Gardée telle quelle pour le formulaire, repris au
 * ticket 075 ; le résultat n'en utilise plus.
 */
@Composable
internal fun MessageCard(
    @StringRes titleRes: Int,
    messages: List<String>,
    modifier: Modifier = Modifier,
    error: Boolean = false
) {
    val colors = if (error) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )
    } else {
        CardDefaults.cardColors()
    }
    Card(
        colors = colors,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            messages.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------
// Détail du calcul et « Après l'effort et hypothèses » (CAL-1 CA4, ticket 065 §3.6) : lecture seule
// ---------------------------------------------------------------------------------------------------------

@Composable
fun DetailContent(calculation: SessionCalculation, onBack: () -> Unit) {
    val resources = LocalResources.current
    val params = calculation.parameters
    SubScreen(titleRes = R.string.detail_title, onBack = onBack) {
        val recovery = calculation.carbs.recovery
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
        if (calculation.assumptions.isNotEmpty()) {
            InfoBlock(
                variant = InfoBlockVariant.Info,
                title = stringResource(R.string.detail_assumptions),
                text = calculation.assumptions.joinToString("\n") { "• " + it.text(resources, params) },
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
        ResultScreenModel.detailSections(calculation.carbs.steps, calculation.hydration.steps).forEach { section ->
            NutrientSectionHeader(section.nutrient)
            StepList(section.steps)
        }
        SectionHeader(R.string.detail_method)
        val methods = if (calculation.request.usesPower) {
            listOf(R.string.method_power, R.string.method_hydration)
        } else {
            listOf(R.string.method_perceived, R.string.method_hydration)
        }
        Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
            (methods + R.string.method_disclaimer).forEach { BodyParagraph(stringResource(it)) }
        }
        Text(
            stringResource(R.string.detail_engine_version, calculation.engineVersion),
            style = MaterialTheme.typography.bodySmall,
            color = LocalFuelPalette.current.onSurfaceVariant,
            modifier = Modifier.padding(top = FuelDimens.blockGap, bottom = FuelDimens.sectionGap)
        )
    }
}

@StringRes
private fun Nutrient.detailTitleRes(): Int = when (this) {
    Nutrient.CARBS -> R.string.detail_carbs
    Nutrient.WATER -> R.string.detail_j_water
    Nutrient.SODIUM -> R.string.detail_j_sodium
}

/** Titre de section marqué par la forme du nutriment (badge de 36 dp, le mot est dans le titre). */
@Composable
private fun NutrientSectionHeader(nutrient: Nutrient) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier.padding(top = FuelDimens.sectionGap, bottom = FuelDimens.targetGap)
    ) {
        NutrientBadge(nutrient = nutrient, size = NutrientBadgeSize.XSmall, showName = false)
        Text(
            stringResource(nutrient.detailTitleRes()),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
    }
}

/**
 * Étapes en liste segmentée « libellé — valeur » (CA5) : valeur en `figureXSmall` (chiffres tabulaires) alignée à
 * droite ; un libellé long passe à la ligne, et la valeur passe sous lui s'il ne lui reste pas la place (kit).
 */
@Composable
private fun StepList(steps: List<CalcStep>) {
    val resources = LocalResources.current
    SegmentedGroup {
        steps.forEachIndexed { index, step ->
            SegmentedItem(
                title = stringResource(step.id.labelRes()),
                position = SegmentPosition.of(index, steps.size),
                // Une ligne = un seul nœud « libellé : valeur ».
                modifier = Modifier.semantics(mergeDescendants = true) {},
                trailing = {
                    Text(
                        SessionFormat.step(resources, step),
                        style = FuelTheme.textStyles.figureXSmall,
                        textAlign = TextAlign.End
                    )
                }
            )
        }
    }
}

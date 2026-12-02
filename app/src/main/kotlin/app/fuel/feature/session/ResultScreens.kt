package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.CalcStep
import app.fuel.engine.SweatProfile
import app.fuel.feature.profile.SectionTitle
import app.fuel.ui.components.SubScreen

// ---------------------------------------------------------------------------------------------------------
// Résultat
// ---------------------------------------------------------------------------------------------------------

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
    val carbs = calculation.carbs.values
    val hydration = calculation.hydration
    val params = calculation.parameters
    // Ticket 013 : séance enregistrée à l'identique ⇒ le bouton mène à « Composer le ravito ».
    val compose = onCompose?.takeIf { saveStatus == SaveStatus.SAVED }
    // Ticket 023 : séance enregistrée ⇒ « Modifier la séance » (formulaire pré-rempli, mise à jour sur la même séance).
    val editLabel = if (saveStatus == SaveStatus.SAVED) R.string.session_edit else R.string.result_edit_parameters
    val snackbar = remember { SnackbarHostState() }
    if (source != null) SavedSnackbar(saveStatus, snackbar)
    SubScreen(
        titleRes = R.string.result_title,
        onBack = onBack,
        snackbar = snackbar.takeIf { source != null },
        bottomBar = {
            if (source != null || compose != null) {
                IntervalsResultActions(saveStatus, saving, onSave, compose, onEditParameters, editLabel)
            } else {
                BottomAction(
                    textRes = when (saveStatus) {
                        SaveStatus.NEW -> R.string.result_save
                        SaveStatus.SAVED -> R.string.result_saved
                        SaveStatus.CHANGED -> R.string.result_update
                    },
                    enabled = saveStatus != SaveStatus.SAVED && !saving,
                    onClick = onSave
                )
            }
        }
    ) {
        if (source != null) {
            ResultSourceBanners(source, calculation)
            // Avertissements de sécurité avant les chiffres (maquette 022).
            if (calculation.warnings.isNotEmpty()) {
                MessageCard(
                    R.string.result_warnings,
                    calculation.warnings.map { it.text(resources, params) },
                    error = true
                )
            }
        } else if (compose != null) {
            Text(
                stringResource(R.string.result_saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        // Ticket 023, CA3 : besoins modifiés, horaires des prises effacés ⇒ à recalculer.
        if (scheduleReset) {
            MessageCard(
                R.string.home_schedule_outdated,
                listOf(stringResource(R.string.session_schedule_to_recalculate)),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        ValueCard(
            titleRes = R.string.result_carbs,
            main = stringResource(R.string.result_per_hour_g, SessionFormat.number(carbs.targetGramsPerHour)),
            detail = stringResource(
                R.string.result_total_g,
                SessionFormat.number(carbs.totalGrams),
                SessionFormat.duration(resources, calculation.durationMinutes)
            )
        )
        ValueCard(
            titleRes = R.string.result_water,
            main = stringResource(R.string.result_per_hour_ml, SessionFormat.number(hydration.values.waterMlPerHour)),
            detail = stringResource(R.string.result_total_ml, SessionFormat.number(hydration.values.waterTotalMl))
        )
        ValueCard(
            titleRes = R.string.result_sodium,
            main = stringResource(R.string.result_per_hour_mg, SessionFormat.number(hydration.values.sodiumMgPerHour)),
            detail = stringResource(R.string.result_total_mg, SessionFormat.number(hydration.values.sodiumTotalMg))
        )
        // HYD-1 CA3 : conditions retenues, en clair.
        val conditions = hydration.conditions
        Text(
            stringResource(
                R.string.result_conditions,
                SessionFormat.number(conditions.temperatureCelsius, 1),
                SessionFormat.number(conditions.relativeHumidityPercent),
                stringResource(conditions.sweatProfile.lowerLabelRes())
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp)
        )
        if (source == null && calculation.warnings.isNotEmpty()) {
            MessageCard(R.string.result_warnings, calculation.warnings.map { it.text(resources, params) }, error = true)
        }
        val recovery = calculation.carbs.recovery
        MessageCard(
            R.string.result_recovery,
            listOf(
                stringResource(
                    R.string.result_recovery_text,
                    SessionFormat.number(recovery.minCarbGrams),
                    SessionFormat.number(recovery.maxCarbGrams),
                    SessionFormat.number(recovery.withinMinutes)
                )
            )
        )
        MessageCard(R.string.result_assumptions, calculation.assumptions.map { it.text(resources, params) })
        Text(
            stringResource(R.string.result_estimate_note),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp)
        )
        OutlinedButton(
            onClick = onDetail,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.result_how))
        }
    }
}

@StringRes
private fun SweatProfile.lowerLabelRes(): Int = when (this) {
    SweatProfile.LIGHT -> R.string.sweat_light_lower
    SweatProfile.MEDIUM -> R.string.sweat_medium_lower
    SweatProfile.HEAVY -> R.string.sweat_heavy_lower
}

@Composable
private fun ValueCard(@StringRes titleRes: Int, main: String, detail: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(main, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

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
// Comment c'est calculé (CAL-1 CA4)
// ---------------------------------------------------------------------------------------------------------

@Composable
fun DetailContent(calculation: SessionCalculation, onBack: () -> Unit) {
    val resources = LocalResources.current
    SubScreen(titleRes = R.string.detail_title, onBack = onBack) {
        SectionTitle(R.string.detail_carbs)
        StepList(calculation.carbs.steps)
        SectionTitle(R.string.detail_hydration)
        StepList(calculation.hydration.steps)
        SectionTitle(R.string.detail_assumptions)
        calculation.assumptions.forEach {
            Text(
                "• " + it.text(resources, calculation.parameters),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 2.dp)
            )
        }
        SectionTitle(R.string.detail_method)
        val methods = if (calculation.request.usesPower) {
            listOf(R.string.method_power, R.string.method_hydration)
        } else {
            listOf(R.string.method_perceived, R.string.method_hydration)
        }
        (methods + R.string.method_disclaimer).forEach {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
        Text(
            stringResource(R.string.detail_engine_version, calculation.engineVersion),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )
    }
}

@Composable
private fun StepList(steps: List<CalcStep>) {
    val resources = LocalResources.current
    steps.forEachIndexed { index, step ->
        if (index > 0) HorizontalDivider()
        // Une ligne = un seul nœud TalkBack « libellé : valeur ».
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(vertical = 6.dp)
                .semantics(mergeDescendants = true) {}
        ) {
            Text(
                stringResource(step.id.labelRes()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                SessionFormat.step(resources, step),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

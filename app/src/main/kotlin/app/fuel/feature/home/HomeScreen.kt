package app.fuel.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.SessionFormat
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Séance prévue affichée sur l'accueil ; [hasPlan] : un plan de ravito y est déjà enregistré (revue 013, M9). */
data class PlannedSession(val session: SessionEntity, val hasPlan: Boolean)

/**
 * Accueil (ticket 013) :
 * - séances prévues à venir (statut `PLANNED`, départ depuis le début de la journée **courante** : le jour est
 *   recalculé à chaque abonnement, revue M9), les plus proches d'abord, avec l'état de leur plan ;
 * - modèles de ravito, point de départ de « Nouvelle séance avec ce modèle » (RAV-2 CA3).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val sessionRepository: SessionRepository,
    templateRepository: PlanTemplateRepository,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {
    // Jour courant calculé à chaque abonnement (revue M9) : l'accueil revenu au premier plan (abonnement relancé
    // par `collectAsStateWithLifecycle` + `WhileSubscribed`) repart du bon jour, même après minuit. Pas de minuterie
    // permanente (elle empêcherait les tests Compose d'atteindre l'inactivité).
    private val startOfDay: Flow<Long> = flow {
        emit(LocalDate.now(clock).atStartOfDay(clock.zone).toInstant().toEpochMilli())
    }

    val planned: StateFlow<List<PlannedSession>> = startOfDay
        .flatMapLatest { fromMs -> sessionRepository.sessions(fromMs = fromMs) }
        .map { list -> list.filter { it.status == SessionStatus.PLANNED }.sortedBy { it.plannedStartAt }.take(MAX) }
        .flatMapLatest { sessions ->
            if (sessions.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(
                    sessions.map { session ->
                        sessionRepository.details(session.id)
                            .map { PlannedSession(session, hasPlan = it?.items?.isNotEmpty() == true) }
                    }
                ) { it.toList() }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val templates: StateFlow<List<PlanTemplateWithItems>> = templateRepository.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private companion object {
        const val MAX = 5
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/**
 * Accueil (architecture §7) : « Nouvelle séance », les séances prévues avec « Composer le ravito », et les modèles
 * (« Nouvelle séance avec ce modèle »). La séance en cours viendra avec le ticket 015.
 */
@Composable
fun HomeScreen(
    onNewSession: () -> Unit,
    planned: List<PlannedSession> = emptyList(),
    onCompose: (Long) -> Unit = {},
    onSchedule: (Long) -> Unit = {},
    templates: List<PlanTemplateWithItems> = emptyList(),
    onNewSessionFromTemplate: (PlanTemplateWithItems) -> Unit = {}
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Text(
            stringResource(R.string.home_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        Text(stringResource(R.string.home_new_session_hint), style = MaterialTheme.typography.bodyLarge)
        Button(
            onClick = onNewSession,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        ) {
            Text(stringResource(R.string.home_new_session))
        }
        if (planned.isNotEmpty()) {
            Text(
                stringResource(R.string.home_planned_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            planned.forEach { item -> PlannedSessionCard(item, onCompose, onSchedule) }
        }
        if (templates.isNotEmpty()) {
            Text(
                stringResource(R.string.home_templates_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            templates.forEach { template -> TemplateCard(template, onNewSessionFromTemplate) }
        }
    }
}

@Composable
private fun PlannedSessionCard(item: PlannedSession, onCompose: (Long) -> Unit, onSchedule: (Long) -> Unit) {
    val resources = LocalResources.current
    val session = item.session
    val summary = stringResource(
        R.string.home_planned_item,
        stringResource(session.sport.labelRes()),
        START_FORMAT.format(Instant.ofEpochMilli(session.plannedStartAt).atZone(ZoneId.systemDefault())),
        SessionFormat.duration(resources, session.durationMin.toDouble())
    )
    val planState = stringResource(if (item.hasPlan) R.string.home_plan_ready else R.string.home_plan_none)
    val action = stringResource(R.string.home_compose_for, summary)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(summary, style = MaterialTheme.typography.bodyLarge)
            Text(
                planState,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { onCompose(session.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = action }
            ) { Text(stringResource(R.string.home_compose)) }
            if (item.hasPlan) {
                // Horaires des prises de la séance enregistrée (ticket 014).
                val scheduleAction = stringResource(R.string.home_schedule_for, summary)
                OutlinedButton(
                    onClick = { onSchedule(session.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = scheduleAction }
                ) { Text(stringResource(R.string.home_schedule)) }
            }
        }
    }
}

@Composable
private fun TemplateCard(template: PlanTemplateWithItems, onNewSession: (PlanTemplateWithItems) -> Unit) {
    val resources = LocalResources.current
    val summary = stringResource(
        R.string.home_template_item,
        template.template.name,
        stringResource(template.template.sport.labelRes()),
        SessionFormat.duration(resources, template.template.durationMin.toDouble())
    )
    val action = stringResource(R.string.home_template_new_session_for, template.template.name)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(summary, style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(
                onClick = { onNewSession(template) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = action }
            ) { Text(stringResource(R.string.home_template_new_session)) }
        }
    }
}

private val START_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.FRANCE)

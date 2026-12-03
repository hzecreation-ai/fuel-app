package app.fuel.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.R
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.needsInput
import app.fuel.network.intervals.StepKind
import app.fuel.network.intervals.WorkoutProfile
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.network.intervals.WorkoutStep
import app.fuel.network.intervals.WorkoutSteps
import app.fuel.repository.UpcomingError
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SubScreen
import app.fuel.ui.iconRes
import app.fuel.ui.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Détail d'une séance Intervals.icu (ticket 082, CA8).
 *
 * @property item la séance et son lien avec l'appli (enregistrée, terminée) ; `null` : pas (encore) trouvée.
 * @property loading recherche en cours (mois de la séance chargé à la demande).
 * @property error BUG-160 : le mois de la séance n'a pas pu être chargé (hors ligne, service, clé refusée) : message
 *   de l'erreur et « Réessayer », jamais « introuvable » (réservé à un mois reçu sans cet événement).
 */
data class IntervalsDetailUi(
    val item: UpcomingItem? = null,
    val loading: Boolean = true,
    val error: UpcomingError? = null
)

/**
 * Détail d'une séance Intervals.icu (ticket 082) : lue dans le cache mémoire des séances (semaine ou mois déjà
 * chargés) ; si elle n'y est pas (séance de l'appli ouverte par « Voir la séance Intervals.icu »), le mois de [date] est
 * chargé. **Rien n'est calculé ni enregistré** à l'ouverture.
 */
class IntervalsDetailViewModel(
    private val eventId: String,
    private val date: LocalDate?,
    private val repository: UpcomingWorkoutsRepository,
    sessionRepository: SessionRepository,
    profileRepository: ProfileRepository? = null
) : ViewModel() {
    private val linked = sessionRepository.sessions().map { list ->
        list.filter { it.origin == SessionOrigin.INTERVALS && it.originExternalId == eventId }.maxByOrNull { it.id }
    }

    val state: StateFlow<IntervalsDetailUi> = combine(
        repository.connected,
        repository.state,
        repository.months,
        linked,
        profileRepository?.profile ?: flowOf(UserProfile())
    ) { connected, week, months, session, profile ->
        val workout = repository.find(eventId)
        if (workout == null) {
            val month = date?.let { months[YearMonth.from(it)] }
            when {
                // Clé refusée : les mois sont vidés, l'erreur est portée par la semaine.
                week.error == UpcomingError.UNAUTHORIZED -> IntervalsDetailUi(loading = false, error = week.error)

                !connected || date == null -> IntervalsDetailUi(loading = false)

                month == null || month.loading -> IntervalsDetailUi(loading = true)

                // BUG-160 : mois jamais reçu (hors ligne, service) : l'erreur, pas « introuvable ».
                month.workouts == null && month.error != null -> IntervalsDetailUi(loading = false, error = month.error)

                else -> IntervalsDetailUi(loading = false)
            }
        } else {
            IntervalsDetailUi(
                UpcomingItem(workout, session?.id, workout.needsInput(profile), session?.status == SessionStatus.DONE),
                loading = false
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), IntervalsDetailUi())

    init {
        if (repository.find(eventId) == null && date != null) {
            viewModelScope.launch { repository.loadMonth(YearMonth.from(date)) }
        }
    }

    /** BUG-160 : « Réessayer » : le mois de la séance est redemandé, même s'il vient de l'être. */
    fun retry() {
        val day = date ?: return
        viewModelScope.launch { repository.loadMonth(YearMonth.from(day), force = true) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)

/** Hauteur du profil en grand (maquette : 56 dp). */
private val LARGE_CHART_HEIGHT = 56.dp

/** Pastille de zone d'une étape. */
private val ZONE_MARK_WIDTH = 4.dp

/** Hauteur d'une rangée d'étape (maquette : 40 dp). */
private val STEP_ROW_MIN = 40.dp

/** Repère 100 % en pointillé : trait et espace. */
private const val DASH_ON = 6f
private const val DASH_OFF = 4f

/** Graduations de l'axe du temps (quarts de la séance). */
private const val AXIS_TICKS = 4

/**
 * Écran « Séance prévue » (ticket 082, CA8, `docs/design/082-accueil-calendrier.md` écran 5) : nom, sport, durée et
 * logo, date (« heure non précisée » selon BUG-115), état, profil d'intensité en grand (repère 100 %, axe en minutes),
 * description telle qu'écrite dans Intervals.icu (masquée si vide), toutes les étapes (répétitions en bloc « × 8 » avec
 * leurs sous-étapes). Action flottante unique selon l'état ([UpcomingItem.target]) : « Calculer les besoins » (ou
 * « Compléter la séance »), « Voir le plan », « Voir la fiche » ; aucune pour une séance passée jamais planifiée.
 * Rien n'est calculé ni enregistré à l'ouverture.
 */
@Composable
fun IntervalsWorkoutDetailScreen(
    ui: IntervalsDetailUi,
    today: LocalDate,
    onBack: () -> Unit,
    onAction: (UpcomingItem) -> Unit,
    onRetry: () -> Unit = {},
    onConnect: () -> Unit = {}
) {
    val item = ui.item
    val actionLabel = item?.let { actionLabel(it, today) }
    SubScreen(
        titleRes = R.string.intervals_detail_title,
        onBack = onBack,
        floatingAction = if (item != null && actionLabel != null) {
            {
                FuelButton(
                    text = actionLabel,
                    onClick = { onAction(item) },
                    size = FuelButtonSize.Large,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            null
        }
    ) {
        when {
            item != null -> DetailContent(item, today)

            // BUG-160 : hors ligne (ou service, clé refusée), message habituel du 022 et « Réessayer ».
            ui.error != null -> UpcomingErrorBanner(
                UpcomingUi(available = true, connected = true, error = ui.error),
                onConnect = onConnect,
                onRetry = onRetry
            )

            ui.loading -> {
                val label = stringResource(R.string.intervals_detail_loading)
                Box(Modifier.clearAndSetSemantics { contentDescription = label }) { LoadingBlock() }
            }

            else -> Text(
                stringResource(R.string.intervals_detail_not_found),
                style = MaterialTheme.typography.bodyLarge,
                color = LocalFuelPalette.current.onSurface,
                modifier = Modifier.padding(vertical = FuelDimens.blockGap)
            )
        }
    }
}

/** Libellé de l'action du bas ; `null` pour une séance d'un jour passé jamais planifiée (plus planifiable). */
@Composable
private fun actionLabel(item: UpcomingItem, today: LocalDate): String? = when (item.target()) {
    is UpcomingTarget.Record -> stringResource(R.string.intervals_detail_see_record)

    is UpcomingTarget.Saved -> stringResource(R.string.home_hero_see_plan)

    is UpcomingTarget.Calculate -> if (item.workout.start?.toLocalDate()?.isBefore(today) == true) {
        null
    } else {
        stringResource(if (item.needsInput) R.string.home_hero_complete else R.string.home_hero_calculate)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(item: UpcomingItem, today: LocalDate) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val workout = item.workout
    val sport = workout.sport?.let { stringResource(it.labelRes()) } ?: workout.typeLabel?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.intervals_sport_unknown)
    val name = workout.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.intervals_unnamed)
    val duration = workout.durationMinutes?.let { SessionFormat.duration(resources, it.toDouble()) }
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier.padding(top = FuelDimens.targetGap, bottom = FuelDimens.screenMargin)
    ) {
        Text(
            name,
            style = MaterialTheme.typography.headlineSmall,
            color = palette.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(workout.sport.iconRes()),
                contentDescription = null,
                tint = palette.onSurfaceVariant,
                modifier = Modifier
                    .padding(end = FuelDimens.gridUnit)
                    .size(FuelDimens.iconInPill)
            )
            Text(
                listOfNotNull(sport, duration).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            IntervalsMark(description = stringResource(R.string.origin_intervals))
        }
        workout.start?.let { start ->
            val day = DATE_FORMAT.format(start).replaceFirstChar { it.titlecase(Locale.FRANCE) }
            val time = if (HomeHeadlineModel.timeUnknown(workout)) {
                stringResource(R.string.intervals_detail_time_unknown)
            } else {
                HomeHeadlineModel.time(start.toLocalTime())
            }
            Text(
                "$day · $time",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        TileBadges(item.badges(today))
        if (workout.segments.isNotEmpty()) LargeProfile(workout.segments)
        workout.description?.let { description ->
            SectionHeader(title = stringResource(R.string.intervals_detail_description))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = palette.onSurface)
        }
        val total = WorkoutSteps.totalSeconds(workout.steps)
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth()
        ) {
            SectionHeader(title = stringResource(R.string.intervals_detail_steps))
            if (total > 0) {
                Text(
                    stringResource(R.string.intervals_detail_total, IntervalsStepFormat.duration(total)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }
        }
        if (workout.steps.isEmpty()) {
            Text(
                stringResource(R.string.intervals_detail_no_steps),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        } else {
            SegmentedGroup {
                workout.steps.forEachIndexed { index, step ->
                    SegmentedBlock(SegmentPosition.of(index, workout.steps.size)) {
                        Box(Modifier.padding(horizontal = FuelDimens.blockPadding, vertical = FuelDimens.targetGap)) {
                            StepContent(step)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepContent(step: WorkoutStep) {
    when (step) {
        is WorkoutStep.Single -> WorkoutStepRow(step)
        is WorkoutStep.Repeat -> WorkoutRepeatBlock(step)
    }
}

/** Étape simple : pastille de zone, nom, puis durée et intensité (sous le nom si la place manque). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutStepRow(step: WorkoutStep.Single) {
    val palette = LocalFuelPalette.current
    val name = step.label ?: stringResource(
        when (step.kind) {
            StepKind.WARMUP -> R.string.intervals_detail_warmup
            StepKind.COOLDOWN -> R.string.intervals_detail_cooldown
            StepKind.WORK -> R.string.intervals_detail_step
        }
    )
    val value = IntervalsStepFormat.value(step)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = STEP_ROW_MIN)
            .semantics(mergeDescendants = true) {}
    ) {
        Spacer(
            Modifier
                .width(ZONE_MARK_WIDTH)
                .height(FuelDimens.icon)
                .background(
                    step.percent?.let { palette.zoneColor(WorkoutProfile.zoneOf(it)) } ?: palette.onSurfaceVariant,
                    FuelShapes.full
                )
        )
        Spacer(Modifier.width(FuelDimens.blockGap))
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                name,
                style = MaterialTheme.typography.titleSmall,
                color = palette.onSurface,
                modifier = Modifier.padding(end = FuelDimens.targetGap)
            )
            Text(value, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        }
    }
}

/** Répétition : badge tonal « × 8 » et ses sous-étapes (imbriquées si besoin). */
@Composable
private fun WorkoutRepeatBlock(step: WorkoutStep.Repeat) {
    val palette = LocalFuelPalette.current
    val description = stringResource(R.string.intervals_detail_repeat_description, step.reps)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(min = FuelDimens.minTouchTarget)
                .heightIn(min = FuelDimens.minTouchTarget)
                .background(palette.primaryContainer, FuelShapes.badge)
                .padding(horizontal = FuelDimens.gridUnit)
                .semantics { contentDescription = description }
        ) {
            Text(
                stringResource(R.string.intervals_detail_repeat, step.reps),
                style = MaterialTheme.typography.titleSmall,
                color = palette.onContainerAccent,
                textAlign = TextAlign.Center,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
        Spacer(Modifier.width(FuelDimens.blockGap))
        Column(Modifier.weight(1f)) { step.steps.forEach { StepContent(it) } }
    }
}

/** Profil d'intensité en grand : barres du 026, repère 100 % en pointillé, axe du temps en minutes. */
@Composable
private fun LargeProfile(segments: List<WorkoutSegment>) {
    val palette = LocalFuelPalette.current
    val totalMinutes = (segments.sumOf { it.durationSec } / 60.0)
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceContainer, FuelShapes.outer)
            .padding(FuelDimens.blockPadding)
    ) {
        Text(
            THRESHOLD_LABEL,
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
        )
        Box {
            WorkoutChart(
                segments,
                Modifier
                    .fillMaxWidth()
                    .height(LARGE_CHART_HEIGHT)
            )
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(LARGE_CHART_HEIGHT)
                    .clearAndSetSemantics {}
            ) {
                val y = size.height * (1f - (THRESHOLD_PERCENT / CHART_MAX_PERCENT).toFloat())
                drawLine(
                    color = palette.onSurfaceVariant,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH_ON, DASH_OFF))
                )
            }
        }
        // Graduations : police plafonnée à 130 % (comme la bande et la grille), jamais coupées.
        val density = LocalDensity.current
        val capped = Density(density.density, minOf(density.fontScale, AXIS_MAX_FONT_SCALE))
        CompositionLocalProvider(LocalDensity provides capped) { AxisRow(totalMinutes) }
    }
}

@Composable
private fun AxisRow(totalMinutes: Double) {
    val palette = LocalFuelPalette.current
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        (0..AXIS_TICKS).forEach { tick ->
            val minutes = (totalMinutes * tick / AXIS_TICKS).roundToInt()
            Text(
                if (tick == AXIS_TICKS) "$minutes min" else minutes.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                softWrap = false,
                textAlign = when (tick) {
                    0 -> TextAlign.Start
                    AXIS_TICKS -> TextAlign.End
                    else -> TextAlign.Center
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private const val THRESHOLD_PERCENT = 100.0
private const val AXIS_MAX_FONT_SCALE = 1.3f
private const val THRESHOLD_LABEL = "100 %"

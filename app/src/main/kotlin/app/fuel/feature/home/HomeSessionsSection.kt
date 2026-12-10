package app.fuel.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.repository.UpcomingError
import app.fuel.ui.components.CalendarDay
import app.fuel.ui.components.CalendarDisc
import app.fuel.ui.components.CalendarLegend
import app.fuel.ui.components.CalendarLegendEntry
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.MonthCalendar
import app.fuel.ui.components.MonthCalendarModel
import app.fuel.ui.components.PeriodNavigator
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.WeekStrip
import app.fuel.ui.iconRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

/** Onglet de « Mes séances » (ticket 082), mémorisé d'un lancement à l'autre ; Liste par défaut. */
enum class HomeTab { LIST, CALENDAR }

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.FRANCE)
private val DAY_ONLY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d", Locale.FRANCE)
private val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)
private const val DAYS_IN_WEEK = 7L

/**
 * Section « Mes séances » de l'accueil (ticket 082, `docs/design/082-accueil-calendrier.md`), sous le bloc héros :
 * deux onglets [tab] (Liste, Calendrier) qui partagent le jour choisi [selected] (aujourd'hui par défaut, un seul à la
 * fois).
 * - Liste : « ‹ 30 nov. – 6 déc. › », bande de la semaine (appui = choisir le jour), rappel du filtre, puis les seules
 *   séances du jour ; jour vide : « Rien de prévu ce jour-là. » et « Planifier » (jour non passé).
 * - Calendrier : « ‹ Décembre 2026 › », grille du mois ([MonthCalendar]), légende, puis les séances du jour choisi sous
 *   la grille ; après un appui sur un jour, la page défile juste assez pour montrer son titre et sa 1re séance.
 * Les lignes sont celles du 064 ; une séance Intervals.icu pas encore planifiée ouvre son détail (pastille cyan, sans bouton : retouche du porteur).
 * États d'Intervals.icu : « Connecter Intervals.icu » sans clé, lignes fantômes au premier chargement, bandeau si un
 * mois affiché n'a pas pu être chargé (le bandeau de la semaine reste sous le titre de l'accueil).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeSessionsSection(
    rows: List<WeekRow>,
    items: List<UpcomingItem>,
    tab: HomeTab,
    onTabChange: (HomeTab) -> Unit,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    today: LocalDate,
    ui: UpcomingUi,
    agendaError: UpcomingError?,
    agendaFetchedAt: Long?,
    actions: HomeActions,
    appActions: AppRowActions,
    showPlanProducts: Boolean = false
) {
    val connected = ui.available && ui.connected
    val firstLoading = connected && !ui.loaded && ui.error == null
    // BUG-137 : profil d'une séance enregistrée depuis Intervals.icu, pris dans son événement (toutes les séances
    // Intervals.icu de la plage : celles déjà enregistrées ne sont pas des lignes, leur séance de l'appli l'est).
    val steps = remember(items) { stepsBySavedSession(items) }
    val dayRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    SectionHeader(title = stringResource(R.string.home_sessions_title))
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
        ChoiceGroup(
            options = listOf(
                ChoiceOption(HomeTab.LIST, stringResource(R.string.home_sessions_tab_list)),
                ChoiceOption(HomeTab.CALENDAR, stringResource(R.string.home_sessions_tab_calendar))
            ),
            selected = tab,
            onSelect = onTabChange,
            modifier = Modifier.fillMaxWidth()
        )
        when (tab) {
            HomeTab.LIST -> {
                PeriodNavigator(
                    title = weekTitle(selected),
                    previousLabel = stringResource(R.string.home_sessions_previous_week),
                    nextLabel = stringResource(R.string.home_sessions_next_week),
                    // Changer de semaine garde le même jour de la semaine (samedi → samedi).
                    onPrevious = { onSelect(selected.minusDays(DAYS_IN_WEEK)) },
                    onNext = { onSelect(selected.plusDays(DAYS_IN_WEEK)) }
                )
                WeekStrip(
                    days = HomeAgendaModel.weekDays(selected, rows),
                    today = today,
                    selected = selected,
                    onDayClick = onSelect
                )
            }

            HomeTab.CALENDAR -> {
                val month = YearMonth.from(selected)
                PeriodNavigator(
                    title = MonthCalendarModel.title(month),
                    previousLabel = stringResource(R.string.home_sessions_previous_month),
                    nextLabel = stringResource(R.string.home_sessions_next_month),
                    // Même numéro de jour, borné au dernier jour du mois.
                    onPrevious = { onSelect(MonthCalendarModel.shiftMonth(selected, -1)) },
                    onNext = { onSelect(MonthCalendarModel.shiftMonth(selected, 1)) }
                )
                MonthCalendar(
                    month = month,
                    days = calendarDays(month, rows, today),
                    today = today,
                    selected = selected,
                    onDayClick = { date ->
                        onSelect(date)
                        scope.launch { dayRequester.bringIntoView() }
                    },
                    // Marges de 12 dp pour la grille : 7 cases de 48 dp sur un écran de 360 dp.
                    bleed = FuelDimens.gridUnit
                )
                CalendarLegend(legend())
            }
        }
        if (agendaError != null && ui.error == null && connected) {
            UpcomingErrorBanner(
                UpcomingUi(
                    available = true,
                    connected = true,
                    loaded = agendaFetchedAt != null,
                    error = agendaError,
                    lastUpdateMillis = agendaFetchedAt
                ),
                onConnect = actions.onConnect,
                onRetry = actions.onRefresh
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.bringIntoViewRequester(dayRequester)
        ) {
            DayFilterHeader(selected, today, onToday = { onSelect(today) })
            DaySessions(
                rows = HomeAgendaModel.rowsOn(selected, rows),
                selected = selected,
                today = today,
                steps = steps,
                actions = actions,
                appActions = appActions,
                loading = firstLoading,
                showPlanProducts = showPlanProducts
            )
        }
        if (ui.available && !ui.connected) ConnectRow(actions.onConnect)
    }
}

/** Rappel du filtre : « Aujourd'hui, mercredi 2 » ou « Samedi 5 décembre », lien « Aujourd'hui » hors d'aujourd'hui. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayFilterHeader(selected: LocalDate, today: LocalDate, onToday: () -> Unit) {
    val palette = LocalFuelPalette.current
    val isToday = selected == today
    val title = if (isToday) {
        stringResource(R.string.home_sessions_day_today, DAY_ONLY.format(selected))
    } else {
        DAY_MONTH.format(selected).replaceFirstChar { it.titlecase(Locale.FRANCE) }
    }
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = if (isToday) palette.accentText else palette.onSurface,
            modifier = Modifier
                .padding(end = FuelDimens.targetGap)
                .semantics { heading() }
        )
        if (!isToday) {
            val description = stringResource(R.string.home_sessions_back_today_description)
            FuelButton(
                text = stringResource(R.string.home_sessions_back_today),
                onClick = onToday,
                variant = FuelButtonVariant.Text,
                size = FuelButtonSize.Medium,
                modifier = Modifier.semantics { contentDescription = description }
            )
        }
    }
}

/** Séances du seul jour choisi, mêmes lignes que la liste du 064 ; jour vide : phrase et « Planifier ». */
@Composable
private fun DaySessions(
    rows: List<WeekRow>,
    selected: LocalDate,
    today: LocalDate,
    steps: Map<Long, List<WorkoutSegment>>,
    actions: HomeActions,
    appActions: AppRowActions,
    loading: Boolean,
    showPlanProducts: Boolean
) {
    if (rows.isEmpty()) {
        if (loading) {
            UpcomingLoading()
        } else {
            EmptyDay(onPlan = { actions.onPlanDay(selected) }.takeIf { !selected.isBefore(today) })
        }
        return
    }
    SegmentedGroup {
        rows.forEachIndexed { index, row ->
            val position = SegmentPosition.of(index, rows.size)
            when (row) {
                is WeekRow.App -> AppRow(
                    row,
                    position,
                    appActions,
                    today,
                    segments = steps[row.planned.session.id].orEmpty(),
                    showPlanProducts = showPlanProducts
                )

                is WeekRow.Done -> DoneRow(row, position, appActions.onOpenRecord)

                is WeekRow.Intervals -> {
                    val item = row.item
                    IntervalsRow(
                        item = item,
                        position = position,
                        today = today,
                        time = row.time,
                        // CA8 : une séance pas encore planifiée ouvre son détail ; une séance enregistrée, comme avant.
                        onClick = {
                            if (item.savedSessionId == null) actions.onOpenDetail(item) else actions.onOpen(item)
                        },
                        agenda = true
                    )
                }
            }
        }
    }
}

/** Carte « Rien de prévu ce jour-là. » et, pour un jour non passé, « Planifier ». */
@Composable
private fun EmptyDay(onPlan: (() -> Unit)?) {
    val palette = LocalFuelPalette.current
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceContainer, FuelShapes.outer)
            .padding(FuelDimens.blockPadding)
    ) {
        Text(
            stringResource(R.string.home_sessions_day_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.onSurface
        )
        if (onPlan != null) {
            Box {
                FuelButton(
                    text = stringResource(R.string.home_sessions_plan),
                    onClick = onPlan,
                    variant = FuelButtonVariant.Tonal,
                    size = FuelButtonSize.Medium,
                    icon = R.drawable.ic_add
                )
            }
        }
    }
}

/** « 30 nov. – 6 déc. » : semaine (lundi → dimanche) du jour choisi. */
@Composable
private fun weekTitle(selected: LocalDate): String {
    val week = HomeWeekModel.weekOf(selected)
    return stringResource(
        R.string.home_sessions_week_range,
        SHORT_DATE.format(week.first()),
        SHORT_DATE.format(week.last())
    )
}

/** Jours du calendrier : disque et icône du sport de la séance retenue, état lu avec la date. */
@Composable
private fun calendarDays(month: YearMonth, rows: List<WeekRow>, today: LocalDate): Map<LocalDate, CalendarDay> {
    val labels = CalendarDisc.entries.associateWith { discLabel(it) }
    return remember(month, rows, today, labels) {
        HomeAgendaModel.calendarDays(month, rows, today).mapValues { (date, day) ->
            CalendarDay(date, day.count, day.disc, day.iconRes(), labels[day.disc])
        }
    }
}

@Composable
private fun discLabel(disc: CalendarDisc): String? = when (disc) {
    CalendarDisc.None -> null
    CalendarDisc.Ready -> stringResource(R.string.calendar_legend_ready)
    CalendarDisc.ToCompose -> stringResource(R.string.calendar_legend_to_compose)
    CalendarDisc.Done -> stringResource(R.string.calendar_legend_done)
    CalendarDisc.ToPlan -> stringResource(R.string.calendar_legend_to_plan)
    CalendarDisc.NotStarted -> stringResource(R.string.calendar_legend_not_started)
}

@Composable
private fun legend(): List<CalendarLegendEntry> = listOf(
    CalendarLegendEntry(CalendarDisc.Ready, stringResource(R.string.calendar_legend_ready)),
    CalendarLegendEntry(CalendarDisc.ToCompose, stringResource(R.string.calendar_legend_to_compose)),
    CalendarLegendEntry(CalendarDisc.Done, stringResource(R.string.calendar_legend_done)),
    CalendarLegendEntry(CalendarDisc.ToPlan, stringResource(R.string.calendar_legend_to_plan)),
    CalendarLegendEntry(CalendarDisc.NotStarted, stringResource(R.string.calendar_legend_not_started)),
    CalendarLegendEntry(null, stringResource(R.string.calendar_legend_more))
)

/** Icône du jour : triathlon pour une séance `MULTISPORT`, jamais celle du vélo (BUG-212). */
private fun AgendaDay.iconRes(): Int = if (triathlon) R.drawable.ic_sport_triathlon else sport.iconRes()

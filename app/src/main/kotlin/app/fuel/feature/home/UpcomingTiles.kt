package app.fuel.feature.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.engine.Sport
import app.fuel.feature.session.SessionFormat
import app.fuel.network.intervals.WorkoutProfile
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.displayName
import app.fuel.ui.iconRes
import app.fuel.ui.labelRes
import app.fuel.ui.sportLabel
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SPOKEN_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("H 'h' mm", Locale.FRANCE)
private val SHORT_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.FRANCE)

/** Intensité pleine hauteur du mini-graphique (% du seuil) ; au-delà, la barre est plafonnée. */
internal const val CHART_MAX_PERCENT = 150.0

/** Hauteur relative d'un segment sans cible et de la barre unie d'une séance sans étapes. */
private const val NEUTRAL_HEIGHT = 0.4f
private const val MIN_HEIGHT = 0.12f

/** Hauteur du profil d'intensité sous une ligne de séance Intervals.icu (ticket 064 : profil du 026 conservé). */
private val CHART_HEIGHT = FuelDimens.icon
private val CHART_RADIUS = 3.dp
private val CHART_GAP = 1.dp

/** Largeur minimale de la colonne du jour d'une ligne (« ven. » au-dessus de « 4 »), pour aligner les lignes. */
private val DAY_COLUMN_MIN = 40.dp

/** Lignes du nom d'une séance (CA6), puis en police agrandie au-delà de 130 %. */
private const val NAME_LINES = 2
private const val LARGE_FONT_NAME_LINES = 4

private const val SEPARATOR = " · "

/** Pastille visible d'une séance Intervals.icu (ticket 026) : l'état reste aussi dit dans la description (CA4). */
internal sealed interface TileBadge {
    data object Saved : TileBadge

    /** Séance liée terminée (ticket 045) : remplace « Enregistrée », dans sa propre couleur. */
    data object Done : TileBadge
    data object NeedsInput : TileBadge

    /** Séance Intervals.icu pas encore enregistrée dans l'appli (064) : cyan « à planifier » (ticket 082). */
    data object NotPlanned : TileBadge

    /** Séance Intervals.icu d'un jour passé, jamais planifiée (ticket 082) : neutre, plus planifiable. */
    data object NotPlannedPast : TileBadge
    data class Race(val letter: String) : TileBadge
}

/**
 * Pastilles d'une séance, dans l'ordre d'affichage : course d'abord (en plus, jamais à la place de l'état), puis
 * l'état : terminée, sinon enregistrée, sinon « À compléter » s'il manque des champs, sinon « Pas encore planifiée »
 * (retour du porteur, 064 : une séance récupérée d'Intervals.icu dit qu'elle n'est pas encore dans l'appli).
 */
internal fun UpcomingItem.badges(today: LocalDate? = null): List<TileBadge> = buildList {
    workout.raceLetter()?.let { add(TileBadge.Race(it)) }
    when {
        savedSessionId != null && done -> add(TileBadge.Done)

        savedSessionId != null -> add(TileBadge.Saved)

        // Ticket 082 : jour passé (calendrier), la séance n'est plus planifiable.
        today != null && workout.start?.toLocalDate()?.isBefore(today) == true -> add(TileBadge.NotPlannedPast)

        needsInput -> add(TileBadge.NeedsInput)

        else -> add(TileBadge.NotPlanned)
    }
}

/**
 * Pastilles d'état d'une séance Intervals.icu (ticket 064 : `StatusPill` du kit, jamais tronquées, elles passent à la
 * ligne) : « Terminée » indigo (045), « Enregistrée » verte, « À compléter », « Pas encore planifiée » et « Course A »
 * neutres. Une pastille par ligne : en rangée, la largeur minimale du groupe faisait passer le chevron sous le texte.
 */
@Composable
internal fun TileBadges(badges: List<TileBadge>) {
    if (badges.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.connectedTargetGap)) {
        badges.forEach { badge ->
            when (badge) {
                TileBadge.Saved -> StatusPill(StatusPillState.Ready, stringResource(R.string.upcoming_badge_saved))

                TileBadge.Done -> StatusPill(StatusPillState.Done, stringResource(R.string.upcoming_badge_done))

                // Ticket 082 (porteur) : cyan « à planifier » partout où une séance n'est pas encore planifiée ; « À
                // compléter » est le même état, plus précis (il manque des champs).
                TileBadge.NeedsInput ->
                    StatusPill(StatusPillState.ToPlan, stringResource(R.string.upcoming_badge_needs_input))

                TileBadge.NotPlanned ->
                    StatusPill(StatusPillState.ToPlan, stringResource(R.string.upcoming_badge_not_planned))

                TileBadge.NotPlannedPast ->
                    StatusPill(StatusPillState.Neutral, stringResource(R.string.home_sessions_not_planned_past))

                is TileBadge.Race ->
                    StatusPill(StatusPillState.Neutral, stringResource(R.string.upcoming_badge_race, badge.letter))
            }
        }
    }
}

/**
 * Lecture d'une séance Intervals.icu d'un seul tenant (026, CA4) : sport, durée, nom, profil, jour et heure, course,
 * puis ce que fait l'appui. Aucun chiffre de besoin (022, CA2) ; l'origine est dite par la ligne visible.
 */
@Composable
internal fun spokenWorkout(item: UpcomingItem, today: LocalDate, opensDetail: Boolean = false): String {
    val resources = LocalResources.current
    val workout = item.workout
    val sport = workout.sport?.let { stringResource(it.labelRes()) } ?: workout.typeLabel
        ?: stringResource(R.string.intervals_sport_unknown)
    val duration = workout.durationMinutes?.let { SessionFormat.duration(resources, it.toDouble()) }
    val name = workout.name ?: stringResource(R.string.intervals_unnamed)
    val day = DayHeader.of(workout.start?.toLocalDate(), today).text()
    return buildList {
        add(
            listOf(
                sport,
                duration ?: stringResource(R.string.intervals_no_duration),
                name,
                profileDescription(workout.segments)
            ).joinToString(", ") + "."
        )
        // Heure par défaut d'un événement sans heure signalée (R3 de BUG-033).
        val defaulted = if (workout.startTimeDefaulted) " " + stringResource(R.string.intervals_default_time) else ""
        // BUG-127 : minuit pile (heure inconnue, sans heure affichée) : le jour seul, jamais « 0 h 00 ».
        val midnight = HomeHeadlineModel.timeUnknown(workout) && !workout.startTimeDefaulted
        add(workout.start?.takeUnless { midnight }?.let { "$day ${SPOKEN_TIME.format(it)}$defaulted." } ?: "$day.")
        // Retour du porteur : le mot « Intervals.icu » n'est plus écrit dans la ligne (logo décoratif) ; il reste lu.
        add(stringResource(R.string.origin_intervals) + ".")
        workout.raceLetter()?.let { add(stringResource(R.string.upcoming_card_race, it)) }
        // Retour du porteur : l'état « Pas encore planifiée » est lu comme il est affiché ; ticket 082 : « Non
        // planifiée » pour un jour passé de « Mes séances ».
        if (item.savedSessionId == null && !item.needsInput) {
            val past = opensDetail && workout.start?.toLocalDate()?.isBefore(today) == true
            val state = if (past) R.string.home_sessions_not_planned_past else R.string.upcoming_badge_not_planned
            add(stringResource(state) + ".")
        }
        add(
            stringResource(
                when {
                    // Ticket 082 : sur l'accueil, l'appui ouvre le détail, d'où se lance le calcul.
                    item.savedSessionId == null && opensDetail -> R.string.home_sessions_open_detail

                    item.savedSessionId != null && item.done -> R.string.upcoming_card_done

                    item.savedSessionId != null -> R.string.upcoming_card_saved

                    item.needsInput -> R.string.upcoming_card_needs_input

                    else -> R.string.upcoming_card_calculate
                }
            )
        )
    }.joinToString(" ")
}

/**
 * Ligne d'une séance Intervals.icu (ticket 064, §2 `SegmentedItem`) : jour ([showDay]), nom (2 lignes au plus, puis
 * « … » sur le nom seulement), sport (icône + mot), heure ([time], absente si inconnue), durée et « Intervals.icu » en
 * toutes lettres, pastilles d'état, profil d'intensité (026). Une seule cible ≥ 56 dp, lue d'un seul tenant ; même
 * destination que l'ancienne vignette ([onClick] : calcul direct, séance enregistrée, ou fiche si terminée).
 */
@Composable
internal fun IntervalsRow(
    item: UpcomingItem,
    position: SegmentPosition,
    today: LocalDate,
    time: LocalTime?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDay: Boolean = true,
    agenda: Boolean = false
) {
    val workout = item.workout
    val sport = workout.sport?.let { stringResource(it.labelRes()) } ?: workout.typeLabel?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.intervals_sport_unknown)
    val name = workout.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.intervals_unnamed)
    val duration = workout.durationMinutes?.takeIf { it > 0 }?.let { durationText(it) }
    val spoken = spokenWorkout(item, today, opensDetail = agenda)
    SegmentedItem(
        position = position,
        modifier = modifier.clearAndSetSemantics {
            contentDescription = spoken
            role = Role.Button
            onClick { onClick().let { true } }
        },
        leading = dayLeading(workout.start?.toLocalDate(), showDay),
        trailing = { ChevronIcon() },
        onClick = onClick
    ) {
        RowTexts(
            name = name,
            sport = workout.sport,
            day = workout.start?.toLocalDate(),
            showDay = showDay,
            details = listOfNotNull(sport, time?.let(HomeHeadlineModel::time), duration),
            fromIntervals = true
        )
        val badges = item.badges(today.takeIf { agenda })
        if (badges.isNotEmpty()) {
            Column(Modifier.padding(top = FuelDimens.targetGap)) { TileBadges(badges) }
        }
        if (workout.segments.isNotEmpty()) {
            WorkoutChart(
                workout.segments,
                Modifier
                    .padding(top = FuelDimens.targetGap)
                    .fillMaxWidth()
                    .height(CHART_HEIGHT)
            )
        }
    }
}

/**
 * Actions d'une ligne de séance de l'appli (ticket 064) : l'appui ouvre son plan ([onCompose] : « Composer le
 * ravito », comme une séance Intervals.icu enregistrée) ; « Démarrer » d'une séance prête ([onStart], ticket 040) ;
 * menu « ⋮ » : « Caler les horaires », « Modifier la séance », « Supprimer » (confirmation, 023).
 */
internal data class AppRowActions(
    val onCompose: (Long) -> Unit = {},
    val onSchedule: (Long) -> Unit = {},
    val onEdit: (Long) -> Unit = {},
    /** Ticket 084-g : « Voir les conseils » d'une séance sans prise pendant. */
    val onAdvice: (Long) -> Unit = {},
    val onDelete: (Long) -> Unit = {},
    val onStart: ((Long) -> Unit)? = null,
    /** Ticket 082 : « Voir la séance Intervals.icu » du menu « ⋮ » (id de l'événement, jour de la séance). */
    val onShowIntervals: ((eventId: String, date: LocalDate) -> Unit)? = null,
    /** Ticket 082 : appui sur une séance terminée ou interrompue : sa fiche. */
    val onOpenRecord: (Long) -> Unit = {}
)

/**
 * Ligne d'une séance prévue de l'appli (ticket 064, remplace la carte des tickets 031 et 047) : jour, nom (2 lignes au
 * plus), sport, heure, durée, origine, pastille de l'étape à faire (« À composer » ambre, « Horaires à caler »,
 * « Horaires à recalculer »), « Démarrer » si elle est prête (040), menu « ⋮ », puis le profil d'intensité de son
 * événement Intervals.icu ([segments], BUG-137 : comme une ligne Intervals.icu ; rien sans étapes). Ticket 081 : si
 * [showPlanProducts], les produits de son plan de ravito ([PlanProductsRow]) sous la pastille d'étape.
 */
@Composable
internal fun AppRow(
    row: WeekRow.App,
    position: SegmentPosition,
    actions: AppRowActions,
    today: LocalDate,
    segments: List<WorkoutSegment> = emptyList(),
    showPlanProducts: Boolean = false
) {
    val palette = LocalFuelPalette.current
    val item = row.planned
    val session = item.session
    val id = session.id
    val summary = plannedSummary(session)
    val sport = session.sportLabel()
    val fromIntervals = session.origin == SessionOrigin.INTERVALS
    val name = session.displayName()
    val origin = stringResource(if (fromIntervals) R.string.origin_intervals else R.string.origin_manual)
    // Ticket 082 : séance prévue d'un jour passé (liste filtrée, calendrier), jamais démarrée. BUG-208 : un sport sans
    // rappel pendant l'effort (natation) n'avait rien à démarrer, elle est « Terminée » comme dans l'historique.
    val pill = when {
        !row.date.isBefore(today) -> stepPill(item)
        session.sport.remindersDuringEffort -> StatusPillState.NotStarted to R.string.history_kind_not_started
        else -> StatusPillState.Done to R.string.upcoming_badge_done
    }
    val pillText = pill?.let { stringResource(it.second) }
    // CA8 du 022 : l'origine est lue avec le résumé ; puis l'étape à faire. Le nom d'abord s'il y en a un.
    val described = if (pillText != null) {
        stringResource(R.string.home_week_app_row, summary, origin, pillText)
    } else {
        stringResource(R.string.home_week_app_row_ready, summary, origin)
    }
    val spoken = session.originName?.takeIf { it.isNotBlank() }?.let { "$it. $described" } ?: described
    val onStart = actions.onStart?.takeIf { PlannedSessionStart.canStart(item, today) }
    SegmentedItem(
        position = position,
        modifier = Modifier.semantics { contentDescription = spoken },
        leading = dayLeading(row.date, showDay = true),
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onStart != null) {
                    // Ticket 040 : « lecture » d'une séance prête, cible 48 dp, libellé lu avec la séance. BUG-139
                    // (porteur) : le triangle seul, sans disque plein ; citron en sombre, olive en clair (le citron
                    // sur blanc n'atteint pas 3:1) : `accentText`.
                    IconButton(
                        onClick = { onStart(id) },
                        modifier = Modifier.size(FuelDimens.minTouchTarget)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_play),
                            contentDescription = stringResource(R.string.home_start_for, summary),
                            tint = palette.accentText,
                            modifier = Modifier.size(FuelDimens.icon)
                        )
                    }
                }
                HeroMenu(
                    summary,
                    onEdit = { actions.onEdit(id) },
                    onDelete = { actions.onDelete(id) },
                    onSchedule = if (PlannedSessionSteps.scheduleEnabled(item)) {
                        { actions.onSchedule(id) }
                    } else {
                        null
                    },
                    onShowIntervals = intervalsLink(session, row.date, actions.onShowIntervals)
                )
            }
        },
        // Ticket 084-g : séance sans prise pendant, ses conseils ; sinon son plan.
        // Ticket 085-d1 : un triathlon s'ouvre sur son résultat.
        onClick = { if (item.nothingDuring || item.consultOnly) actions.onAdvice(id) else actions.onCompose(id) }
    ) {
        RowTexts(
            name = name,
            sport = session.sport,
            icon = session.iconRes(),
            day = row.date,
            showDay = true,
            details = listOfNotNull(
                sport,
                HomeHeadlineModel.time(row.time),
                durationText(session.durationMin)
            ),
            fromIntervals = fromIntervals
        )
        if (pill != null && pillText != null) {
            StatusPill(pill.first, pillText, Modifier.padding(top = FuelDimens.targetGap))
        }
        // Ticket 081 : produits du plan sous le nom et la pastille d'étape, si le réglage est activé (CA3 à CA5).
        if (showPlanProducts && item.plan.isNotEmpty()) {
            PlanProductsRow(item.plan, Modifier.padding(top = FuelDimens.targetGap))
        }
        if (segments.isNotEmpty()) {
            WorkoutChart(
                segments,
                Modifier
                    .padding(top = FuelDimens.targetGap)
                    .fillMaxWidth()
                    .height(CHART_HEIGHT)
            )
        }
    }
}

/**
 * Ticket 082 : « Voir la séance Intervals.icu » d'une séance de l'appli venue d'Intervals.icu (elle garde l'id de son
 * événement, `originExternalId`) ; `null` pour une séance créée à la main ou sans action fournie.
 */
internal fun intervalsLink(
    session: SessionEntity,
    date: LocalDate,
    onShow: ((eventId: String, date: LocalDate) -> Unit)?
): (() -> Unit)? {
    val eventId = session.originExternalId?.takeIf { session.origin == SessionOrigin.INTERVALS && it.isNotBlank() }
    return if (eventId != null && onShow != null) {
        { onShow(eventId, date) }
    } else {
        null
    }
}

/**
 * Ligne d'une séance de l'appli terminée ou interrompue (ticket 082 : jours passés de la liste filtrée et du
 * calendrier) : jour, nom, sport, heure, durée, logo si elle vient d'Intervals.icu, pastille « Terminée » (indigo) ou
 * « Interrompue » ; l'appui ouvre sa fiche, comme depuis l'historique. Lue d'un seul tenant.
 */
@Composable
internal fun DoneRow(row: WeekRow.Done, position: SegmentPosition, onOpen: (Long) -> Unit) {
    val session = row.session
    val sport = session.sportLabel()
    val name = session.originName?.takeIf { it.isNotBlank() } ?: session.displayName()
    val state = stringResource(
        if (session.status == SessionStatus.ABANDONED) R.string.history_kind_abandoned else R.string.upcoming_badge_done
    )
    val spoken = stringResource(R.string.home_sessions_done_row, plannedSummary(session), state).let {
        if (session.originName.isNullOrBlank()) it else "$name. $it"
    }
    SegmentedItem(
        position = position,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = spoken
            role = Role.Button
            onClick { onOpen(session.id).let { true } }
        },
        leading = dayLeading(row.date, showDay = true),
        trailing = { ChevronIcon() },
        onClick = { onOpen(session.id) }
    ) {
        RowTexts(
            name = name,
            sport = session.sport,
            icon = session.iconRes(),
            day = row.date,
            showDay = true,
            details = listOfNotNull(sport, HomeHeadlineModel.time(row.time), durationText(session.durationMin)),
            fromIntervals = session.origin == SessionOrigin.INTERVALS
        )
        StatusPill(StatusPillState.Done, state, Modifier.padding(top = FuelDimens.targetGap))
    }
}

/**
 * BUG-137 : étapes d'intensité de l'événement Intervals.icu d'où vient chaque séance enregistrée (id de la séance →
 * étapes), prises dans la liste des séances à venir déjà chargée (aucune requête de plus). Une séance dont l'événement
 * n'a pas d'étapes n'y figure pas : sa ligne n'affiche aucun profil.
 */
internal fun stepsBySavedSession(items: List<UpcomingItem>): Map<Long, List<WorkoutSegment>> = buildMap {
    items.forEach { item ->
        val id = item.savedSessionId
        if (id != null && item.workout.segments.isNotEmpty() && id !in this) put(id, item.workout.segments)
    }
}

/** Pastille de l'étape à faire (logique du 047) ; `null` si la séance est prête. */
private fun stepPill(item: PlannedSession): Pair<StatusPillState, Int>? = when (item.heroStep()) {
    HeroStep.COMPOSE -> StatusPillState.ToCompose to R.string.home_week_to_compose

    HeroStep.SCHEDULE -> if (item.scheduleOutdated) {
        StatusPillState.Below to R.string.home_hero_schedule_outdated
    } else {
        StatusPillState.Neutral to R.string.home_hero_schedule_todo
    }

    HeroStep.READY, HeroStep.FOLLOW -> null

    // Ticket 084-g (CA9) : « Rien pendant », pas de triangle de démarrage.
    HeroStep.NOTHING_DURING -> StatusPillState.Neutral to R.string.home_week_nothing_during

    // Ticket 085-d1 : triathlon, aucune étape de préparation avant les 085-d2 et 085-d3.
    HeroStep.CONSULT -> null
}

/**
 * Nom puis « icône Vélo · 09:30 · 2 h 30 » et, pour une séance venue d'Intervals.icu, son logo (le mot n'est plus écrit :
 * retour du porteur ; l'origine reste lue par la description de la ligne). Nom sur 2 lignes au plus, puis « … » sur
 * le nom seulement (CA6) ; au-delà de 130 % de police, le jour passe au-dessus du nom (la colonne du jour prendrait la place du texte)
 * et le nom a jusqu'à [LARGE_FONT_NAME_LINES] lignes.
 */
@Composable
private fun RowTexts(
    name: String,
    sport: Sport?,
    day: LocalDate?,
    @DrawableRes icon: Int? = null,
    showDay: Boolean,
    details: List<String>,
    fromIntervals: Boolean
) {
    val palette = LocalFuelPalette.current
    val large = largeFont()
    if (large && showDay) {
        Text(
            day?.let {
                "${SHORT_DAY.format(it)}$NO_BREAK${it.dayOfMonth}"
            } ?: stringResource(R.string.home_week_no_day),
            style = MaterialTheme.typography.labelLarge,
            color = palette.onSurfaceVariant
        )
    }
    Text(
        name,
        style = MaterialTheme.typography.titleSmall,
        maxLines = if (large) LARGE_FONT_NAME_LINES else NAME_LINES,
        overflow = TextOverflow.Ellipsis
    )
    // Icône alignée sur la première ligne quand le détail passe à la ligne (police agrandie).
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            painterResource(icon ?: sport.iconRes()),
            // Décoratif : le sport est écrit juste à côté.
            contentDescription = null,
            tint = palette.onSurfaceVariant,
            modifier = Modifier
                .padding(top = FuelShapes.gapConnected, end = FuelDimens.gridUnit)
                .size(FuelDimens.iconInPill)
        )
        Text(
            details.joinToString(SEPARATOR),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false)
        )
        // Logo Intervals.icu à côté du mot (CA8 du 022), décoratif ; rien pour une séance créée à la main.
        if (fromIntervals) IntervalsMark()
    }
}

/** Police du téléphone au-delà de 130 % (même seuil que les badges de nutriment). */
@Composable
private fun largeFont(): Boolean = NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)

/** Colonne du jour en début de ligne, sauf sans jour ([showDay]) ou en grande police (jour au-dessus du nom). */
@Composable
private fun dayLeading(date: LocalDate?, showDay: Boolean): (@Composable () -> Unit)? = if (showDay && !largeFont()) {
    { DayColumn(date) }
} else {
    null
}

/** Jour d'une ligne : « ven. » au-dessus de « 4 » (maquette) ; « – » pour une séance sans date. */
@Composable
private fun DayColumn(date: LocalDate?) {
    val palette = LocalFuelPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(min = DAY_COLUMN_MIN)
    ) {
        if (date == null) {
            Text(stringResource(R.string.home_week_no_day), style = FuelTheme.textStyles.figureDay)
        } else {
            Text(
                SHORT_DAY.format(date),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Text(date.dayOfMonth.toString(), style = FuelTheme.textStyles.figureDay)
        }
    }
}

/**
 * Mini-graphique des étapes : barres à coins arrondis, largeur proportionnelle à la durée, hauteur à l'intensité,
 * couleur par groupe de zones (palette de l'appli) ; rampes en trapèze ; sans étapes : une barre unie neutre (CA2).
 */
@Composable
internal fun WorkoutChart(segments: List<WorkoutSegment>, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    val description = profileDescription(segments)
    Canvas(modifier.semantics { contentDescription = description }) {
        val total = segments.sumOf { it.durationSec }
        val radius = CornerRadius(CHART_RADIUS.toPx())
        if (segments.isEmpty() || total <= 0.0) {
            val h = size.height * NEUTRAL_HEIGHT
            drawRoundRect(palette.neutralBar(), Offset(0f, size.height - h), Size(size.width, h), radius)
            return@Canvas
        }
        val gap = if (segments.size > 1) CHART_GAP.toPx() else 0f
        var x = 0f
        segments.forEach { segment ->
            val w = (segment.durationSec / total * size.width).toFloat()
            val drawn = (w - gap).coerceAtLeast(1f)
            val color =
                segment.meanPercent?.let { palette.zoneColor(WorkoutProfile.zoneOf(it)) } ?: palette.neutralBar()
            val hStart = heightOf(segment.startPercent) * size.height
            val hEnd = heightOf(segment.endPercent) * size.height
            if (segment.isRamp) {
                val path = Path().apply {
                    moveTo(x, size.height)
                    lineTo(x, size.height - hStart)
                    lineTo(x + drawn, size.height - hEnd)
                    lineTo(x + drawn, size.height)
                    close()
                }
                drawPath(path, color)
            } else {
                drawRoundRect(color, Offset(x, size.height - hStart), Size(drawn, hStart), radius)
            }
            x += w
        }
    }
}

private fun heightOf(percent: Double?): Float =
    percent?.let { (it / CHART_MAX_PERCENT).toFloat().coerceIn(MIN_HEIGHT, 1f) } ?: NEUTRAL_HEIGHT

/**
 * Zones 1-2 : vert clair ; 3 : vert sapin ; 4 : ocre ; 5 et plus : rouge (la hauteur double la couleur).
 * Ticket 020 (ENF-10) : le vert clair des zones 1-2 passe de 45 % à 70 % d'opacité ; à 45 %, la barre n'avait que
 * 2,1:1 de contraste sur le fond clair (3:1 demandé pour un élément graphique, `ThemeContrastTest`).
 */
internal fun FuelPalette.zoneColor(zone: Int): Color = when {
    zone <= 2 -> primary.copy(alpha = LIGHT_ZONE_ALPHA)
    zone == 3 -> primary
    zone == 4 -> below
    else -> error
}

// BUG-091 : à 35 % la barre neutre n'avait que 1,8:1 (clair) ; 75 % la porte au-dessus de 3:1 (`ThemeContrastTest`).
private fun FuelPalette.neutralBar(): Color = onSurfaceVariant.copy(alpha = NEUTRAL_BAR_ALPHA)

internal const val NEUTRAL_BAR_ALPHA = 0.75f

private const val LIGHT_ZONE_ALPHA = 0.7f

/** Description textuelle du graphique (CA4) : « profil zone 2, jusqu'à zone 5 », « profil non détaillé »… */
@Composable
internal fun profileDescription(segments: List<WorkoutSegment>): String {
    val dominant = WorkoutProfile.dominantZone(segments)
    val peak = WorkoutProfile.peakZone(segments)
    return when {
        segments.isEmpty() -> stringResource(R.string.upcoming_profile_none)
        dominant == null || peak == null -> stringResource(R.string.upcoming_profile_no_target)
        peak > dominant -> stringResource(R.string.upcoming_profile_mixed, dominant, peak)
        else -> stringResource(R.string.upcoming_profile_steady, dominant)
    }
}

@Composable
internal fun DayHeader.text(): String = when (this) {
    DayHeader.Today -> stringResource(R.string.upcoming_today)
    DayHeader.Tomorrow -> stringResource(R.string.upcoming_tomorrow)
    DayHeader.Unknown -> stringResource(R.string.upcoming_no_date)
    is DayHeader.Date -> text
}

/**
 * Séances groupées par jour (aujourd'hui → J+6, jour sans séance indiqué, puis séances sans date), en liste
 * segmentée, dans l'ordre reçu : semaine de l'accueil (026, 064) et liste « Choisir une séance Intervals.icu » (036,
 * CA1). À placer dans une colonne.
 */
@Composable
internal fun UpcomingDays(
    items: List<UpcomingItem>,
    today: LocalDate,
    onOpen: (UpcomingItem) -> Unit,
    knownTimeFirst: Boolean = false
) {
    // BUG-127 : « Tout voir » (064) et la liste de Nouvelle séance (076) passent [knownTimeFirst] : chaque jour rangé
    // comme l'accueil, heures connues d'abord (par heure) puis heures inconnues. Sans lui : ordre reçu.
    val ordered = if (knownTimeFirst) items.sortedWith(UpcomingOrder.KNOWN_TIME_FIRST) else items
    val byDay = ordered.groupBy { it.workout.start?.toLocalDate() }
    val days = (0 until DAYS_AHEAD).map { today.plusDays(it.toLong()) }
    val undated = byDay[null].orEmpty()
    days.forEach { date -> WeekDay(DayHeader.of(date, today), byDay[date].orEmpty(), today, onOpen) }
    if (undated.isNotEmpty()) WeekDay(DayHeader.Unknown, undated, today, onOpen)
}

@Composable
private fun WeekDay(header: DayHeader, items: List<UpcomingItem>, today: LocalDate, onOpen: (UpcomingItem) -> Unit) {
    val palette = LocalFuelPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        Text(
            header.text(),
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
            modifier = Modifier
                .padding(top = FuelDimens.targetGap)
                .semantics { heading() }
        )
        if (items.isEmpty()) {
            Text(
                stringResource(R.string.upcoming_week_rest),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        } else {
            SegmentedGroup {
                items.forEachIndexed { index, item ->
                    IntervalsRow(
                        item = item,
                        position = SegmentPosition.of(index, items.size),
                        today = today,
                        time = item.workout.start
                            ?.takeUnless { HomeHeadlineModel.timeUnknown(item.workout) }
                            ?.toLocalTime(),
                        onClick = { onOpen(item) },
                        showDay = false
                    )
                }
            }
        }
    }
}

private const val DAYS_AHEAD = 7

/** Ordre des séances Intervals.icu d'un jour (BUG-127), même règle que [HomeWeekModel] et le bloc héros (BUG-115). */
internal object UpcomingOrder {
    val KNOWN_TIME_FIRST: Comparator<UpcomingItem> = compareBy(
        { it.workout.start?.toLocalDate() == null },
        { it.workout.start?.toLocalDate() },
        { HomeHeadlineModel.timeUnknown(it.workout) },
        { it.workout.start }
    )
}

package app.fuel.feature.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.domain.SessionCapabilities
import app.fuel.engine.Sport
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.session.BeforeAdvice
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.ActionPairPlacement
import app.fuel.ui.components.ActionPairPrimary
import app.fuel.ui.components.EmptyState
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.NutrientBadge
import app.fuel.ui.components.NutrientBadgeSize
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentTone
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.displayName
import app.fuel.ui.iconRes
import app.fuel.ui.labelRes
import app.fuel.ui.sportLabel
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Actions du bloc héros (ticket 063) ; vides par défaut (tests des autres sections).
 *
 * @property onStart « Démarrer » d'une séance prête (ticket 040) : `null` si la séance n'est pas démarrable.
 * @property onDelete « Supprimer » du menu « ⋮ » : demande la confirmation (ticket 023, CA7).
 * @property onOpenUpcoming séance Intervals.icu non enregistrée : même ouverture que sa vignette (calcul direct, 022).
 */
internal data class HeroActions(
    val onCompose: (Long) -> Unit = {},
    val onSchedule: (Long) -> Unit = {},
    val onEdit: (Long) -> Unit = {},
    /** Ticket 084-g : « Voir les conseils » d'une séance sans prise pendant. */
    val onAdvice: (Long) -> Unit = {},
    val onDelete: (Long) -> Unit = {},
    val onStart: ((Long) -> Unit)? = null,
    val onOpenLive: (Long) -> Unit = {},
    val onOpenUpcoming: (UpcomingItem) -> Unit = {},
    val onNewSession: (() -> Unit)? = null,
    /** Ticket 082 : « Voir la séance Intervals.icu » du menu « ⋮ ». */
    val onShowIntervals: ((eventId: String, date: LocalDate) -> Unit)? = null
)

/** Étape de préparation d'une séance prévue, qui choisit la paire d'actions (logique du ticket 047 inchangée). */
internal enum class HeroStep { COMPOSE, SCHEDULE, READY, NOTHING_DURING, CONSULT, FOLLOW }

/** Étape suivante d'une séance prévue : ravito, puis horaires, puis prête. Pur, testé en JVM. */
internal fun PlannedSession.heroStep(): HeroStep = when {
    // Ticket 085-e (décision du porteur du 11/12/2026) : triathlon sans glucides, « Démarrer » + « Voir les conseils ».
    SessionCapabilities.startsWithoutSchedule(session) -> HeroStep.FOLLOW

    // Ticket 084-g (CA1, CA9) : séance sans prise pendant, ni ravito ni horaires : « Voir les conseils ».
    nothingDuring -> HeroStep.NOTHING_DURING

    // Ticket 085-d1 : un triathlon se consulte (« Voir les conseils ») et se modifie ; 085-d2 : son ravito d'abord.
    consultOnly -> HeroStep.CONSULT

    PlannedSessionSteps.plan(this) == StepState.PENDING -> HeroStep.COMPOSE

    PlannedSessionSteps.schedule(this) == StepState.PENDING -> HeroStep.SCHEDULE

    // Ticket 085-d3 / 085-e : une séance qui ne se démarre pas (`SessionCapabilities.canStart` faux : triathlon illisible)
    // garde ses horaires comme action principale, jamais un « Démarrer » inactif.
    !SessionCapabilities.canStart(session) -> HeroStep.SCHEDULE

    else -> HeroStep.READY
}

/**
 * Bloc héros de l'accueil (ticket 063, §2 `HeroBlock`, §3.2) : la séance mise en avant par [HomeHeadlineModel].
 * - Séance prévue de l'appli : nom, sport et compte à rebours, trois besoins par heure dans la forme de leur
 *   nutriment, pastilles des étapes, menu « ⋮ » (modifier, supprimer), paire d'actions de la prochaine étape ; si
 *   [showPlanProducts] (réglage du ticket 081), les produits du plan sous les pastilles d'étape.
 * - Séance Intervals.icu non enregistrée : nom, sport et compte à rebours, action principale = ouverture de la
 *   vignette (calcul direct). Aucun résultat de calcul affiché (ticket 022, CA2).
 * - Séance en cours : bandeau ambre « Séance en cours · 1:12 » + « Reprendre » (remplace la carte du ticket 015).
 * - Aucune séance : état vide « Rien de prévu. On planifie ? » ; chargement : blocs fantômes.
 */
@Composable
internal fun HeroBlock(
    state: HomeHeadlineState,
    actions: HeroActions,
    modifier: Modifier = Modifier,
    showPlanProducts: Boolean = false
) {
    when (val subject = state.subject) {
        is HeroSubject.Live -> LiveBanner(subject.session, state.headline, actions, modifier)

        is HeroSubject.App -> AppHero(subject.planned, state.timing, actions, modifier, showPlanProducts)

        is HeroSubject.Intervals -> IntervalsHero(subject.item, state.timing, actions, modifier)

        null -> if (state.headline == Headline.Loading) {
            LoadingBlock(modifier, rows = LOADING_ROWS)
        } else {
            EmptyState(
                message = stringResource(R.string.home_hero_empty),
                icon = R.drawable.ic_add,
                actionLabel = actions.onNewSession?.let { stringResource(R.string.home_hero_new_session) },
                onAction = actions.onNewSession,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun AppHero(
    item: PlannedSession,
    timing: HeroTiming?,
    actions: HeroActions,
    modifier: Modifier,
    showPlanProducts: Boolean
) {
    val session = item.session
    val id = session.id
    val summary = plannedSummary(session)
    val name = session.displayName()
    val subtitle = subtitle(session.sportLabel(), timing)
    SegmentedGroup(modifier.fillMaxWidth()) {
        SegmentedBlock(SegmentPosition.First, hero = true) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.padding(FuelDimens.blockPadding)
            ) {
                HeroHeader(
                    session.sport,
                    name,
                    subtitle,
                    fromIntervals = session.origin == SessionOrigin.INTERVALS,
                    icon = session.iconRes()
                ) {
                    // Ticket 064 : « Caler les horaires » aussi au menu d'une séance prête (recaler sans passer par
                    // le plan), comme sur une ligne de la liste.
                    HeroMenu(
                        summary,
                        onEdit = { actions.onEdit(id) },
                        onDelete = { actions.onDelete(id) },
                        onSchedule = if (item.heroStep() == HeroStep.READY) {
                            { actions.onSchedule(id) }
                        } else {
                            null
                        },
                        onShowIntervals = intervalsLink(session, heroDate(session), actions.onShowIntervals)
                    )
                }
                // Ticket 084-f (CA6) : séance sans prise pendant, « Rien à prendre pendant » à la place de trois zéros.
                // Ticket 084-g (CA9) : puis les conseils « avant » à l'heure d'horloge, sans pastilles d'étape.
                if (item.nothingDuring) {
                    StatusPill(StatusPillState.Neutral, stringResource(R.string.home_nothing_during))
                    TimedAdviceRows(HomeAdviceModel.timed(item.advice, session.plannedStartAt))
                } else if (!item.consultOnly && SessionCapabilities.readsAsSingle(session)) {
                    // Ticket 085-d2 : jamais de besoins par heure ni d'étapes pour un triathlon (cibles par segment).
                    NeedsRow(session)
                    StepPills(item)
                }
                // Ticket 081 : produits du plan sous les pastilles d'étape, si le réglage est activé.
                if (showPlanProducts && item.plan.isNotEmpty()) PlanProductsRow(item.plan)
            }
        }
        StepActions(item, summary, actions)
    }
}

/** Paire d'actions selon l'étape (§3.2) : Modifier + Composer le ravito ; Voir le plan + Caler les horaires ; Voir le plan · n prises + Démarrer. */
@Composable
private fun StepActions(item: PlannedSession, summary: String, actions: HeroActions) {
    val id = item.session.id
    val seePlan = stringResource(R.string.home_hero_see_plan)
    when (item.heroStep()) {
        // Ticket 084-g (CA1, CA9) : « Voir les conseils » + « Modifier » ; ni ravito, ni horaires, ni « Démarrer ».
        HeroStep.NOTHING_DURING, HeroStep.CONSULT -> {
            val advice = stringResource(R.string.home_hero_see_advice)
            ActionPair(
                primaryText = advice,
                onPrimary = { actions.onAdvice(id) },
                primaryDescription = stringResource(R.string.home_hero_action_for, advice, summary),
                secondaryText = stringResource(R.string.home_hero_edit),
                onSecondary = { actions.onEdit(id) },
                secondaryDescription = stringResource(R.string.session_edit_for, summary),
                placement = ActionPairPlacement.HeroBase
            )
        }

        HeroStep.COMPOSE -> {
            val compose = stringResource(R.string.home_hero_compose)
            ActionPair(
                primaryText = compose,
                onPrimary = { actions.onCompose(id) },
                primary = ActionPairPrimary.Ravito,
                primaryDescription = stringResource(R.string.home_hero_action_for, compose, summary),
                secondaryText = stringResource(R.string.home_hero_edit),
                onSecondary = { actions.onEdit(id) },
                secondaryDescription = stringResource(R.string.session_edit_for, summary),
                placement = ActionPairPlacement.HeroBase
            )
        }

        HeroStep.SCHEDULE -> {
            val schedule = stringResource(R.string.home_hero_schedule)
            ActionPair(
                primaryText = schedule,
                onPrimary = { actions.onSchedule(id) },
                primaryDescription = stringResource(R.string.home_hero_action_for, schedule, summary),
                secondaryText = seePlan,
                onSecondary = { actions.onCompose(id) },
                secondaryDescription = stringResource(R.string.home_hero_action_for, seePlan, summary),
                placement = ActionPairPlacement.HeroBase
            )
        }

        // Ticket 085-e : triathlon sans glucides ; ni ravito ni horaires, on suit ses segments.
        HeroStep.FOLLOW -> {
            val onStart = actions.onStart
            val advice = stringResource(R.string.home_hero_see_advice)
            ActionPair(
                primaryText = stringResource(R.string.home_hero_start),
                onPrimary = { onStart?.invoke(id) },
                primaryIcon = R.drawable.ic_play,
                primaryEnabled = onStart != null,
                primaryDescription = stringResource(R.string.home_start_for, summary),
                secondaryText = advice,
                onSecondary = { actions.onAdvice(id) },
                secondaryDescription = stringResource(R.string.home_hero_action_for, advice, summary),
                placement = ActionPairPlacement.HeroBase
            )
        }

        HeroStep.READY -> {
            val onStart = actions.onStart
            ActionPair(
                primaryText = stringResource(R.string.home_hero_start),
                onPrimary = { onStart?.invoke(id) },
                primaryIcon = R.drawable.ic_play,
                primaryEnabled = onStart != null,
                primaryDescription = stringResource(R.string.home_start_for, summary),
                secondaryText = seePlan,
                secondarySecondLine = item.intakeCount.takeIf { it > 0 }?.let {
                    pluralStringResource(R.plurals.home_hero_intakes, it, it)
                },
                onSecondary = { actions.onCompose(id) },
                secondaryDescription = stringResource(R.string.home_hero_action_for, seePlan, summary),
                placement = ActionPairPlacement.HeroBase
            )
        }
    }
}

/** Pastilles d'étapes : ravito, puis horaires dès qu'un ravito existe (couleur + icône + mot). */
@Composable
private fun StepPills(item: PlannedSession) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
    ) {
        val composed = PlannedSessionSteps.plan(item) == StepState.DONE
        if (composed) {
            StatusPill(StatusPillState.Ready, stringResource(R.string.home_hero_ravito_ready))
        } else {
            StatusPill(StatusPillState.ToCompose, stringResource(R.string.home_hero_ravito_todo))
        }
        when {
            !composed -> Unit

            PlannedSessionSteps.schedule(item) == StepState.DONE ->
                StatusPill(StatusPillState.Ready, stringResource(R.string.home_hero_schedule_ready))

            item.scheduleOutdated ->
                StatusPill(StatusPillState.Below, stringResource(R.string.home_hero_schedule_outdated))

            else -> StatusPill(StatusPillState.Neutral, stringResource(R.string.home_hero_schedule_todo))
        }
    }
}

/** Les trois besoins par heure, chacun dans la forme de son nutriment, le mot dessous (CA2) ; en lignes au-delà de 130 %. */
@Composable
private fun NeedsRow(session: SessionEntity) {
    val badges: @Composable (Modifier) -> Unit = { badgeModifier ->
        NutrientBadge(
            Nutrient.CARBS,
            badgeModifier,
            size = NutrientBadgeSize.Large,
            value = SessionFormat.number(session.targetCarbsGph),
            unit = stringResource(R.string.home_hero_unit_carbs)
        )
        NutrientBadge(
            Nutrient.WATER,
            badgeModifier,
            size = NutrientBadgeSize.Large,
            value = SessionFormat.number(session.targetWaterMlph),
            unit = stringResource(R.string.home_hero_unit_water)
        )
        NutrientBadge(
            Nutrient.SODIUM,
            badgeModifier,
            size = NutrientBadgeSize.Large,
            value = SessionFormat.number(session.targetSodiumMgph),
            unit = stringResource(R.string.home_hero_unit_sodium)
        )
    }
    if (NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)) {
        Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) { badges(Modifier) }
    } else {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            badges(Modifier)
        }
    }
}

@Composable
private fun IntervalsHero(item: UpcomingItem, timing: HeroTiming?, actions: HeroActions, modifier: Modifier) {
    val workout = item.workout
    val sportLabel = workout.sport?.let { stringResource(it.labelRes()) }
        ?: workout.typeLabel?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.home_hero_session)
    val name = workout.name?.takeIf { it.isNotBlank() } ?: sportLabel
    val action = stringResource(if (item.needsInput) R.string.home_hero_complete else R.string.home_hero_calculate)
    SegmentedGroup(modifier.fillMaxWidth()) {
        SegmentedBlock(SegmentPosition.First, hero = true) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.padding(FuelDimens.blockPadding)
            ) {
                HeroHeader(
                    workout.sport,
                    name,
                    subtitle(sportLabel, timing),
                    trailing = null,
                    fromIntervals = true
                )
                // Retour du porteur : état clair tant que la séance n'est pas enregistrée (« À compléter » s'il manque des
                // champs, plus précis). Le héros ne montre que des séances Intervals.icu non enregistrées (D1.2).
                val state = if (item.needsInput) {
                    R.string.upcoming_badge_needs_input
                } else {
                    R.string.upcoming_badge_not_planned
                }
                // Ticket 082 (porteur) : cyan « à planifier », comme dans la liste et le calendrier.
                StatusPill(StatusPillState.ToPlan, stringResource(state))
            }
        }
        ActionPair(
            primaryText = action,
            onPrimary = { actions.onOpenUpcoming(item) },
            primaryDescription = stringResource(R.string.home_hero_action_for, action, name),
            placement = ActionPairPlacement.HeroBase
        )
    }
}

/** Séance en cours ou en pause : bandeau ambre, durée écoulée hors pauses, « Reprendre » (CA5). */
@Composable
private fun LiveBanner(session: SessionEntity, headline: Headline, actions: HeroActions, modifier: Modifier) {
    val name = session.displayName()
    val elapsed = HomeHeadlineModel.clock((headline as? Headline.Live)?.elapsedMin ?: 0L)
    val paused = session.status == SessionStatus.PAUSED
    SegmentedGroup(modifier.fillMaxWidth()) {
        SegmentedBlock(SegmentPosition.First, hero = true, tone = SegmentTone.Ravito) {
            Column(Modifier.padding(FuelDimens.blockPadding)) {
                Text(
                    stringResource(if (paused) R.string.home_hero_live_paused else R.string.home_hero_live, elapsed),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                Text(name, style = MaterialTheme.typography.bodyMedium)
            }
        }
        ActionPair(
            primaryText = stringResource(R.string.home_hero_resume),
            onPrimary = { actions.onOpenLive(session.id) },
            primary = ActionPairPrimary.Ravito,
            primaryDescription = stringResource(R.string.home_live_open_for, name),
            placement = ActionPairPlacement.HeroBase
        )
    }
}

/** En-tête : badge du sport, nom (`titleMedium`), sous-titre « Vélo · dans 21 h 12 », élément de fin (menu « ⋮ »). */
@Composable
private fun HeroHeader(
    sport: Sport?,
    name: String,
    subtitle: String,
    fromIntervals: Boolean = false,
    @DrawableRes icon: Int = sport.iconRes(),
    trailing: (@Composable () -> Unit)?
) {
    val palette = LocalFuelPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(FuelDimens.nutrientBadgeSmall)
                .clip(FuelShapes.badge)
                .background(palette.primaryContainer)
        ) {
            Icon(
                painterResource(icon),
                // Décoratif : le sport est écrit dans le sous-titre.
                contentDescription = null,
                tint = palette.onContainerAccent,
                modifier = Modifier.size(FuelDimens.icon)
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = FuelDimens.blockGap)
        ) {
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            // Ticket 064 : logo Intervals.icu à côté du mot (CA8 du 022), décoratif.
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // Retour du porteur : le logo seul dit l'origine à l'écran ; il est lu « Séance Intervals.icu ».
                if (fromIntervals) IntervalsMark(description = stringResource(R.string.origin_intervals))
            }
        }
        trailing?.invoke()
    }
}

/**
 * Menu « ⋮ » : « Modifier la séance » et « Supprimer » (ticket 023), cible 48 dp, libellé lu avec la séance (CA4).
 * Ticket 064 : la ligne d'une séance de la liste y ajoute « Caler les horaires » ([onSchedule], dès qu'un ravito
 * existe), à la place du bouton « Horaires » de l'ancienne carte. Ticket 082 : « Voir la séance Intervals.icu »
 * ([onShowIntervals]) pour une séance venue d'Intervals.icu.
 */
@Composable
internal fun HeroMenu(
    summary: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSchedule: (() -> Unit)? = null,
    onShowIntervals: (() -> Unit)? = null
) {
    val palette = LocalFuelPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(FuelDimens.minTouchTarget)) {
            Icon(
                painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.home_hero_more_for, summary),
                tint = palette.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onShowIntervals != null) {
                // Ticket 082 (CA8) : détail complet de l'événement Intervals.icu d'où vient la séance.
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_sessions_show_intervals)) },
                    onClick = {
                        open = false
                        onShowIntervals()
                    }
                )
            }
            if (onSchedule != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_hero_schedule)) },
                    onClick = {
                        open = false
                        onSchedule()
                    }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.session_edit)) },
                onClick = {
                    open = false
                    onEdit()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.session_delete_confirm), color = palette.error) },
                onClick = {
                    open = false
                    onDelete()
                }
            )
        }
    }
}

/** Sous-titre « Vélo · dans 21 h 12 » ; l'origine Intervals.icu est dite par le logo à côté (retour du porteur). */
@Composable
private fun subtitle(sport: String, timing: HeroTiming?): String {
    val moment = timing?.let { timingText(it) } ?: return sport
    return stringResource(R.string.home_hero_subtitle, sport, moment)
}

/**
 * « dans 21 h 12 », « dans 3 jours », « Prévue il y a 25 min » (fait, sans reproche, D2), « C'est l'heure » ; heure
 * inconnue (BUG-115) : « aujourd'hui », « demain », « dans 3 jours ».
 */
@Composable
private fun timingText(timing: HeroTiming): String = when (timing) {
    is HeroTiming.Day -> when (timing.days) {
        0L -> stringResource(R.string.home_hero_day_today)
        1L -> stringResource(R.string.home_hero_day_tomorrow)
        else -> pluralStringResource(R.plurals.home_hero_in_days, timing.days.toInt(), timing.days.toInt())
    }

    is HeroTiming.Countdown -> if (HomeHeadlineModel.countdownInDays(timing)) {
        pluralStringResource(R.plurals.home_hero_in_days, timing.days.toInt(), timing.days.toInt())
    } else {
        stringResource(R.string.home_hero_in, durationText(timing.minutes.toInt()))
    }

    is HeroTiming.Late -> if (timing.minutes == 0L) {
        stringResource(R.string.home_hero_now)
    } else {
        stringResource(R.string.home_hero_late, durationText(timing.minutes.toInt()))
    }
}

/** Résumé d'une séance prévue (« Vélo · mar. 1 déc. 08:30 · 2 h 30 »), lu avec ses actions (tickets 023, 040). */
@Composable
internal fun plannedSummary(session: SessionEntity): String = stringResource(
    R.string.home_planned_item,
    session.sportLabel(),
    PlannedSummaryFormat.start(session.plannedStartAt),
    // Ticket 040 : durée insécable (« 1 h 15 » jamais coupé en fin de ligne).
    SessionFormat.duration(LocalResources.current, session.durationMin.toDouble()).replace(' ', NO_BREAK)
)

private const val LOADING_ROWS = 2

/** Jour de départ prévu d'une séance (fuseau du téléphone) : mois à charger pour son détail Intervals.icu (082). */
private fun heroDate(session: SessionEntity): LocalDate =
    Instant.ofEpochMilli(session.plannedStartAt).atZone(ZoneId.systemDefault()).toLocalDate()

/**
 * Conseils « avant » d'une séance sans prise à l'heure d'horloge (ticket 084-g, maquette 084-a § 5) : l'heure en gras,
 * l'action dessous (même texte que le résultat) ; chaque ligne est lue d'un bloc.
 */
@Composable
private fun TimedAdviceRows(rows: List<TimedAdvice>) {
    if (rows.isEmpty()) return
    val zone = ZoneId.systemDefault()
    val palette = LocalFuelPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        rows.forEach { row ->
            val to = clockOf(row.toMs, zone)
            val moment = row.fromMs?.let { stringResource(R.string.home_advice_between, clockOf(it, zone), to) }
                ?: stringResource(R.string.home_advice_before, to)
            val action = timedAdviceAction(row)
            val spoken = stringResource(R.string.home_advice_spoken, moment, action)
            Column(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }) {
                Text(moment, style = MaterialTheme.typography.titleSmall)
                Text(action, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun timedAdviceAction(row: TimedAdvice): String = when (row.advice) {
    BeforeAdvice.CARB_MEAL -> stringResource(R.string.result_advice_carb_meal_action)

    BeforeAdvice.WATER_GLASS -> stringResource(R.string.result_advice_water_glass_action)

    BeforeAdvice.CARB_SNACK -> stringResource(
        R.string.result_advice_carb_snack_action,
        SessionFormat.number(row.snackMinG ?: 0.0),
        SessionFormat.number(row.snackMaxG ?: 0.0)
    )
}

package app.fuel.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.engine.composition.Nutrient
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.ReminderPlan
import app.fuel.ui.components.BACKGROUND_ALPHA
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.NutrientShape
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.iconRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette

/** Étiquettes de test de la carte du haut : en attente, ou « À prendre » (ticket 037). */
const val LIVE_CARD_TAG = "live_card"
const val LIVE_CARD_DUE_TAG = "live_card_due"

/** Contour clair de la carte « À prendre » (§2 `NextIntakeCard`, état `Due`). */
private val DUE_BORDER = FuelDimens.gridUnit

/** Marge intérieure de la carte (§2 `NextIntakeCard` : 20 dp). */
private val CARD_PADDING = FuelDimens.gridUnit * 5

/**
 * Carte ambre de la prochaine prise (§2 `NextIntakeCard`, §3.9 ; design 015, zone 3 ; ticket 037). États : en attente
 * (« Prochaine prise dans », [IntakeCardState.UPCOMING]), `Due` (« À prendre », contour clair de 4 dp, compte négatif,
 * [IntakeCardState.DUE]), `Paused` (« Rappels suspendus », [IntakeCardState.SUSPENDED]) et `Done` (« Plus de prise
 * prévue », [IntakeCardState.NONE]). La couleur n'est jamais le seul signal : titre « À prendre » et signe « − »
 * toujours présents, bordure claire en plus de l'ambre. Les badges (produit, eau) disent ce qu'on prend ; ils passent
 * sous le chiffre quand la place manque.
 */
@Composable
internal fun NextIntakeCard(
    ui: LiveSessionUi,
    session: SessionEntity,
    current: ScheduledIntakeEntity?,
    state: IntakeCardState,
    nowMs: Long
) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    val ink = palette.onTertiary
    val due = state == IntakeCardState.DUE
    val shape = FuelShapes.hero
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.tertiary)
            .then(if (due) Modifier.border(DUE_BORDER, palette.onSurface, shape) else Modifier)
            .testTag(if (due) LIVE_CARD_DUE_TAG else LIVE_CARD_TAG)
            .padding(CARD_PADDING)
    ) {
        when (state) {
            IntakeCardState.SUSPENDED -> CardTitle(stringResource(R.string.live_suspended), ink)

            IntakeCardState.NONE -> {
                CardTitle(stringResource(R.string.live_no_more), ink)
                val end = LiveSessionModel.plannedEndMs(session, nowMs, ui.plannedDurationMs(nowMs))
                val remaining = (end - nowMs).coerceAtLeast(0)
                Text(
                    stringResource(
                        R.string.live_end_in,
                        SessionFormat.duration(resources, (remaining / 60_000).toDouble())
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = ink
                )
            }

            IntakeCardState.UPCOMING -> if (current != null) {
                Text(stringResource(R.string.live_next_in), style = MaterialTheme.typography.titleMedium, color = ink)
                // SEC-2 : compte à rebours géant, chiffres tabulaires.
                FigureAndBadges(
                    ReminderPlan.formatCountdown(LiveSessionModel.countdownMs(session, current, nowMs)),
                    ui,
                    current,
                    ink
                )
                IntakeWhat(current, ink)
            }

            IntakeCardState.DUE -> if (current != null) {
                DueHeader(ui.unansweredAt(nowMs), ink, palette.tertiary)
                // CA2 (037) : temps écoulé depuis l'heure prévue, en temps de séance (figé en pause).
                FigureAndBadges(
                    LiveSessionModel.formatOverdue(LiveSessionModel.overdueMs(session, current, nowMs)),
                    ui,
                    current,
                    ink
                )
                IntakeWhat(current, ink)
                if (ui.paused) {
                    Text(
                        stringResource(R.string.live_suspended),
                        style = MaterialTheme.typography.bodyLarge,
                        color = ink
                    )
                }
            }
        }
    }
}

@Composable
private fun CardTitle(text: String, ink: Color) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = ink)
}

/** « À prendre » et, s'il y en a, « +N en attente » (CA4 du 037) ; la pastille passe dessous si la place manque. */
@Composable
private fun DueHeader(unanswered: Int, ink: Color, amber: Color) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            stringResource(R.string.live_to_take),
            style = MaterialTheme.typography.titleLarge,
            color = ink,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        if (unanswered > 0) {
            Text(
                stringResource(R.string.live_waiting, unanswered),
                style = MaterialTheme.typography.labelLarge,
                color = amber,
                modifier = Modifier
                    .clip(FuelShapes.full)
                    .background(ink)
                    .heightIn(min = FuelDimens.statusPillHeight)
                    .padding(horizontal = FuelDimens.gridUnit * 3, vertical = FuelDimens.gridUnit)
            )
        }
    }
}

/** Compte à rebours géant puis badges de ce qu'on prend, à côté s'ils tiennent, sinon dessous (§2, 200 %). */
@Composable
private fun FigureAndBadges(figure: String, ui: LiveSessionUi, current: ScheduledIntakeEntity, ink: Color) {
    val styles = FuelTheme.textStyles
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        GiantFigure(figure, styles.displayCountdown, styles.displayCountdownMinSize, ink)
        IntakeBadges(ui, current, ink)
    }
}

/**
 * Badges de la prise : icône du produit principal (ticket 032, CA3) dans la forme de son nutriment principal, et
 * arche de l'eau quand la prise comprend de la boisson en plus. Décoratifs : la ligne des apports les dit en clair.
 */
@Composable
private fun IntakeBadges(ui: LiveSessionUi, current: ScheduledIntakeEntity, ink: Color) {
    val product = current.sessionItemId?.let { ui.products[it] }
    val main = product?.let { NutrientKit.mainNutrient(it.type, it.carbsG, it.sodiumMg) }
    val water = current.waterMl > 0 && main != Nutrient.WATER
    if (product == null && !water) return
    Row(horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        if (product != null && main != null) {
            ProductIconBadge(
                icon = product.displayIcon,
                accent = product.accent,
                contentDescription = null,
                size = FuelDimens.nutrientBadgeMedium,
                tint = ink,
                nutrient = main
            )
        }
        if (water) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(FuelDimens.nutrientBadgeMedium)
                    .background(ink.copy(alpha = BACKGROUND_ALPHA), NutrientShape.of(Nutrient.WATER))
            ) {
                Icon(
                    painterResource(Nutrient.WATER.iconRes()),
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(FuelDimens.icon)
                )
            }
        }
    }
}

/** Quoi prendre : libellé (sur 2 lignes s'il le faut) et apports. */
@Composable
private fun IntakeWhat(current: ScheduledIntakeEntity, ink: Color) {
    Text(current.label, style = MaterialTheme.typography.titleLarge, color = ink)
    Text(supply(current), style = MaterialTheme.typography.bodyMedium, color = ink)
}

@Composable
private fun supply(intake: ScheduledIntakeEntity): String {
    val parts = buildList {
        if (intake.carbsG > 0) add(stringResource(R.string.live_supply_carbs, SessionFormat.number(intake.carbsG)))
        if (intake.waterMl > 0) add(stringResource(R.string.live_supply_water, SessionFormat.number(intake.waterMl)))
        if (intake.sodiumMg > 0) {
            add(stringResource(R.string.live_supply_sodium, SessionFormat.number(intake.sodiumMg)))
        }
    }
    return parts.joinToString(" · ")
}

/**
 * Chiffre géant (chrono, compte à rebours) sur une ligne, réduit automatiquement de la taille de [style] jusqu'à
 * [minSize] pour tenir dans la largeur, jamais coupé. Ces chiffres (≥ 48 sp) dépassent déjà tout texte agrandi par
 * le réglage de police du téléphone : l'échelle de police y est plafonnée à 100 % (même principe que la barre
 * d'onglets plafonnée à 130 %), sinon ils ne tiendraient plus dans 360 dp à 200 %.
 */
@Composable
internal fun GiantFigure(
    text: String,
    style: TextStyle,
    minSize: TextUnit,
    color: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1f))
    ) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = style.fontSize),
            modifier = modifier
        )
    }
}

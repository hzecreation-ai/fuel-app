package app.fuel.feature.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.LocalFuelPalette
import kotlin.math.PI
import kotlin.math.sin

/** Hauteur de la frise et épaisseur de l'onde (§2 : 24 dp, trait 4,5). */
private val TIMELINE_HEIGHT = FuelDimens.gridUnit * 6
private val WAVE_STROKE = FuelDimens.gridUnit * 1.125f

/** Onde : amplitude et longueur d'onde. */
private val WAVE_AMPLITUDE = FuelDimens.gridUnit
private val WAVE_LENGTH = FuelDimens.gridUnit * 4

/** Perles : prise en cours 20 dp, les autres 16 dp ; contour des perles creuses. */
private val PEARL_CURRENT = FuelDimens.gridUnit * 5
private val PEARL = FuelDimens.gridUnit * 4
private val PEARL_STROKE = FuelDimens.iconStroke

/**
 * BUG-130 : écart minimal entre deux perles pleines lisibles ; en dessous, traits verticaux de 2 dp (12 dp de haut
 * pour une prise faite, 6 dp pour une sautée) ; une prise à venir n'est qu'un filet ambre de 1 dp (« creux »).
 */
private val PEARL_MIN_GAP = FuelDimens.gridUnit * 3
private val TICK_WIDTH = FuelDimens.gridUnit * 0.5f
private val TICK_TALL = FuelDimens.gridUnit * 3
private val TICK_SHORT = FuelDimens.gridUnit * 1.5f
private val TICK_THIN = FuelDimens.gridUnit * 0.25f

/**
 * Frise de la séance en cours (ticket 068) : onde citron = temps écoulé, piste plate = reste, une perle par prise.
 * L'onde est **fixe** (§1.7, ENF-8) : aucune animation, elle n'avance qu'avec [state] (au plus un pas de
 * [WavyTimelineModel.STEPS] à la fois) ; grisée en pause. Faite et sautée se distinguent sans la couleur (coche /
 * trait). Décrite par une phrase (« 3 prises faites sur 6, prochaine à 1:20 »), sans lecture détaillée ;
 * [description] la remplace pour une séance sans suivi des prises (natation : « 4 arrêts, prochain à 09:34 »,
 * BUG-207).
 */
@Composable
fun WavyTimeline(state: TimelineState, paused: Boolean, modifier: Modifier = Modifier, description: String? = null) {
    val palette = LocalFuelPalette.current
    val doneText = pluralStringResource(R.plurals.live_timeline_done, state.done, state.done, state.total)
    val spoken = when {
        description != null -> description
        state.total == 0 -> stringResource(R.string.live_timeline_empty)
        state.nextOffsetSec == null -> doneText
        else -> stringResource(R.string.live_timeline_next, doneText, WavyTimelineModel.formatNext(state.nextOffsetSec))
    }
    val wave = if (paused) palette.onSurfaceVariant else palette.primary
    Canvas(
        modifier
            .fillMaxWidth()
            .height(TIMELINE_HEIGHT)
            // Couche de dessin propre : un redessin du reste de l'écran (chrono, chaque seconde) ne refait pas la frise.
            .graphicsLayer()
            .clearAndSetSemantics { contentDescription = spoken }
    ) {
        val inset = PEARL_CURRENT.toPx() / 2
        val start = inset
        val width = (size.width - 2 * inset).coerceAtLeast(0f)
        val cy = size.height / 2
        val stroke = WAVE_STROKE.toPx()
        val split = start + width * state.elapsed
        drawLine(palette.surfaceContainerHighest, Offset(split, cy), Offset(start + width, cy), stroke, StrokeCap.Round)
        if (split > start) drawPath(wavePath(start, split, cy), wave, style = Stroke(stroke, cap = StrokeCap.Round))
        // Perles « en cours » dessinées en dernier : sur un plan serré, la suivante ne les recouvre pas (BUG-129).
        val (current, others) = state.pearls.partition { it.kind == PearlKind.CURRENT }
        // BUG-130 : sur un plan serré (perles à moins de 12 dp), traits fins au lieu de perles, l'onde reste visible.
        val ticks = WavyTimelineModel.usesTicks(state.pearls, width, PEARL_MIN_GAP.toPx())
        others.forEach {
            val center = Offset(start + width * it.position, cy)
            if (ticks) drawTick(it, center, palette) else drawPearl(it, center, palette)
        }
        current.forEach { drawPearl(it, Offset(start + width * it.position, cy), palette) }
    }
}

/** Onde sinusoïdale de [from] à [to] autour de [cy], échantillonnée tous les 2 px. */
private fun DrawScope.wavePath(from: Float, to: Float, cy: Float): Path {
    val amplitude = WAVE_AMPLITUDE.toPx()
    val length = WAVE_LENGTH.toPx()
    return Path().apply {
        moveTo(from, cy)
        var x = from
        while (x < to) {
            x = (x + 2f).coerceAtMost(to)
            lineTo(x, cy - amplitude * sin(2 * PI * (x - from) / length).toFloat())
        }
    }
}

private fun DrawScope.drawPearl(pearl: Pearl, center: Offset, palette: FuelPalette) {
    val radius = (if (pearl.kind == PearlKind.CURRENT) PEARL_CURRENT else PEARL).toPx() / 2
    val line = PEARL_STROKE.toPx()
    val ring = Stroke(line)
    when (pearl.kind) {
        PearlKind.DONE -> {
            drawCircle(palette.primary, radius, center)
            // Coche dessinée : faite se lit sans la couleur.
            val check = Path().apply {
                moveTo(center.x - radius * 0.45f, center.y)
                lineTo(center.x - radius * 0.1f, center.y + radius * 0.35f)
                lineTo(center.x + radius * 0.45f, center.y - radius * 0.3f)
            }
            drawPath(check, palette.onPrimary, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        PearlKind.SKIPPED -> {
            drawCircle(palette.background, radius, center)
            drawCircle(palette.onSurfaceVariant, radius - line / 2, center, style = ring)
            // Trait horizontal : sautée se lit sans la couleur.
            drawLine(
                palette.onSurfaceVariant,
                Offset(center.x - radius * 0.5f, center.y),
                Offset(center.x + radius * 0.5f, center.y),
                line,
                StrokeCap.Round
            )
        }

        PearlKind.CURRENT -> drawCircle(palette.tertiary, radius, center)

        // Heure passée d'un arrêt sans suivi (natation) : gris plein, sans coche ni trait (BUG-207).
        PearlKind.PASSED -> drawCircle(palette.onSurfaceVariant, radius, center)

        PearlKind.UPCOMING -> {
            drawCircle(palette.background, radius, center)
            drawCircle(palette.tertiary, radius - line / 2, center, style = ring)
        }
    }
}

/**
 * Prise en trait vertical fin (BUG-130, plan serré) : faite = trait citron plein, haut ; sautée ou manquée = trait
 * gris court (se distingue de « faite » sans la couleur, CA4) ; à venir = filet ambre de 1 dp (contour seul). La prise
 * en cours reste une perle ([drawPearl]).
 */
private fun DrawScope.drawTick(pearl: Pearl, center: Offset, palette: FuelPalette) {
    val width = (if (pearl.kind == PearlKind.UPCOMING) TICK_THIN else TICK_WIDTH).toPx()
    val short = pearl.kind == PearlKind.SKIPPED || pearl.kind == PearlKind.PASSED
    val height = (if (short) TICK_SHORT else TICK_TALL).toPx()
    val color = when (pearl.kind) {
        PearlKind.DONE -> palette.primary
        PearlKind.SKIPPED, PearlKind.PASSED -> palette.onSurfaceVariant
        PearlKind.UPCOMING -> palette.tertiary
        PearlKind.CURRENT -> return drawPearl(pearl, center, palette)
    }
    drawRect(color, Offset(center.x - width / 2, center.y - height / 2), Size(width, height))
}

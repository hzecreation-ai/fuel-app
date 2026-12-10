package app.fuel.feature.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import app.fuel.R
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.HeadlineVerb
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette

/** Étiquettes de test stables de l'accueil (ADR 009 J5 : repère de structure dont le texte dépend des données). */
object HomeTestTags {
    /** Titre en phrase (remplace la recherche de « Bienvenue ! », ticket 063). */
    const val HEADLINE = "home_headline"

    /** Logo Intervals.icu d'une séance venue d'Intervals.icu (bloc héros, lignes, « Tout voir », ticket 064). */
    const val INTERVALS_LOGO = "home_intervals_logo"

    /** Rangée des produits du plan d'une séance planifiée (réglage du ticket 081). */
    const val PLAN_PRODUCTS = "home_plan_products"

    /** Pastille d'un produit de cette rangée (ticket 081). */
    const val PLAN_PRODUCT_CHIP = "home_plan_product_chip"

    /** Pastille « +N » de cette rangée (ticket 081). */
    const val PLAN_PRODUCTS_MORE = "home_plan_products_more"
}

/** Règle de réduction du titre (§2 `HomeHeadline`). Pure, testée en JVM. */
internal object HeadlineFit {
    /** Nombre de tailles essayées entre `displaySmall` (34 sp) et le plancher de 24 sp. */
    const val STEPS: Int = 5

    /** Lignes visées avant de passer sur plusieurs lignes au plancher. */
    const val MAX_LINES: Int = 2

    /** Facteurs d'échelle de la plus grande à la plus petite taille (1 = `displaySmall`). */
    fun factors(maxSp: Float, minSp: Float): List<Float> {
        val floor = (minSp / maxSp).coerceIn(0f, 1f)
        return (0..STEPS).map { 1f - (1f - floor) * it / STEPS }
    }

    /** Une taille convient si le titre tient en 2 lignes et qu'aucun mot n'est plus large que la ligne. */
    fun fits(lineCount: Int, widestWordPx: Int, widthPx: Int): Boolean =
        lineCount <= MAX_LINES && widestWordPx <= widthPx
}

/**
 * Titre en phrase de l'accueil (ticket 063, D3) : ligne 1 « quand » en `accentText`, ligne 2 « quoi et durée », en
 * `displaySmall` réduit automatiquement jusqu'à 24 sp, puis sur 3 à 4 lignes ; « Et 1 autre séance demain » dessous
 * en `bodyMedium`. Étiquette de test [HomeTestTags.HEADLINE], titre de l'écran pour l'accessibilité.
 */
@Composable
internal fun HomeHeadline(state: HomeHeadlineState, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    val (first, second) = headlineLines(state.headline)
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = palette.accentText)) { append(first) }
        if (second != null) {
            append('\n')
            append(second)
        }
    }
    val others = othersLine(state)
    Column(modifier) {
        FittedHeadline(
            text = text,
            modifier = Modifier
                .testTag(HomeTestTags.HEADLINE)
                .semantics { heading() }
        )
        if (others != null) {
            Text(others, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        }
    }
}

/** Titre à la plus grande taille qui tient en 2 lignes sans couper de mot ; sinon plancher de 24 sp, sans limite. */
@Composable
private fun FittedHeadline(text: AnnotatedString, modifier: Modifier) {
    val palette = LocalFuelPalette.current
    val base = MaterialTheme.typography.displaySmall
    val floor = FuelTheme.textStyles.figureXSmall.fontSize
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val style = remember(text, width, base, floor) {
            val styles = HeadlineFit.factors(base.fontSize.value, floor.value).map { factor ->
                base.copy(fontSize = base.fontSize * factor, lineHeight = base.lineHeight * factor)
            }
            styles.firstOrNull { candidate -> fits(measurer, text, candidate, width) } ?: styles.last()
        }
        Text(text, style = style, color = palette.onSurface, modifier = modifier)
    }
}

private fun fits(
    measurer: androidx.compose.ui.text.TextMeasurer,
    text: AnnotatedString,
    style: TextStyle,
    width: Int
): Boolean {
    val lines = measurer.measure(text, style, constraints = Constraints(maxWidth = width)).lineCount
    val widest = text.text.split(' ', '\n').filter { it.isNotEmpty() }
        .maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
    return HeadlineFit.fits(lines, widest, width)
}

/** Les deux lignes du titre (D3) ; la seconde est absente pour « Rien de prévu. » et le chargement. */
@Composable
private fun headlineLines(headline: Headline): Pair<String, String?> = when (headline) {
    Headline.Loading -> stringResource(R.string.home_headline_loading) to null

    Headline.Empty -> stringResource(R.string.home_headline_empty) to null

    is Headline.Planned -> whenLine(headline) to whatLine(headline.verb, headline.durationMin)

    is Headline.Live -> {
        val elapsed = durationText(headline.elapsedMin.toInt())
        if (headline.paused) {
            stringResource(R.string.home_headline_paused) to
                stringResource(R.string.home_headline_paused_after, elapsed)
        } else {
            val since = when (headline.verb) {
                HeadlineVerb.RIDE -> R.string.home_headline_ride_since
                HeadlineVerb.RUN -> R.string.home_headline_run_since
                HeadlineVerb.TRAIL -> R.string.home_headline_trail_since
                HeadlineVerb.SWIM -> R.string.home_headline_swim_since
                HeadlineVerb.TRIATHLON -> R.string.home_headline_triathlon_since
                HeadlineVerb.TRAIN -> R.string.home_headline_train_since
            }
            stringResource(R.string.home_headline_now) to stringResource(since, elapsed)
        }
    }
}

@Composable
private fun whenLine(headline: Headline.Planned): String {
    val time = headline.time?.let(HomeHeadlineModel::time)
    val day = headline.day
    return when {
        day == HeadlineDay.Today && time != null -> stringResource(R.string.home_headline_today_at, time)

        day == HeadlineDay.Today -> stringResource(R.string.home_headline_today)

        day == HeadlineDay.Tomorrow && time != null -> stringResource(R.string.home_headline_tomorrow_at, time)

        day == HeadlineDay.Tomorrow -> stringResource(R.string.home_headline_tomorrow)

        else -> {
            val name = HomeHeadlineModel.dayName(day, capitalized = true).orEmpty()
            if (time != null) {
                stringResource(R.string.home_headline_day_at, name, time)
            } else {
                stringResource(R.string.home_headline_day, name)
            }
        }
    }
}

@Composable
private fun whatLine(verb: HeadlineVerb, durationMin: Int?): String {
    if (durationMin == null) {
        return stringResource(
            when (verb) {
                HeadlineVerb.RIDE -> R.string.home_headline_ride_no_duration
                HeadlineVerb.RUN -> R.string.home_headline_run_no_duration
                HeadlineVerb.TRAIL -> R.string.home_headline_trail_no_duration
                HeadlineVerb.SWIM -> R.string.home_headline_swim_no_duration
                HeadlineVerb.TRIATHLON -> R.string.home_headline_triathlon_no_duration
                HeadlineVerb.TRAIN -> R.string.home_headline_train_no_duration
            }
        )
    }
    val res = when (verb) {
        HeadlineVerb.RIDE -> R.string.home_headline_ride
        HeadlineVerb.RUN -> R.string.home_headline_run
        HeadlineVerb.TRAIL -> R.string.home_headline_trail
        HeadlineVerb.SWIM -> R.string.home_headline_swim
        HeadlineVerb.TRIATHLON -> R.string.home_headline_triathlon
        HeadlineVerb.TRAIN -> R.string.home_headline_train
    }
    return stringResource(res, durationText(durationMin))
}

/** « Et 1 autre séance demain » (D2) ; rien pour une séance en cours ou sans autre séance le même jour. */
@Composable
private fun othersLine(state: HomeHeadlineState): String? {
    val day = state.othersDay ?: return null
    if (state.othersCount <= 0) return null
    val dayText = when (day) {
        HeadlineDay.Today -> stringResource(R.string.home_headline_others_today)
        HeadlineDay.Tomorrow -> stringResource(R.string.home_headline_others_tomorrow)
        else -> HomeHeadlineModel.dayName(day, capitalized = false).orEmpty()
    }
    return pluralStringResource(R.plurals.home_headline_others, state.othersCount, state.othersCount, dayText)
}

/** Durée « 2 h 30 », « 45 min », insécable (jamais coupée en fin de ligne). */
@Composable
internal fun durationText(minutes: Int): String =
    SessionFormat.duration(LocalResources.current, minutes.toDouble()).replace(' ', NO_BREAK)

internal const val NO_BREAK = ' '

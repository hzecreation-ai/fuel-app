package app.fuel.feature.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.theme.FuelDimens

/** Bloc de la section « Natation » de la page méthode (ticket 084-i) : paragraphe, puce, ou statut des valeurs. */
internal sealed interface MethodBlock {
    val text: String

    data class Paragraph(override val text: String) : MethodBlock

    data class Bullet(override val text: String) : MethodBlock

    /** Valeurs [CHOIX PROJET] et relecture par un diététicien du sport (084, CA20), en `InfoBlock`. */
    data class Status(override val text: String) : MethodBlock
}

/**
 * Textes de la section « Natation » (ticket 084-i ; 084, CA10 et CA18), dans l'ordre d'affichage. Tous les nombres
 * viennent de [swimming] (règles du sport, échéancier effectif, table de sudation dans l'eau) et de [recovery] (CAL-3) ;
 * une règle absente des paramètres retire sa phrase. Aucun texte sur le froid, l'hypothermie ou la désorientation.
 */
internal fun swimmingMethodBlocks(
    resources: Resources,
    swimming: MethodFacts.Swimming,
    recovery: MethodFacts.Recovery
): List<MethodBlock> = with(swimming) {
    fun text(id: Int, vararg args: Any) = resources.getString(id, *args)
    fun duration(minutes: Double) = SessionFormat.duration(resources, minutes, wholeHours = true)
    val minIntakes = duration(minDurationForIntakesMinutes)
    buildList {
        add(MethodBlock.Paragraph(text(R.string.method_swimming_intro)))
        add(MethodBlock.Paragraph(text(R.string.method_swimming_pool)))
        add(MethodBlock.Paragraph(text(R.string.method_swimming_open_water, minIntakes)))
        val escort = escortAfterMinutes?.let { " " + text(R.string.method_swimming_escort, duration(it)) }.orEmpty()
        add(MethodBlock.Paragraph(text(R.string.method_swimming_no_feed) + escort))

        val trainedGut = trainedGutCapGramsPerHour?.let { cap ->
            val after = trainedGutAfterMinutes
            " " + if (after != null) {
                text(R.string.method_swimming_trained_gut, methodNumber(cap), duration(after))
            } else {
                text(R.string.method_swimming_trained_gut_any_duration, methodNumber(cap))
            }
        }.orEmpty()
        add(
            MethodBlock.Paragraph(
                text(R.string.method_swimming_carbs, methodNumber(carbCapGramsPerHour)) + trainedGut + " " +
                    text(R.string.method_swimming_carbs_sources)
            )
        )

        val rhythm = text(
            R.string.method_swimming_rhythm,
            methodNumber(intervalMinutes),
            methodNumber(minIntervalMinutes),
            methodNumber(maxIntervalMinutes),
            methodNumber(noCarbFirstMinutes),
            methodNumber(noCarbLastMinutes)
        )
        val first = firstIntakeMinutes?.let { " " + text(R.string.method_swimming_first_intake, duration(it)) }
        val atStops = if (waterAtStopsOnly) " " + text(R.string.method_swimming_water_at_stops) else ""
        add(MethodBlock.Paragraph(rhythm + first.orEmpty() + atStops))

        // Ticket 119 (T7) : plafond par arrêt, seulement si les règles du sport en ont un.
        val perIntake = if (maxCarbsPerIntakeGrams != null && maxWaterPerIntakeMl != null) {
            methodNumber(maxCarbsPerIntakeGrams) to methodNumber(maxWaterPerIntakeMl)
        } else {
            null
        }
        perIntake?.let { (carbs, water) ->
            add(MethodBlock.Paragraph(text(R.string.method_swimming_per_intake, carbs, water)))
        }

        val share = methodPercent(maxReplacementOfSweat)
        add(
            MethodBlock.Paragraph(
                maxWaterMlPerHour?.let { text(R.string.method_swimming_water, methodNumber(it), share) }
                    ?: text(R.string.method_swimming_water_no_cap, share)
            )
        )

        add(MethodBlock.Paragraph(text(R.string.method_swimming_sweat)))
        sweatBands.forEach { band ->
            val line =
                text(R.string.method_swimming_band_line, bandLabel(resources, band), methodNumber(band.mlPerHour))
            add(MethodBlock.Bullet(line))
        }
        add(
            MethodBlock.Paragraph(
                text(
                    R.string.method_swimming_sweat_wetsuit,
                    methodNumber(wetsuitFromCelsius, 1),
                    methodNumber(wetsuitMinSweatMlPerHour),
                    methodNumber(withoutTemperatureMlPerHour)
                )
            )
        )
        add(
            MethodBlock.Paragraph(
                text(
                    R.string.method_swimming_warm,
                    methodNumber(warmWaterAboveCelsius, 1),
                    methodNumber(wetsuitWarmWaterAboveCelsius, 1)
                )
            )
        )

        val advice = buildList {
            fun from(minutes: Double, advice: String) =
                if (minutes > 0.0) text(R.string.method_swimming_advice_from, advice, duration(minutes)) else advice
            beforeMealAndWaterFromMinutes?.let {
                add(from(it, text(R.string.engine_advice_before_carb_meal)))
                add(from(it, text(R.string.engine_advice_before_water_glass)))
            }
            snack?.let {
                add(
                    text(
                        R.string.method_swimming_advice_snack,
                        duration(it.fromMinutes),
                        methodNumber(it.minCarbGrams),
                        methodNumber(it.maxCarbGrams),
                        methodNumber(it.withinMinutes)
                    )
                )
            }
            afterThirstAndMealFromMinutes?.let {
                add(from(it, text(R.string.engine_advice_after_drink_to_thirst)))
                val recoveryText = text(
                    R.string.method_swimming_advice_recovery,
                    methodNumber(recovery.minCarbGrams),
                    methodNumber(recovery.maxCarbGrams),
                    methodNumber(recovery.withinMinutes)
                )
                add(from(it, recoveryText))
                add(from(it, text(R.string.engine_advice_after_usual_meal)))
            }
        }
        if (advice.isNotEmpty()) {
            add(MethodBlock.Paragraph(text(R.string.method_swimming_advice_intro)))
            advice.forEach { add(MethodBlock.Bullet(it)) }
        }

        val status = perIntake?.let { (carbs, water) ->
            text(
                R.string.method_swimming_status,
                minIntakes,
                methodNumber(carbCapGramsPerHour),
                methodNumber(intervalMinutes),
                carbs,
                water
            )
        } ?: text(
            R.string.method_swimming_status_without_intake_cap,
            minIntakes,
            methodNumber(carbCapGramsPerHour),
            methodNumber(intervalMinutes)
        )
        add(MethodBlock.Status(status))
    }
}

/** Libellé des bornes d'un palier de la table de sudation dans l'eau (« Moins de 18 °C », « De 18 à 24 °C »…). */
internal fun bandLabel(resources: Resources, band: MethodFacts.SweatBand): String {
    val low = band.lowerCelsius?.let { methodNumber(it, 1) }.orEmpty()
    val high = band.upperCelsius?.let { methodNumber(it, 1) }.orEmpty()
    return when (band.bounds) {
        MethodFacts.BandBounds.ANY -> resources.getString(R.string.method_swimming_band_any)
        MethodFacts.BandBounds.BELOW -> resources.getString(R.string.method_swimming_band_below, high)
        MethodFacts.BandBounds.UP_TO -> resources.getString(R.string.method_swimming_band_up_to, high)
        MethodFacts.BandBounds.ABOVE -> resources.getString(R.string.method_swimming_band_above, low)
        MethodFacts.BandBounds.FROM -> resources.getString(R.string.method_swimming_band_from, low)
        MethodFacts.BandBounds.FROM_TO -> resources.getString(R.string.method_swimming_band_from_to, low, high)
        MethodFacts.BandBounds.FROM_BELOW -> resources.getString(R.string.method_swimming_band_from_below, low, high)
        MethodFacts.BandBounds.ABOVE_UP_TO -> resources.getString(R.string.method_swimming_band_above_up_to, low, high)
        MethodFacts.BandBounds.ABOVE_BELOW -> resources.getString(R.string.method_swimming_band_above_below, low, high)
    }
}

/** Section « Natation » de la page méthode (ticket 084-i). */
@Composable
internal fun MethodSwimmingSection(facts: MethodFacts) {
    val resources = LocalResources.current
    SectionHeader(R.string.method_swimming_title)
    var previous: MethodBlock? = null
    swimmingMethodBlocks(resources, facts.swimming, facts.recovery).forEach { block ->
        when (block) {
            // Après une liste à puces, même écart qu'entre deux paragraphes.
            is MethodBlock.Paragraph -> ReadingText(
                block.text,
                Modifier.padding(
                    top = if (previous is MethodBlock.Bullet) FuelDimens.targetGap else 0.dp,
                    bottom = FuelDimens.targetGap
                )
            )

            is MethodBlock.Bullet -> MethodBullet(block.text)

            is MethodBlock.Status -> InfoBlock(
                variant = InfoBlockVariant.Info,
                text = block.text,
                modifier = Modifier.padding(top = FuelDimens.targetGap, bottom = FuelDimens.targetGap)
            )
        }
        previous = block
    }
}

/** Ligne à puce de la page méthode (sources, table, conseils). */
@Composable
internal fun MethodBullet(text: String) {
    Text(
        "• $text",
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = FuelDimens.gridUnit)
    )
}

/** Nombre affiché à la française (« 1 200 », « 0,7 »). */
internal fun methodNumber(value: Double, maxDecimals: Int = 0): String = SessionFormat.number(value, maxDecimals)

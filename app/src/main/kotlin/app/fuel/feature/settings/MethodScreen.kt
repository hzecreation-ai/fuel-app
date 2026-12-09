package app.fuel.feature.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import app.fuel.R
import app.fuel.engine.Sport
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.ui

/**
 * « Comment c'est calculé » (INF-2 CA1, ticket 019) : texte original décrivant chaque méthode du moteur (vélo,
 * course / trail, eau et sodium, proposition de plan, horaires, récupération), ses sources et sa version.
 * Les valeurs citées viennent de [MethodFacts], donc des paramètres réels du moteur. Ticket 079 (J) : textes en
 * `bodyLarge` pleine largeur, titres de section du kit, mise en garde « repères de départ » en `InfoBlock`.
 *
 * Ticket 084-i : section « Natation » ([MethodSwimmingSection]) et ses sources, montrées seulement si [showSwimming] ;
 * par défaut, tant que la natation est masquée (`SportUi.offered`, décision D6 du 084), elles restent cachées. Le
 * ticket 084-j, qui supprime `offered`, retire ce paramètre.
 */
@Composable
fun MethodScreen(
    onBack: () -> Unit,
    facts: MethodFacts = remember { MethodFacts.from() },
    showSwimming: Boolean = Sport.SWIMMING.ui.offered,
    scrollState: ScrollState = rememberScrollState()
) {
    val resources = LocalResources.current
    SubScreen(titleRes = R.string.method_title, onBack = onBack, scrollState = scrollState) {
        Paragraph(stringResource(R.string.method_intro, facts.engineVersion.toString()))
        InfoBlock(
            variant = InfoBlockVariant.Info,
            text = stringResource(R.string.method_estimate),
            modifier = Modifier.padding(bottom = FuelDimens.targetGap)
        )

        with(facts.cycling) {
            SectionHeader(R.string.method_cycling_title)
            Paragraph(stringResource(R.string.method_cycling_intensity))
            Paragraph(
                stringResource(
                    R.string.method_cycling_energy,
                    num(kcalPerKj, 1),
                    num(lowIntensityFactor, 2),
                    methodPercent(lowCarbShare),
                    num(highIntensityFactor, 2),
                    methodPercent(highCarbShare),
                    num(kcalPerGramCarb)
                )
            )
            Paragraph(
                stringResource(
                    R.string.method_cycling_replacement,
                    methodPercent(replacementAt1h),
                    methodPercent(replacementAt2h),
                    methodPercent(replacementAt4h),
                    num(shortCapGramsPerHour),
                    SessionFormat.duration(resources, shortCapUpToMinutes),
                    num(longCapGramsPerHour),
                    SessionFormat.duration(resources, longCapFromMinutes),
                    num(trainedGutCapGramsPerHour)
                )
            )
            example?.let {
                Paragraph(
                    stringResource(
                        R.string.method_cycling_example,
                        num(it.ftpWatts),
                        SessionFormat.duration(resources, it.durationMinutes),
                        num(it.intensityFactor, 2),
                        num(it.gramsPerHour),
                        num(it.totalGrams)
                    )
                )
            }
        }

        with(facts.perceived) {
            SectionHeader(R.string.method_perceived_title)
            Paragraph(stringResource(R.string.method_perceived_table))
            Paragraph(
                stringResource(
                    R.string.method_perceived_examples,
                    num(noIntakeUpToMinutes),
                    num(tempoAt2hGramsPerHour),
                    num(raceAt4hGramsPerHour),
                    num(softCapGramsPerHour)
                )
            )
            Paragraph(
                stringResource(
                    R.string.method_perceived_trail,
                    num(elevationMetersPerEffortKm),
                    num(defaultEffortSpeedKmPerHour, 1)
                )
            )
        }

        with(facts.hydration) {
            SectionHeader(R.string.method_hydration_title)
            Paragraph(
                stringResource(
                    R.string.method_hydration_sweat,
                    num(lightSweatMlPerHour),
                    num(mediumSweatMlPerHour),
                    num(heavySweatMlPerHour),
                    num(referenceTemperatureCelsius, 1),
                    num(referenceHumidityPercent)
                )
            )
            Paragraph(
                stringResource(
                    R.string.method_hydration_water,
                    methodPercent(allowedBodyMassLoss),
                    methodPercent(maxReplacementOfSweat),
                    num(minWaterMlPerHour),
                    num(maxWaterMlPerHour)
                )
            )
            Paragraph(
                stringResource(
                    R.string.method_hydration_sodium,
                    num(sweatSodiumMgPerLiter),
                    num(minSodiumMgPerHour),
                    num(maxSodiumMgPerHour)
                )
            )
            Paragraph(
                stringResource(
                    R.string.method_hydration_weather,
                    num(defaultTemperatureCelsius, 1),
                    num(defaultHumidityPercent)
                )
            )
        }

        with(facts.proposal) {
            SectionHeader(R.string.method_proposal_title)
            Paragraph(stringResource(R.string.method_proposal_rules, num(drinkStepMl)))
            Paragraph(
                stringResource(R.string.method_proposal_fructose, num(singleTransporterGlucoseLimitGramsPerHour))
            )
            Paragraph(stringResource(R.string.method_proposal_sodium, num(maxSolidsPerHourForDrinkSwap, 1)))
            Paragraph(stringResource(R.string.method_proposal_caps, num(carbsCapGramsPerHour), num(sodiumCapMgPerHour)))
            Paragraph(
                stringResource(
                    R.string.method_proposal_gauges,
                    methodPercent(inRangeTolerance),
                    methodPercent(sodiumLowerTolerance),
                    methodPercent(inRangeTolerance)
                )
            )
            Paragraph(stringResource(R.string.method_proposal_short, num(drinkStepMl)))
        }

        with(facts.schedule) {
            SectionHeader(R.string.method_schedule_title)
            Paragraph(
                stringResource(
                    R.string.method_schedule_solids,
                    num(intervalMinutes),
                    num(noCarbFirstMinutes),
                    num(noCarbLastMinutes)
                )
            )
            Paragraph(
                stringResource(
                    R.string.method_schedule_drinks,
                    num(defaultHydrationRhythmMinutes),
                    methodChoiceList(
                        hydrationRhythmChoicesMinutes.map {
                            num(it)
                        },
                        stringResource(R.string.method_list_or)
                    )
                )
            )
        }

        with(facts.recovery) {
            SectionHeader(R.string.method_recovery_title)
            Paragraph(
                stringResource(
                    R.string.method_recovery_text,
                    num(minCarbGrams),
                    num(maxCarbGrams),
                    num(withinMinutes)
                )
            )
        }

        if (showSwimming) MethodSwimmingSection(facts)

        SectionHeader(R.string.method_sources_title)
        Paragraph(stringResource(R.string.method_sources_intro))
        stringArrayResource(R.array.method_sources).forEach { source -> MethodBullet(source) }
        if (showSwimming) stringArrayResource(R.array.method_swimming_sources).forEach { MethodBullet(it) }

        SectionHeader(R.string.method_version_title)
        Paragraph(stringResource(R.string.method_version_text, facts.engineVersion.toString()))
        Spacer(Modifier.height(FuelDimens.screenMargin))
    }
}

@Composable
private fun Paragraph(text: String) {
    ReadingText(text, Modifier.padding(bottom = FuelDimens.targetGap))
}

/** Nombre affiché à la française (« 1 200 », « 0,7 »). */
private fun num(value: Double, maxDecimals: Int = 0): String = SessionFormat.number(value, maxDecimals)

/** Part 0–1 affichée en pourcentage, sans le signe (« 0,8 » ⇒ « 80 »). */
internal fun methodPercent(fraction: Double): String = SessionFormat.number(fraction * 100)

/** « 10, 15 ou 20 » : liste de choix, la dernière valeur reliée par [or]. */
internal fun methodChoiceList(values: List<String>, or: String): String = when (values.size) {
    0 -> ""
    1 -> values.single()
    else -> values.dropLast(1).joinToString(", ") + " $or " + values.last()
}

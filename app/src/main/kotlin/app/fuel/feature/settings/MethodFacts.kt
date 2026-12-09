package app.fuel.feature.settings

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.PiecewiseLinearTable
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.WaterSweatBand
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity

/**
 * Valeurs citées par la page « Comment c'est calculé » (ticket 019, INF-2 CA1).
 *
 * Toutes sont **lues dans les paramètres du moteur** (ADR 006) plutôt qu'écrites en dur dans les textes : si une
 * valeur par défaut change (nouvelle version du moteur), la page suit d'elle-même. Les parts (0–1) restent des
 * fractions ici ; l'écran les affiche en pourcentage.
 */
data class MethodFacts(
    val engineVersion: Int,
    val cycling: Cycling,
    val perceived: Perceived,
    val hydration: Hydration,
    val proposal: Proposal,
    val schedule: Schedule,
    val recovery: Recovery,
    val swimming: Swimming
) {
    /** Vélo avec capteur de puissance (CAL-1). */
    data class Cycling(
        val kcalPerKj: Double,
        val kcalPerGramCarb: Double,
        val lowIntensityFactor: Double,
        val lowCarbShare: Double,
        val highIntensityFactor: Double,
        val highCarbShare: Double,
        val replacementAt1h: Double,
        val replacementAt2h: Double,
        val replacementAt4h: Double,
        val softCapGramsPerHour: Double,
        /**
         * Plafond selon la durée (ticket 097) : [shortCapGramsPerHour] jusqu'à [shortCapUpToMinutes],
         * [longCapGramsPerHour] à partir de [longCapFromMinutes], [trainedGutCapGramsPerHour] à partir de cette même
         * durée si l'intestin est entraîné ; [softCapGramsPerHour] reste le plafond absolu.
         */
        val shortCapGramsPerHour: Double,
        val shortCapUpToMinutes: Double,
        val longCapGramsPerHour: Double,
        val longCapFromMinutes: Double,
        val trainedGutCapGramsPerHour: Double,
        /** Exemple calculé par le moteur lui-même ; `null` si les paramètres le refusent. */
        val example: CyclingExample?
    )

    /** Exemple vélo : séance de référence des besoins (CAL-1 CA2), FTP du porteur (architecture §6.1). */
    data class CyclingExample(
        val ftpWatts: Double,
        val durationMinutes: Double,
        val intensityFactor: Double,
        val gramsPerHour: Double,
        val totalGrams: Double
    )

    /** Course, trail, vélo sans capteur (CAL-2). */
    data class Perceived(
        /** Durée (min) jusqu'à laquelle la matrice ne demande rien, quelle que soit l'intensité. */
        val noIntakeUpToMinutes: Double,
        val tempoAt2hGramsPerHour: Double,
        val raceAt4hGramsPerHour: Double,
        val softCapGramsPerHour: Double,
        val elevationMetersPerEffortKm: Double,
        val defaultEffortSpeedKmPerHour: Double
    )

    /** Eau et sodium (HYD-1). */
    data class Hydration(
        val lightSweatMlPerHour: Double,
        val mediumSweatMlPerHour: Double,
        val heavySweatMlPerHour: Double,
        /** Conditions où les facteurs de température et d'humidité valent 1 (20 °C, 50 % par défaut). */
        val referenceTemperatureCelsius: Double,
        val referenceHumidityPercent: Double,
        /** Météo retenue quand elle n'est ni récupérée ni saisie. */
        val defaultTemperatureCelsius: Double,
        val defaultHumidityPercent: Double,
        val allowedBodyMassLoss: Double,
        val maxReplacementOfSweat: Double,
        val minWaterMlPerHour: Double,
        val maxWaterMlPerHour: Double,
        /** Sodium de la sueur retenu : salinité par défaut (le profil ne la demande pas). */
        val sweatSodiumMgPerLiter: Double,
        val minSodiumMgPerHour: Double,
        val maxSodiumMgPerHour: Double
    )

    /** « Proposer un plan » et jauges (RAV-2, tickets 028, 050, BUG-042, BUG-082). */
    data class Proposal(
        val drinkStepMl: Double,
        val singleTransporterGlucoseLimitGramsPerHour: Double,
        val maxSolidsPerHourForDrinkSwap: Double,
        val carbsCapGramsPerHour: Double,
        val sodiumCapMgPerHour: Double,
        val inRangeTolerance: Double,
        val sodiumLowerTolerance: Double
    )

    /** Horaires des prises et piste hydratation (RAV-4, ticket 028). */
    data class Schedule(
        val intervalMinutes: Double,
        val noCarbFirstMinutes: Double,
        val noCarbLastMinutes: Double,
        val hydrationRhythmChoicesMinutes: List<Double>,
        val defaultHydrationRhythmMinutes: Double
    )

    /** Conseil de récupération (CAL-3). */
    data class Recovery(val minCarbGrams: Double, val maxCarbGrams: Double, val withinMinutes: Double)

    /**
     * Natation (ticket 084-i) : règles du sport lues dans `rulesFor(SWIMMING)`, échéancier effectif lu dans
     * `scheduleFor(SWIMMING)` (ADR 013 § 2, garde-fou du ticket 112) et table de sudation dans l'eau du bloc
     * `hydration`. Un champ `null` correspond à une règle absente des paramètres : la phrase correspondante n'est pas
     * affichée.
     *
     * @property minDurationForIntakesMinutes prises en eau libre seulement **au-delà** de cette durée (à cette durée
     * pile, aucune prise).
     * @property escortAfterMinutes message « prévois un accompagnateur » au-delà de cette durée, sans ravitaillement.
     * @property carbCapGramsPerHour plafond effectif des glucides : le plus bas du plafond du sport et de celui de la
     * méthode du ressenti (même règle que le moteur).
     * @property trainedGutCapGramsPerHour plafond effectif avec « intestin entraîné » sur une longue séance ; `null` s'il
     * ne relève rien.
     * @property trainedGutAfterMinutes « intestin entraîné » seulement au-delà de cette durée ; `null` = toute durée.
     * @property firstIntakeMinutes première prise d'une longue séance à l'intervalle par défaut (créneaux de
     * l'échéancier du moteur) ; `null` si l'échéancier n'en pose aucune.
     * @property waterAtStopsOnly eau plate et sel dans la même fenêtre que les glucides (pas de boisson en continu).
     * @property maxWaterMlPerHour plafond d'eau propre au sport ; `null` = aucun.
     * @property maxReplacementOfSweat part maximale de la perte estimée rendue en boisson (garde-fou commun).
     * @property beforeMealAndWaterFromMinutes conseils « repas » et « verre d'eau » à partir de cette durée (0 = toute
     * séance) ; `null` = aucun.
     * @property afterThirstAndMealFromMinutes conseils « soif » et « repas habituel » à partir de cette durée ; `null` =
     * aucun.
     */
    data class Swimming(
        val minDurationForIntakesMinutes: Double,
        val escortAfterMinutes: Double?,
        val carbCapGramsPerHour: Double,
        val trainedGutCapGramsPerHour: Double?,
        val trainedGutAfterMinutes: Double?,
        val intervalMinutes: Double,
        val minIntervalMinutes: Double,
        val maxIntervalMinutes: Double,
        val noCarbFirstMinutes: Double,
        val noCarbLastMinutes: Double,
        val firstIntakeMinutes: Double?,
        val waterAtStopsOnly: Boolean,
        val maxWaterMlPerHour: Double?,
        val maxReplacementOfSweat: Double,
        val sweatBands: List<SweatBand>,
        val withoutTemperatureMlPerHour: Double,
        val wetsuitFromCelsius: Double,
        val wetsuitMinSweatMlPerHour: Double,
        val warmWaterAboveCelsius: Double,
        val wetsuitWarmWaterAboveCelsius: Double,
        val beforeMealAndWaterFromMinutes: Double?,
        val snack: Snack?,
        val afterThirstAndMealFromMinutes: Double?,
        // Ticket 119 : plafond par arrêt (règles du sport), `null` sans plafond.
        val maxCarbsPerIntakeGrams: Double? = null,
        val maxWaterPerIntakeMl: Double? = null
    )

    /**
     * Collation avant une séance d'au moins [fromMinutes] : de [minCarbGrams] à [maxCarbGrams] g de glucides dans les
     * [withinMinutes] minutes qui précèdent.
     */
    data class Snack(
        val fromMinutes: Double,
        val minCarbGrams: Double,
        val maxCarbGrams: Double,
        val withinMinutes: Double
    )

    /**
     * Palier de la table de sudation dans l'eau : [mlPerHour] entre [lowerCelsius] et [upperCelsius] (`null` = pas de
     * borne), chaque borne incluse ou non.
     */
    data class SweatBand(
        val lowerCelsius: Double?,
        val lowerInclusive: Boolean,
        val upperCelsius: Double?,
        val upperInclusive: Boolean,
        val mlPerHour: Double
    ) {
        /** Forme du libellé des bornes (« moins de 18 °C », « de 18 à 24 °C », « plus de 28 °C »…). */
        val bounds: BandBounds
            get() = when {
                lowerCelsius == null && upperCelsius == null -> BandBounds.ANY
                lowerCelsius == null -> if (upperInclusive) BandBounds.UP_TO else BandBounds.BELOW
                upperCelsius == null -> if (lowerInclusive) BandBounds.FROM else BandBounds.ABOVE
                lowerInclusive && upperInclusive -> BandBounds.FROM_TO
                lowerInclusive -> BandBounds.FROM_BELOW
                upperInclusive -> BandBounds.ABOVE_UP_TO
                else -> BandBounds.ABOVE_BELOW
            }
    }

    /** Bornes d'un palier : en bas « de » (incluse) ou « plus de » (exclue) ; en haut « à » (incluse) ou « moins de ». */
    enum class BandBounds { ANY, BELOW, UP_TO, ABOVE, FROM, FROM_TO, FROM_BELOW, ABOVE_UP_TO, ABOVE_BELOW }

    companion object {
        /** Séance d'exemple du vélo : 1 h 25 à IF 0,70, FTP 210 W (cas de référence CAL-1 CA2). */
        const val EXAMPLE_FTP_WATTS: Double = 210.0
        const val EXAMPLE_DURATION_MINUTES: Double = 85.0
        const val EXAMPLE_INTENSITY_FACTOR: Double = 0.70

        private const val MINUTES_PER_HOUR = 60.0

        /** Faits de la page pour [parameters] (par défaut, ceux de la version courante du moteur). */
        fun from(parameters: EngineParameters = EngineParameters.DEFAULT, engineVersion: Int = ENGINE_VERSION) =
            MethodFacts(
                engineVersion = engineVersion,
                cycling = cycling(parameters),
                perceived = perceived(parameters),
                hydration = hydration(parameters),
                proposal = with(parameters.composition) {
                    Proposal(
                        drinkStepMl = drinkStepMl,
                        singleTransporterGlucoseLimitGramsPerHour = singleTransporterGlucoseLimitGramsPerHour,
                        maxSolidsPerHourForDrinkSwap = maxSolidsPerHourForDrinkSwap,
                        carbsCapGramsPerHour = carbsSoftCapGramsPerHour,
                        sodiumCapMgPerHour = parameters.hydration.maxSodiumMgPerHour,
                        inRangeTolerance = inRangeTolerance,
                        sodiumLowerTolerance = sodiumLowerTolerance
                    )
                },
                schedule = with(parameters.schedule) {
                    Schedule(
                        intervalMinutes = defaultIntervalMinutes,
                        noCarbFirstMinutes = noCarbFirstMinutes,
                        noCarbLastMinutes = noCarbLastMinutes,
                        hydrationRhythmChoicesMinutes = hydrationRhythmChoicesMinutes.sorted(),
                        defaultHydrationRhythmMinutes = defaultHydrationRhythmMinutes
                    )
                },
                recovery = with(parameters.recovery) { Recovery(minCarbGrams, maxCarbGrams, withinMinutes) },
                swimming = swimming(parameters)
            )

        /**
         * Natation (ticket 084-i) : uniquement par `rulesFor(SWIMMING)` et `scheduleFor(SWIMMING)`, jamais par le bloc
         * `schedule` commun (garde-fou du ticket 112, CA3 du 084-i).
         */
        private fun swimming(parameters: EngineParameters): Swimming {
            val rules = parameters.rulesFor(Sport.SWIMMING)
            val swimSchedule = parameters.scheduleFor(Sport.SWIMMING)
            val water = parameters.hydration.waterSweat
            // Même règle que le moteur (ticket 111) : le plus bas du plafond du sport et de celui de la méthode.
            val methodCap = parameters.perceivedEffort.softCapGramsPerHour
            val carbCap = rules.carbSoftCapFor(trainedGut = false)?.let { minOf(it, methodCap) } ?: methodCap
            val trainedGutCap = rules.carbSoftCapFor(trainedGut = true, durationMinutes = Double.MAX_VALUE)
                ?.let { minOf(it, methodCap) } ?: methodCap
            val interval = swimSchedule.defaultIntervalMinutes
            // Séance assez longue pour que l'échéancier pose au moins une prise après la fenêtre de début.
            val probeMinutes = swimSchedule.noCarbFirstMinutes + swimSchedule.noCarbLastMinutes + 2 * interval
            val firstIntake = IntakeScheduler(swimSchedule).carbSlots(probeMinutes, interval).firstOrNull()
            return Swimming(
                minDurationForIntakesMinutes = rules.minDurationForIntakesMinutes,
                escortAfterMinutes = rules.escortWithoutFeedSupportAfterMinutes,
                carbCapGramsPerHour = carbCap,
                trainedGutCapGramsPerHour = trainedGutCap.takeIf { it > carbCap },
                trainedGutAfterMinutes = rules.trainedGutCarbSoftCapAfterMinutes,
                intervalMinutes = interval,
                minIntervalMinutes = swimSchedule.minIntervalMinutes,
                maxIntervalMinutes = swimSchedule.maxIntervalMinutes,
                noCarbFirstMinutes = swimSchedule.noCarbFirstMinutes,
                noCarbLastMinutes = swimSchedule.noCarbLastMinutes,
                firstIntakeMinutes = firstIntake,
                waterAtStopsOnly = swimSchedule.windowsApplyToAllIntakes,
                maxWaterMlPerHour = rules.maxWaterMlPerHour,
                maxReplacementOfSweat = parameters.hydration.maxReplacementFractionOfSweat,
                sweatBands = sweatBands(water.bands),
                withoutTemperatureMlPerHour = water.withoutTemperatureMlPerHour,
                wetsuitFromCelsius = water.wetsuitFromCelsius,
                wetsuitMinSweatMlPerHour = water.wetsuitMinSweatRateMlPerHour,
                warmWaterAboveCelsius = water.warmWaterAboveCelsius,
                wetsuitWarmWaterAboveCelsius = water.wetsuitWarmWaterAboveCelsius,
                beforeMealAndWaterFromMinutes = rules.beforeMealAndWaterFromMinutes,
                snack = rules.beforeCarbSnack?.let {
                    Snack(it.fromMinutes, it.minCarbGrams, it.maxCarbGrams, it.withinMinutesBefore)
                },
                afterThirstAndMealFromMinutes = rules.afterThirstAndMealFromMinutes,
                maxCarbsPerIntakeGrams = rules.maxCarbsPerIntakeGrams,
                maxWaterPerIntakeMl = rules.maxWaterPerIntakeMl
            )
        }

        /** Paliers du moteur avec leurs deux bornes (la borne basse est la borne haute du palier précédent). */
        internal fun sweatBands(bands: List<WaterSweatBand>): List<SweatBand> = bands.mapIndexed { index, band ->
            val previous = bands.getOrNull(index - 1)
            SweatBand(
                lowerCelsius = previous?.upToCelsius,
                lowerInclusive = previous != null && !previous.upToInclusive,
                upperCelsius = band.upToCelsius,
                upperInclusive = band.upToCelsius != null && band.upToInclusive,
                mlPerHour = band.sweatRateMlPerHour
            )
        }

        private fun cycling(parameters: EngineParameters): Cycling = with(parameters.cycling) {
            val shares = carbShareByIntensityFactor.points
            // Ticket 097 : premier et dernier paliers de la table de plafond (sans table, paramètres anciens : 0 h).
            val capPoints = softCapByDurationHours?.points.orEmpty()
            val shortCapUpToHours = capPoints.firstOrNull()?.x ?: 0.0
            val longCapFromHours = (trainedGutSoftCapByDurationHours?.points ?: capPoints).lastOrNull()?.x ?: 0.0
            Cycling(
                kcalPerKj = kcalPerMechanicalKj,
                kcalPerGramCarb = kcalPerGramCarb,
                lowIntensityFactor = shares.first().x,
                lowCarbShare = shares.first().y,
                highIntensityFactor = shares.last().x,
                highCarbShare = shares.last().y,
                replacementAt1h = replacementFactorByDurationHours.valueAt(1.0),
                replacementAt2h = replacementFactorByDurationHours.valueAt(2.0),
                replacementAt4h = replacementFactorByDurationHours.valueAt(4.0),
                softCapGramsPerHour = softCapGramsPerHour,
                shortCapGramsPerHour = softCapAt(shortCapUpToHours, trainedGut = false),
                shortCapUpToMinutes = shortCapUpToHours * MINUTES_PER_HOUR,
                longCapGramsPerHour = softCapAt(longCapFromHours, trainedGut = false),
                longCapFromMinutes = longCapFromHours * MINUTES_PER_HOUR,
                trainedGutCapGramsPerHour = softCapAt(longCapFromHours, trainedGut = true),
                example = cyclingExample(parameters)
            )
        }

        private fun cyclingExample(parameters: EngineParameters): CyclingExample? {
            // Ticket 110 : par la porte d'entrée du moteur, comme une séance (eau et sodium avec les valeurs par défaut).
            val input = SessionInput(
                sport = Sport.CYCLING,
                intensity = SessionIntensity.Power.ByIntensityFactor(
                    EXAMPLE_INTENSITY_FACTOR,
                    ftpWatts = EXAMPLE_FTP_WATTS
                ),
                durationMinutes = EXAMPLE_DURATION_MINUTES
            )
            val result = SessionEngine(parameters).calculate(input)
            return (result as? EngineResult.Success)?.value?.carbs?.values?.let {
                CyclingExample(
                    ftpWatts = EXAMPLE_FTP_WATTS,
                    durationMinutes = EXAMPLE_DURATION_MINUTES,
                    intensityFactor = EXAMPLE_INTENSITY_FACTOR,
                    gramsPerHour = it.targetGramsPerHour,
                    totalGrams = it.totalGrams
                )
            }
        }

        private fun perceived(parameters: EngineParameters): Perceived = with(parameters.perceivedEffort) {
            val matrix = carbsByDurationAndIntensity
            // Plus longue durée de la grille où aucune ligne ne demande de glucides (≤ 30 min par défaut).
            val noIntakeHours = matrix.durationsHours.sorted()
                .takeWhile { hours -> matrix.rows.all { it.gramsPerHourByDurationHours.valueAt(hours) <= 0.0 } }
                .lastOrNull() ?: 0.0
            Perceived(
                noIntakeUpToMinutes = noIntakeHours * MINUTES_PER_HOUR,
                tempoAt2hGramsPerHour = minOf(
                    matrix.valueAt(2.0, rpeByLevel.getValue(IntensityLevel.TEMPO)),
                    softCapGramsPerHour
                ),
                raceAt4hGramsPerHour = minOf(
                    matrix.valueAt(4.0, rpeByLevel.getValue(IntensityLevel.RACE)),
                    softCapGramsPerHour
                ),
                softCapGramsPerHour = softCapGramsPerHour,
                elevationMetersPerEffortKm = elevationGainMetersPerEffortKm,
                defaultEffortSpeedKmPerHour = defaultEffortSpeedKmPerHour
            )
        }

        /** Abscisse du palier où le facteur vaut exactement 1, s'il existe. */
        private fun PiecewiseLinearTable.neutralX(): Double? = points.firstOrNull { it.y == 1.0 }?.x

        private fun hydration(parameters: EngineParameters): Hydration = with(parameters.hydration) {
            Hydration(
                lightSweatMlPerHour = baseSweatRateMlPerHourByProfile.getValue(SweatProfile.LIGHT),
                mediumSweatMlPerHour = baseSweatRateMlPerHourByProfile.getValue(SweatProfile.MEDIUM),
                heavySweatMlPerHour = baseSweatRateMlPerHourByProfile.getValue(SweatProfile.HEAVY),
                referenceTemperatureCelsius = temperatureSweatFactor.neutralX() ?: defaultTemperatureCelsius,
                referenceHumidityPercent = humiditySweatFactor.neutralX() ?: defaultRelativeHumidityPercent,
                defaultTemperatureCelsius = defaultTemperatureCelsius,
                defaultHumidityPercent = defaultRelativeHumidityPercent,
                allowedBodyMassLoss = allowedBodyMassLossFraction,
                maxReplacementOfSweat = maxReplacementFractionOfSweat,
                minWaterMlPerHour = minWaterMlPerHour,
                maxWaterMlPerHour = maxWaterMlPerHour,
                sweatSodiumMgPerLiter = sodiumMgPerLiterBySaltiness.getValue(defaultSweatSaltiness),
                minSodiumMgPerHour = minSodiumMgPerHour,
                maxSodiumMgPerHour = maxSodiumMgPerHour
            )
        }
    }
}

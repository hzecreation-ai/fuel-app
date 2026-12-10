package app.fuel.domain.golden

import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.WaterVenue
import kotlin.math.nextDown
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Liste des cas du corpus figé (ticket 109) : grilles déterministes par famille, cas de référence, saisies erronées,
 * paramètres enregistrés v1 à v7 et tirage à graine fixe ([SEED]). Ne sert qu'au générateur : le test de comparaison
 * relit le fichier, jamais cette liste. La modifier n'a donc aucun effet sans régénération (décision écrite).
 */
object GoldenCaseFactory {
    /** Graine du tirage pseudo-aléatoire (famille `random`). */
    const val SEED: Long = 20_261_208L

    /** Nombre de cas tirés au sort. */
    const val RANDOM_COUNT = 1_000

    /** Nombre de cas `random` dont la composition et l'échéancier sont figés (CA4 : au moins 50). */
    const val RANDOM_COMPOSITION = 60

    /**
     * Sports du corpus v7, figés (ticket 084-c) : la natation ajoutée au catalogue ne doit changer ni les cas v7 ni le
     * tirage à graine fixe (`pick(Sport.entries)` aurait décalé toute la suite).
     */
    val V7_SPORTS: List<Sport> = listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL)

    private val FTPS = listOf(150.0, 210.0, 320.0)
    private val LEVELS = IntensityLevel.entries
    private val RPES = (1..10).toList()

    /** Durées de la famille `durations` (min) : liste du ticket et bornes exactes des tables. */
    val DURATIONS: List<Double> = listOf(
        1.0, 30.0, 45.0, 75.0, 90.0, 150.0, 360.0, 1_440.0, 2_880.0,
        // Plafond vélo selon la durée (1 h 15, 2 h, 2 h 30) et table de remplacement (0,5 h … 6 h).
        60.0, 120.0, 180.0, 240.0, 300.0,
        // Matrice sans capteur (paliers 0,75 h et 6 h atteints ci-dessus) : juste au-dessus et au-dessous.
        29.0, 31.0, 361.0,
        // Sortie < 60 min de HydrationRhythm (v3 à v5), maximum vélo avec puissance (24 h), maximum général (48 h).
        59.0, 61.0, 1_441.0, 2_879.0
    )

    fun all(): List<GoldenCase> {
        val cases = mutableListOf<GoldenCase>()
        fun add(
            family: String,
            request: SessionRequest,
            note: String = "",
            parameters: String = GoldenParameters.DEFAULT
        ) {
            val index = cases.count { it.family == family } + 1
            cases += GoldenCase("$family-${index.toString().padStart(4, '0')}", family, note, parameters, request)
        }
        gridCyclingPower().forEach { add(GoldenFamilies.GRID_CYCLING_POWER, it) }
        gridPerceived(Sport.CYCLING).forEach { add(GoldenFamilies.GRID_CYCLING_PERCEIVED, it) }
        gridPerceived(Sport.RUNNING).forEach { add(GoldenFamilies.GRID_RUNNING, it) }
        runningWithPowerModes().forEach {
            add(GoldenFamilies.GRID_RUNNING, it, "IF sur la course : méthode sans capteur")
        }
        gridTrail().forEach { add(GoldenFamilies.GRID_TRAIL, it) }
        durations().forEach { add(GoldenFamilies.DURATIONS, it) }
        weather().forEach { (request, note) -> add(GoldenFamilies.WEATHER, request, note) }
        profiles().forEach { add(GoldenFamilies.PROFILES, it) }
        reference().forEach { (request, note, parameters) -> add(GoldenFamilies.REFERENCE, request, note, parameters) }
        invalid().forEach { (request, note) -> add(GoldenFamilies.INVALID, request, note) }
        for (version in GoldenParameters.VERSIONS) {
            paramsSelection().forEach { add(GoldenFamilies.params(version), it, parameters = "v$version") }
        }
        randomCases().forEach { add(GoldenFamilies.RANDOM, it) }
        return withStorageVariants(cases).let(::withComposition)
    }

    // --- Grilles ---

    private fun power(
        minutes: Double?,
        ftp: Double?,
        intensityFactor: Double? = null,
        averagePower: Double? = null,
        vi: Double? = null,
        joules: Double? = null,
        trainedGut: Boolean = false
    ) = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = if (averagePower != null) IntensityMode.POWER_VI else IntensityMode.IF,
        durationMinutes = minutes,
        ftpWatts = ftp,
        intensityFactor = intensityFactor,
        averagePowerWatts = averagePower,
        variabilityIndex = vi,
        plannedWorkJoules = joules,
        trainedGut = trainedGut
    )

    private fun perceived(sport: Sport, minutes: Double?, rpe: Int? = null, level: IntensityLevel? = null) =
        SessionRequest(
            sport = sport,
            intensityMode = if (level != null) IntensityMode.LEVEL else IntensityMode.RPE,
            durationMinutes = minutes,
            rpe = rpe,
            level = level
        )

    /**
     * Vélo avec puissance : IF (0,50 / 0,70 / 0,85 / 1,00, bornes de la table 0,40 / 1,05 / 1,20 / 1,50), Pmoy + VI
     * (VI absent / 1,00 / 1,05 / 1,15), FTP 150 / 210 / 320 W, sans / avec travail prévu cohérent / incohérent,
     * intestin entraîné non / oui.
     */
    private fun gridCyclingPower(): List<SessionRequest> {
        val result = mutableListOf<SessionRequest>()
        val minutesByIf = listOf(60.0, 180.0)
        for (ftp in FTPS) {
            for (intensityFactor in listOf(0.40, 0.50, 0.70, 0.85, 1.00, 1.05, 1.20, 1.50)) {
                for (minutes in minutesByIf) {
                    for (work in listOf(null, 1.0, 0.4)) {
                        for (trainedGut in listOf(false, true)) {
                            val joules = work?.let { intensityFactor * ftp * minutes * 60.0 * it }
                            result +=
                                power(
                                    minutes,
                                    ftp,
                                    intensityFactor = intensityFactor,
                                    joules = joules,
                                    trainedGut = trainedGut
                                )
                        }
                    }
                }
            }
            for (share in listOf(0.55, 0.75, 0.95)) {
                for (vi in listOf(null, 1.00, 1.05, 1.15)) {
                    for (work in listOf(null, 1.0)) {
                        for (trainedGut in listOf(false, true)) {
                            val averagePower = round(share * ftp, 1)
                            val joules = work?.let { averagePower * 150.0 * 60.0 }
                            result +=
                                power(
                                    150.0,
                                    ftp,
                                    averagePower = averagePower,
                                    vi = vi,
                                    joules = joules,
                                    trainedGut = trainedGut
                                )
                        }
                    }
                }
            }
        }
        return result
    }

    /** Ressenti : RPE 1 à 10 et les 5 niveaux, sur 45 min, 1 h 30, 3 h et 5 h, intestin entraîné non / oui. */
    private fun gridPerceived(sport: Sport): List<SessionRequest> {
        val result = mutableListOf<SessionRequest>()
        for (minutes in listOf(45.0, 90.0, 180.0, 300.0)) {
            for (trainedGut in listOf(false, true)) {
                RPES.forEach { result += perceived(sport, minutes, rpe = it).copy(trainedGut = trainedGut) }
                LEVELS.forEach { result += perceived(sport, minutes, level = it).copy(trainedGut = trainedGut) }
            }
        }
        return result
    }

    /** Modes avec puissance sur la course : la méthode sans capteur s'applique (`usesPower` faux). */
    private fun runningWithPowerModes(): List<SessionRequest> = listOf(
        SessionRequest(Sport.RUNNING, IntensityMode.IF, 90.0, ftpWatts = 210.0, intensityFactor = 0.8),
        SessionRequest(Sport.RUNNING, IntensityMode.IF, 90.0, ftpWatts = 210.0, intensityFactor = 0.8, rpe = 7),
        SessionRequest(Sport.RUNNING, IntensityMode.POWER_VI, 120.0, ftpWatts = 250.0, averagePowerWatts = 200.0)
    )

    /**
     * Trail : RPE et niveaux ; parcours normal (25 km, 1 200 m), D+ absent, très court (1 km, 0 m), très long (170 km,
     * 10 000 m), avec et sans durée.
     */
    private fun gridTrail(): List<SessionRequest> {
        val courses = listOf(25.0 to 1_200.0, 25.0 to null, 1.0 to 0.0, 170.0 to 10_000.0)
        val result = mutableListOf<SessionRequest>()
        for ((distance, gain) in courses) {
            for (minutes in listOf(null, 240.0)) {
                RPES.forEach {
                    result +=
                        perceived(Sport.TRAIL, minutes, rpe = it).copy(distanceKm = distance, elevationGainM = gain)
                }
                LEVELS.forEach {
                    result +=
                        perceived(Sport.TRAIL, minutes, level = it).copy(distanceKm = distance, elevationGainM = gain)
                }
            }
        }
        // Durée seule (sans parcours).
        LEVELS.forEach { result += perceived(Sport.TRAIL, 180.0, level = it) }
        return result
    }

    /** Chaque sport à une intensité moyenne (vélo : IF 0,70 et niveau Tempo), sur toutes les [DURATIONS]. */
    private fun durations(): List<SessionRequest> = DURATIONS.flatMap { minutes ->
        listOf(
            power(minutes, 210.0, intensityFactor = 0.70),
            perceived(Sport.CYCLING, minutes, level = IntensityLevel.TEMPO),
            perceived(Sport.RUNNING, minutes, level = IntensityLevel.TEMPO),
            perceived(Sport.TRAIL, minutes, rpe = 5)
        )
    }

    /** Une séance de 2 h par sport (méthode courante de chacun). */
    private fun mid(sport: Sport): SessionRequest = when (sport) {
        Sport.CYCLING -> power(120.0, 250.0, intensityFactor = 0.75)
        Sport.RUNNING -> perceived(sport, 120.0, level = IntensityLevel.TEMPO)
        Sport.TRAIL -> perceived(sport, 120.0, rpe = 6).copy(distanceKm = 18.0, elevationGainM = 900.0)
        Sport.SWIMMING -> swim(120.0, WaterVenue.OPEN_WATER, feedSupport = true)
    }

    /**
     * Météo : absente, froid (−20, −5, 5 °C), tempéré, chaud (30 °C / 70 %), très chaud (38 °C / 40 %), bornes (50 °C,
     * 0 et 100 %) ; pic de la prévision absent, plus chaud que la moyenne, humide, doux (BUG-033).
     */
    private fun weather(): List<Pair<SessionRequest, String>> {
        val conditions: List<Pair<Double?, Double?>> = listOf(
            null to null,
            null to 80.0,
            12.0 to null,
            -20.0 to 50.0,
            -5.0 to 60.0,
            5.0 to 80.0,
            15.0 to 50.0,
            22.0 to 40.0,
            24.0 to 50.0,
            27.0 to 70.0,
            30.0 to 70.0,
            38.0 to 40.0,
            50.0 to 0.0,
            35.0 to 100.0
        )
        val peaks: List<Triple<Double?, Double?, String>> = listOf(
            Triple(null, null, "sans pic"),
            Triple(31.0, 40.0, "pic chaud 31 °C / 40 %"),
            Triple(28.0, 75.0, "pic humide 28 °C / 75 %"),
            Triple(26.0, 90.0, "pic doux 26 °C / 90 %"),
            Triple(45.0, null, "pic 45 °C sans humidité")
        )
        val result = mutableListOf<Pair<SessionRequest, String>>()
        for (sport in V7_SPORTS) {
            for ((temperature, humidity) in conditions) {
                for ((peakT, peakH, note) in peaks) {
                    // Le pic n'a de sens qu'avec une moyenne connue ; sans température, un seul cas sans pic.
                    if (temperature == null && peakT != null) continue
                    result += mid(sport).copy(
                        temperatureCelsius = temperature,
                        relativeHumidityPercent = humidity,
                        peakTemperatureCelsius = peakT,
                        peakRelativeHumidityPercent = peakH
                    ) to note
                }
            }
        }
        return result
    }

    /** Profils de sudation (absent + 3) × poids (absent, 50, 95, bornes 30 / 200, 130 kg) × intestin entraîné. */
    private fun profiles(): List<SessionRequest> {
        val result = mutableListOf<SessionRequest>()
        for (sport in V7_SPORTS) {
            for (profile in listOf(null) + SweatProfile.entries) {
                for (weight in listOf(null, 50.0, 95.0, 30.0, 200.0, 130.0)) {
                    for (trainedGut in listOf(false, true)) {
                        result += mid(sport).copy(
                            durationMinutes = 210.0,
                            temperatureCelsius = 26.0,
                            relativeHumidityPercent = 60.0,
                            sweatProfile = profile,
                            bodyMassKg = weight,
                            trainedGut = trainedGut
                        )
                    }
                }
            }
        }
        return result
    }

    // --- Cas de référence ---

    private fun reference(): List<Triple<SessionRequest, String, String>> {
        val d = GoldenParameters.DEFAULT
        val cal1 = power(85.0, 210.0, intensityFactor = 0.70)
        val bug001 = "BUG-001, CyclingCarbCalculatorTest « planned work consistency tolerance » et QA V-J06"
        val longRide = power(180.0, 300.0, intensityFactor = 0.76)
        val run5h = perceived(Sport.RUNNING, 300.0, level = IntensityLevel.RACE)
        val bug033 = perceived(Sport.RUNNING, 240.0, level = IntensityLevel.TEMPO).copy(
            temperatureCelsius = 24.0,
            relativeHumidityPercent = 50.0,
            sweatProfile = SweatProfile.MEDIUM,
            bodyMassKg = 70.0
        )
        val bug033Test = "HydrationCalculatorTest « hottest hour of the forecast triggers the heat warning »"
        return listOf(
            Triple(cal1, "CAL-1 CA2 : FTP 210 W, 1 h 25, IF 0,70 ⇒ 35 g/h (architecture § 6.1)", d),
            Triple(cal1.copy(plannedWorkJoules = 147.0 * 5_100.0), "$bug001 : travail cohérent", d),
            Triple(cal1.copy(plannedWorkJoules = 154.0 * 5_100.0), "$bug001 : + 4,8 %, sans avertissement", d),
            Triple(cal1.copy(plannedWorkJoules = 155.0 * 5_100.0), "$bug001 : + 5,4 %, avertissement", d),
            Triple(cal1.copy(plannedWorkJoules = 70.0 * 5_100.0), "$bug001 : seuil bas accepté", d),
            Triple(cal1.copy(plannedWorkJoules = 69.0 * 5_100.0), "$bug001 : sous le seuil bas, avertissement", d),
            Triple(cal1.copy(plannedWorkJoules = 315.0 * 5_100.0), "$bug001 : 1,5 × FTP pile, accepté", d),
            Triple(cal1.copy(plannedWorkJoules = 316.0 * 5_100.0), "$bug001 : au-delà de 1,5 × FTP, erreur", d),
            Triple(cal1.copy(plannedWorkJoules = 10.0e6), "$bug001 : 10 MJ, erreur", d),
            Triple(cal1.copy(plannedWorkJoules = 50_000.0), "$bug001 : 50 kJ, avertissement", d),
            Triple(power(1.0, 210.0, intensityFactor = 0.70), "BUG-003 : durée minimale 1 min (vélo)", d),
            Triple(perceived(Sport.RUNNING, 1.0, rpe = 10), "BUG-003 : durée minimale 1 min (course)", d),
            Triple(perceived(Sport.RUNNING, 0.5, rpe = 10), "BUG-003 : 0,5 min ⇒ DURATION_TOO_SHORT", d),
            Triple(perceived(Sport.RUNNING, 1.0.nextDown(), rpe = 10), "BUG-003 : juste sous 1 min", d),
            Triple(
                power(85.0, 210.0, intensityFactor = 2.0).copy(temperatureCelsius = 60.0),
                "BUG-013 : SessionQaTest QA-E02, erreurs glucides et eau/sodium ensemble",
                d
            ),
            Triple(bug033, "BUG-033 : moyenne 24 °C / 50 %, sans pic ($bug033Test)", d),
            Triple(
                bug033.copy(peakTemperatureCelsius = 31.0, peakRelativeHumidityPercent = 40.0),
                "BUG-033 : pic 31 °C / 40 % ⇒ chaleur",
                d
            ),
            Triple(
                bug033.copy(peakTemperatureCelsius = 28.0, peakRelativeHumidityPercent = 75.0),
                "BUG-033 : pic humide 28 °C / 75 % ⇒ chaleur",
                d
            ),
            Triple(
                bug033.copy(peakTemperatureCelsius = 26.0, peakRelativeHumidityPercent = 90.0),
                "BUG-033 : pic doux 26 °C / 90 %, sans chaleur",
                d
            ),
            Triple(
                power(60.0, 300.0, intensityFactor = 0.95),
                "BUG-172 : SessionCarbsSoftCapAppTest, vélo 1 h plafonné à 60 g/h",
                d
            ),
            Triple(run5h, "BUG-172 : SessionCarbsSoftCapAppTest, course 5 h niveau Course, plafond 90 g/h", d),
            Triple(
                perceived(Sport.CYCLING, 60.0, level = IntensityLevel.TEMPO),
                "BUG-172 : SessionCarbsSoftCapAppTest, vélo sans capteur, plafond 90 g/h",
                d
            ),
            Triple(longRide, "TrainedGutTest : 3 h IF 0,76 FTP 300 W ⇒ 90 g/h", d),
            Triple(longRide.copy(trainedGut = true), "TrainedGutTest : intestin entraîné ⇒ 120 g/h", d),
            Triple(run5h.copy(trainedGut = true), "TrainedGutTest : la course ignore l'intestin entraîné", d),
            Triple(longRide, "TrainedGutTest : paramètres v6, plafond fixe 120 g/h (101,57 g/h)", "v6")
        )
    }

    // --- Saisies erronées ---

    private fun invalid(): List<Pair<SessionRequest, String>> {
        val ride = power(90.0, 210.0, intensityFactor = 0.70)
        val pv = power(90.0, 210.0, averagePower = 150.0, vi = 1.05)
        val run = perceived(Sport.RUNNING, 90.0, rpe = 5)
        val trail = perceived(Sport.TRAIL, null, rpe = 5).copy(distanceKm = 25.0, elevationGainM = 1_200.0)
        val bug013 = "erreurs cumulées glucides + eau/sodium (BUG-013)"
        return listOf(
            ride.copy(intensityFactor = 0.0) to "IF 0",
            ride.copy(intensityFactor = -0.5) to "IF négatif",
            ride.copy(intensityFactor = 1.51) to "IF au-delà du maximum (1,5)",
            ride.copy(intensityFactor = 1.6) to "IF > maximum de l'hydratation : intensité neutre",
            ride.copy(intensityFactor = null) to "IF absent",
            ride.copy(variabilityIndex = 0.99) to "VI < 1 avec l'IF",
            ride.copy(variabilityIndex = 2.01) to "VI au-delà du maximum avec l'IF",
            pv.copy(averagePowerWatts = 0.0) to "Pmoy 0 (intensité neutre de fallbackIntensity)",
            pv.copy(averagePowerWatts = -50.0) to "Pmoy négative",
            pv.copy(averagePowerWatts = null) to "Pmoy absente",
            pv.copy(variabilityIndex = 0.9) to "VI < 1 en Pmoy + VI",
            pv.copy(variabilityIndex = 2.5) to "VI au-delà du maximum en Pmoy + VI",
            pv.copy(averagePowerWatts = 400.0) to "Pmoy × VI au-delà de 1,5 × FTP",
            ride.copy(ftpWatts = null) to "FTP absente en mode puissance",
            pv.copy(ftpWatts = null) to "FTP absente en Pmoy + VI",
            ride.copy(ftpWatts = 49.0) to "FTP sous le minimum",
            ride.copy(ftpWatts = 601.0) to "FTP au-delà du maximum",
            ride.copy(durationMinutes = null) to "durée absente (vélo avec puissance)",
            run.copy(durationMinutes = null) to "durée absente (course)",
            perceived(Sport.CYCLING, null, level = IntensityLevel.EASY) to "durée absente (vélo sans capteur)",
            ride.copy(durationMinutes = 0.0) to "durée 0 (vélo)",
            ride.copy(durationMinutes = -30.0) to "durée négative (vélo)",
            ride.copy(durationMinutes = 1_441.0) to "durée au-delà de 24 h (vélo avec puissance)",
            ride.copy(durationMinutes = 0.5) to "durée 0,5 min (vélo) : trop courte pour l'hydratation",
            run.copy(durationMinutes = 0.0) to "durée 0 (course)",
            run.copy(durationMinutes = -1.0) to "durée négative (course)",
            run.copy(durationMinutes = 2_881.0) to "durée au-delà de 48 h (course)",
            ride.copy(plannedWorkJoules = 0.0) to "travail prévu 0",
            ride.copy(plannedWorkJoules = -1.0) to "travail prévu négatif",
            run.copy(rpe = 0) to "RPE 0",
            run.copy(rpe = 11) to "RPE 11",
            run.copy(rpe = -3) to "RPE négatif",
            run.copy(rpe = null) to "RPE absent en mode RPE",
            perceived(Sport.RUNNING, 90.0, level = null).copy(intensityMode = IntensityMode.LEVEL) to
                "niveau absent en mode niveau : Facile par défaut (accepté)",
            run.copy(relativeHumidityPercent = 101.0) to "humidité > 100 %",
            run.copy(relativeHumidityPercent = -1.0) to "humidité négative",
            run.copy(temperatureCelsius = -21.0) to "température sous −20 °C",
            run.copy(temperatureCelsius = 51.0) to "température au-delà de 50 °C",
            run.copy(temperatureCelsius = 25.0, peakTemperatureCelsius = 60.0) to "pic de température hors bornes",
            run.copy(temperatureCelsius = 25.0, peakRelativeHumidityPercent = 120.0) to "pic d'humidité hors bornes",
            run.copy(bodyMassKg = 0.0) to "poids 0",
            run.copy(bodyMassKg = -70.0) to "poids négatif",
            run.copy(bodyMassKg = 29.0) to "poids sous le minimum",
            run.copy(bodyMassKg = 201.0) to "poids au-delà du maximum",
            perceived(Sport.TRAIL, null, rpe = 5) to "trail sans durée ni parcours",
            trail.copy(elevationGainM = null) to "distance sans D+ : D+ = 0 m (accepté)",
            trail.copy(distanceKm = null) to "D+ sans distance, sans durée",
            trail.copy(distanceKm = 0.0) to "distance 0",
            trail.copy(distanceKm = -5.0) to "distance négative",
            trail.copy(distanceKm = 501.0) to "distance au-delà du maximum",
            trail.copy(elevationGainM = -10.0) to "D+ négatif",
            trail.copy(elevationGainM = 30_001.0) to "D+ au-delà du maximum",
            trail.copy(distanceKm = 0.0, durationMinutes = 180.0) to "distance 0 avec une durée saisie",
            trail.copy(distanceKm = 400.0, elevationGainM = 25_000.0) to "parcours estimé au-delà de 48 h",
            ride.copy(intensityFactor = 2.0, temperatureCelsius = 60.0) to "$bug013 : IF 2 et 60 °C",
            run.copy(rpe = 11, relativeHumidityPercent = 120.0) to "$bug013 : RPE 11 et humidité 120 %",
            ride.copy(ftpWatts = null, bodyMassKg = 10.0) to "$bug013 : FTP absente et poids 10 kg",
            ride.copy(
                intensityFactor = 0.0,
                temperatureCelsius = -30.0,
                relativeHumidityPercent = 150.0,
                bodyMassKg = 300.0
            ) to
                "$bug013 : IF 0, −30 °C, 150 %, 300 kg",
            pv.copy(averagePowerWatts = 0.0, temperatureCelsius = 55.0) to
                "$bug013 : Pmoy 0 (intensité neutre) et 55 °C",
            trail.copy(distanceKm = 0.0, durationMinutes = 60.0, temperatureCelsius = 70.0) to
                "$bug013 : distance 0 et 70 °C",
            ride.copy(
                durationMinutes = 0.0,
                temperatureCelsius = 60.0
            ) to "$bug013 : durée 0 et 60 °C (doublon retiré)",
            run.copy(rpe = 0, bodyMassKg = 0.0, relativeHumidityPercent = -5.0) to
                "$bug013 : RPE 0, poids 0, humidité −5 %",
            ride.copy(durationMinutes = 2_000.0, temperatureCelsius = 80.0) to
                "$bug013 : vélo au-delà de 24 h et 80 °C (hydratation acceptant 48 h)",
            ride.copy(intensityFactor = 1.6, temperatureCelsius = 51.0) to
                "$bug013 : IF 1,6 (neutre pour l'eau) et 51 °C"
        )
    }

    // --- Paramètres enregistrés v1 à v7 ---

    /**
     * Sélection rejouée avec chaque jeu de paramètres anciens : vélo avec puissance long et intense (le bloc v6 n'a
     * pas de plafond selon la durée), intestin entraîné (courbe v7 d'origine), ressenti, trail, météo, sorties
     * courtes (< 60 min : plan de boisson v3 à v5).
     */
    fun paramsSelection(): List<SessionRequest> {
        val result = mutableListOf<SessionRequest>()
        for ((minutes, intensityFactor) in listOf(
            60.0 to 0.95,
            120.0 to 0.85,
            180.0 to 0.76,
            300.0 to 0.85,
            600.0 to 0.80
        )) {
            result += power(minutes, 300.0, intensityFactor = intensityFactor)
            result += power(minutes, 300.0, intensityFactor = intensityFactor, trainedGut = true)
        }
        result += power(85.0, 210.0, intensityFactor = 0.70)
        result += power(150.0, 260.0, averagePower = 200.0, vi = 1.08)
        result += power(240.0, 250.0, intensityFactor = 0.72, joules = 0.72 * 250.0 * 240.0 * 60.0)
        result += power(45.0, 210.0, intensityFactor = 0.80)
        for (level in LEVELS) result += perceived(Sport.RUNNING, 150.0, level = level)
        for (rpe in listOf(2, 5, 8)) result += perceived(Sport.CYCLING, 200.0, rpe = rpe)
        result += perceived(Sport.RUNNING, 40.0, level = IntensityLevel.THRESHOLD)
        result += perceived(Sport.RUNNING, 25.0, rpe = 9)
        result += perceived(Sport.TRAIL, null, rpe = 6).copy(distanceKm = 42.0, elevationGainM = 2_500.0)
        result +=
            perceived(Sport.TRAIL, 360.0, level = IntensityLevel.EASY).copy(distanceKm = 42.0, elevationGainM = 2_500.0)
        result += perceived(Sport.TRAIL, 600.0, rpe = 4)
        result +=
            mid(
                Sport.CYCLING
            ).copy(temperatureCelsius = 32.0, relativeHumidityPercent = 65.0, sweatProfile = SweatProfile.HEAVY)
        result += mid(Sport.RUNNING).copy(temperatureCelsius = 5.0, relativeHumidityPercent = 80.0, bodyMassKg = 55.0)
        result +=
            mid(
                Sport.TRAIL
            ).copy(temperatureCelsius = 24.0, peakTemperatureCelsius = 31.0, peakRelativeHumidityPercent = 40.0)
        result += mid(Sport.RUNNING).copy(sweatProfile = SweatProfile.LIGHT, bodyMassKg = 95.0)
        result += power(1_440.0, 200.0, intensityFactor = 0.60)
        result += perceived(Sport.RUNNING, 2_880.0, level = IntensityLevel.VERY_EASY)
        result += power(90.0, 210.0, intensityFactor = 1.6)
        result += perceived(Sport.RUNNING, 90.0, rpe = 11)
        return result
    }

    // --- Tirage à graine fixe ---

    private fun randomCases(): List<SessionRequest> {
        val random = Random(SEED)
        fun chance(p: Double) = random.nextDouble() < p
        fun between(from: Double, to: Double, decimals: Int) = round(from + random.nextDouble() * (to - from), decimals)
        fun <T> pick(values: List<T>): T = values[random.nextInt(values.size)]
        val edgeDurations =
            listOf(1.0, 29.0, 30.0, 45.0, 59.0, 60.0, 75.0, 90.0, 120.0, 150.0, 180.0, 360.0, 1_440.0, 2_880.0)
        return List(RANDOM_COUNT) {
            val sport = pick(V7_SPORTS)
            val modes = if (sport.supportsPower) {
                IntensityMode.entries
            } else {
                listOf(
                    IntensityMode.RPE,
                    IntensityMode.LEVEL
                )
            }
            val mode = if (!sport.supportsPower && chance(0.03)) IntensityMode.IF else pick(modes)
            val usesPower = sport.supportsPower && mode in SessionRequest.POWER_MODES
            val maxMinutes = if (usesPower) 1_440.0 else 2_880.0
            var minutes: Double? = when {
                chance(0.15) -> pick(edgeDurations.filter { it <= maxMinutes })
                chance(0.1) -> between(1.0, maxMinutes, 2)
                else -> between(20.0, minOf(maxMinutes, 480.0), 0)
            }
            val ftp = if (chance(0.1)) pick(listOf(50.0, 600.0)) else between(120.0, 380.0, 0)
            val vi = if (chance(0.5)) {
                null
            } else if (chance(0.1)) {
                pick(listOf(1.0, 2.0))
            } else {
                between(1.0, 1.3, 2)
            }
            val intensityFactor = if (chance(0.1)) pick(listOf(0.3, 1.05, 1.5)) else between(0.45, 1.1, 2)
            val averagePower = round(intensityFactor * ftp / (vi ?: 1.0), 0)
            var distance: Double? = null
            var gain: Double? = null
            if (sport.supportsCourseEstimate && chance(0.6)) {
                distance = if (chance(0.1)) pick(listOf(0.5, 500.0)) else between(3.0, 120.0, 1)
                gain = if (chance(0.15)) null else between(0.0, distance * 60.0, 0)
                if (chance(0.6)) minutes = null
            }
            val temperature = if (chance(0.25)) {
                null
            } else if (chance(0.05)) {
                pick(listOf(-20.0, 50.0))
            } else {
                between(-10.0, 42.0, 1)
            }
            val humidity = if (chance(0.25)) null else between(0.0, 100.0, 0)
            val peak = if (temperature == null ||
                chance(0.7)
            ) {
                null
            } else {
                minOf(50.0, round(temperature + between(0.0, 10.0, 1), 1))
            }
            val peakHumidity = if (peak == null || chance(0.3)) null else between(0.0, 100.0, 0)
            val joules = if (usesPower && chance(0.3) && minutes != null) {
                round(averagePower * minutes * 60.0 * between(0.85, 1.1, 2), 0)
            } else {
                null
            }
            SessionRequest(
                sport = sport,
                intensityMode = mode,
                durationMinutes = minutes,
                ftpWatts = if (mode in SessionRequest.POWER_MODES) ftp else null,
                intensityFactor = intensityFactor.takeIf { mode == IntensityMode.IF },
                averagePowerWatts = averagePower.takeIf { mode == IntensityMode.POWER_VI },
                variabilityIndex = vi.takeIf { mode in SessionRequest.POWER_MODES },
                rpe = (1 + random.nextInt(10)).takeIf { mode == IntensityMode.RPE },
                level = pick(LEVELS).takeIf { mode == IntensityMode.LEVEL },
                distanceKm = distance,
                elevationGainM = gain,
                temperatureCelsius = temperature,
                relativeHumidityPercent = humidity,
                sweatProfile = if (chance(0.3)) null else pick(SweatProfile.entries),
                bodyMassKg = if (chance(0.4)) {
                    null
                } else if (chance(0.05)) {
                    pick(listOf(30.0, 200.0))
                } else {
                    between(45.0, 110.0, 1)
                },
                plannedWorkJoules = joules,
                peakTemperatureCelsius = peak,
                peakRelativeHumidityPercent = peakHumidity,
                trainedGut = chance(0.3)
            )
        }
    }

    // --- Natation (corpus v8, ticket 084-c) ---

    /** Graine du tirage de la famille `swim-random` (distincte de [SEED] : le tirage v7 reste intact). */
    const val SWIM_SEED: Long = 20_261_284L

    /** Nombre de cas de natation tirés au sort. */
    const val SWIM_RANDOM_COUNT = 200

    /** Nombre de cas `swim-random` dont la composition et l'échéancier sont figés. */
    const val SWIM_RANDOM_COMPOSITION = 40

    /** Durées de la natation (min) : bornes du 084 (75, 90, 120, 150) et leurs voisines (CA8 du 084-c). */
    val SWIM_DURATIONS: List<Double> =
        listOf(30.0, 60.0, 74.0, 75.0, 89.0, 90.0, 91.0, 120.0, 121.0, 150.0, 151.0, 180.0, 240.0)

    /** Températures de l'eau (°C) : paliers de la table, seuils « eau chaude » (28 / 24 °C) et bornes de saisie. */
    val SWIM_TEMPERATURES: List<Double?> =
        listOf(null, 15.0, 18.0, 21.0, 22.0, 24.0, 24.1, 26.0, 28.0, 28.1, 30.0, 0.0, 40.0)

    /** Situations de nage valides : piscine, eau libre sans puis avec ravitaillement. */
    private val SWIM_SETTINGS: List<Triple<WaterVenue, Boolean, String>> = listOf(
        Triple(WaterVenue.POOL, false, "piscine"),
        Triple(WaterVenue.OPEN_WATER, false, "eau libre sans ravitaillement"),
        Triple(WaterVenue.OPEN_WATER, true, "eau libre avec ravitaillement")
    )

    /**
     * Corpus v8 : **tous les cas v7 à l'identique** (mêmes identifiants, mêmes entrées, même ordre ; vérifié par
     * `GoldenCorpusV8Test`), suivis des familles de la natation.
     */
    fun v8(): List<GoldenCase> {
        val swim = mutableListOf<GoldenCase>()
        fun add(family: String, request: SessionRequest, note: String = "") {
            val index = swim.count { it.family == family } + 1
            swim += GoldenCase(
                "$family-${index.toString().padStart(4, '0')}",
                family,
                note,
                GoldenParameters.DEFAULT,
                request
            )
        }
        swimDurations().forEach { (request, note) -> add(GoldenFamilies.SWIM_DURATIONS, request, note) }
        swimWater().forEach { (request, note) -> add(GoldenFamilies.SWIM_WATER, request, note) }
        swimIntensity().forEach { (request, note) -> add(GoldenFamilies.SWIM_INTENSITY, request, note) }
        swimProfiles().forEach { add(GoldenFamilies.SWIM_PROFILES, it) }
        swimReference().forEach { (request, note) -> add(GoldenFamilies.SWIM_REFERENCE, request, note) }
        swimInvalid().forEach { (request, note) -> add(GoldenFamilies.SWIM_INVALID, request, note) }
        swimRandom().forEach { add(GoldenFamilies.SWIM_RANDOM, it) }
        return all() + withSwimComposition(swim)
    }

    /** Durées de la famille `swim-intake-cap` (ticket 119) : 1 arrêt (91 à 104), 2 arrêts dès 105, et au-delà. */
    val INTAKE_CAP_DURATIONS: List<Double> =
        listOf(91.0, 94.0, 95.0, 100.0, 104.0, 105.0, 120.0, 130.0, 150.0, 151.0, 180.0, 240.0)

    /** Intervalles imposés de la famille `swim-intake-cap` pour 3 h Course, intestin entraîné (CA5 du 119). */
    val INTAKE_CAP_INTERVALS: List<Double> = listOf(20.0, 30.0, 35.0, 40.0, 45.0)

    /**
     * Corpus v9 (ticket 119) : **tous les cas v8 à l'identique** (mêmes identifiants, entrées, ordre ; vérifié par
     * `GoldenCorpusV9Test`), suivis de la famille `swim-intake-cap`, tout entière dans le sous-ensemble composition /
     * échéancier : eau libre avec ravitaillement × [INTAKE_CAP_DURATIONS] × Tempo, Seuil, Course × eau 22 et 30 °C ×
     * intestin entraîné non / oui ; puis les intervalles imposés (clé `scheduleIntervalMinutes`).
     */
    fun v9(): List<GoldenCase> {
        val cases = mutableListOf<GoldenCase>()
        fun add(request: SessionRequest, note: String, interval: Double? = null) {
            val family = GoldenFamilies.SWIM_INTAKE_CAP
            cases += GoldenCase(
                "$family-${(cases.size + 1).toString().padStart(4, '0')}",
                family,
                note,
                GoldenParameters.DEFAULT,
                request,
                composition = true,
                scheduleIntervalMinutes = interval
            )
        }
        val fed = "eau libre avec ravitaillement"
        for (minutes in INTAKE_CAP_DURATIONS) {
            for (level in listOf(IntensityLevel.TEMPO, IntensityLevel.THRESHOLD, IntensityLevel.RACE)) {
                for (temperature in listOf(22.0, 30.0)) {
                    for (gut in listOf(false, true)) {
                        add(
                            swim(
                                minutes,
                                WaterVenue.OPEN_WATER,
                                true,
                                level,
                                temperature = temperature,
                                trainedGut = gut
                            ),
                            fed
                        )
                    }
                }
            }
        }
        val race = swim(180.0, WaterVenue.OPEN_WATER, true, IntensityLevel.RACE, temperature = 22.0, trainedGut = true)
        INTAKE_CAP_INTERVALS.forEach { add(race, "119 CA5 : 3 h Course, intestin entraîné, intervalle imposé", it) }
        for (minutes in listOf(91.0, 94.0)) {
            add(
                swim(minutes, WaterVenue.OPEN_WATER, true, IntensityLevel.THRESHOLD, temperature = 22.0),
                "119 CA7 : Seuil, intervalle imposé de 40 min, aucun arrêt",
                40.0
            )
        }
        return v8() + cases
    }

    /**
     * Séances simples du corpus v10 (ticket 085-c) : **tous les cas v9 à l'identique** (identifiants, entrées, ordre),
     * recalculés par le moteur v10 ; aucune nouvelle famille (le triathlon est dans `multisport.jsonl`,
     * [GoldenMultisportFactory]).
     */
    fun v10(): List<GoldenCase> = v9()

    /** Cas du corpus v11 (ticket 123) : ceux du v10, à l'identique (séances simples inchangées). */
    fun v11(): List<GoldenCase> = v10()

    /** Cas du corpus v12 (ticket 124) : ceux du v11, à l'identique (séances simples inchangées). */
    fun v12(): List<GoldenCase> = v11()

    private fun swim(
        minutes: Double?,
        venue: WaterVenue?,
        feedSupport: Boolean = false,
        level: IntensityLevel = IntensityLevel.TEMPO,
        rpe: Int? = null,
        temperature: Double? = null,
        wetsuit: Boolean = false,
        trainedGut: Boolean = false
    ) = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = if (rpe != null) IntensityMode.RPE else IntensityMode.LEVEL,
        durationMinutes = minutes,
        rpe = rpe,
        level = level.takeIf { rpe == null },
        trainedGut = trainedGut,
        waterVenue = venue,
        waterTemperatureCelsius = temperature,
        wetsuit = wetsuit,
        feedSupport = feedSupport
    )

    /** Chaque situation × [SWIM_DURATIONS] × intestin entraîné, niveau Tempo, sans température. */
    private fun swimDurations(): List<Pair<SessionRequest, String>> = SWIM_SETTINGS.flatMap { (venue, feed, label) ->
        SWIM_DURATIONS.flatMap { minutes ->
            listOf(false, true).map { gut -> swim(minutes, venue, feed, trainedGut = gut) to label }
        }
    }

    /** Chaque situation × [SWIM_TEMPERATURES] × combinaison, 3 h, niveau Tempo. */
    private fun swimWater(): List<Pair<SessionRequest, String>> = SWIM_SETTINGS.flatMap { (venue, feed, label) ->
        SWIM_TEMPERATURES.flatMap { temperature ->
            listOf(false, true).map { wetsuit ->
                swim(180.0, venue, feed, temperature = temperature, wetsuit = wetsuit) to label
            }
        }
    }

    /** Niveaux et RPE 1 à 10 : eau libre avec ravitaillement (1 h 45 et 3 h, intestin entraîné) et piscine 2 h. */
    private fun swimIntensity(): List<Pair<SessionRequest, String>> {
        val result = mutableListOf<Pair<SessionRequest, String>>()
        val fed = "eau libre avec ravitaillement"
        for (minutes in listOf(105.0, 180.0)) {
            for (gut in listOf(false, true)) {
                LEVELS.forEach {
                    result +=
                        swim(minutes, WaterVenue.OPEN_WATER, true, level = it, trainedGut = gut) to fed
                }
                RPES.forEach { result += swim(minutes, WaterVenue.OPEN_WATER, true, rpe = it, trainedGut = gut) to fed }
            }
        }
        LEVELS.forEach { result += swim(120.0, WaterVenue.POOL, level = it) to "piscine" }
        RPES.forEach { result += swim(120.0, WaterVenue.POOL, rpe = it) to "piscine" }
        return result
    }

    /**
     * Profil de sudation (absent + 3) × poids (absent, 50, 95, bornes 30 / 200) × air (absent, 35 °C / 80 %) : la
     * perte dans l'eau ne lit ni l'air, ni le profil, ni le poids (084-b, Q6) ; le poids sert à la perte tolérée.
     */
    private fun swimProfiles(): List<SessionRequest> {
        val result = mutableListOf<SessionRequest>()
        for (profile in listOf(null) + SweatProfile.entries) {
            for (weight in listOf(null, 50.0, 95.0, 30.0, 200.0)) {
                for (air in listOf<Pair<Double?, Double?>>(null to null, 35.0 to 80.0)) {
                    result += swim(180.0, WaterVenue.OPEN_WATER, true, temperature = 26.0).copy(
                        sweatProfile = profile,
                        bodyMassKg = weight,
                        temperatureCelsius = air.first,
                        relativeHumidityPercent = air.second
                    )
                }
            }
        }
        return result
    }

    /** Cas nommés de la fiche 084 (CA3 à CA12, Q3 à Q11) et du 084-c (CA5). */
    private fun swimReference(): List<Pair<SessionRequest, String>> {
        val ow = WaterVenue.OPEN_WATER
        val pool = WaterVenue.POOL
        return listOf(
            swim(60.0, pool) to "084 CA3 : piscine 1 h, rien pendant, conseils avant / après",
            swim(120.0, pool) to "084 CA4 : piscine 2 h, rien pendant, collation dans l'heure avant",
            swim(60.0, ow) to "084 CA6 : eau libre sans ravitaillement 1 h",
            swim(120.0, ow) to "084 CA6 : eau libre sans ravitaillement 2 h, pas d'accompagnateur (Q3)",
            swim(121.0, ow) to "084 CA6 : eau libre sans ravitaillement 2 h 01, accompagnateur (Q3)",
            swim(240.0, ow) to "084 CA6 : eau libre sans ravitaillement 4 h, accompagnateur",
            swim(89.0, ow, true) to "084 CA7 : avec ravitaillement 1 h 29, aucune prise",
            swim(90.0, ow, true) to "084 CA7 : avec ravitaillement 1 h 30 pile, aucune prise",
            swim(91.0, ow, true) to "084 CA7 : avec ravitaillement 1 h 31, prises",
            swim(120.0, ow, true) to "084 CA8 : 2 h Tempo, 45 g/h sous le plafond de 60",
            swim(150.0, ow, true, IntensityLevel.RACE, trainedGut = true) to
                "084 CA8 (Q4) : 2 h 30 pile, intestin entraîné, plafond 60 g/h",
            swim(151.0, ow, true, IntensityLevel.RACE, trainedGut = true) to
                "084 CA8 (Q4) : 2 h 31, intestin entraîné, plafond 90 g/h",
            swim(105.0, ow, true, IntensityLevel.VERY_EASY) to
                "Q5 : Très facile 1 h 45, matrice sans plancher (17,5 g/h)",
            swim(180.0, ow, true, IntensityLevel.RACE) to "084 CA9 : 3 h niveau Course, ≤ 60 g/h",
            swim(180.0, ow, true, IntensityLevel.RACE, trainedGut = true) to
                "084 CA9 : 3 h niveau Course, intestin entraîné, ≤ 90 g/h",
            swim(240.0, ow, true, temperature = 30.0) to "084 CA9 : eau à 30 °C, eau ramenée à 400 mL/h",
            swim(74.0, pool) to "Q8 : collation avant à 74 min, absente",
            swim(75.0, pool) to "Q8 : collation avant à 75 min, présente",
            swim(60.0, pool, temperature = 28.0) to "Q11 : eau à 28 °C, pas d'avertissement",
            swim(60.0, pool, temperature = 28.1) to "Q11 : eau à 28,1 °C, eau chaude",
            swim(60.0, ow, temperature = 24.0, wetsuit = true) to "Q11 : combinaison à 24 °C, pas d'avertissement",
            swim(60.0, ow, temperature = 24.1, wetsuit = true) to "Q11 : combinaison à 24,1 °C, eau chaude",
            swim(60.0, pool).copy(bodyMassKg = 70.0) to "poids saisi : perte tolérée et perte attendue",
            swim(1.0, ow, true) to "durée minimale 1 min",
            SessionRequest(
                Sport.SWIMMING,
                IntensityMode.IF,
                120.0,
                ftpWatts = 210.0,
                intensityFactor = 0.8,
                rpe = 6,
                waterVenue = ow,
                feedSupport = true
            ) to "IF en natation : méthode sans capteur (RPE)",
            swim(120.0, ow, true).copy(distanceKm = 3.0, elevationGainM = 0.0) to "parcours ignoré en natation",
            swim(180.0, ow, true).copy(
                temperatureCelsius = 25.0,
                peakTemperatureCelsius = 35.0,
                peakRelativeHumidityPercent = 60.0
            ) to "pic de chaleur de l'air : sans effet dans l'eau"
        )
    }

    /** Saisies refusées par les contrôles du catalogue (CA2) et erreurs propres à l'eau, seules ou cumulées. */
    private fun swimInvalid(): List<Pair<SessionRequest, String>> {
        val ride = power(90.0, 210.0, intensityFactor = 0.70)
        val run = perceived(Sport.RUNNING, 90.0, rpe = 5)
        val trail = perceived(Sport.TRAIL, 120.0, rpe = 5)
        val noVenue = swim(120.0, null)
        return listOf(
            noVenue to "natation sans lieu de nage",
            noVenue.copy(waterTemperatureCelsius = 20.0, wetsuit = true) to "natation sans lieu, eau saisie",
            swim(120.0, WaterVenue.POOL, feedSupport = true) to "ravitaillement en piscine",
            noVenue.copy(feedSupport = true) to "ravitaillement sans lieu de nage",
            ride.copy(waterVenue = WaterVenue.POOL) to "vélo avec un lieu de nage",
            run.copy(waterVenue = WaterVenue.OPEN_WATER, waterTemperatureCelsius = 99.0) to
                "course avec une eau à 99 °C : refusée, jamais lue",
            trail.copy(feedSupport = true) to "trail avec ravitaillement",
            run.copy(waterVenue = WaterVenue.OPEN_WATER, feedSupport = true) to "course avec eau et ravitaillement",
            run.copy(wetsuit = true) to "course avec la combinaison seule : ignorée (acceptée)",
            swim(120.0, WaterVenue.OPEN_WATER, temperature = -1.0) to "eau sous 0 °C",
            swim(120.0, WaterVenue.OPEN_WATER, temperature = 41.0) to "eau au-delà de 40 °C",
            swim(120.0, WaterVenue.POOL, rpe = 11) to "RPE 11 en natation",
            swim(120.0, WaterVenue.POOL).copy(intensityMode = IntensityMode.RPE, level = null) to "RPE absent",
            swim(0.0, WaterVenue.POOL) to "durée 0 en natation",
            swim(-5.0, WaterVenue.POOL) to "durée négative en natation",
            swim(0.5, WaterVenue.POOL) to "durée 0,5 min : trop courte pour l'hydratation",
            swim(2_881.0, WaterVenue.OPEN_WATER, true) to "durée au-delà de 48 h",
            swim(null, WaterVenue.OPEN_WATER) to "durée absente en natation",
            swim(120.0, WaterVenue.POOL).copy(bodyMassKg = 10.0) to "poids sous le minimum en natation",
            noVenue.copy(
                intensityMode = IntensityMode.RPE,
                rpe = 11,
                level = null,
                bodyMassKg = 10.0,
                feedSupport = true
            ) to
                "cumul : RPE 11, poids 10 kg, sans lieu, ravitaillement (catalogue en dernier)",
            swim(0.0, WaterVenue.POOL, temperature = 45.0, feedSupport = true) to
                "cumul : durée 0, eau à 45 °C, ravitaillement en piscine",
            ride.copy(intensityFactor = 2.0, waterVenue = WaterVenue.POOL, feedSupport = true) to
                "cumul : IF 2 au vélo, lieu de nage et ravitaillement"
        )
    }

    /** Tirage à graine fixe ([SWIM_SEED]) de séances de natation, dont quelques saisies incohérentes. */
    private fun swimRandom(): List<SessionRequest> {
        val random = Random(SWIM_SEED)
        fun chance(p: Double) = random.nextDouble() < p
        fun between(from: Double, to: Double, decimals: Int) = round(from + random.nextDouble() * (to - from), decimals)
        fun <T> pick(values: List<T>): T = values[random.nextInt(values.size)]
        return List(SWIM_RANDOM_COUNT) {
            val venue = if (chance(0.03)) null else pick(WaterVenue.entries)
            val feed = if (venue == WaterVenue.OPEN_WATER) chance(0.5) else chance(0.03)
            val mode = if (chance(0.03)) IntensityMode.IF else pick(listOf(IntensityMode.RPE, IntensityMode.LEVEL))
            val minutes = when {
                chance(0.2) -> pick(SWIM_DURATIONS)
                chance(0.05) -> between(1.0, 600.0, 2)
                else -> between(20.0, 300.0, 0)
            }
            val temperature = when {
                chance(0.25) -> null
                chance(0.05) -> pick(listOf(0.0, 40.0))
                else -> between(10.0, 33.0, 1)
            }
            SessionRequest(
                sport = Sport.SWIMMING,
                intensityMode = mode,
                durationMinutes = minutes,
                ftpWatts = if (mode == IntensityMode.IF) 210.0 else null,
                intensityFactor = if (mode == IntensityMode.IF) between(0.5, 1.0, 2) else null,
                rpe = (1 + random.nextInt(10)).takeIf { mode == IntensityMode.RPE },
                level = pick(LEVELS).takeIf { mode == IntensityMode.LEVEL },
                temperatureCelsius = if (chance(0.3)) between(5.0, 38.0, 1) else null,
                sweatProfile = if (chance(0.5)) null else pick(SweatProfile.entries),
                bodyMassKg = if (chance(0.5)) null else between(45.0, 110.0, 1),
                trainedGut = chance(0.4),
                waterVenue = venue,
                waterTemperatureCelsius = temperature,
                wetsuit = chance(0.4),
                feedSupport = feed
            )
        }
    }

    /**
     * Sous-ensemble composition / échéancier de la natation : tous les `swim-reference` et `swim-durations`, les
     * [SWIM_RANDOM_COMPOSITION] premiers `swim-random`, un cas sur quatre des autres familles valides.
     */
    private fun withSwimComposition(cases: List<GoldenCase>): List<GoldenCase> {
        val counters = mutableMapOf<String, Int>()
        return cases.map { case ->
            val rank = counters.merge(case.family, 1, Int::plus)!! - 1
            val selected = when (case.family) {
                GoldenFamilies.SWIM_REFERENCE, GoldenFamilies.SWIM_DURATIONS -> true
                GoldenFamilies.SWIM_RANDOM -> rank < SWIM_RANDOM_COMPOSITION
                GoldenFamilies.SWIM_INVALID -> false
                else -> rank % 4 == 0
            }
            case.copy(composition = selected)
        }
    }

    // --- Variantes d'enregistrement et sous-ensemble composition ---

    /** Rend atteignables les trois `TargetsSource` : variantes ajoutées à la famille `reference`. */
    private fun withStorageVariants(cases: List<GoldenCase>): List<GoldenCase> {
        val base = cases.first { it.family == GoldenFamilies.REFERENCE }
        val variants = GoldenStorage.entries.filter { it != GoldenStorage.AS_SAVED }.mapIndexed { i, storage ->
            val index = cases.count { it.family == GoldenFamilies.REFERENCE } + i + 1
            base.copy(
                id = "${GoldenFamilies.REFERENCE}-${index.toString().padStart(4, '0')}",
                note = "CAL-1 CA2, séance relue avec ${storage.name} (TargetsSource)",
                storage = storage
            )
        }
        val lastReference = cases.indexOfLast { it.family == GoldenFamilies.REFERENCE }
        return cases.take(lastReference + 1) + variants + cases.drop(lastReference + 1)
    }

    /**
     * Sous-ensemble composition / échéancier (CA4) : tous les `reference`, tous les `durations`, les
     * [RANDOM_COMPOSITION] premiers `random`, 5 cas de chaque `params-vN` (dont les sorties < 60 min), et un cas sur
     * huit des autres familles valides.
     */
    private fun withComposition(cases: List<GoldenCase>): List<GoldenCase> {
        val paramsPicks = setOf(0, 5, 13, 22, 24)
        val counters = mutableMapOf<String, Int>()
        return cases.map { case ->
            val rank = counters.merge(case.family, 1, Int::plus)!! - 1
            val selected = when {
                case.family == GoldenFamilies.REFERENCE || case.family == GoldenFamilies.DURATIONS -> true
                case.family == GoldenFamilies.RANDOM -> rank < RANDOM_COMPOSITION
                case.family.startsWith("params-v") -> rank in paramsPicks
                case.family == GoldenFamilies.INVALID -> false
                else -> rank % 8 == 0
            }
            case.copy(composition = selected)
        }
    }

    private fun round(value: Double, decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10.0 }
        return (value * factor).roundToLong() / factor
    }
}

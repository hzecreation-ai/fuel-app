package app.fuel.engine.multisport

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import app.fuel.engine.session.SessionResult
import app.fuel.engine.session.WaterConditions

/**
 * Entrées de triathlon des tests du ticket 085-c, construites comme le fera l'adaptateur de l'appli : conditions
 * communes recopiées sur chaque segment, natation en eau libre sans ravitaillement. Durées types des formats préremplis
 * du PO (fiche 085-a) ; vélo avec puissance (FTP 230 W), natation et course au ressenti.
 */
internal object MultisportFixtures {
    const val FTP = 230.0

    /** Durées (natation, T1, vélo, T2, course) et IF du vélo des formats préremplis. */
    data class Preset(
        val name: String,
        val swim: Double,
        val t1: Double,
        val bike: Double,
        val t2: Double,
        val run: Double,
        val bikeIf: Double
    ) {
        val total: Double get() = swim + t1 + bike + t2 + run
    }

    val SPRINT = Preset("Sprint", 18.0, 3.0, 40.0, 2.0, 27.0, 0.90)
    val STANDARD = Preset("M", 32.0, 4.0, 75.0, 2.0, 52.0, 0.85)
    val HALF = Preset("70.3", 40.0, 5.0, 175.0, 3.0, 125.0, 0.78)
    val FULL = Preset("Ironman", 80.0, 8.0, 375.0, 5.0, 285.0, 0.70)
    val PRESETS = listOf(SPRINT, STANDARD, HALF, FULL)

    fun swim(
        minutes: Double,
        level: IntensityLevel = IntensityLevel.RACE,
        athlete: Athlete = Athlete(),
        air: AirConditions = AirConditions()
    ) = SessionInput(
        Sport.SWIMMING,
        SessionIntensity.Perceived.Level(level),
        minutes,
        air = air,
        athlete = athlete,
        water = WaterConditions(WaterVenue.OPEN_WATER)
    )

    fun bike(
        minutes: Double,
        intensityFactor: Double = 0.75,
        athlete: Athlete = Athlete(),
        air: AirConditions = AirConditions()
    ) = SessionInput(
        Sport.CYCLING,
        SessionIntensity.Power.ByIntensityFactor(intensityFactor, ftpWatts = FTP),
        minutes,
        air = air,
        athlete = athlete
    )

    fun bikePerceived(minutes: Double, level: IntensityLevel, athlete: Athlete = Athlete()) =
        SessionInput(Sport.CYCLING, SessionIntensity.Perceived.Level(level), minutes, athlete = athlete)

    fun run(
        minutes: Double,
        level: IntensityLevel = IntensityLevel.RACE,
        athlete: Athlete = Athlete(),
        air: AirConditions = AirConditions()
    ) = SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Level(level), minutes, air = air, athlete = athlete)

    @Suppress("LongParameterList")
    fun triathlon(
        swim: Double,
        t1: Double,
        bike: Double,
        t2: Double,
        run: Double,
        bikeIf: Double = 0.75,
        swimLevel: IntensityLevel = IntensityLevel.RACE,
        runLevel: IntensityLevel = IntensityLevel.RACE,
        athlete: Athlete = Athlete(bodyMassKg = 70.0),
        air: AirConditions = AirConditions()
    ) = MultisportInput(
        swim(swim, swimLevel, athlete, air),
        t1,
        bike(bike, bikeIf, athlete, air),
        t2,
        run(run, runLevel, athlete, air)
    )

    fun preset(preset: Preset, athlete: Athlete = Athlete(bodyMassKg = 70.0)) =
        triathlon(preset.swim, preset.t1, preset.bike, preset.t2, preset.run, preset.bikeIf, athlete = athlete)

    fun success(input: MultisportInput, parameters: EngineParameters = EngineParameters.DEFAULT): MultisportResult {
        val result = MultisportEngine(parameters).calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    /** Segment calculé seul par la porte d'entrée des séances simples. */
    fun alone(input: SessionInput, parameters: EngineParameters = EngineParameters.DEFAULT): SessionResult {
        val result = SessionEngine(parameters).calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    /**
     * Vélo ou course du triathlon (ticket 124, moteur v12) : le segment calculé par `SessionEngine` avec sa part
     * [deficitMl] de la marge d'eau du triathlon comme déficit toléré.
     */
    fun withShare(
        input: SessionInput,
        deficitMl: Double,
        parameters: EngineParameters = EngineParameters.DEFAULT
    ): SessionResult {
        val result = SessionEngine(parameters).calculate(input, deficitMl)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }
}

package app.fuel.engine.composition

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import app.fuel.engine.session.SessionResult
import app.fuel.engine.session.WaterConditions
import app.fuel.engine.session.compositionTargets
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * BUG-209 (ticket 119, CA6 bis à CA6 quater) : limite par arrêt de la proposition en natation — plafond strict
 * 60 g / 300 mL (décision du PO du 09/12/2026) —, même répartition que l'échéancier, et aucun effet ailleurs.
 */
class StopLimitsTest {
    private val parameters = EngineParameters.DEFAULT
    private val engine = SessionEngine(parameters)
    private val composer = PlanComposer(parameters.composition)
    private val scheduler = IntakeScheduler(parameters.scheduleFor(Sport.SWIMMING))
    private val interval = parameters.intervalFor(Sport.SWIMMING, null)
    private val maxCarbs = parameters.rulesFor(Sport.SWIMMING).maxCarbsPerIntakeGrams!!
    private val maxWater = parameters.rulesFor(Sport.SWIMMING).maxWaterPerIntakeMl!!

    /** Favoris du corpus figé (`GoldenProducts` de `:app`, recopiés : le moteur ne dépend pas de l'appli). */
    private val corpusFavorites = listOf(
        FuelItem(id = "gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8),
        FuelItem(id = "bar", carbsGrams = 40.0, sodiumMg = 120.0),
        FuelItem(id = "carb-drink", carbsGrams = 30.0, sodiumMg = 300.0, waterMl = 500.0, fructoseRatio = 0.8),
        FuelItem(id = "electrolytes", carbsGrams = 0.0, sodiumMg = 500.0, waterMl = 500.0),
        FuelItem(id = "water", carbsGrams = 0.0, sodiumMg = 5.0, waterMl = 500.0),
        FuelItem(id = "salt", carbsGrams = 0.0, sodiumMg = 250.0)
    )

    private data class Favorites(val name: String, val items: List<FuelItem>, val limits: Map<String, Double>)

    /**
     * Jeu de favoris tiré au hasard (graine fixe) : gels de 20 à 30 g, barre de 30 à 50 g, un solide de 70 g (jamais
     * proposable sous 60 g), boissons de 500 et 750 mL de 0 à 60 g, pastille ; avec ou sans limites de stock.
     */
    private fun randomFavorites(seed: Int, withLimits: Boolean): Favorites {
        val random = Random(seed)
        fun grams(from: Int, until: Int) = random.nextInt(from, until + 1).toDouble()
        val items = listOf(
            FuelItem(id = "gel-a", carbsGrams = grams(20, 30), sodiumMg = grams(0, 100), fructoseRatio = 0.8),
            FuelItem(id = "gel-b", carbsGrams = grams(20, 30), sodiumMg = grams(0, 100)),
            FuelItem(id = "bar", carbsGrams = grams(30, 50), sodiumMg = grams(0, 200)),
            FuelItem(id = "big", carbsGrams = 70.0, sodiumMg = 100.0),
            FuelItem(id = "drink-500", carbsGrams = grams(0, 60), sodiumMg = grams(0, 500), waterMl = 500.0),
            FuelItem(id = "drink-750", carbsGrams = grams(0, 60), sodiumMg = grams(0, 500), waterMl = 750.0),
            FuelItem(id = "salt", carbsGrams = 0.0, sodiumMg = 250.0)
        ).shuffled(random)
        val limits = if (withLimits) {
            items.filter { random.nextBoolean() }.associate { it.id to random.nextInt(1, 5).toDouble() }
        } else {
            emptyMap()
        }
        return Favorites("graine $seed${if (withLimits) ", stock limité" else ""}", items, limits)
    }

    private val favoriteSets = listOf(
        Favorites("corpus", corpusFavorites, emptyMap()),
        randomFavorites(1, withLimits = false),
        randomFavorites(2, withLimits = true),
        randomFavorites(3, withLimits = true)
    )

    private fun swim(minutes: Int, level: IntensityLevel, water: Double, trainedGut: Boolean): SessionResult {
        val input = SessionInput(
            Sport.SWIMMING,
            SessionIntensity.Perceived.Level(level),
            minutes.toDouble(),
            athlete = Athlete(bodyMassKg = 70.0, trainedGut = trainedGut),
            water = WaterConditions(WaterVenue.OPEN_WATER, water),
            feedSupport = true
        )
        val result = engine.calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    private fun propose(favorites: Favorites, targets: CompositionTargets): PlanProposal {
        val result = composer.proposePlan(favorites.items, targets, favorites.limits)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    private fun schedule(lines: List<PlanLine>, minutes: Int): IntakeSchedule {
        val result = scheduler.schedule(lines, minutes.toDouble(), intervalMinutes = interval)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    @Test
    fun `CA6 bis and ter - no proposed intake above 60 g or 300 mL, same loads as the schedule`() {
        val failures = mutableListOf<String>()
        var checked = 0
        for (minutes in 91..300) {
            for (level in listOf(IntensityLevel.TEMPO, IntensityLevel.THRESHOLD, IntensityLevel.RACE)) {
                for (water in listOf(22.0, 30.0)) {
                    for (trainedGut in listOf(false, true)) {
                        val targets = swim(minutes, level, water, trainedGut).compositionTargets()
                        val limits = checkNotNull(targets.stopLimits)
                        for (favorites in favoriteSets) {
                            val lines = propose(favorites, targets).lines
                            val schedule = schedule(lines, minutes)
                            val carbs = schedule.intakes.maxOfOrNull { it.carbsGrams } ?: 0.0
                            val waterMl = schedule.intakes.maxOfOrNull { it.waterMl } ?: 0.0
                            val load = StopLoads.max(lines, limits.stops)
                            val case = "$minutes min, $level, $water °C, intestin $trainedGut, ${favorites.name}"
                            if (WarningCode.LARGE_INTAKE in schedule.warnings) failures += "$case : LARGE_INTAKE"
                            if (carbs > maxCarbs + EPS || waterMl > maxWater + EPS) {
                                failures += "$case : prise de $carbs g / $waterMl mL"
                            }
                            // CA6 ter : la composition prévoit exactement la plus forte prise de l'échéancier.
                            if (kotlin.math.abs(load.carbsGrams - carbs) > EPS ||
                                kotlin.math.abs(load.waterMl - waterMl) > EPS
                            ) {
                                failures += "$case : charge prévue $load, échéancier $carbs g / $waterMl mL"
                            }
                            checked++
                        }
                    }
                }
            }
        }
        assertEquals(210 * 3 * 2 * 2 * favoriteSets.size, checked)
        assertTrue(failures.isEmpty(), "${failures.size} écarts, dont :\n" + failures.take(20).joinToString("\n"))
    }

    @Test
    fun `BUG-209 case - 2 h 10 threshold at 22 degrees stays at or under 60 g per stop`() {
        listOf(IntensityLevel.THRESHOLD, IntensityLevel.RACE).forEach { level ->
            val targets = swim(130, level, 22.0, trainedGut = false).compositionTargets()
            assertEquals(StopLimits(2, 60.0, 300.0), targets.stopLimits)
            val proposal = propose(favoriteSets.first(), targets)
            val schedule = schedule(proposal.lines, 130)
            assertTrue(schedule.intakes.all { it.carbsGrams <= 60.0 + EPS && it.waterMl <= 300.0 + EPS }, "$level")
            assertTrue(WarningCode.LARGE_INTAKE !in schedule.warnings, "$level")
            // Avant : 3 barres (80 g à un arrêt). Arrondi en dessous, signalé par la raison existante.
            val carbs = proposal.evaluation.totals.carbsGrams
            assertTrue(carbs <= 120.0 + EPS, "$level : $carbs g")
        }
    }

    @Test
    fun `CA6 quater - land sports and swimming without intakes have no stop limits, plan unchanged`() {
        val land = listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL).map { sport ->
            val input = SessionInput(
                sport,
                SessionIntensity.Perceived.Level(IntensityLevel.THRESHOLD),
                150.0,
                athlete = Athlete(bodyMassKg = 70.0)
            )
            (engine.calculate(input) as EngineResult.Success).value
        }
        val noFeed = SessionInput(
            Sport.SWIMMING,
            SessionIntensity.Perceived.Level(IntensityLevel.THRESHOLD),
            150.0,
            athlete = Athlete(bodyMassKg = 70.0),
            water = WaterConditions(WaterVenue.OPEN_WATER, 22.0),
            feedSupport = false
        )
        val shortSwim = swim(80, IntensityLevel.RACE, 22.0, trainedGut = false)
        (land + (engine.calculate(noFeed) as EngineResult.Success).value + shortSwim).forEach { result ->
            val targets = result.compositionTargets()
            assertNull(targets.stopLimits, "${result.rules}")
            // Même plan qu'avec les cibles construites sans le nouveau champ (signature d'avant BUG-209).
            val before = CompositionTargets(
                targets.durationHours,
                targets.carbsGramsPerHour,
                targets.hydration,
                targets.sessionCarbsSoftCapGramsPerHour
            )
            corpusFavorites.let { favorites ->
                assertEquals(
                    composer.proposePlan(favorites, before),
                    composer.proposePlan(favorites, targets)
                )
            }
        }
    }

    @Test
    fun `CA6 quater - stop limits are defined only where flat water follows the stops`() {
        Sport.entries.forEach { sport ->
            val rules = parameters.rulesFor(sport)
            if (rules.maxCarbsPerIntakeGrams != null || rules.maxWaterPerIntakeMl != null) {
                assertTrue(parameters.scheduleFor(sport).windowsApplyToAllIntakes, "$sport")
            }
        }
    }

    @Test
    fun `a stop limit binds the proposal - no stop means no carbs nor water`() {
        val targets = swim(150, IntensityLevel.RACE, 22.0, trainedGut = true).compositionTargets()
        val none = propose(favoriteSets.first(), targets.copy(stopLimits = StopLimits(0, 60.0, 300.0)))
        assertEquals(0.0, none.evaluation.totals.carbsGrams, EPS)
        assertEquals(0.0, none.evaluation.totals.waterMl, EPS)
        // Limite basse : un gel de 25 g par arrêt au plus, aucune barre de 40 g.
        val low = propose(favoriteSets.first(), targets.copy(stopLimits = StopLimits(3, 30.0, null)))
        assertTrue(low.lines.none { it.item.id == "bar" }, "${low.lines}")
        assertTrue(StopLoads.max(low.lines, 3).carbsGrams <= 30.0 + EPS, "${low.lines}")
    }

    @Test
    fun `stop loads - solids spread like the schedule, drinks split evenly`() {
        val gel = corpusFavorites[0]
        val bar = corpusFavorites[1]
        val drink = corpusFavorites[2]
        val lines = listOf(PlanLine(bar, 3.0), PlanLine(drink, 1.0), PlanLine(gel, 1.0))
        // 3 barres sur 2 arrêts : 80 g à l'un ; + gel au moins chargé (40 + 25) ; boisson 30 g et 500 mL ÷ 2.
        assertEquals(StopLoads.MaxLoad(80.0 + 15.0, 250.0), StopLoads.max(lines, 2))
        val infinite = StopLoads.max(lines, 0)
        assertEquals(Double.POSITIVE_INFINITY, infinite.carbsGrams)
        assertEquals(StopLoads.MaxLoad(0.0, 0.0), StopLoads.max(listOf(PlanLine(corpusFavorites[5], 2.0)), 0))
    }

    private companion object {
        const val EPS = 1e-6
    }
}

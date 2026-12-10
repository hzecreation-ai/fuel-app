package app.fuel.engine.composition

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val Q_EPS = 1e-6
private const val Q_RUNS = 3_000

/**
 * BUG-042, seconde passe QA : propriétés complémentaires de `ProposalSodiumPropertiesTest`, sur un autre tirage
 * (graine 2026) qui insiste sur les cas limites — chaleur extrême (jusqu'à 45 °C, 98 %), gros transpireurs, sueur
 * très salée, séances de 10 h, eau salée sans glucides, boissons très salées. Référence « avant » :
 * [LegacyPlanComposerBug042] (moteur d'avant BUG-042).
 */
class ProposalSodiumQaPropertiesTest {
    private val composer = PlanComposer()
    private val legacy = LegacyPlanComposerBug042()
    private val parameters = EngineParameters.DEFAULT.composition

    private class Draw(val favorites: List<FuelItem>, val targets: CompositionTargets) {
        override fun toString() = "$favorites ${targets.durationHours} h ${targets.carbsGramsPerHour} g/h " +
            "${targets.hydration?.values}"
    }

    private fun ok(result: EngineResult<PlanProposal>): PlanProposal {
        assertTrue(result is EngineResult.Success, "$result")
        return (result as EngineResult.Success).value
    }

    private fun Random.item(id: String): FuelItem = when (nextInt(6)) {
        // Boisson sucrée, salée ou non.
        0 -> FuelItem(
            id,
            nextInt(10, 81).toDouble(),
            if (nextBoolean()) nextInt(1, 21) * 50.0 else 0.0,
            listOf(250.0, 500.0, 750.0)[nextInt(3)],
            if (nextBoolean()) 0.8 else null
        )

        // Eau, plate ou salée (cas D2 et garde-fou des 2 solides par heure).
        1 -> FuelItem(id, 0.0, if (nextBoolean()) nextInt(1, 13) * 50.0 else 0.0, listOf(500.0, 750.0)[nextInt(2)])

        // Pastille.
        2 -> FuelItem(id, 0.0, nextInt(1, 11) * 50.0)

        // Gel, barre : salé ou non.
        else -> FuelItem(
            id,
            nextInt(10, 61).toDouble(),
            if (nextBoolean()) nextInt(1, 9) * 25.0 else 0.0,
            fructoseRatio = if (nextBoolean()) 0.8 else null
        )
    }

    private fun Random.hydration(minutes: Double): HydrationResult {
        val hot = nextInt(3) == 0
        val input = HydrationInput(
            minutes,
            HydrationIntensity.Level(IntensityLevel.entries[nextInt(IntensityLevel.entries.size)]),
            if (hot) nextInt(35, 46).toDouble() else nextInt(-5, 35).toDouble(),
            if (hot) nextInt(80, 99).toDouble() else nextInt(20, 96).toDouble(),
            if (hot) SweatProfile.HEAVY else SweatProfile.entries[nextInt(SweatProfile.entries.size)],
            if (hot) SweatSaltiness.HIGH else SweatSaltiness.entries[nextInt(SweatSaltiness.entries.size)],
            nextInt(45, 111).toDouble()
        )
        return (HydrationCalculator().calculate(input) as EngineResult.Success).value
    }

    private val draws: List<Draw> by lazy {
        val random = Random(2026)
        List(Q_RUNS) { run ->
            val favorites = List(random.nextInt(1, 8)) { random.item("q${random.nextInt(1_000)}-$it") }
            val minutes = listOf(20.0, 45.0, 60.0, 75.0, 120.0, 180.0, 300.0, 480.0, 600.0)[random.nextInt(9)]
            val hydration = if (run % 8 == 0) null else random.hydration(minutes)
            val carbs = listOf(0.0, 20.0, 40.0, 60.0, 80.0, 90.0, 100.0, 120.0, 150.0)[random.nextInt(9)]
            Draw(favorites, CompositionTargets(minutes / 60.0, carbs, hydration))
        }
    }

    private fun quantities(p: PlanProposal) = p.lines.associate { it.item.id to it.quantity }

    /** Sans estimation hydratation, pas de cible de sodium : le plan est exactement celui d'avant BUG-042. */
    @Test
    fun `Q-042-1 without hydration estimate the plan is unchanged`() {
        val subset = draws.filter { it.targets.hydration == null }
        assertTrue(subset.size > 300)
        for (d in subset) {
            assertEquals(
                quantities(ok(legacy.proposePlan(d.favorites, d.targets))),
                quantities(ok(composer.proposePlan(d.favorites, d.targets))),
                "$d"
            )
        }
    }

    /**
     * Aucun favori salé : aucun essai sodium, le plan est exactement celui d'avant BUG-042 — sauf l'essai « glucides
     * d'abord, puis eau » de BUG-082, qui ne change le plan que pour mettre dans la zone des glucides qui en étaient
     * sortis, sans éloigner l'eau de sa cible.
     */
    @Test
    fun `Q-042-2 without salty favorite the plan is unchanged`() {
        val subset = draws.filter { d -> d.favorites.none { it.sodiumMg > 0.0 } }
        assertTrue(subset.size > 100, "${subset.size}")
        for (d in subset) {
            val before = ok(legacy.proposePlan(d.favorites, d.targets))
            val after = ok(composer.proposePlan(d.favorites, d.targets))
            if (quantities(before) == quantities(after)) continue
            val h = requireNotNull(d.targets.hydration) { "$d" }
            val hours = d.targets.durationHours
            val carbsTarget = d.targets.carbsGramsPerHour * hours
            val waterTarget = h.values.waterMlPerHour * hours
            val b = before.evaluation.totals
            val a = after.evaluation.totals
            val why = "avant $b / après $a ; $d"
            assertFalse(inBand(b.carbsGrams, carbsTarget, 0.1), why)
            assertTrue(inBand(a.carbsGrams, carbsTarget, 0.1), why)
            assertTrue(abs(waterTarget - a.waterMl) <= abs(waterTarget - b.waterMl) + Q_EPS, why)
        }
    }

    private fun inBand(value: Double, target: Double, lower: Double) =
        value >= target * (1 - lower) - Q_EPS && value <= target * 1.1 + Q_EPS

    /**
     * Sur **tous** les tirages avec estimation (pas seulement à glucides et eau égaux) : glucides jamais sortis de la
     * cible ni plus loin hors cible, eau jamais plus loin, sodium jamais pire (zone − 20 % / + 10 %, puis distance),
     * limite d'unités jamais atteinte si elle ne l'était pas avant.
     */
    @Test
    fun `Q-042-3 no nutrient is degraded compared with the plan before BUG-042`() {
        var compared = 0
        for (d in draws) {
            val h = d.targets.hydration ?: continue
            compared++
            val before = ok(legacy.proposePlan(d.favorites, d.targets))
            val after = ok(composer.proposePlan(d.favorites, d.targets))
            val b = before.evaluation.totals
            val a = after.evaluation.totals
            val why = "avant $b / après $a ; $d"
            val hours = d.targets.durationHours
            val carbsTarget = d.targets.carbsGramsPerHour * hours
            val waterTarget = h.values.waterMlPerHour * hours
            val sodiumTarget = h.values.sodiumMgPerHour * hours
            if (inBand(b.carbsGrams, carbsTarget, 0.1)) {
                assertTrue(inBand(a.carbsGrams, carbsTarget, 0.1), why)
            } else {
                assertTrue(abs(carbsTarget - a.carbsGrams) <= abs(carbsTarget - b.carbsGrams) + Q_EPS, why)
            }
            assertTrue(abs(waterTarget - a.waterMl) <= abs(waterTarget - b.waterMl) + Q_EPS, why)
            val bandBefore = inBand(b.sodiumMg, sodiumTarget, 0.2)
            val bandAfter = inBand(a.sodiumMg, sodiumTarget, 0.2)
            assertFalse(bandBefore && !bandAfter, "sodium sorti de la zone : $why")
            if (!bandBefore && !bandAfter) {
                assertTrue(abs(sodiumTarget - a.sodiumMg) <= abs(sodiumTarget - b.sodiumMg) + Q_EPS, why)
            }
            if (ProposalIssue.UNIT_LIMIT_REACHED !in before.issues) {
                assertFalse(ProposalIssue.UNIT_LIMIT_REACHED in after.issues, why)
            }
        }
        assertTrue(compared > 2_000, "$compared")
    }

    /**
     * Garde-fou du porteur (30/11/2026) : une eau sans glucides qui n'était pas dans le plan d'avant ne peut venir
     * que de l'essai « boisson choisie sur son seul sodium » ou de l'essai « glucides d'abord » (BUG-082) ; le plan
     * garde alors au plus 2 solides par heure, ou pas plus de solides qu'avant (exception de BUG-083).
     */
    @Test
    fun `Q-042-4 a carb-free drink swap keeps at most 2 solids per hour`() {
        var swaps = 0
        for (d in draws) {
            if (d.targets.hydration == null) continue
            val before = ok(legacy.proposePlan(d.favorites, d.targets))
            val after = ok(composer.proposePlan(d.favorites, d.targets))
            val beforeIds = before.lines.map { it.item.id }.toSet()
            val swapped = after.lines.any { it.item.isDrink && it.item.carbsGrams == 0.0 && it.item.id !in beforeIds }
            val sweetBefore = before.lines.any { it.item.isDrink && it.item.carbsGrams > 0.0 }
            if (!swapped || !sweetBefore) continue
            swaps++
            val solids = solidUnits(after)
            assertTrue(
                solids / d.targets.durationHours <= parameters.maxSolidsPerHourForDrinkSwap + Q_EPS ||
                    solids <= solidUnits(before) + Q_EPS,
                "$solids solides ; ${after.lines} ; $d"
            )
        }
        assertTrue(swaps > 0, "aucun échange boisson sucrée → eau sans glucides observé")
    }

    private fun solidUnits(p: PlanProposal): Double =
        p.lines.filter { !it.item.isDrink && it.item.carbsGrams > 0.0 }.sumOf { it.quantity }

    /**
     * BUG-069, second cas de la fiche (1 h, cible de 130 g/h plafonnée à 120 g/h) : gels de 60 g / 75 mg et de
     * 54 g / 175 mg. Avant la correction : 114 g (88 %, sous la cible). Attendu : 120 g, comme avant BUG-042.
     */
    @Test
    fun `Q-042-6 BUG-069 second case - carbs stay at the 120 g per hour cap`() {
        val favorites = listOf(FuelItem("1", 60.0, 75.0), FuelItem("2", 54.0, 175.0))
        val input = HydrationInput(
            60.0,
            HydrationIntensity.Level(IntensityLevel.EASY),
            20.0,
            50.0,
            SweatProfile.MEDIUM,
            SweatSaltiness.AVERAGE,
            70.0
        )
        val h = (HydrationCalculator().calculate(input) as EngineResult.Success).value
        val targets = CompositionTargets(1.0, 130.0, h)
        val before = ok(legacy.proposePlan(favorites, targets))
        val after = ok(composer.proposePlan(favorites, targets))
        assertEquals(120.0, before.evaluation.totals.carbsGrams, Q_EPS)
        assertEquals(120.0, after.evaluation.totals.carbsGrams, Q_EPS)
        assertFalse(ProposalIssue.CARB_TARGET_NOT_REACHED in after.issues, "${after.issues}")
    }

    /**
     * ADR 006 : des paramètres enregistrés en version 4 (sans `sodiumLowerTolerance` ni
     * `maxSolidsPerHourForDrinkSwap`) restent lisibles et prennent les valeurs par défaut de la version 5. Les cibles
     * (hydratation, glucides) ne dépendent pas de ces champs : seuls la zone de la jauge sodium et le choix de la
     * proposition changent à la relecture.
     */
    @Test
    fun `Q-042-5 version 4 parameters are still readable`() {
        val json = Json { encodeDefaults = true }
        val text = json.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val root = json.parseToJsonElement(text).jsonObject
        val composition = root.getValue("composition").jsonObject
        assertTrue("sodiumLowerTolerance" in composition && "maxSolidsPerHourForDrinkSwap" in composition)
        val v4 = JsonObject(
            root + ("composition" to JsonObject(composition - "sodiumLowerTolerance" - "maxSolidsPerHourForDrinkSwap"))
        )
        val decoded = json.decodeFromString(EngineParameters.serializer(), v4.toString())
        assertEquals(EngineParameters.DEFAULT, decoded)
        assertEquals(EngineParameters.DEFAULT.hydration, decoded.hydration)
    }
}

package app.fuel.engine.schedule

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanLine
import kotlin.math.abs
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

private fun qaOk(result: EngineResult<IntakeSchedule>): IntakeSchedule {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun qaKo(result: EngineResult<*>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

private const val EPS = 1e-6
private val Q_GEL = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
private val Q_BAR = FuelItem("bar", carbsGrams = 40.0, sodiumMg = 100.0)
private val Q_CHEW = FuelItem("chew", carbsGrams = 8.0)
private val Q_BOTTLE = FuelItem("bottle", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0)
private val Q_BIG_BOTTLE = FuelItem("big", carbsGrams = 60.0, sodiumMg = 500.0, waterMl = 750.0)
private val Q_WATER = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)
private val Q_CAPS = FuelItem("caps", carbsGrams = 0.0, sodiumMg = 200.0)
private val Q_CAFFEINE = FuelItem("caffeine", carbsGrams = 0.0)
private val Q_NAMES = mapOf(
    "gel" to "Gel",
    "bar" to "Barre",
    "chew" to "Pâte de fruits",
    "bottle" to "Bidon",
    "big" to "Grand bidon",
    "water" to "Eau",
    "caps" to "Sel",
    "caffeine" to "Caféine"
)

private fun carbs(lines: List<PlanLine>) = lines.sumOf { it.item.carbsGrams * it.quantity }
private fun water(lines: List<PlanLine>) = lines.sumOf { it.item.waterMl * it.quantity }
private fun sodium(lines: List<PlanLine>) = lines.sumOf { it.item.sodiumMg * it.quantity }

/** Quantité totale de chaque produit (placée + non placée). */
private fun quantities(s: IntakeSchedule): Map<String, Double> = (
    s.intakes.flatMap {
        it.portions
    } + s.unplaced
    ).groupBy { it.item.id }.mapValues { (_, l) -> l.sumOf { it.quantity } }

private fun hasLoneSurrogate(text: String): Boolean = text.indices.any { i ->
    val c = text[i]
    when {
        c.isHighSurrogate() -> i + 1 >= text.length || !text[i + 1].isLowSurrogate()
        c.isLowSurrogate() -> i == 0 || !text[i - 1].isHighSurrogate()
        else -> false
    }
}

/**
 * QA du ticket 007 (échéancier des prises, RAV-4, RAP-2 CA2) : propriétés sur une grille, cas limites, éditions,
 * compatibilité rappels (ticket 015). Les cas `Q-E..` sont décrits dans `docs/tests.md` § « Échéancier (007) ».
 */
class IntakeSchedulerQaTest {
    private val scheduler = IntakeScheduler()

    private val plans: List<List<PlanLine>> = listOf(
        emptyList(),
        listOf(PlanLine(Q_GEL, 1.0)),
        listOf(PlanLine(Q_GEL, 9.0), PlanLine(Q_BOTTLE, 5.0), PlanLine(Q_CAPS, 4.0)),
        listOf(PlanLine(Q_BAR, 3.5), PlanLine(Q_WATER, 2.0), PlanLine(Q_CHEW, 7.0)),
        listOf(PlanLine(Q_CAPS, 7.0), PlanLine(Q_BOTTLE, 0.5), PlanLine(Q_CAFFEINE, 2.0)),
        listOf(PlanLine(Q_BIG_BOTTLE, 2.5), PlanLine(Q_GEL, 2.25), PlanLine(Q_WATER, 0.0)),
        // Gros plan : 48 h à 120 g/h ≈ 230 gels.
        listOf(PlanLine(Q_GEL, 230.0), PlanLine(Q_BOTTLE, 40.0), PlanLine(Q_WATER, 60.0), PlanLine(Q_CAPS, 50.0))
    )
    private val durations =
        listOf(1.0, 9.0, 20.0, 25.0, 26.0, 30.0, 44.9, 45.0, 61.0, 90.0, 137.5, 240.0, 600.0, 2_880.0)
    private val intervals = listOf(5.0, 7.5, 10.0, 15.0, 20.0, 33.3, 45.0, 60.0, 120.0)

    private fun forEachSchedule(block: (IntakeSchedule, List<PlanLine>, Double, Double, String) -> Unit) {
        for (plan in plans) {
            for (minutes in durations) {
                for (interval in intervals) {
                    val s = qaOk(scheduler.schedule(plan, minutes, Q_NAMES, interval))
                    block(s, plan, minutes, interval, "plan=$plan d=$minutes i=$interval")
                }
            }
        }
    }

    @Nested
    inner class Properties {
        /** Q-E01 : quantités conservées produit par produit, et totaux = plan − non placé (glucides, eau, sodium). */
        @Test
        fun `Q-E01 quantities and totals are conserved`() {
            forEachSchedule { s, plan, _, _, why ->
                val expected = plan.filter { it.quantity > 0.0 }.associate { it.item.id to it.quantity }
                val actual = quantities(s)
                assertEquals(expected.keys, actual.keys, why)
                expected.forEach { (id, q) -> assertEquals(q, actual.getValue(id), EPS, "$why $id") }
                assertEquals(carbs(plan) - carbs(s.unplaced), s.carbsGrams, EPS, why)
                assertEquals(water(plan) - water(s.unplaced), s.waterMl, EPS, why)
                assertEquals(sodium(plan) - sodium(s.unplaced), s.sodiumMg, EPS, why)
                assertEquals(s.intakes.sumOf { it.carbsGrams }, s.carbsGrams, EPS, why)
                for (intake in s.intakes) {
                    assertEquals(carbs(intake.portions), intake.carbsGrams, EPS, why)
                    assertEquals(water(intake.portions), intake.waterMl, EPS, why)
                    assertEquals(sodium(intake.portions), intake.sodiumMg, EPS, why)
                }
            }
        }

        /** Q-E02 : aucune prise de glucides hors de [10 ; fin − 15] sans édition manuelle, et pas d'alerte. */
        @Test
        fun `Q-E02 no carb intake outside the window`() {
            forEachSchedule { s, _, minutes, _, why ->
                for (intake in s.intakes.filter { it.carbsGrams > 0.0 }) {
                    assertTrue(intake.atMinutes >= 10.0 - EPS && intake.atMinutes <= minutes - 15.0 + EPS, why)
                }
                assertFalse(WarningCode.INTAKE_IN_NO_CARB_WINDOW in s.warnings, why)
            }
        }

        /** Q-E03 : créneaux strictement croissants, sur la grille k × intervalle, dans ]0 ; durée[, numérotés 1..n. */
        @Test
        fun `Q-E03 slots are increasing, on the grid and inside the session`() {
            forEachSchedule { s, _, minutes, interval, why ->
                val times = s.intakes.map { it.atMinutes }
                assertEquals(times.sorted().distinct(), times, why)
                assertEquals((1..s.intakes.size).toList(), s.intakes.map { it.index }, why)
                for (t in times) {
                    assertTrue(t > 0.0 && t < minutes, "$why t=$t")
                    val k = Math.rint(t / interval)
                    assertTrue(k >= 1.0 && abs(t - k * interval) < 1e-6, "$why t=$t")
                }
                // Nombre de prises borné par le nombre de créneaux (⌈durée / intervalle⌉ − 1).
                assertTrue(s.intakes.size <= kotlin.math.ceil(minutes / interval).toInt(), why)
                assertTrue(s.intakes.all { it.portions.isNotEmpty() }, why)
            }
        }

        /** Q-E04 : libellés non vides et ≤ 40 caractères ; une portion par produit dans une prise (fusion). */
        @Test
        fun `Q-E04 labels and merged portions`() {
            forEachSchedule { s, _, _, _, why ->
                for (intake in s.intakes) {
                    assertTrue(intake.label.isNotBlank() && intake.label.length <= 40, "$why ${intake.label}")
                    assertEquals(intake.portions.map { it.item.id }.distinct(), intake.portions.map { it.item.id }, why)
                    assertTrue(intake.portions.all { it.quantity > 0.0 }, why)
                }
            }
        }

        /** Q-E05 : ITEMS_NOT_SCHEDULED ⇔ non placé ; avec un créneau glucides au moins, tout est placé. */
        @Test
        fun `Q-E05 unplaced only when no slot is allowed`() {
            forEachSchedule { s, _, minutes, interval, why ->
                assertEquals(s.unplaced.isNotEmpty(), WarningCode.ITEMS_NOT_SCHEDULED in s.warnings, why)
                val slots = generateSequence(interval) { it + interval }.takeWhile { it < minutes - 1e-9 }.toList()
                val carbSlots = slots.filter { it >= 10.0 - 1e-9 && it <= minutes - 15.0 + 1e-9 }
                for (line in s.unplaced) {
                    if (line.item.carbsGrams >
                        0.0
                    ) {
                        assertTrue(carbSlots.isEmpty(), why)
                    } else {
                        assertTrue(slots.isEmpty(), why)
                    }
                }
            }
        }

        /** Q-E06 : répartition régulière — écart de charge en glucides entre créneaux ≤ la plus grosse unité solide. */
        @Test
        fun `Q-E06 carb load is balanced across carb slots`() {
            forEachSchedule { s, plan, minutes, interval, why ->
                val slots = generateSequence(interval) { it + interval }.takeWhile { it < minutes - 1e-9 }.toList()
                val carbSlots = slots.filter { it >= 10.0 - 1e-9 && it <= minutes - 15.0 + 1e-9 }
                if (carbSlots.size < 2) return@forEachSchedule
                val loads = carbSlots.map { t ->
                    s.intakes.firstOrNull { abs(it.atMinutes - t) < 1e-9 }?.carbsGrams
                        ?: 0.0
                }
                val biggest =
                    plan.filter { !it.item.isDrink && it.quantity > 0 }.maxOfOrNull { it.item.carbsGrams } ?: 0.0
                assertTrue(loads.max() - loads.min() <= biggest + EPS, "$why $loads")
            }
        }

        /** Q-E07 : déterministe, indépendant de l'ordre des lignes et des noms (sauf libellés). */
        @Test
        fun `Q-E07 deterministic`() {
            for (plan in plans) {
                val a = qaOk(scheduler.schedule(plan, 300.0, Q_NAMES, 20.0))
                val b = qaOk(scheduler.schedule(plan.reversed(), 300.0, Q_NAMES, 20.0))
                val c = qaOk(scheduler.schedule(plan.shuffled(java.util.Random(7)), 300.0, Q_NAMES, 20.0))
                assertEquals(a, b)
                assertEquals(a, c)
                val unnamed = qaOk(scheduler.schedule(plan, 300.0, emptyMap(), 20.0))
                assertEquals(
                    a.intakes.map { it.atMinutes to it.portions },
                    unnamed.intakes.map {
                        it.atMinutes to
                            it.portions
                    }
                )
            }
        }
    }

    @Nested
    inner class Edits {
        private val base = qaOk(
            scheduler.schedule(
                listOf(PlanLine(Q_GEL, 6.0), PlanLine(Q_BOTTLE, 2.0), PlanLine(Q_WATER, 1.0), PlanLine(Q_CAPS, 2.0)),
                180.0,
                Q_NAMES
            )
        )

        private fun checkInvariants(s: IntakeSchedule, why: String) {
            assertEquals((1..s.intakes.size).toList(), s.intakes.map { it.index }, why)
            assertEquals(s.intakes.map { it.atMinutes }.sorted().distinct(), s.intakes.map { it.atMinutes }, why)
            assertEquals(s.intakes.sumOf { it.carbsGrams }, s.carbsGrams, EPS, why)
            assertEquals(s.intakes.sumOf { it.waterMl }, s.waterMl, EPS, why)
            assertEquals(s.intakes.sumOf { it.sodiumMg }, s.sodiumMg, EPS, why)
            assertTrue(s.intakes.all { it.label.length <= 40 && it.portions.isNotEmpty() }, why)
            val flagged = s.intakes.any {
                it.carbsGrams > 0.0 &&
                    (it.atMinutes < 10.0 || it.atMinutes > s.durationMinutes - 15.0)
            }
            assertEquals(flagged, WarningCode.INTAKE_IN_NO_CARB_WINDOW in s.warnings, why)
            assertEquals(s.unplaced.isNotEmpty(), WarningCode.ITEMS_NOT_SCHEDULED in s.warnings, why)
        }

        /** Q-E10 : tout déplacement (sur toute la séance, minute par minute) conserve les totaux et les invariants. */
        @Test
        fun `Q-E10 move keeps totals and invariants`() {
            for (index in 1..base.intakes.size) {
                var t = 0.0
                while (t <= 180.0) {
                    val moved = qaOk(scheduler.move(base, index, t))
                    val why = "move $index to $t"
                    assertEquals(base.carbsGrams, moved.carbsGrams, EPS, why)
                    assertEquals(base.waterMl, moved.waterMl, EPS, why)
                    assertEquals(base.sodiumMg, moved.sodiumMg, EPS, why)
                    assertEquals(quantities(base).keys, quantities(moved).keys, why)
                    quantities(base).forEach { (id, q) -> assertEquals(q, quantities(moved).getValue(id), EPS, why) }
                    checkInvariants(moved, why)
                    t += 2.5
                }
            }
        }

        /** Q-E11 : supprimer retire exactement la prise ; ajouter augmente exactement des portions ajoutées. */
        @Test
        fun `Q-E11 remove and add change totals by exactly the edited intake`() {
            for (index in 1..base.intakes.size) {
                val removed = qaOk(scheduler.remove(base, index))
                val gone = base.intakes[index - 1]
                assertEquals(base.carbsGrams - gone.carbsGrams, removed.carbsGrams, EPS)
                assertEquals(base.waterMl - gone.waterMl, removed.waterMl, EPS)
                assertEquals(base.sodiumMg - gone.sodiumMg, removed.sodiumMg, EPS)
                assertEquals(base.intakes.size - 1, removed.intakes.size)
                checkInvariants(removed, "remove $index")
            }
            val portions = listOf(PlanLine(Q_BAR, 1.0), PlanLine(Q_WATER, 0.5), PlanLine(Q_CAPS, 0.0))
            for (t in listOf(0.0, 5.0, 20.0, 33.0, 165.0, 170.0, 180.0)) {
                val added = qaOk(scheduler.add(base, t, portions))
                assertEquals(base.carbsGrams + 40.0, added.carbsGrams, EPS, "add at $t")
                assertEquals(base.waterMl + 250.0, added.waterMl, EPS, "add at $t")
                assertEquals(base.sodiumMg + 100.0, added.sodiumMg, EPS, "add at $t")
                checkInvariants(added, "add at $t")
            }
            // Ajout d'une prise vide : rien ne change.
            assertEquals(base.intakes, qaOk(scheduler.add(base, 50.0, emptyList())).intakes)
        }

        /** Q-E12 : une suite d'éditions aléatoires conserve les invariants ; supprimer tout ⇒ échéancier vide. */
        @Test
        fun `Q-E12 random edit sequences keep invariants`() {
            val random = java.util.Random(42)
            var s = base
            repeat(300) { step ->
                s = when (random.nextInt(3)) {
                    0 -> if (s.intakes.isEmpty()) {
                        s
                    } else {
                        qaOk(
                            scheduler.move(s, 1 + random.nextInt(s.intakes.size), random.nextInt(181).toDouble())
                        )
                    }

                    1 -> if (s.intakes.isEmpty()) s else qaOk(scheduler.remove(s, 1 + random.nextInt(s.intakes.size)))

                    else -> qaOk(scheduler.add(s, random.nextInt(181).toDouble(), listOf(PlanLine(Q_GEL, 1.0))))
                }
                checkInvariants(s, "step $step")
            }
            while (s.intakes.isNotEmpty()) s = qaOk(scheduler.remove(s, 1))
            assertEquals(0.0, s.carbsGrams)
            assertTrue(WarningCode.INTAKE_IN_NO_CARB_WINDOW !in s.warnings)
        }

        /** Q-E13 : déplacer une prise sur une autre la fusionne ; la ramener ne la « dé-fusionne » pas (attendu). */
        @Test
        fun `Q-E13 merge on move and manual edits flagged`() {
            val first = base.intakes[0]
            val second = base.intakes[1]
            val merged = qaOk(scheduler.move(base, 1, second.atMinutes))
            assertEquals(base.intakes.size - 1, merged.intakes.size)
            val target = merged.intakes.first { it.atMinutes == second.atMinutes }
            assertEquals(first.carbsGrams + second.carbsGrams, target.carbsGrams, EPS)
            // Prise de glucides dans les 15 dernières minutes : acceptée et signalée.
            val late = qaOk(scheduler.move(base, 1, 170.0))
            assertTrue(WarningCode.INTAKE_IN_NO_CARB_WINDOW in late.warnings)
            // Prise sans glucides (eau seule) déplacée dans la fenêtre interdite : pas d'alerte.
            val waterOnly = qaOk(scheduler.schedule(listOf(PlanLine(Q_WATER, 1.0)), 90.0, Q_NAMES))
            assertTrue(qaOk(scheduler.move(waterOnly, 1, 2.0)).warnings.isEmpty())
            // Temps -0.0 : accepté (borne 0).
            assertEquals(0.0, qaOk(scheduler.move(base, 1, -0.0)).intakes.first().atMinutes, 0.0)
        }

        /** Q-E14 : éditions invalides. */
        @Test
        fun `Q-E14 invalid edits`() {
            for (i in listOf(Int.MIN_VALUE, -1, 0, base.intakes.size + 1, Int.MAX_VALUE)) {
                assertEquals(listOf(InputError.INTAKE_INDEX_OUT_OF_RANGE), qaKo(scheduler.remove(base, i)))
                assertEquals(listOf(InputError.INTAKE_INDEX_OUT_OF_RANGE), qaKo(scheduler.move(base, i, 30.0)))
            }
            for (t in listOf(Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, -1e-9, 180.0 + 1e-6)) {
                assertEquals(listOf(InputError.INTAKE_TIME_OUT_OF_RANGE), qaKo(scheduler.move(base, 1, t)))
                assertEquals(
                    listOf(InputError.INTAKE_TIME_OUT_OF_RANGE),
                    qaKo(scheduler.add(base, t, listOf(PlanLine(Q_GEL, 1.0))))
                )
            }
            val bad = FuelItem("x", Double.NaN, Double.POSITIVE_INFINITY, -1.0)
            assertEquals(
                listOf(
                    InputError.ITEM_CARBS_OUT_OF_RANGE,
                    InputError.ITEM_SODIUM_OUT_OF_RANGE,
                    InputError.ITEM_WATER_OUT_OF_RANGE,
                    InputError.QUANTITY_OUT_OF_RANGE
                ),
                qaKo(scheduler.add(base, 30.0, listOf(PlanLine(bad, Double.POSITIVE_INFINITY))))
            )
            assertEquals(
                listOf(InputError.ITEM_ID_DUPLICATE),
                qaKo(scheduler.add(base, 30.0, listOf(PlanLine(Q_GEL, 1.0), PlanLine(Q_GEL, 1.0))))
            )
            // Échéancier vide : aucun index valide.
            val empty = qaOk(scheduler.schedule(emptyList(), 60.0))
            assertEquals(listOf(InputError.INTAKE_INDEX_OUT_OF_RANGE), qaKo(scheduler.remove(empty, 1)))
        }
    }

    @Nested
    inner class Limits {
        /** Q-E20 : entrées non finies et intervalles / durées hors bornes, erreurs cumulées. */
        @Test
        fun `Q-E20 invalid inputs`() {
            for (d in listOf(Double.NaN, Double.NEGATIVE_INFINITY, -5.0, 0.0, -0.0)) {
                assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), qaKo(scheduler.schedule(emptyList(), d)))
            }
            assertEquals(listOf(InputError.DURATION_TOO_SHORT), qaKo(scheduler.schedule(emptyList(), 0.999)))
            for (d in listOf(Double.POSITIVE_INFINITY, Double.MAX_VALUE, 2_880.001)) {
                assertEquals(listOf(InputError.DURATION_TOO_LONG), qaKo(scheduler.schedule(emptyList(), d)))
            }
            for (i in listOf(
                Double.NaN,
                Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY,
                0.0,
                -20.0,
                4.999,
                120.001
            )) {
                assertEquals(
                    listOf(InputError.INTERVAL_OUT_OF_RANGE),
                    qaKo(scheduler.schedule(emptyList(), 60.0, intervalMinutes = i))
                )
            }
            assertEquals(
                listOf(
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.QUANTITY_OUT_OF_RANGE,
                    InputError.INTERVAL_OUT_OF_RANGE
                ),
                qaKo(scheduler.schedule(listOf(PlanLine(Q_GEL, -1.0)), Double.NaN, intervalMinutes = Double.NaN))
            )
            // Bornes exactes acceptées.
            qaOk(scheduler.schedule(emptyList(), 1.0, intervalMinutes = 5.0))
            qaOk(scheduler.schedule(emptyList(), 2_880.0, intervalMinutes = 120.0))
        }

        /** Q-E21 : durée < intervalle ou = intervalle ⇒ aucun créneau, tout est non placé (eau comprise). */
        @Test
        fun `Q-E21 duration shorter than or equal to the interval`() {
            for (d in listOf(1.0, 19.0, 20.0)) {
                val s = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 1.0), PlanLine(Q_WATER, 1.0)), d, Q_NAMES))
                assertTrue(s.intakes.isEmpty(), "$d")
                assertEquals(2, s.unplaced.size)
                assertEquals(listOf(WarningCode.ITEMS_NOT_SCHEDULED), s.warnings)
                assertEquals(0.0, s.carbsGrams)
            }
            // 21 min : créneau 20 seulement, hors fenêtre glucides (fin − 15 = 6) ⇒ eau à 20, gel non placé.
            val s = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 1.0), PlanLine(Q_WATER, 1.0)), 21.0, Q_NAMES))
            assertEquals(listOf(20.0), s.intakes.map { it.atMinutes })
            assertEquals(listOf(PlanLine(Q_GEL, 1.0)), s.unplaced)
        }

        /** Q-E22 : bornes de la fenêtre glucides (inclusives) : 25 min / 5 min ⇒ glucides à 10 seulement. */
        @Test
        fun `Q-E22 carb window bounds are inclusive`() {
            val s = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 2.0)), 25.0, Q_NAMES, 5.0))
            assertEquals(listOf(10.0), s.intakes.map { it.atMinutes })
            assertEquals("Gel ×2", s.intakes.single().label)
            // 75 min / 15 min : créneaux 15…60, fin − 15 = 60 inclus.
            val t = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 4.0)), 75.0, Q_NAMES, 15.0))
            assertEquals(listOf(15.0, 30.0, 45.0, 60.0), t.intakes.map { it.atMinutes })
            // Fenêtre paramétrable : 0 / 0 ⇒ tous les créneaux.
            val open = IntakeScheduler(ScheduleParameters(noCarbFirstMinutes = 0.0, noCarbLastMinutes = 0.0))
            val o = qaOk(open.schedule(listOf(PlanLine(Q_GEL, 4.0)), 90.0, Q_NAMES))
            assertEquals(listOf(20.0, 40.0, 60.0, 80.0), o.intakes.map { it.atMinutes })
            // Fenêtre plus large : 30 / 30 sur 90 min ⇒ glucides à 40 et 60 seulement.
            val wide = IntakeScheduler(ScheduleParameters(noCarbFirstMinutes = 30.0, noCarbLastMinutes = 30.0))
            assertEquals(
                listOf(40.0, 60.0),
                qaOk(wide.schedule(listOf(PlanLine(Q_GEL, 4.0)), 90.0)).intakes.map {
                    it.atMinutes
                }
            )
        }

        /** Q-E23 : 48 h toutes les 5 min ⇒ 575 créneaux au plus (borné) ; calcul rapide (ENF-9). */
        @Test
        fun `Q-E23 forty-eight hours is bounded and fast`() {
            val plan = listOf(
                PlanLine(Q_GEL, 1_000.0),
                PlanLine(Q_CHEW, 1_000.0),
                PlanLine(Q_BOTTLE, 100.0),
                PlanLine(Q_WATER, 100.0),
                PlanLine(Q_CAPS, 1_000.0)
            )
            qaOk(scheduler.schedule(plan, 2_880.0, Q_NAMES, 5.0)) // échauffement JIT
            val start = System.nanoTime()
            val s = qaOk(scheduler.schedule(plan, 2_880.0, Q_NAMES, 5.0))
            val ms = (System.nanoTime() - start) / 1e6
            assertEquals(575, s.intakes.size)
            assertEquals(575.0, s.intakes.last().atMinutes / 5.0, 1e-9)
            assertTrue(ms < 1_000.0, "took $ms ms")
            // Note pour le ticket 015 : 575 prises > limite usuelle de 500 alarmes par appli (Android) ⇒ chaîner.
        }

        /** Q-E24 : lignes à quantité nulle ignorées ; produit sans rien (caféine) placé sur la grille ; -0.0. */
        @Test
        fun `Q-E24 zero quantities and empty items`() {
            val s = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 0.0), PlanLine(Q_WATER, -0.0)), 90.0, Q_NAMES))
            assertTrue(s.intakes.isEmpty() && s.unplaced.isEmpty() && s.warnings.isEmpty())
            val c = qaOk(scheduler.schedule(listOf(PlanLine(Q_CAFFEINE, 2.0)), 90.0, Q_NAMES))
            assertEquals(2, c.intakes.size)
            assertTrue(c.intakes.all { it.label == "Caféine" })
        }

        /** Q-E25 : intervalle non entier (7,3 min) : créneaux exacts à 1e-9 près, fusion à l'édition sur un créneau. */
        @Test
        fun `Q-E25 non integer interval`() {
            val s = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 10.0)), 120.0, Q_NAMES, 7.3))
            s.intakes.forEach { assertEquals(0.0, it.atMinutes / 7.3 - Math.rint(it.atMinutes / 7.3), 1e-9) }
            val target = s.intakes[2].atMinutes
            val merged = qaOk(scheduler.move(s, 1, 7.3 * Math.rint(target / 7.3)))
            assertEquals(s.intakes.size - 1, merged.intakes.size)
        }

        /** Q-E26 : paramètres invalides refusés ; aller-retour JSON du bloc `schedule`. */
        @Test
        fun `Q-E26 parameters`() {
            val bad = listOf<() -> ScheduleParameters>(
                { ScheduleParameters(defaultIntervalMinutes = Double.NaN) },
                { ScheduleParameters(minIntervalMinutes = Double.POSITIVE_INFINITY) },
                { ScheduleParameters(maxIntervalMinutes = Double.NaN) },
                { ScheduleParameters(noCarbFirstMinutes = Double.POSITIVE_INFINITY) },
                { ScheduleParameters(minDurationMinutes = -1.0) },
                { ScheduleParameters(minDurationMinutes = 100.0, maxDurationMinutes = 100.0) },
                { ScheduleParameters(maxLabelLength = 0) }
            )
            bad.forEachIndexed { i, b ->
                assertTrue(runCatching { b() }.exceptionOrNull() is IllegalArgumentException, "case $i")
            }
            val custom =
                ScheduleParameters(defaultIntervalMinutes = 15.0, noCarbLastMinutes = 20.0, maxLabelLength = 30)
            assertEquals(
                custom,
                Json.decodeFromString(
                    ScheduleParameters.serializer(),
                    Json.encodeToString(ScheduleParameters.serializer(), custom)
                )
            )
            assertEquals(ScheduleParameters(), EngineParameters.DEFAULT.schedule)
            val s = qaOk(IntakeScheduler(custom).schedule(listOf(PlanLine(Q_GEL, 3.0)), 90.0))
            assertEquals(15.0, s.intervalMinutes)
            assertEquals(custom, s.parameters)
            assertTrue(s.intakes.all { it.atMinutes <= 70.0 })
        }
    }

    @Nested
    inner class Labels {
        private val longNames = mapOf(
            "gel" to "Gel énergétique saveur fruits rouges extra-longue édition limitée",
            "bottle" to "Boisson isotonique citron menthe très rafraîchissante",
            "caps" to "Pastilles d'électrolytes",
            "bar" to "B",
            "water" to "   ",
            "chew" to "x".repeat(500)
        )

        /** Q-E30 : ≤ 40 caractères pour toutes les combinaisons de 1 à 6 produits aux noms longs, vides ou blancs. */
        @Test
        fun `Q-E30 labels at most 40 characters`() {
            val items = listOf(Q_GEL, Q_BOTTLE, Q_CAPS, Q_BAR, Q_WATER, Q_CHEW)
            val labeler = IntakeLabeler(40)
            for (mask in 1 until (1 shl items.size)) {
                val portions = items.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.map { PlanLine(it, 2.5) }
                for (names in listOf(longNames, Q_NAMES, emptyMap())) {
                    val label = labeler.label(portions, names)
                    assertTrue(label.isNotBlank() && label.length <= 40, "$mask '$label'")
                }
            }
            // Nom blanc ⇒ identifiant ; nom très long seul ⇒ raccourci avec « … ».
            assertEquals("water 500 mL", labeler.label(listOf(PlanLine(Q_WATER, 1.0)), longNames))
            val one = labeler.label(listOf(PlanLine(Q_CHEW, 3.0)), longNames)
            assertEquals(40, one.length)
            assertTrue(one.endsWith("… ×3"), one)
            // Longueur minimale autorisée (8) : toujours respectée.
            val tiny = IntakeLabeler(ScheduleParameters.MIN_LABEL_LENGTH)
            assertTrue(tiny.label(items.map { PlanLine(it, 1.0) }, longNames).length <= 8)
        }

        /** Q-E31 : quantités et volumes affichés. */
        @Test
        fun `Q-E31 amounts`() {
            val l = IntakeLabeler(40)
            assertEquals("Gel", l.label(listOf(PlanLine(Q_GEL, 1.0)), Q_NAMES))
            assertEquals("Gel ×3", l.label(listOf(PlanLine(Q_GEL, 3.0)), Q_NAMES))
            assertEquals("Gel ×0.5", l.label(listOf(PlanLine(Q_GEL, 0.5)), Q_NAMES))
            assertEquals("Gel ×1.5", l.label(listOf(PlanLine(Q_GEL, 1.5)), Q_NAMES))
            assertEquals("Bidon 167 mL", l.label(listOf(PlanLine(Q_BOTTLE, 1.0 / 3.0)), Q_NAMES))
            assertEquals("Bidon 1000 mL + Gel", l.label(listOf(PlanLine(Q_BOTTLE, 2.0), PlanLine(Q_GEL, 1.0)), Q_NAMES))
        }

        /** BUG-010 : une petite fraction s'affiche « ×0 » et 0,96 s'affiche « ×1 » (quantité affichée fausse). */
        @Test
        fun `BUG-010 small fractions are not shown as zero or one`() {
            val l = IntakeLabeler(40)
            assertFalse(l.label(listOf(PlanLine(Q_GEL, 0.04)), Q_NAMES).endsWith("×0"))
            assertFalse(l.label(listOf(PlanLine(Q_GEL, 0.96)), Q_NAMES).endsWith("×1"))
            // Cas réel : 2,04 gels sur 1 h 30 ⇒ une prise « Gel ×0 » de 1 g.
            val s = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 2.04)), 90.0, Q_NAMES))
            assertTrue(s.intakes.none { it.label.endsWith("×0") }, "${s.intakes.map { it.label }}")
        }

        /** BUG-010 (2) : raccourcir un nom avec emoji peut couper une paire de substitution (caractère invalide). */
        @Test
        fun `BUG-010 truncation never splits a surrogate pair`() {
            val names = mapOf("gel" to "🍌".repeat(30), "bar" to "🍫".repeat(30))
            val l = IntakeLabeler(40)
            for (n in 1..3) {
                val label = l.label(listOf(PlanLine(Q_GEL, 1.0), PlanLine(Q_BAR, n.toDouble())), names)
                assertTrue(label.length <= 40)
                assertFalse(hasLoneSurrogate(label), label)
            }
        }
    }

    @Nested
    inner class Bugs {
        /** BUG-011 : quantité non bornée (pas de `maxQuantity`) ⇒ des millions d'unités, calcul très lent puis OOM. */
        @Test
        fun `BUG-011 huge quantities are rejected`() {
            val maxQuantity = EngineParameters.DEFAULT.composition.maxQuantity
            assertEquals(
                listOf(InputError.QUANTITY_OUT_OF_RANGE),
                qaKo(scheduler.schedule(listOf(PlanLine(Q_GEL, maxQuantity + 1.0)), 2_880.0, Q_NAMES, 5.0))
            )
            assertEquals(
                listOf(InputError.QUANTITY_OUT_OF_RANGE),
                qaKo(scheduler.schedule(listOf(PlanLine(Q_CAPS, 1e12)), 2_880.0, Q_NAMES, 5.0))
            )
        }

        /** BUG-012 : `add` d'un produit de même identifiant mais de valeurs différentes ⇒ totaux faux, sans erreur. */
        @Test
        fun `BUG-012 add with a conflicting item is rejected or counted correctly`() {
            val base = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 3.0)), 90.0, Q_NAMES))
            val other = FuelItem("gel", carbsGrams = 40.0)
            val result = scheduler.add(base, base.intakes[0].atMinutes, listOf(PlanLine(other, 1.0)))
            if (result is EngineResult.Success) {
                assertEquals(base.carbsGrams + 40.0, result.value.carbsGrams, EPS)
            } else {
                assertEquals(listOf(InputError.ITEM_ID_CONFLICT), qaKo(result))
            }
        }
    }

    @Nested
    inner class Integration {
        /** Q-E40 : plan proposé (ticket 006) ⇒ échéancier : totaux du plan = totaux placés + non placés. */
        @Test
        fun `Q-E40 proposal then schedule`() {
            val composer = PlanComposer()
            val favorites = listOf(Q_GEL, Q_BAR, Q_BOTTLE, Q_WATER, Q_CAPS)
            for (hours in listOf(0.5, 1.0, 1.5, 3.0, 6.0, 12.0)) {
                for (target in listOf(30.0, 60.0, 90.0, 120.0)) {
                    val proposal = (
                        composer.proposePlan(
                            favorites,
                            CompositionTargets(hours, target)
                        ) as EngineResult.Success
                        ).value
                    val totals = proposal.evaluation.totals
                    val s = qaOk(scheduler.schedule(proposal.lines, hours * 60.0, Q_NAMES))
                    val why = "$hours h $target g/h"
                    assertEquals(totals.carbsGrams, s.carbsGrams + carbs(s.unplaced), EPS, why)
                    assertEquals(totals.waterMl, s.waterMl + water(s.unplaced), EPS, why)
                    assertEquals(totals.sodiumMg, s.sodiumMg + sodium(s.unplaced), EPS, why)
                    if (hours >= 1.0) assertTrue(s.unplaced.isEmpty(), why)
                }
            }
        }

        /** Q-E41 : correspondance rappels (ticket 015) : décalages en ms croissants et dans la séance. */
        @Test
        fun `Q-E41 reminder offsets`() {
            val s = qaOk(scheduler.schedule(listOf(PlanLine(Q_GEL, 12.0), PlanLine(Q_WATER, 4.0)), 360.0, Q_NAMES))
            val offsets = s.intakes.map { Math.round(it.atMinutes * 60_000.0) }
            assertEquals(offsets.sorted().distinct(), offsets)
            assertTrue(offsets.first() > 0 && offsets.last() < 360L * 60_000L)
            // Les 15 dernières minutes sans glucides et l'eau jusqu'au bout : la grille reste régulière ici (17 prises).
            assertEquals(17, s.intakes.size)
        }
    }
}

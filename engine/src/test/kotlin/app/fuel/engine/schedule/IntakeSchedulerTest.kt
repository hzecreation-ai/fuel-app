package app.fuel.engine.schedule

import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private val GEL = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
private val BAR = FuelItem("bar", carbsGrams = 40.0, sodiumMg = 100.0)
private val BOTTLE = FuelItem("bottle", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0, fructoseRatio = 0.5)
private val WATER = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)
private val CAPS = FuelItem("caps", carbsGrams = 0.0, sodiumMg = 200.0)
private val NAMES = mapOf("gel" to "Gel", "bar" to "Barre", "bottle" to "Bidon", "water" to "Eau", "caps" to "Sel")

private fun ok(result: EngineResult<IntakeSchedule>): IntakeSchedule {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun ko(result: EngineResult<*>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

/** Échéancier des prises (RAV-4, RAP-2 CA2, ticket 007) : cas calculés à la main dans le ticket. */
class IntakeSchedulerTest {
    private val scheduler = IntakeScheduler()

    private fun schedule(minutes: Double, vararg lines: Pair<FuelItem, Double>, interval: Double? = null) =
        ok(scheduler.schedule(lines.map { (item, q) -> PlanLine(item, q) }, minutes, NAMES, interval))

    @Nested
    inner class Reference {
        /**
         * S-R01 : 1 h 30, 4 gels + 1 bidon, toutes les 20 min. Créneaux 20, 40, 60, 80 ; glucides seulement entre 10 et
         * 75 min ⇒ 20, 40, 60. Bidon : 1/3 par créneau (167 mL, 10 g). Gels : 20, 40, 60, puis le 4e à 60 (répartition
         * régulière : positions idéales 0, 1, 1, 2). ⇒ 35 g, 35 g, 60 g ; total 130 g, 500 mL, 450 mg.
         */
        @Test
        fun `ninety minutes with gels and a bottle`() {
            val s = schedule(90.0, GEL to 4.0, BOTTLE to 1.0)
            assertEquals(listOf(20.0, 40.0, 60.0), s.intakes.map { it.atMinutes })
            assertEquals(listOf(1, 2, 3), s.intakes.map { it.index })
            assertEquals(listOf(35.0, 35.0, 60.0), s.intakes.map { it.carbsGrams })
            assertEquals(500.0 / 3.0, s.intakes[0].waterMl, 1e-9)
            assertEquals("Bidon 167 mL + Gel", s.intakes[0].label)
            assertEquals("Bidon 167 mL + Gel ×2", s.intakes[2].label)
            assertEquals(130.0, s.carbsGrams, 1e-9)
            assertEquals(500.0, s.waterMl, 1e-9)
            assertEquals(450.0, s.sodiumMg, 1e-9)
            assertTrue(s.warnings.isEmpty())
            assertTrue(s.unplaced.isEmpty())
            assertEquals(20.0, s.intervalMinutes)
        }

        /** S-R02 : 30 min ⇒ créneau 20 seulement, hors fenêtre glucides (10–15 min) ⇒ glucides non placés ; eau à 20. */
        @Test
        fun `too short for carbs`() {
            val s = schedule(30.0, GEL to 2.0, BOTTLE to 1.0, WATER to 1.0)
            assertEquals(listOf(20.0), s.intakes.map { it.atMinutes })
            assertEquals("Eau 500 mL", s.intakes.single().label)
            assertEquals(listOf(PlanLine(BOTTLE, 1.0), PlanLine(GEL, 2.0)), s.unplaced)
            assertEquals(listOf(WarningCode.ITEMS_NOT_SCHEDULED), s.warnings)
        }

        /** S-R03 : pastilles et eau plate sur tous les créneaux ; 2 pastilles sur 4 créneaux ⇒ 40 et 80 min. */
        @Test
        fun `salt and plain water use the whole session`() {
            val s = schedule(90.0, CAPS to 2.0, WATER to 1.0)
            assertEquals(listOf(20.0, 40.0, 60.0, 80.0), s.intakes.map { it.atMinutes })
            assertEquals(listOf(0.0, 200.0, 0.0, 200.0), s.intakes.map { it.sodiumMg })
            assertTrue(s.intakes.all { abs(it.waterMl - 125.0) < 1e-9 })
            assertEquals("Eau 125 mL + Sel", s.intakes[1].label)
        }

        /** S-R04 : quantités fractionnaires ; barres et gels mélangés équilibrés en grammes. */
        @Test
        fun `fractions and mixed solids`() {
            val half = schedule(90.0, GEL to 2.5)
            assertEquals(listOf(25.0, 25.0, 12.5), half.intakes.map { it.carbsGrams })
            assertEquals("Gel ×0.5", half.intakes[2].label)
            // 2 h : créneaux glucides 20, 40, 60, 80, 100 ; barres d'abord (les plus grosses), puis gels sur les moins chargés.
            val mixed = schedule(120.0, BAR to 2.0, GEL to 3.0)
            assertEquals(listOf(25.0, 40.0, 25.0, 40.0, 25.0), mixed.intakes.map { it.carbsGrams })
        }

        @Test
        fun `custom interval`() {
            val s = schedule(60.0, GEL to 3.0, interval = 15.0)
            // Créneaux 15, 30, 45 ; fenêtre 10–45 ⇒ un gel à chacun.
            assertEquals(listOf(15.0, 30.0, 45.0), s.intakes.map { it.atMinutes })
            assertEquals(15.0, s.intervalMinutes)
        }
    }

    @Nested
    inner class Labels {
        @Test
        fun `labels never exceed 40 characters`() {
            val names = mapOf(
                "a" to "Gel énergétique saveur fruits rouges extra-longue",
                "b" to "Boisson isotonique citron menthe très rafraîchissante",
                "c" to "Pastilles d'électrolytes"
            )
            val a = FuelItem("a", 25.0)
            val b = FuelItem("b", 30.0, 200.0, 750.0)
            val c = FuelItem("c", 0.0, 300.0)
            val s = ok(scheduler.schedule(listOf(PlanLine(a, 6.0), PlanLine(b, 2.0), PlanLine(c, 3.0)), 180.0, names))
            assertTrue(s.intakes.isNotEmpty())
            for (intake in s.intakes) {
                assertTrue(intake.label.length <= 40, "${intake.label.length} ${intake.label}")
                assertTrue(intake.label.isNotBlank())
            }
            val labeler = IntakeLabeler(10)
            assertEquals(10, labeler.label(listOf(PlanLine(a, 1.0), PlanLine(b, 1.0), PlanLine(c, 1.0)), names).length)
            assertEquals("gel", IntakeLabeler(40).label(listOf(PlanLine(GEL, 1.0)), emptyMap()))
            // BUG-010 : fractions à 2 chiffres significatifs, jamais « ×0 » ni faux entier.
            val l = IntakeLabeler(40)
            assertEquals("Gel ×0.04", l.label(listOf(PlanLine(GEL, 0.04)), NAMES))
            assertEquals("Gel ×0.96", l.label(listOf(PlanLine(GEL, 0.96)), NAMES))
            assertEquals("Gel ×2.96", l.label(listOf(PlanLine(GEL, 2.96)), NAMES))
            assertEquals("Gel ×0.33", l.label(listOf(PlanLine(GEL, 1.0 / 3.0)), NAMES))
            // BUG-010 : coupe par graphème, aucun emoji cassé.
            val emoji = mapOf("gel" to "🍌".repeat(30))
            val cut = l.label(listOf(PlanLine(GEL, 1.0)), emoji)
            assertTrue(cut.length <= 40)
            assertTrue(cut.endsWith("…"))
            assertTrue(wellFormed(cut), cut)
        }
    }

    @Nested
    inner class Editing {
        private val base = schedule(90.0, GEL to 3.0, WATER to 1.0)

        @Test
        fun `base schedule`() {
            // Créneaux 20–80 ; eau 125 mL partout ; gels à 20, 40, 60.
            assertEquals(listOf(25.0, 25.0, 25.0, 0.0), base.intakes.map { it.carbsGrams })
        }

        @Test
        fun `move merges and flags the forbidden window`() {
            val merged = ok(scheduler.move(base, 1, 40.0))
            assertEquals(3, merged.intakes.size)
            assertEquals(50.0, merged.intakes.first { it.atMinutes == 40.0 }.carbsGrams, 1e-9)
            assertEquals(250.0, merged.intakes.first { it.atMinutes == 40.0 }.waterMl, 1e-9)
            assertEquals(75.0, merged.carbsGrams, 1e-9)
            assertTrue(merged.warnings.isEmpty())
            val early = ok(scheduler.move(base, 1, 5.0))
            assertEquals(5.0, early.intakes.first().atMinutes)
            assertEquals(listOf(WarningCode.INTAKE_IN_NO_CARB_WINDOW), early.warnings)
            val late = ok(scheduler.move(base, 2, 80.0))
            assertEquals(listOf(WarningCode.INTAKE_IN_NO_CARB_WINDOW), late.warnings)
        }

        @Test
        fun `remove and add recompute totals and indexes`() {
            val removed = ok(scheduler.remove(base, 2))
            assertEquals(listOf(1, 2, 3), removed.intakes.map { it.index })
            assertEquals(50.0, removed.carbsGrams, 1e-9)
            val added = ok(scheduler.add(base, 70.0, listOf(PlanLine(BAR, 1.0))))
            assertEquals(5, added.intakes.size)
            assertEquals(70.0, added.intakes[3].atMinutes)
            assertEquals(115.0, added.carbsGrams, 1e-9)
            val sameTime = ok(scheduler.add(base, 20.0, listOf(PlanLine(GEL, 1.0))))
            assertEquals("Eau 125 mL + Gel ×2", sameTime.intakes.first().label)
            assertEquals(4, sameTime.intakes.size)
        }

        /** Remarque QA 3 : un ajout manuel est déduit des produits non placés. */
        @Test
        fun `add consumes unplaced items`() {
            val short = schedule(30.0, GEL to 2.0, WATER to 1.0)
            assertEquals(listOf(PlanLine(GEL, 2.0)), short.unplaced)
            val one = ok(scheduler.add(short, 12.0, listOf(PlanLine(GEL, 1.0))))
            assertEquals(listOf(PlanLine(GEL, 1.0)), one.unplaced)
            assertEquals(listOf(WarningCode.ITEMS_NOT_SCHEDULED), one.warnings)
            val both = ok(scheduler.add(one, 14.0, listOf(PlanLine(GEL, 3.0))))
            assertTrue(both.unplaced.isEmpty())
            assertTrue(both.warnings.isEmpty())
            assertEquals(100.0, both.carbsGrams, 1e-9)
        }

        /** BUG-012 : identifiant connu avec d'autres valeurs ⇒ refus typé. */
        @Test
        fun `add with a conflicting item is rejected`() {
            val other = FuelItem("gel", carbsGrams = 40.0)
            assertEquals(
                listOf(InputError.ITEM_ID_CONFLICT),
                ko(scheduler.add(base, 20.0, listOf(PlanLine(other, 1.0))))
            )
            assertEquals(
                listOf(InputError.ITEM_ID_CONFLICT),
                ko(scheduler.add(base, 33.0, listOf(PlanLine(other, 1.0))))
            )
        }

        /** BUG-011 : quantités et nombre de prises bornés. */
        @Test
        fun `quantities and intake count are bounded`() {
            assertEquals(
                listOf(InputError.QUANTITY_OUT_OF_RANGE),
                ko(scheduler.schedule(listOf(PlanLine(CAPS, 1_000.5)), 600.0, NAMES))
            )
            ok(scheduler.schedule(listOf(PlanLine(CAPS, 1_000.0)), 600.0, NAMES))
            val small = IntakeScheduler(ScheduleParameters(maxIntakes = 4))
            val s = ok(small.schedule(listOf(PlanLine(WATER, 1.0)), 90.0, NAMES))
            assertEquals(4, s.intakes.size)
            assertEquals(listOf(InputError.TOO_MANY_INTAKES), ko(small.add(s, 85.0, listOf(PlanLine(WATER, 0.1)))))
            assertEquals(
                listOf(InputError.TOO_MANY_INTAKES),
                ko(small.schedule(listOf(PlanLine(WATER, 1.0)), 120.0, NAMES))
            )
        }

        @Test
        fun `invalid edits`() {
            assertEquals(listOf(InputError.INTAKE_INDEX_OUT_OF_RANGE), ko(scheduler.remove(base, 0)))
            assertEquals(listOf(InputError.INTAKE_INDEX_OUT_OF_RANGE), ko(scheduler.move(base, 5, 30.0)))
            for (t in listOf(-1.0, 90.1, Double.NaN)) {
                assertEquals(listOf(InputError.INTAKE_TIME_OUT_OF_RANGE), ko(scheduler.move(base, 1, t)))
            }
            assertEquals(
                listOf(InputError.INTAKE_TIME_OUT_OF_RANGE, InputError.QUANTITY_OUT_OF_RANGE),
                ko(scheduler.add(base, 100.0, listOf(PlanLine(GEL, -1.0))))
            )
        }
    }

    @Nested
    inner class Properties {
        /** Conservation, fenêtre glucides respectée, libellés ≤ 40, prises triées et numérotées, sur une grille. */
        @Test
        fun `schedule properties on a grid`() {
            val plans = listOf(
                listOf(PlanLine(GEL, 9.0), PlanLine(BOTTLE, 5.0), PlanLine(CAPS, 4.0)),
                listOf(PlanLine(BAR, 3.5), PlanLine(WATER, 2.0)),
                listOf(PlanLine(GEL, 1.0)),
                listOf(PlanLine(CAPS, 7.0), PlanLine(BOTTLE, 0.5)),
                emptyList()
            )
            for (plan in plans) {
                for (minutes in listOf(1.0, 25.0, 45.0, 90.0, 240.0, 600.0, 2_880.0)) {
                    for (interval in listOf(5.0, 15.0, 20.0, 45.0, 120.0)) {
                        val s = ok(scheduler.schedule(plan, minutes, NAMES, interval))
                        val why = "$plan $minutes $interval"
                        val carbs = plan.sumOf { it.item.carbsGrams * it.quantity }
                        val placed = s.carbsGrams + s.unplaced.sumOf { it.item.carbsGrams * it.quantity }
                        assertEquals(carbs, placed, 1e-6, why)
                        val water = plan.sumOf { it.item.waterMl * it.quantity }
                        assertEquals(water, s.waterMl + s.unplaced.sumOf { it.item.waterMl * it.quantity }, 1e-6, why)
                        assertTrue(s.intakes.all { it.label.length <= 40 }, why)
                        assertEquals(s.intakes.map { it.atMinutes }.sorted(), s.intakes.map { it.atMinutes }, why)
                        assertEquals((1..s.intakes.size).toList(), s.intakes.map { it.index }, why)
                        for (intake in s.intakes) {
                            assertTrue(intake.atMinutes < minutes, why)
                            if (intake.carbsGrams > 0.0) {
                                assertTrue(intake.atMinutes >= 10.0 && intake.atMinutes <= minutes - 15.0, why)
                            }
                        }
                        assertTrue(WarningCode.INTAKE_IN_NO_CARB_WINDOW !in s.warnings, why)
                        assertEquals(s.unplaced.isNotEmpty(), WarningCode.ITEMS_NOT_SCHEDULED in s.warnings, why)
                    }
                }
            }
        }

        @Test
        fun `deterministic and independent of line order`() {
            val lines = listOf(PlanLine(GEL, 5.0), PlanLine(BAR, 2.0), PlanLine(BOTTLE, 3.0), PlanLine(CAPS, 2.0))
            val a = ok(scheduler.schedule(lines, 200.0, NAMES))
            val b = ok(scheduler.schedule(lines.reversed(), 200.0, NAMES))
            assertEquals(a, b)
        }
    }

    @Nested
    inner class Validation {
        @Test
        fun `invalid inputs`() {
            fun errs(minutes: Double, interval: Double? = null, lines: List<PlanLine> = emptyList()) =
                ko(scheduler.schedule(lines, minutes, NAMES, interval))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errs(0.0))
            assertEquals(listOf(InputError.DURATION_TOO_SHORT), errs(0.5))
            assertEquals(listOf(InputError.DURATION_TOO_LONG), errs(2_881.0))
            for (i in listOf(
                4.9,
                120.1,
                Double.NaN
            )) {
                assertEquals(listOf(InputError.INTERVAL_OUT_OF_RANGE), errs(60.0, i))
            }
            assertEquals(
                listOf(InputError.ITEM_ID_DUPLICATE),
                errs(60.0, lines = listOf(PlanLine(GEL, 1.0), PlanLine(GEL, 2.0)))
            )
            assertEquals(listOf(InputError.ITEM_ID_BLANK), errs(60.0, lines = listOf(PlanLine(FuelItem("", 1.0), 1.0))))
            assertEquals(
                listOf(
                    InputError.ITEM_CARBS_OUT_OF_RANGE,
                    InputError.ITEM_SODIUM_OUT_OF_RANGE,
                    InputError.ITEM_WATER_OUT_OF_RANGE,
                    InputError.QUANTITY_OUT_OF_RANGE
                ),
                errs(
                    60.0,
                    lines = listOf(PlanLine(FuelItem("x", Double.NaN, -1.0, Double.POSITIVE_INFINITY), Double.NaN))
                )
            )
        }

        @Test
        fun `invalid parameters`() {
            val builders = listOf<() -> ScheduleParameters>(
                { ScheduleParameters(minIntervalMinutes = 0.0) },
                { ScheduleParameters(maxIntervalMinutes = 4.0) },
                { ScheduleParameters(defaultIntervalMinutes = 200.0) },
                { ScheduleParameters(noCarbFirstMinutes = -1.0) },
                { ScheduleParameters(noCarbLastMinutes = Double.NaN) },
                { ScheduleParameters(maxLabelLength = 7) },
                { ScheduleParameters(maxDurationMinutes = 0.5) }
            )
            builders.forEachIndexed { i, b -> assertThrows<IllegalArgumentException>("case $i") { b() } }
        }
    }
}

private fun abs(x: Double) = kotlin.math.abs(x)

/** Vrai si [text] ne contient aucune demi-paire de substitution UTF-16. */
private fun wellFormed(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c.isLowSurrogate()) return false
        if (c.isHighSurrogate()) {
            if (i + 1 >= text.length || !text[i + 1].isLowSurrogate()) return false
            i++
        }
        i++
    }
    return true
}

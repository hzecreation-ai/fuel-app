package app.fuel.engine.schedule

import app.fuel.engine.CompositionParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.composition.ProposalIssue
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import kotlin.math.abs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private val H_GEL = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
private val H_BOTTLE = FuelItem("bottle", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0, fructoseRatio = 0.5)
private val H_BIG = FuelItem("big", carbsGrams = 45.0, sodiumMg = 300.0, waterMl = 750.0, fructoseRatio = 0.5)
private val H_WATER = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)

private fun <T> success(result: EngineResult<T>): T {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

/** Ticket 028 : boissons par 250 mL, hydratation en rythme continu, rappels préparés pour le ticket 015. */
class HydrationRhythmTest {
    private val rhythm = HydrationRhythm()

    private fun track(minutes: Double, vararg lines: Pair<FuelItem, Double>, every: Double? = null) =
        success(rhythm.plan(lines.map { (item, q) -> PlanLine(item, q) }, minutes, every))

    @Nested
    inner class Track {
        /** 2 h, 2 bidons de 500 mL : 500 mL/h, ~83 mL toutes les 10 min ; bidon 1 fini à 1:00, bidon 2 à 2:00. */
        @Test
        fun `two bottles over two hours`() {
            val t = track(120.0, H_GEL to 4.0, H_BOTTLE to 2.0)
            assertTrue(t.planned)
            assertFalse(t.shortSession)
            assertEquals(10.0, t.rhythmMinutes)
            assertEquals(1_000.0, t.totalMl, 1e-9)
            assertEquals(500.0, t.mlPerHour, 1e-9)
            assertEquals(1_000.0 / 12.0, t.sipMl, 1e-9)
            assertEquals((1..11).map { it * 10.0 }, t.sipTimes)
            assertEquals(
                listOf(
                    ContainerMilestone(1, "bottle", 500.0, 60.0),
                    ContainerMilestone(2, "bottle", 500.0, 120.0)
                ),
                t.containers
            )
            // Les solides ne font pas partie de la piste hydratation.
            assertEquals(listOf(PlanLine(H_BOTTLE, 2.0)), t.drinks)
            assertEquals(60.0, t.carbsGrams, 1e-9)
            assertEquals(500.0, t.sodiumMg, 1e-9)
        }

        /** CA3 : le rythme change la taille des gorgées, jamais le débit horaire ni le total. */
        @Test
        fun `rhythm does not change the hourly total`() {
            for (every in listOf(10.0, 15.0, 20.0)) {
                val t = track(150.0, H_BOTTLE to 2.5, every = every)
                assertEquals(500.0, t.mlPerHour, 1e-9, "$every")
                assertEquals(t.mlPerHour, t.sipMl * 60.0 / every, 1e-9, "$every")
                assertEquals(1_250.0, t.totalMl, 1e-9)
                assertTrue(t.sipTimes.all { abs(it / every - Math.rint(it / every)) < 1e-9 && it < 150.0 })
            }
        }

        /** Bidon de 750 mL bu pour 1 000 mL (4/3) : 750 mL finis à 1:30, puis 250 mL à l'arrivée. */
        @Test
        fun `partial container`() {
            val t = track(120.0, H_BIG to 4.0 / 3.0, H_WATER to 0.0)
            assertEquals(2, t.containers.size)
            assertEquals(750.0, t.containers[0].volumeMl, 1e-9)
            assertEquals(90.0, t.containers[0].finishAtMinutes, 1e-9)
            assertEquals(250.0, t.containers[1].volumeMl, 1e-9)
            assertEquals(120.0, t.containers[1].finishAtMinutes, 1e-9)
        }

        @Test
        fun `containers are numbered across drinks in plan order`() {
            val t = track(180.0, H_WATER to 1.0, H_BOTTLE to 2.0)
            assertEquals(listOf(1, 2, 3), t.containers.map { it.number })
            assertEquals(listOf("water", "bottle", "bottle"), t.containers.map { it.itemId })
            assertEquals(listOf(60.0, 120.0, 180.0), t.containers.map { it.finishAtMinutes })
        }

        /**
         * CA5 (paramètres de la version 5, seuil 60 min) : sortie courte ⇒ pas de plan de boisson imposé ; les totaux
         * restent connus. Rejouable pour une séance enregistrée en version 5 (ADR 006).
         */
        @Test
        fun `short session has no imposed drink plan with version 5 parameters`() {
            val v5 = HydrationRhythm(ScheduleParameters(minHydrationPlanMinutes = 60.0))
            val t = success(v5.plan(listOf(PlanLine(H_BOTTLE, 1.0)), 45.0))
            assertFalse(t.planned)
            assertTrue(t.shortSession)
            assertTrue(t.sipTimes.isEmpty())
            assertTrue(t.containers.isEmpty())
            assertEquals(500.0, t.totalMl, 1e-9)
            assertTrue(success(v5.plan(listOf(PlanLine(H_BOTTLE, 1.0)), 60.0)).planned)
        }

        /** BUG-082 : depuis la version 6, une boisson au plan d'une sortie de 45 min est suivie (piste, repères). */
        @Test
        fun `short session with a drink in the plan is planned`() {
            val t = track(45.0, H_BOTTLE to 0.5)
            assertTrue(t.planned)
            assertFalse(t.shortSession)
            assertEquals(listOf(10.0, 20.0, 30.0, 40.0), t.sipTimes)
            assertEquals(listOf(ContainerMilestone(1, "bottle", 250.0, 45.0)), t.containers)
        }

        @Test
        fun `no drink means no plan`() {
            val t = track(120.0, H_GEL to 4.0)
            assertFalse(t.planned)
            assertFalse(t.shortSession)
            assertEquals(0.0, t.totalMl)
        }

        @Test
        fun `invalid inputs`() {
            val bad = rhythm.plan(listOf(PlanLine(H_BOTTLE, 1.0)), 120.0, 12.0)
            assertEquals(EngineResult.Invalid(listOf(InputError.HYDRATION_RHYTHM_OUT_OF_RANGE)), bad)
            val errors = (rhythm.plan(listOf(PlanLine(H_BOTTLE, -1.0)), 0.0) as EngineResult.Invalid).errors
            assertTrue(InputError.DURATION_NOT_POSITIVE in errors)
            assertTrue(InputError.QUANTITY_OUT_OF_RANGE in errors)
            assertThrows<IllegalArgumentException> { ScheduleParameters(defaultHydrationRhythmMinutes = 12.0) }
            assertThrows<IllegalArgumentException> { ScheduleParameters(hydrationRhythmChoicesMinutes = emptyList()) }
            assertThrows<IllegalArgumentException> { ScheduleParameters(reminderMergeWindowMinutes = -1.0) }
        }

        @Test
        fun `defaults follow the decisions of the owner`() {
            val p = EngineParameters.DEFAULT
            assertEquals(listOf(10.0, 15.0, 20.0), p.schedule.hydrationRhythmChoicesMinutes)
            assertEquals(10.0, p.schedule.defaultHydrationRhythmMinutes)
            assertEquals(3.0, p.schedule.reminderMergeWindowMinutes)
            assertEquals(250.0, p.composition.drinkStepMl)
            // Même seuil de sortie courte pour la proposition et la piste hydratation ; 0 depuis BUG-082.
            assertEquals(p.composition.minDrinkPlanMinutes, p.schedule.minHydrationPlanMinutes)
            assertEquals(0.0, p.schedule.minHydrationPlanMinutes)
            // Plafond d'eau inchangé (D1).
            assertEquals(1_200.0, p.composition.fallbackMaxWaterMlPerHour)
        }
    }

    @Nested
    inner class Reminders {
        private val scheduler = IntakeScheduler()
        private val planner = ReminderPlanner()

        /** 2 h, 5 gels (un par créneau 20, 40, 60, 80, 100) + 2 bidons. */
        private fun base(): Pair<IntakeSchedule, HydrationTrack> {
            val lines = listOf(PlanLine(H_GEL, 5.0), PlanLine(H_BOTTLE, 2.0))
            val solids = lines.filterNot { it.item.isDrink }
            val schedule = success(scheduler.schedule(solids, 120.0, mapOf("gel" to "Gel")))
            return schedule to success(rhythm.plan(lines, 120.0))
        }

        @Test
        fun `drink is merged into intakes and the bottle to finish follows`() {
            val (schedule, track) = base()
            assertEquals(0.0, schedule.waterMl)
            val reminders = planner.plan(schedule, track)
            assertEquals(listOf(20.0, 40.0, 60.0, 80.0, 100.0), reminders.map { it.atMinutes })
            assertTrue(reminders.all { it.intake != null && it.drink })
            // Bidon 1 fini à 1:00 : fusionné avec la prise de 1:00 ; le bidon 2, fini à l'arrivée, n'a pas de rappel.
            assertEquals(1, reminders[2].container?.number)
            assertEquals(1, reminders.count { it.container != null })
            assertTrue(reminders.none { it.sipMl != null })
        }

        @Test
        fun `sips option adds reminders away from intakes`() {
            val (schedule, track) = base()
            val reminders = planner.plan(schedule, track, sipsEnabled = true)
            val sips = reminders.filter { it.sipMl != null }
            // Gorgées de 20, 40, 60, 80, 100 fusionnées avec les prises.
            assertEquals(listOf(10.0, 30.0, 50.0, 70.0, 90.0, 110.0), sips.map { it.atMinutes })
            assertEquals(track.sipMl, sips.first().sipMl!!, 1e-9)
            assertEquals(reminders.sortedBy { it.atMinutes }, reminders)
        }

        /** Fusion à ± 3 min (bornes comprises) avec la prise la plus proche. */
        @Test
        fun `merge window`() {
            val (schedule, track) = base()
            val custom = track.copy(
                containers = listOf(
                    ContainerMilestone(1, "bottle", 500.0, 23.0),
                    ContainerMilestone(2, "bottle", 500.0, 56.5),
                    ContainerMilestone(3, "bottle", 500.0, 120.0)
                ),
                sipTimes = listOf(37.0, 76.9)
            )
            val reminders = planner.plan(schedule, custom, sipsEnabled = true)
            assertEquals(1, reminders.first { it.atMinutes == 20.0 }.container?.number)
            assertNull(reminders.first { it.atMinutes == 60.0 }.container)
            assertNotNullAt(reminders, 56.5)
            // 37 est à 3 min de la prise de 40 : fusionnée ; 76,9 est à 3,1 min de 80 : rappel seul.
            assertEquals(listOf(76.9), reminders.filter { it.sipMl != null }.map { it.atMinutes })
        }

        /** CA5 (version 5) : sortie courte ⇒ aucun rappel de boisson, prises sans « + boire ». */
        @Test
        fun `short session has no drink reminder with version 5 parameters`() {
            val lines = listOf(PlanLine(H_GEL, 1.0), PlanLine(H_BOTTLE, 1.0))
            val schedule = success(scheduler.schedule(lines.filterNot { it.item.isDrink }, 50.0))
            val v5 = HydrationRhythm(ScheduleParameters(minHydrationPlanMinutes = 60.0))
            val track = success(v5.plan(lines, 50.0))
            val reminders = planner.plan(schedule, track, sipsEnabled = true)
            assertTrue(reminders.isNotEmpty())
            assertTrue(reminders.all { it.intake != null && !it.drink && it.container == null })
        }

        /** BUG-082 : une boisson au plan d'une sortie courte donne « + boire » aux prises. */
        @Test
        fun `short session with a drink has drink reminders`() {
            val lines = listOf(PlanLine(H_GEL, 1.0), PlanLine(H_BOTTLE, 1.0))
            val schedule = success(scheduler.schedule(lines.filterNot { it.item.isDrink }, 50.0))
            val reminders = planner.plan(schedule, success(rhythm.plan(lines, 50.0)))
            assertTrue(reminders.isNotEmpty())
            assertTrue(reminders.filter { it.intake != null }.all { it.drink })
        }

        private fun assertNotNullAt(reminders: List<PlannedReminder>, at: Double) {
            val alone = reminders.single { it.atMinutes == at }
            assertNull(alone.intake)
            assertEquals(2, alone.container?.number)
        }
    }

    @Nested
    inner class Proposal {
        private val composer = PlanComposer()

        private fun hydration(minutes: Double) = success(
            HydrationCalculator().calculate(
                HydrationInput(
                    minutes,
                    HydrationIntensity.Level(IntensityLevel.TEMPO),
                    30.0,
                    50.0,
                    SweatProfile.MEDIUM,
                    SweatSaltiness.AVERAGE,
                    70.0
                )
            )
        )

        /** CA1 : la proposition ajoute les boissons par 250 mL (ici un bidon de 750 mL). */
        @Test
        fun `drinks are proposed by 250 mL`() {
            val p = success(composer.proposePlan(listOf(H_GEL, H_BIG), CompositionTargets(3.0, 60.0, hydration(180.0))))
            val drink = p.lines.single { it.item.isDrink }
            val ml = drink.quantity * drink.item.waterMl
            assertEquals(0.0, abs(ml / 250.0 - Math.rint(ml / 250.0)), 1e-6, "$ml mL")
        }

        /** BUG-082 : depuis la version 6, l'eau est aussi proposée sous 60 min. */
        @Test
        fun `short session proposes a drink for water`() {
            val short =
                success(composer.proposePlan(listOf(H_GEL, H_WATER), CompositionTargets(0.75, 30.0, hydration(45.0))))
            assertTrue(short.lines.any { it.item.isDrink }, "${short.lines}")
        }

        /** CA5 (paramètres de la version 5) : sous 60 min, pas de boisson imposée ; au-delà, l'eau est proposée. */
        @Test
        fun `short session proposes no drink for water with version 5 parameters`() {
            val composer = PlanComposer(CompositionParameters(minDrinkPlanMinutes = 60.0))
            val short =
                success(composer.proposePlan(listOf(H_GEL, H_WATER), CompositionTargets(0.75, 30.0, hydration(45.0))))
            assertTrue(short.lines.none { it.item.isDrink }, "${short.lines}")
            assertFalse(ProposalIssue.WATER_TARGET_NOT_REACHED in short.issues)
            assertFalse(ProposalIssue.NO_DRINK_FAVORITE in short.issues)
            val long =
                success(composer.proposePlan(listOf(H_GEL, H_WATER), CompositionTargets(1.0, 30.0, hydration(60.0))))
            assertTrue(long.lines.any { it.item.isDrink }, "${long.lines}")
        }
    }
}

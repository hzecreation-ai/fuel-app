package app.fuel.engine.schedule

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Créneaux des glucides (`IntakeScheduler.carbSlots`, ticket 084-g) : ce sont **exactement** les instants où
 * `schedule` pose les prises de glucides. Lecteur : le bloc « À l'arrêt » du résultat d'une séance d'eau libre, dont
 * le nombre de prises et les bornes doivent égaler ceux du plan et de la carte accompagnateur.
 */
class IntakeSchedulerCarbSlotsTest {
    private val gel = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0)
    private val water = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)

    @Test
    fun `open water 3 hours every 30 minutes - 4 stops from 1 h to 2 h 30`() {
        val swim = IntakeScheduler(EngineParameters.DEFAULT.scheduleFor(Sport.SWIMMING))
        assertEquals(listOf(60.0, 90.0, 120.0, 150.0), swim.carbSlots(180.0, 30.0))
        // Mêmes instants que l'échéancier d'un plan qui couvre chaque créneau (eau plate comprise, CA3 bis du 084-c).
        val schedule = swim.schedule(listOf(PlanLine(gel, 4.0), PlanLine(water, 1.0)), 180.0, intervalMinutes = 30.0)
        val intakes = (schedule as EngineResult.Success).value.intakes
        assertEquals(swim.carbSlots(180.0, 30.0), intakes.map { it.atMinutes })
    }

    @Test
    fun `the swimming default interval is the sport one`() {
        val parameters = EngineParameters.DEFAULT
        val swim = IntakeScheduler(parameters.scheduleFor(Sport.SWIMMING))
        val interval = parameters.intervalFor(Sport.SWIMMING, 20.0)
        assertEquals(30.0, interval)
        assertEquals(listOf(60.0, 90.0, 120.0, 150.0), swim.carbSlots(180.0, interval))
        assertEquals(listOf(60.0, 80.0, 100.0, 120.0, 140.0, 160.0), swim.carbSlots(180.0, 20.0))
        assertEquals(listOf(45.0, 90.0, 135.0), swim.carbSlots(180.0, 45.0))
    }

    @Test
    fun `cycling slots are unchanged - carbs between 10 min and the end minus 15 min`() {
        val bike = IntakeScheduler(EngineParameters.DEFAULT.scheduleFor(Sport.CYCLING))
        assertEquals(listOf(20.0, 40.0, 60.0), bike.carbSlots(90.0))
        val schedule = bike.schedule(listOf(PlanLine(gel, 3.0)), 90.0)
        assertEquals(listOf(20.0, 40.0, 60.0), (schedule as EngineResult.Success).value.intakes.map { it.atMinutes })
    }

    @Test
    fun `an input refused by schedule gives no slot`() {
        val swim = IntakeScheduler(EngineParameters.DEFAULT.scheduleFor(Sport.SWIMMING))
        assertEquals(emptyList<Double>(), swim.carbSlots(180.0, 19.0))
        assertEquals(emptyList<Double>(), swim.carbSlots(180.0, 46.0))
        assertEquals(emptyList<Double>(), swim.carbSlots(0.0, 30.0))
        // Séance de 1 h 30 : premier créneau à 60 min, puis plus rien avant la fin − 15 min.
        assertEquals(listOf(60.0), swim.carbSlots(90.0, 30.0))
    }
}

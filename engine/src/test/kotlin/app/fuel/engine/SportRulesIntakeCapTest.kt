package app.fuel.engine

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Plafond par prise (ticket 119, CA1) : champs de `SportRules` et de `ScheduleParameters`, contrôles, JSON. */
class SportRulesIntakeCapTest {
    private val persistence = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun `common rules have no per-intake cap, swimming 60 g and 300 mL`() {
        assertNull(SportRules().maxCarbsPerIntakeGrams)
        assertNull(SportRules().maxWaterPerIntakeMl)
        assertNull(ScheduleParameters().largeIntakeCarbsGrams)
        assertNull(ScheduleParameters().largeIntakeWaterMl)
        val swimming = SportRules.defaultFor(Sport.SWIMMING)
        assertEquals(60.0, swimming.maxCarbsPerIntakeGrams)
        assertEquals(300.0, swimming.maxWaterPerIntakeMl)
        listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL).forEach {
            assertEquals(SportRules(), SportRules.defaultFor(it))
        }
    }

    @Test
    fun `invalid per-intake caps are refused`() {
        val invalid = listOf(
            { SportRules(intakeIntervalMinutes = 30.0, maxCarbsPerIntakeGrams = 0.0) },
            { SportRules(intakeIntervalMinutes = 30.0, maxCarbsPerIntakeGrams = -1.0) },
            { SportRules(intakeIntervalMinutes = 30.0, maxCarbsPerIntakeGrams = Double.POSITIVE_INFINITY) },
            { SportRules(intakeIntervalMinutes = 30.0, maxWaterPerIntakeMl = 0.0) },
            { SportRules(intakeIntervalMinutes = 30.0, maxWaterPerIntakeMl = Double.NaN) },
            // Défini sans intervalle du sport : le nombre d'arrêts dépendrait de la préférence du profil.
            { SportRules(maxCarbsPerIntakeGrams = 60.0) },
            { SportRules(maxWaterPerIntakeMl = 300.0) },
            // BUG-209 : défini avec la piste « boire en continu » : l'eau plate ne suivrait pas les arrêts.
            { SportRules(intakeIntervalMinutes = 30.0, maxCarbsPerIntakeGrams = 60.0) },
            { ScheduleParameters(largeIntakeCarbsGrams = 0.0) },
            { ScheduleParameters(largeIntakeWaterMl = Double.POSITIVE_INFINITY) }
        )
        invalid.forEachIndexed { i, build -> assertThrows(IllegalArgumentException::class.java, { build() }, "#$i") }
        SportRules(
            intakeIntervalMinutes = 30.0,
            continuousHydration = false,
            maxCarbsPerIntakeGrams = 60.0,
            maxWaterPerIntakeMl = 300.0
        )
    }

    @Test
    fun `land sports keep their exact v8 JSON, swimming writes its caps`() {
        val common = persistence.encodeToString(SportRules.serializer(), SportRules())
        assertFalse("PerIntake" in common, common)
        val schedule = persistence.encodeToString(ScheduleParameters.serializer(), ScheduleParameters())
        assertFalse("largeIntake" in schedule, schedule)
        val defaults = EngineParameters.DEFAULT
        listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL).forEach {
            assertEquals(
                schedule,
                persistence.encodeToString(ScheduleParameters.serializer(), defaults.scheduleFor(it))
            )
        }
        val swimming = persistence.encodeToString(ScheduleParameters.serializer(), defaults.scheduleFor(Sport.SWIMMING))
        assertTrue(""""largeIntakeCarbsGrams":66.0,"largeIntakeWaterMl":330.0""" in swimming, swimming)
        assertEquals(
            defaults.scheduleFor(Sport.SWIMMING),
            persistence.decodeFromString(ScheduleParameters.serializer(), swimming)
        )
    }

    @Test
    fun `the alert threshold is the cap plus the gauge tolerance`() {
        val tolerance = 0.2
        val parameters = EngineParameters.DEFAULT.copy(
            composition = EngineParameters.DEFAULT.composition.copy(inRangeTolerance = tolerance)
        )
        assertEquals(72.0, parameters.scheduleFor(Sport.SWIMMING).largeIntakeCarbsGrams!!, 1e-9)
        assertEquals(360.0, parameters.scheduleFor(Sport.SWIMMING).largeIntakeWaterMl!!, 1e-9)
    }
}

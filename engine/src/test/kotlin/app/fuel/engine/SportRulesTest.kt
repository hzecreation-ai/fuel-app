package app.fuel.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Règles par sport (ticket 111, ADR 013 § 1) : valeurs communes figées sur la v7, règles par défaut des sports actuels,
 * lecture avec repli, échéancier effectif par sport et validation. L'effet de chaque règle sur le calcul est testé
 * dans `SessionEngineRulesTest`.
 */
class SportRulesTest {
    @Test
    fun `constructor defaults are the common v7 behaviour`() {
        val common = SportRules()
        assertEquals(DuringEffortPolicy.ALWAYS, common.duringEffort)
        assertEquals(0.0, common.minDurationForIntakesMinutes)
        assertNull(common.carbSoftCapGramsPerHour)
        assertNull(common.trainedGutCarbSoftCapGramsPerHour)
        assertNull(common.intakeIntervalMinutes)
        assertNull(common.noCarbFirstMinutes)
        assertNull(common.noCarbLastMinutes)
        assertTrue(common.continuousHydration)
        assertEquals(SweatSource.AIR, common.sweatSource)
        assertNull(common.maxWaterMlPerHour)
        assertEquals(common, SportRules.COMMON)
    }

    @Test
    fun `cycling, running and trail have the common rules`() {
        LAND.forEach { assertEquals(SportRules(), SportRules.defaultFor(it), "$it") }
    }

    @Test
    fun `default parameters carry one entry per sport, the constructor none`() {
        assertEquals(Sport.entries.associateWith(SportRules::defaultFor), EngineParameters.DEFAULT.sportRules)
        assertEquals(Sport.entries.toSet(), EngineParameters.DEFAULT.sportRules.keys)
        assertEquals(emptyMap<Sport, SportRules>(), EngineParameters().sportRules)
    }

    @Test
    fun `rules are read from the block, with the common rules as fallback`() {
        val running = SportRules(intakeIntervalMinutes = 30.0)
        val parameters = EngineParameters(sportRules = mapOf(Sport.RUNNING to running))

        assertEquals(running, parameters.rulesFor(Sport.RUNNING))
        assertSame(SportRules.COMMON, parameters.rulesFor(Sport.CYCLING))
        Sport.entries.forEach { assertEquals(SportRules(), EngineParameters().rulesFor(it)) }
        LAND.forEach { assertEquals(SportRules(), EngineParameters.DEFAULT.rulesFor(it)) }
    }

    @Test
    fun `common rules give exactly the common schedule`() {
        for (parameters in listOf(EngineParameters.DEFAULT, EngineParameters())) {
            LAND.forEach { assertEquals(parameters.schedule, parameters.scheduleFor(it), "$it") }
        }
        val custom = EngineParameters(schedule = ScheduleParameters(defaultIntervalMinutes = 25.0))
        LAND.forEach { assertEquals(custom.schedule, custom.scheduleFor(it)) }
        // Constructeur (paramètres enregistrés avant le ticket 111) : règles communes pour tous les sports.
        Sport.entries.forEach { assertEquals(EngineParameters().schedule, EngineParameters().scheduleFor(it), "$it") }
    }

    @Test
    fun `a sport interval and no-carb windows override the schedule, nothing else`() {
        val rules = SportRules(intakeIntervalMinutes = 30.0, noCarbFirstMinutes = 45.0, noCarbLastMinutes = 5.0)
        val parameters = EngineParameters(sportRules = mapOf(Sport.TRAIL to rules))

        assertEquals(
            parameters.schedule.copy(defaultIntervalMinutes = 30.0, noCarbFirstMinutes = 45.0, noCarbLastMinutes = 5.0),
            parameters.scheduleFor(Sport.TRAIL)
        )
        assertEquals(parameters.schedule, parameters.scheduleFor(Sport.RUNNING))
        // Une seule surcharge : les autres valeurs restent celles de l'échéancier commun.
        val onlyFirst = EngineParameters(sportRules = mapOf(Sport.TRAIL to SportRules(noCarbFirstMinutes = 45.0)))
        assertEquals(onlyFirst.schedule.copy(noCarbFirstMinutes = 45.0), onlyFirst.scheduleFor(Sport.TRAIL))
    }

    @Test
    fun `without continuous hydration, the no-intake windows apply to every intake`() {
        // Ticket 084-c (CA3 bis) : seul changement de l'échéancier effectif, les fenêtres valent aussi pour l'eau.
        val parameters =
            EngineParameters(sportRules = mapOf(Sport.RUNNING to SportRules(continuousHydration = false)))
        assertEquals(false, parameters.rulesFor(Sport.RUNNING).continuousHydration)
        assertEquals(parameters.schedule.copy(windowsApplyToAllIntakes = true), parameters.scheduleFor(Sport.RUNNING))
        assertEquals(parameters.schedule, parameters.scheduleFor(Sport.CYCLING))
    }

    @Test
    fun `the sport carb cap depends on the trained gut setting`() {
        assertNull(SportRules().carbSoftCapFor(trainedGut = false))
        assertNull(SportRules().carbSoftCapFor(trainedGut = true))
        val capOnly = SportRules(carbSoftCapGramsPerHour = 60.0)
        assertEquals(60.0, capOnly.carbSoftCapFor(trainedGut = false))
        assertEquals(60.0, capOnly.carbSoftCapFor(trainedGut = true))
        val both = SportRules(carbSoftCapGramsPerHour = 60.0, trainedGutCarbSoftCapGramsPerHour = 90.0)
        assertEquals(60.0, both.carbSoftCapFor(trainedGut = false))
        assertEquals(90.0, both.carbSoftCapFor(trainedGut = true))
        assertNull(SportRules(trainedGutCarbSoftCapGramsPerHour = 90.0).carbSoftCapFor(trainedGut = false))
    }

    @Test
    fun `invalid rules are refused`() {
        val invalid = listOf(
            { SportRules(minDurationForIntakesMinutes = -1.0) },
            { SportRules(minDurationForIntakesMinutes = Double.NaN) },
            { SportRules(minDurationForIntakesMinutes = Double.POSITIVE_INFINITY) },
            { SportRules(carbSoftCapGramsPerHour = 0.0) },
            { SportRules(trainedGutCarbSoftCapGramsPerHour = Double.NaN) },
            { SportRules(intakeIntervalMinutes = -5.0) },
            { SportRules(maxWaterMlPerHour = Double.POSITIVE_INFINITY) },
            { SportRules(noCarbFirstMinutes = -1.0) },
            { SportRules(noCarbLastMinutes = Double.NaN) },
            { SportRules(carbSoftCapGramsPerHour = 90.0, trainedGutCarbSoftCapGramsPerHour = 60.0) }
        )
        invalid.forEachIndexed { index, build -> assertThrows<IllegalArgumentException>("cas $index") { build() } }
        // Bornes acceptées.
        SportRules(minDurationForIntakesMinutes = 0.0, noCarbFirstMinutes = 0.0, noCarbLastMinutes = 0.0)
        SportRules(carbSoftCapGramsPerHour = 60.0, trainedGutCarbSoftCapGramsPerHour = 60.0)
    }

    /**
     * Ticket 084-b (CA5) : le refus de la sudation dans l'eau (ticket 111) est retiré, la table existe
     * (`HydrationParameters.waterSweat`) ; son effet est testé dans `SessionEngineWaterSweatTest`.
     */
    @Test
    fun `the water sweat source is accepted now that the water table exists`() {
        assertEquals(SweatSource.WATER, SportRules(sweatSource = SweatSource.WATER).sweatSource)
    }

    @Test
    fun `sport rules must fit the schedule bounds`() {
        val schedule = ScheduleParameters()
        fun parameters(rules: SportRules) = EngineParameters(sportRules = mapOf(Sport.RUNNING to rules))

        assertThrows<IllegalArgumentException> { parameters(SportRules(intakeIntervalMinutes = 4.0)) }
        assertThrows<IllegalArgumentException> { parameters(SportRules(intakeIntervalMinutes = 121.0)) }
        parameters(SportRules(intakeIntervalMinutes = schedule.minIntervalMinutes))
        parameters(SportRules(intakeIntervalMinutes = schedule.maxIntervalMinutes))

        val max = schedule.maxDurationMinutes
        assertThrows<IllegalArgumentException> { parameters(SportRules(noCarbFirstMinutes = max)) }
        assertThrows<IllegalArgumentException> {
            parameters(SportRules(noCarbFirstMinutes = max / 2, noCarbLastMinutes = max / 2))
        }
        // Fenêtre absente du sport : celle de l'échéancier commun compte dans la somme.
        assertThrows<IllegalArgumentException> {
            parameters(SportRules(noCarbFirstMinutes = max - schedule.noCarbLastMinutes))
        }
        parameters(SportRules(noCarbFirstMinutes = max - schedule.noCarbLastMinutes - 1.0))
    }

    // --- Natation (ticket 084-c) ---------------------------------------------------------------------------------

    /** CA3, CA3 ter, CA4 : règles de la natation, valeurs des réponses du PO et des décisions du porteur du 08/12. */
    @Test
    fun `swimming rules are those decided on 08-12`() {
        val swim = SportRules.defaultFor(Sport.SWIMMING)
        assertEquals(DuringEffortPolicy.WITH_FEED_SUPPORT, swim.duringEffort)
        assertEquals(90.0, swim.minDurationForIntakesMinutes)
        assertEquals(60.0, swim.carbSoftCapGramsPerHour)
        assertEquals(90.0, swim.trainedGutCarbSoftCapGramsPerHour)
        assertEquals(150.0, swim.trainedGutCarbSoftCapAfterMinutes)
        assertEquals(30.0, swim.intakeIntervalMinutes)
        assertEquals(20.0, swim.minIntakeIntervalMinutes)
        assertEquals(45.0, swim.maxIntakeIntervalMinutes)
        assertEquals(45.0, swim.noCarbFirstMinutes)
        assertNull(swim.noCarbLastMinutes)
        assertFalse(swim.continuousHydration)
        assertEquals(SweatSource.WATER, swim.sweatSource)
        assertEquals(400.0, swim.maxWaterMlPerHour)
        assertEquals(0.0, swim.beforeMealAndWaterFromMinutes)
        assertEquals(CarbSnackRule(75.0, 30.0, 60.0, 60.0), swim.beforeCarbSnack)
        assertEquals(0.0, swim.afterThirstAndMealFromMinutes)
        assertEquals(120.0, swim.escortWithoutFeedSupportAfterMinutes)
        assertEquals(swim, EngineParameters.DEFAULT.rulesFor(Sport.SWIMMING))
    }

    /** CA3 (Q4) : plafond « intestin entraîné » seulement strictement au-delà du seuil de durée. */
    @Test
    fun `the trained gut cap applies only strictly beyond its duration threshold`() {
        val swim = SportRules.defaultFor(Sport.SWIMMING)
        assertEquals(60.0, swim.carbSoftCapFor(trainedGut = true, durationMinutes = 150.0))
        assertEquals(90.0, swim.carbSoftCapFor(trainedGut = true, durationMinutes = 151.0))
        assertEquals(60.0, swim.carbSoftCapFor(trainedGut = false, durationMinutes = 180.0))
        // Durée inconnue (estimée d'un parcours) : plafond du sport.
        assertEquals(60.0, swim.carbSoftCapFor(trainedGut = true, durationMinutes = null))
        // Sans seuil : quelle que soit la durée (règle du ticket 111 inchangée).
        val both = SportRules(carbSoftCapGramsPerHour = 60.0, trainedGutCarbSoftCapGramsPerHour = 90.0)
        assertEquals(90.0, both.carbSoftCapFor(trainedGut = true, durationMinutes = 1.0))
        assertEquals(90.0, both.carbSoftCapFor(trainedGut = true, durationMinutes = null))
    }

    /** CA3, CA3 ter, CA3 bis : échéancier effectif de la natation. */
    @Test
    fun `the swimming schedule has its interval, bounds and windows`() {
        val parameters = EngineParameters.DEFAULT
        assertEquals(
            parameters.schedule.copy(
                defaultIntervalMinutes = 30.0,
                minIntervalMinutes = 20.0,
                maxIntervalMinutes = 45.0,
                noCarbFirstMinutes = 45.0,
                noCarbLastMinutes = 15.0,
                windowsApplyToAllIntakes = true,
                // Ticket 119 (moteur v9) : seuils d'alerte = 60 g / 300 mL par arrêt + 10 %.
                largeIntakeCarbsGrams = 66.0,
                largeIntakeWaterMl = 330.0
            ),
            parameters.scheduleFor(Sport.SWIMMING)
        )
    }

    /** CA3 (Q1) : l'intervalle du sport prime sur la préférence du profil ; sans intervalle du sport, la préférence. */
    @Test
    fun `the sport interval takes precedence over the profile preference`() {
        val parameters = EngineParameters.DEFAULT
        assertEquals(30.0, parameters.intervalFor(Sport.SWIMMING, profilePreferenceMinutes = 20.0))
        assertEquals(30.0, parameters.intervalFor(Sport.SWIMMING, profilePreferenceMinutes = null))
        LAND.forEach { sport ->
            assertEquals(15.0, parameters.intervalFor(sport, profilePreferenceMinutes = 15.0))
            assertEquals(20.0, parameters.intervalFor(sport, profilePreferenceMinutes = null))
        }
    }

    @Test
    fun `invalid swimming fields are refused`() {
        val invalid = listOf(
            { SportRules(trainedGutCarbSoftCapAfterMinutes = -1.0) },
            { SportRules(beforeMealAndWaterFromMinutes = Double.NaN) },
            { SportRules(afterThirstAndMealFromMinutes = Double.POSITIVE_INFINITY) },
            { SportRules(escortWithoutFeedSupportAfterMinutes = -0.5) },
            { SportRules(minIntakeIntervalMinutes = 0.0) },
            { SportRules(maxIntakeIntervalMinutes = Double.NaN) },
            { SportRules(minIntakeIntervalMinutes = 45.0, maxIntakeIntervalMinutes = 20.0) },
            { CarbSnackRule(-1.0, 30.0, 60.0, 60.0) },
            { CarbSnackRule(75.0, 0.0, 60.0, 60.0) },
            { CarbSnackRule(75.0, 60.0, 30.0, 60.0) },
            { CarbSnackRule(75.0, 30.0, 60.0, 0.0) }
        )
        invalid.forEachIndexed { index, build -> assertThrows<IllegalArgumentException>("cas $index") { build() } }
        CarbSnackRule(0.0, 30.0, 30.0, 1.0)
        SportRules(minIntakeIntervalMinutes = 30.0, maxIntakeIntervalMinutes = 30.0, intakeIntervalMinutes = 30.0)
    }

    @Test
    fun `sport interval bounds must fit the schedule bounds and hold the interval`() {
        fun parameters(rules: SportRules) = EngineParameters(sportRules = mapOf(Sport.SWIMMING to rules))

        assertThrows<IllegalArgumentException> { parameters(SportRules(minIntakeIntervalMinutes = 4.0)) }
        assertThrows<IllegalArgumentException> { parameters(SportRules(maxIntakeIntervalMinutes = 121.0)) }
        // Intervalle (du sport ou commun) hors des bornes du sport.
        assertThrows<IllegalArgumentException> {
            parameters(
                SportRules(
                    intakeIntervalMinutes = 50.0,
                    minIntakeIntervalMinutes = 20.0,
                    maxIntakeIntervalMinutes = 45.0
                )
            )
        }
        assertThrows<IllegalArgumentException> { parameters(SportRules(minIntakeIntervalMinutes = 25.0)) }
        parameters(SportRules(minIntakeIntervalMinutes = 5.0, maxIntakeIntervalMinutes = 120.0))
        parameters(SportRules(minIntakeIntervalMinutes = 20.0))
    }

    private companion object {
        /** Sports à terre, aux règles communes (vélo, course, trail). */
        val LAND = Sport.entries.filter { it.waterVenues.isEmpty() }
    }
}

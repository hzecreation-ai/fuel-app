package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionOutcome
import app.fuel.domain.StartDay
import app.fuel.domain.toPrefill
import app.fuel.engine.AssumptionCode
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA du ticket 018 : séance Intervals.icu → formulaire → moteur. Le travail prévu (`joules`) est contrôlé par le
 * moteur (`PLANNED_WORK_*`). Les tests `@Ignore` documentent des bugs ouverts : retirer l'annotation une fois corrigé.
 */
class IntervalsQaTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-11-25T08:07:00Z")
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 250, weightKg = 70.0)
    private val calculator = SessionCalculator()

    /** Fixture `events_week.json` : 1 h 30, IF 0,724, FTP Intervals 250 W, 918 kJ (Pmoy 170 W, NP 181 W). */
    private fun ride(joules: Double? = 918_000.0, ftp: Int? = 250) = PlannedWorkout(
        id = "81000001", name = "Sweet spot 3x15", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.parse("2026-11-26T09:30:00"), durationMinutes = 90, intensityFactor = 0.724,
        level = IntensityLevel.EASY, ftpWatts = ftp, plannedWorkJoules = joules, distanceKm = null,
        trainingLoad = 79, carbsPerHour = 70, missing = emptySet()
    )

    private fun form(workout: PlannedWorkout, profile: UserProfile = this.profile): SessionForm =
        SessionForm.initial(profile, now, zone).prefilled(workout.toPrefill(profile, zone), profile, now, zone)

    private fun calculate(form: SessionForm, profile: UserProfile = this.profile): SessionOutcome =
        calculator.calculate(requireNotNull(form.toRequest(profile)) { "saisie illisible" })

    private fun SessionOutcome.calc() = (this as SessionOutcome.Success).calculation

    @Test
    fun `coherent planned work is used without warning`() {
        val calc = calculate(form(ride())).calc()

        assertEquals(918_000.0, calc.request.plannedWorkJoules!!, 0.0)
        assertTrue(AssumptionCode.PLANNED_WORK_USED in calc.assumptions)
        assertFalse(WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings)
        assertEquals(612.0, calc.carbs.step(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK)!!, 0.5)
    }

    @Test
    fun `planned work above the intensity gives the engine warning`() {
        // Pmoy implicite 204 W > NP 181 W × 1,05.
        val calc = calculate(form(ride(joules = 1_100_000.0))).calc()

        assertTrue(WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings)
    }

    @Test
    fun `planned work far below the intensity gives the engine warning`() {
        // Pmoy implicite 80 W < NP 181 W / VI max 2,0 × 0,95 = 86 W.
        val calc = calculate(form(ride(joules = 432_000.0))).calc()

        assertTrue(WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings)
    }

    @Test
    fun `absurd planned work is refused by the engine`() {
        // Pmoy implicite 500 W > IF max 1,5 × 250 W.
        val outcome = calculate(form(ride(joules = 2_700_000.0)))

        assertTrue(InputError.PLANNED_WORK_OUT_OF_RANGE in (outcome as SessionOutcome.Invalid).errors)
    }

    @Test
    fun `planned work is ignored without FTP in the profile (level mode)`() {
        val noFtp = profile.copy(ftpW = null)
        val form = form(ride(), noFtp)

        assertEquals(IntensityMode.LEVEL, form.intensityMode)
        assertNull(form.plannedWorkJoules)
        assertNull(calculate(form, noFtp).calc().request.plannedWorkJoules)
    }

    @Test
    fun `different FTPs - joules computed by Intervals with its own FTP trigger the warning`() {
        // Profil 210 W (utilisée), Intervals 250 W : NP 152 W, Pmoy implicite 170 W > 152 × 1,05.
        val profile210 = profile.copy(ftpW = 210)
        val calc = calculate(form(ride(), profile210), profile210).calc()

        assertTrue(WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings)
    }

    @Test
    fun `IF of the prefill is the normalized fraction, not the percent`() {
        val form = form(ride())

        assertEquals(IntensityMode.IF, form.intensityMode)
        assertEquals(0.724, SessionForm.parseDecimal(form.intensityFactorText)!!, 1e-9)
    }

    @Test
    fun `changing the duration after the pick stops using the planned work, or warns`() {
        // 1 h 30 → 2 h 30 : 918 kJ sur 2 h 30 = Pmoy 102 W, au-dessus du seuil bas (86 W) ⇒ aucun avertissement,
        // et l'énergie tombe de 652 kJ/h (IF) à 367 kJ/h sans que l'utilisateur le voie.
        val edited = form(ride()).copy(durationHoursText = "2", durationMinutesText = "30")
        val calc = calculate(edited).calc()

        val joulesStillUsed = calc.request.plannedWorkJoules != null
        val warned = WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings
        assertTrue("joules utilisés sans avertissement", !joulesStillUsed || warned)
    }

    @Test
    fun `changing the IF after the pick stops using the planned work, or warns`() {
        val edited = form(ride()).copy(intensityFactorText = "0,85")
        val calc = calculate(edited).calc()

        val joulesStillUsed = calc.request.plannedWorkJoules != null
        val warned = WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings
        assertTrue("joules utilisés sans avertissement", !joulesStillUsed || warned)
    }

    @Test
    fun `workout three days ahead keeps its exact date, today clears it`() {
        val form = form(ride().copy(start = LocalDateTime.parse("2026-11-28T06:00:00")))

        assertEquals("2026-11-28", form.startDateIso)
        assertEquals(Instant.parse("2026-11-28T05:00:00Z").toEpochMilli(), form.startAtMillis(now, zone))
        val today = form(ride().copy(start = LocalDateTime.parse("2026-11-25T18:00:00")))
        assertNull(today.startDateIso)
        assertEquals(StartDay.TODAY, today.startDay)
        val tomorrow = form(ride().copy(start = LocalDateTime.parse("2026-11-26T18:00:00")))
        assertNull(tomorrow.startDateIso)
        assertEquals(StartDay.TOMORROW, tomorrow.startDay)
    }

    @Test
    fun `unknown sport keeps the profile sport and its level`() {
        val swim = ride().copy(
            sport = null,
            // Type inconnu (« Swim » est reconnu depuis le 084-h).
            typeLabel = "NordicSki",
            intensityFactor = null,
            plannedWorkJoules = null,
            level = IntensityLevel.EASY,
            missing = setOf(MissingField.SPORT)
        )
        val form = form(swim)

        assertEquals(Sport.CYCLING, form.sport)
        assertEquals("1", form.durationHoursText)
        assertNull(form.plannedWorkJoules)
    }
}

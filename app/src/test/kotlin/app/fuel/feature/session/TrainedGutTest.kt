package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.UserProfile
import app.fuel.domain.ProfileForm
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.TrainedGutFacts
import app.fuel.engine.CyclingParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 097 : réglage « intestin entraîné » du profil jusqu'au calcul vélo, et plafond selon la durée. */
class TrainedGutTest {
    private val calculator = SessionCalculator()
    private val zone = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-12-02T08:07:00Z")
    private val cyclist = UserProfile(mainSport = Sport.CYCLING, ftpW = 300, weightKg = 70.0)

    /** 3 h à IF 0,76, FTP 300 W : 101,6 g/h brut (étude du PO, P2). */
    private val longRide = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 180.0,
        ftpWatts = 300.0,
        intensityFactor = 0.76
    )

    private fun success(request: SessionRequest, c: SessionCalculator = calculator): SessionCalculation =
        (c.calculate(request) as SessionOutcome.Success).calculation

    @Test
    fun `long ride is capped at 90 g per hour by default and 120 with a trained gut`() {
        val usual = success(longRide)
        assertEquals(90.0, usual.carbs.values.targetGramsPerHour, 1e-9)
        assertEquals(90.0, usual.carbs.step(StepId.SOFT_CAP)!!, 1e-9)
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in usual.warnings)

        val trained = success(longRide.copy(trainedGut = true))
        assertEquals(101.57, trained.carbs.values.targetGramsPerHour, 0.01)
        assertEquals(120.0, trained.carbs.step(StepId.SOFT_CAP)!!, 1e-9)
        assertFalse(WarningCode.CAPPED_AT_SOFT_CAP in trained.warnings)
    }

    /** CA4 : course et trail gardent leur matrice et leur plafond de 90 g/h, quel que soit le réglage. */
    @Test
    fun `running ignores the trained gut setting`() {
        val running = SessionRequest(
            sport = Sport.RUNNING,
            intensityMode = IntensityMode.LEVEL,
            durationMinutes = 300.0,
            level = IntensityLevel.RACE
        )
        assertEquals(
            success(running).carbs.values,
            success(running.copy(trainedGut = true)).carbs.values
        )
        assertEquals(90.0, success(running).carbs.step(StepId.SOFT_CAP)!!, 0.0)
    }

    /** Le réglage n'entre dans l'entrée moteur que pour le vélo avec puissance (une course n'est pas recalculée). */
    @Test
    fun `request carries the setting for power cycling only`() {
        val profile = cyclist.copy(trainedGut = true)
        val bike = SessionForm.initial(profile, now, zone).copy(
            durationHoursText = "3",
            durationMinutesText = "0",
            intensityFactorText = "0,76"
        )
        assertTrue(bike.toRequest(profile)!!.trainedGut)
        assertFalse(bike.toRequest(cyclist)!!.trainedGut)

        val run = bike.withSport(Sport.RUNNING, hasFtp = true)
        assertFalse(run.toRequest(profile)!!.trainedGut)
        val bikeWithoutPower = bike.copy(intensityMode = IntensityMode.LEVEL)
        assertFalse(bikeWithoutPower.toRequest(profile)!!.trainedGut)
    }

    /** Une entrée enregistrée avant le 097 (sans la clé) se relit avec l'intestin non entraîné. */
    @Test
    fun `stored request without the key reads as not trained`() {
        val json = PersistenceJson.encodeToString(SessionRequest.serializer(), longRide.copy(trainedGut = true))
        assertTrue("\"trainedGut\":true" in json)
        val older = json.replace(",\"trainedGut\":true", "")
        assertFalse("trainedGut" in older)
        assertFalse(PersistenceJson.decodeFromString(SessionRequest.serializer(), older).trainedGut)
    }

    /**
     * CA6 / PRO-3 CA2 : une séance enregistrée en version 6 (paramètres sans tables de plafond) recalculée avec ses
     * paramètres garde son plafond fixe de 120 g/h.
     */
    @Test
    fun `session saved with version 6 parameters keeps its fixed cap`() {
        val v6 = SessionCalculator(EngineParameters.DEFAULT.copy(cycling = CyclingParameters()))
        val result = success(longRide, v6)
        assertEquals(101.57, result.carbs.values.targetGramsPerHour, 0.01)
        assertEquals(120.0, result.carbs.step(StepId.SOFT_CAP)!!, 0.0)
    }

    @Test
    fun `profile form reads and applies the setting, off by default`() {
        assertFalse(ProfileForm().trainedGut)
        val profile = cyclist.copy(trainedGut = true)
        val form = ProfileForm.from(profile)
        assertTrue(form.trainedGut)
        assertFalse(form.copy(trainedGut = false).applyTo(profile).trainedGut)
        assertTrue(ProfileForm.from(cyclist).copy(trainedGut = true).applyTo(cyclist).trainedGut)
    }

    @Test
    fun `help facts are read from the engine`() {
        val facts = TrainedGutFacts.from()
        assertEquals(90.0, facts.usualCapGramsPerHour, 0.0)
        assertEquals(120.0, facts.trainedCapGramsPerHour, 0.0)
        assertEquals(150, facts.fromMinutes)
    }
}

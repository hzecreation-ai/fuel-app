package app.fuel.domain

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.NoIntakeReason
import app.fuel.feature.fueling.SessionTargets
import app.fuel.feature.fueling.TargetsSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 084-d (CA2, CA5) : la séance de natation enregistrée porte sa variante et ses conditions d'eau dans ses
 * colonnes (base v9) ; relue, elle redonne la même saisie, les mêmes cibles (`RECALCULATED`) et la même décision
 * « prises pendant ». Une séance à terre n'a aucune colonne d'eau.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingSessionStorageTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    private val pool = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = 90.0,
        level = IntensityLevel.EASY,
        bodyMassKg = 68.0,
        waterVenue = WaterVenue.POOL,
        waterTemperatureCelsius = 27.5
    )
    private val openWaterFed = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = 240.0,
        level = IntensityLevel.TEMPO,
        bodyMassKg = 68.0,
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureCelsius = 18.0,
        wetsuit = true,
        feedSupport = true
    )
    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 150.0,
        ftpWatts = 210.0,
        intensityFactor = 0.72,
        temperatureCelsius = 24.5,
        relativeHumidityPercent = 60.0,
        bodyMassKg = 70.0
    )

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
    }

    @After
    fun tearDown() = db.close()

    private fun calculate(request: SessionRequest): SessionCalculation =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation

    private fun entityOf(calculation: SessionCalculation): SessionEntity =
        calculation.toSessionEntity(plannedStartAt = 1_700_000_000_000L, weatherSource = WeatherSource.NONE)

    @Test
    fun `a pool session fills the water columns from the request, without feed support`() {
        val entity = entityOf(calculate(pool))

        assertEquals(WaterVenue.POOL, entity.waterVenue)
        assertEquals(27.5, entity.waterTempC!!, 0.0)
        assertEquals(false, entity.wetsuit)
        assertEquals(false, entity.feedSupport)
        // Pas de météo de l'air saisie : colonnes de l'air vides, comme pour toute séance sans température.
        assertNull(entity.tempC)
        assertNull(entity.humidityPct)
    }

    @Test
    fun `an open water session keeps its wetsuit and declared feed support`() {
        val entity = entityOf(calculate(openWaterFed))

        assertEquals(WaterVenue.OPEN_WATER, entity.waterVenue)
        assertEquals(18.0, entity.waterTempC!!, 0.0)
        assertEquals(true, entity.wetsuit)
        assertEquals(true, entity.feedSupport)
    }

    @Test
    fun `a water session without temperature keeps a null water temperature`() {
        val entity = entityOf(calculate(pool.copy(waterTemperatureCelsius = null)))

        assertEquals(WaterVenue.POOL, entity.waterVenue)
        assertNull(entity.waterTempC)
        assertEquals(false, entity.wetsuit)
    }

    @Test
    fun `a land session has no water column and its other columns are unchanged`() {
        val calculation = calculate(ride)
        val entity = entityOf(calculation)

        assertNull(entity.waterVenue)
        assertNull(entity.waterTempC)
        assertNull(entity.wetsuit)
        assertNull(entity.feedSupport)
        assertEquals(24.5, entity.tempC!!, 0.0)
        assertEquals(60.0, entity.humidityPct!!, 0.0)
        assertEquals(ride, entity.storedRequest())
        assertEquals(TargetsSource.RECALCULATED, SessionTargets.of(entity).source)
    }

    @Test
    fun `a saved swimming session reads back with the same variant, water and intake decision`() = runTest {
        for (request in listOf(pool, openWaterFed)) {
            val calculation = calculate(request)
            val id = sessions.create(entityOf(calculation))

            val saved = sessions.get(id)!!
            assertEquals(request.waterVenue, saved.waterVenue)
            assertEquals(request.waterTemperatureCelsius, saved.waterTempC)
            assertEquals(request.wetsuit, saved.wetsuit)
            assertEquals(request.feedSupport, saved.feedSupport)
            assertEquals(request, saved.storedRequest())

            val targets = SessionTargets.of(saved)
            assertEquals(TargetsSource.RECALCULATED, targets.source)
            assertEquals(calculation.carbs.values.targetGramsPerHour, targets.targets.carbsGramsPerHour, 0.0)
            assertEquals(calculation.hydration, targets.targets.hydration)
            val again = calculate(saved.storedRequest())
            assertEquals(calculation.intakesDuring, again.intakesDuring)
        }
    }

    @Test
    fun `the intake decision differs between the pool and a fed open water session`() {
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), calculate(pool).intakesDuring)
        assertEquals(IntakesDuringEffort.Allowed, calculate(openWaterFed).intakesDuring)
    }
}

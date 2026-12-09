package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.StartDay
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.NoIntakeReason
import app.fuel.network.weather.WeatherForecast
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-e (CA1 à CA4, CA7) : saisie d'une séance de natation dans [SessionForm], sans écran. Le sport d'eau est
 * celui dont le catalogue déclare des variantes (`Sport.waterVenues`) ; la natation reste masquée des listes (D6), le
 * formulaire est donc construit avec le sport fixé.
 */
class SwimmingSessionFormTest {
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0)
    private val calculator = SessionCalculator()

    /** Sport d'eau du catalogue, lu par ses caractéristiques (aucune constante comparée). */
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }
    private val landSport = Sport.entries.first { it.waterVenues.isEmpty() && it.supportsPower }

    /** Formulaire de vélo avec météo, puis passage au sport d'eau (comme un appui sur sa tuile). */
    private val ride = SessionForm(
        sport = landSport,
        intensityMode = IntensityMode.IF,
        startDay = StartDay.TOMORROW,
        startTimeText = "08:00",
        durationHoursText = "3",
        durationMinutesText = "0",
        intensityFactorText = "0,7",
        temperatureText = "24",
        humidityText = "60"
    )
    private val swim = ride.withSport(waterSport, hasFtp = true).copy(intensityMode = IntensityMode.LEVEL)

    private fun request(form: SessionForm): SessionRequest = form.toRequest(profile)!!

    private fun calculate(form: SessionForm) = calculator.calculate(request(form))

    @Test
    fun `the water sport is the swimming of the catalogue, pool by default (CA1)`() {
        assertEquals(Sport.SWIMMING, waterSport)
        assertEquals(WaterVenue.POOL, swim.venue)
        assertFalse(swim.usesAirWeather)
        assertFalse(swim.feedSupportOffered)
        assertEquals(WaterVenue.POOL, SessionForm.defaultVenue(waterSport))
        assertNull(SessionForm.defaultVenue(landSport))
        assertNull(ride.venue)
        assertTrue(ride.usesAirWeather)
    }

    @Test
    fun `pool - no feed support is ever sent, no air weather, the engine accepts it (CA1, CA4)`() {
        val pool = swim.copy(feedSupport = true)
        val request = request(pool)
        assertEquals(WaterVenue.POOL, request.waterVenue)
        assertFalse(request.feedSupport)
        assertNull(request.waterTemperatureCelsius)
        assertFalse(request.wetsuit)
        assertNull(request.temperatureCelsius)
        assertNull(request.relativeHumidityPercent)
        assertNull(request.ftpWatts)
        assertTrue(calculate(pool) is SessionOutcome.Success)
    }

    @Test
    fun `open water with and without feed support (CA1, CA4)`() {
        val open = swim.withWaterVenue(WaterVenue.OPEN_WATER)
        assertTrue(open.feedSupportOffered)
        // Faux par défaut.
        assertFalse(open.feedSupport)
        val without = request(open)
        assertEquals(WaterVenue.OPEN_WATER, without.waterVenue)
        assertFalse(without.feedSupport)

        val with = request(open.copy(feedSupport = true))
        assertTrue(with.feedSupport)
        val calculation = (calculator.calculate(with) as SessionOutcome.Success).calculation
        val dry = (calculator.calculate(without) as SessionOutcome.Success).calculation
        // 3 h avec ravitaillement : prises pendant ; sans ravitaillement : rien pendant.
        assertEquals(IntakesDuringEffort.Allowed, calculation.intakesDuring)
        assertTrue(calculation.carbs.values.targetGramsPerHour > 0.0)
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), dry.intakesDuring)
    }

    @Test
    fun `back to the pool switches the feed support off (CA1)`() {
        val back = swim.withWaterVenue(WaterVenue.OPEN_WATER).copy(feedSupport = true).withWaterVenue(WaterVenue.POOL)
        assertFalse(back.feedSupport)
        assertFalse(back.feedSupportOffered)
        assertTrue(calculate(back) is SessionOutcome.Success)
    }

    @Test
    fun `water temperature absent, entered, unreadable and out of the engine bounds (CA2)`() {
        assertNull(request(swim).waterTemperatureCelsius)
        assertEquals(22.5, request(swim.copy(waterTemperatureText = "22,5")).waterTemperatureCelsius!!, 0.0)
        assertEquals(0.0, request(swim.copy(waterTemperatureText = "0")).waterTemperatureCelsius!!, 0.0)
        assertTrue(calculate(swim.copy(waterTemperatureText = "0")) is SessionOutcome.Success)
        assertTrue(calculate(swim.copy(waterTemperatureText = "40")) is SessionOutcome.Success)

        val unreadable = swim.copy(waterTemperatureText = "tiède")
        assertEquals(mapOf(SessionField.WATER_TEMPERATURE to FieldIssue.INVALID), unreadable.fieldIssues())
        assertNull(unreadable.toRequest(profile))

        listOf("40,5", "-1", "55").forEach { text ->
            val form = swim.copy(waterTemperatureText = text)
            assertTrue(form.fieldIssues().isEmpty())
            val outcome = calculate(form) as SessionOutcome.Invalid
            assertEquals(listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE), outcome.errors)
            assertEquals(SessionField.WATER_TEMPERATURE, form.firstErrorField(outcome.errors))
        }
        assertEquals(SessionField.WATER_TEMPERATURE, SessionForm.fieldOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE))
    }

    @Test
    fun `wetsuit with or without temperature, and back to the default (CA2)`() {
        val wetsuit = swim.copy(wetsuit = true)
        assertTrue(request(wetsuit).wetsuit)
        assertNull(request(wetsuit).waterTemperatureCelsius)
        assertTrue(wetsuit.waterSettingsCustom)
        assertEquals(WaterSummary.WETSUIT, WaterSummary.of(wetsuit))
        val warm = wetsuit.copy(waterTemperatureText = "26")
        assertEquals(WaterSummary.TEMPERATURE_WETSUIT, WaterSummary.of(warm))
        assertEquals(WaterSummary.TEMPERATURE, WaterSummary.of(warm.copy(wetsuit = false)))
        assertTrue(calculate(warm) is SessionOutcome.Success)

        val reset = warm.withDefaultWater()
        assertEquals("", reset.waterTemperatureText)
        assertFalse(reset.wetsuit)
        assertFalse(reset.waterSettingsCustom)
        assertEquals(WaterSummary.DEFAULT, WaterSummary.of(reset))
    }

    @Test
    fun `the folded summary only repeats a readable temperature within the engine bounds (review 084-e)`() {
        assertEquals(22.5, WaterSummary.temperatureOf(swim.copy(waterTemperatureText = " 22,5 "))!!, 0.0)
        assertEquals(0.0, WaterSummary.temperatureOf(swim.copy(waterTemperatureText = "0"))!!, 0.0)
        assertEquals(40.0, WaterSummary.temperatureOf(swim.copy(waterTemperatureText = "40"))!!, 0.0)
        listOf("tiède", "45", "-1", "").forEach { text ->
            val form = swim.copy(waterTemperatureText = text)
            assertNull(WaterSummary.temperatureOf(form))
            assertEquals(WaterSummary.DEFAULT, WaterSummary.of(form))
            assertEquals(WaterSummary.WETSUIT, WaterSummary.of(form.copy(wetsuit = true)))
        }
    }

    @Test
    fun `a water sport empties the air weather, and its fields are no longer checked (CA2, CA4)`() {
        val forecast = ride.withForecast(
            WeatherForecast(31.0, 40.0, Instant.EPOCH, peakTemperatureCelsius = 33.0),
            0,
            1
        )
        val swimming = forecast.withSport(waterSport, hasFtp = true)
        assertEquals("", swimming.temperatureText)
        assertEquals("", swimming.humidityText)
        assertFalse(swimming.weatherFromForecast)
        assertNull(swimming.forecastWindow)
        assertNull(swimming.forecastPeakTemperature)
        assertNull(swimming.forecastDeparture)
        // Saisie restaurée incohérente : la météo de l'air n'est ni contrôlée ni envoyée.
        val stale = swimming.copy(temperatureText = "abc", humidityText = "60")
        assertTrue(stale.fieldIssues().isEmpty())
        assertNull(request(stale).temperatureCelsius)
        assertNull(request(stale).relativeHumidityPercent)
    }

    @Test
    fun `leaving swimming resets the water fields - open water with feed support then cycling is valid`() {
        val open = swim.withWaterVenue(WaterVenue.OPEN_WATER)
            .copy(feedSupport = true, waterTemperatureText = "19", wetsuit = true)
        val back = open.withSport(landSport, hasFtp = true)
            .copy(intensityFactorText = "0,7", intensityMode = IntensityMode.IF)
        assertNull(back.waterVenue)
        assertEquals("", back.waterTemperatureText)
        assertFalse(back.wetsuit)
        assertFalse(back.feedSupport)
        val request = request(back)
        assertNull(request.waterVenue)
        assertFalse(request.feedSupport)
        assertFalse(request.wetsuit)
        assertTrue(calculate(back) is SessionOutcome.Success)

        // Même une saisie restaurée qui garderait de l'eau n'envoie rien pour un sport à terre.
        val stale = back.copy(waterVenue = WaterVenue.OPEN_WATER, feedSupport = true, wetsuit = true)
        assertNull(request(stale).waterVenue)
        assertFalse(request(stale).feedSupport)
        assertTrue(calculate(stale) is SessionOutcome.Success)

        // Revenir à la natation repart des valeurs par défaut.
        val again = back.withSport(waterSport, hasFtp = true)
        assertEquals(WaterVenue.POOL, again.venue)
        assertFalse(again.feedSupport)
    }

    @Test
    fun `same sport keeps the water fields (profile changed during the input)`() {
        val open = swim.withWaterVenue(WaterVenue.OPEN_WATER).copy(feedSupport = true, waterTemperatureText = "21")
        assertEquals(open, open.withSport(waterSport, hasFtp = false))
    }

    @Test
    fun `perceived intensity only, exactly as for running (CA3)`() {
        val running = Sport.entries.first {
            !it.supportsPower && !it.supportsCourseEstimate && it.waterVenues.isEmpty()
        }
        assertFalse(waterSport.supportsPower)
        assertEquals(SessionForm.availableModes(running, true), SessionForm.availableModes(waterSport, true))
        assertEquals(listOf(IntensityMode.LEVEL, IntensityMode.RPE), SessionForm.availableModes(waterSport, true))
        assertEquals(IntensityMode.LEVEL, SessionForm.defaultMode(waterSport, true))
        // Un mode puissance du vélo ne survit pas au passage à la natation.
        assertEquals(IntensityMode.LEVEL, ride.withSport(waterSport, hasFtp = true).intensityMode)

        val rpe = request(swim.copy(intensityMode = IntensityMode.RPE, rpe = 7))
        assertEquals(7, rpe.rpe)
        assertNull(rpe.level)
        val level = request(swim.copy(level = IntensityLevel.TEMPO))
        assertEquals(IntensityLevel.TEMPO, level.level)
        // Ni puissance, ni FTP, ni travail prévu.
        assertNull(level.intensityFactor)
        assertNull(level.averagePowerWatts)
        assertNull(level.plannedWorkJoules)
        assertFalse(level.trainedGut)
    }

    @Test
    fun `visible fields - water temperature instead of the air weather (CA2)`() {
        val fields = SessionFormLayout.visibleFields(swim)
        assertTrue(SessionField.WATER_TEMPERATURE in fields)
        assertFalse(SessionField.TEMPERATURE in fields)
        assertFalse(SessionField.HUMIDITY in fields)
        assertFalse(SessionField.WATER_TEMPERATURE in SessionFormLayout.visibleFields(ride))
        // Erreurs sans champ (lieu absent, ravitaillement refusé) : bloc « À corriger ».
        val banner = listOf(InputError.WATER_VENUE_INVALID, InputError.WATER_TEMPERATURE_OUT_OF_RANGE)
        assertEquals(listOf(InputError.WATER_VENUE_INVALID), SessionFormLayout.bannerErrors(banner, swim))
        assertTrue(SessionFormLayout.waterSettingsExpanded(requested = false, waterError = true))
        assertFalse(SessionFormLayout.waterSettingsExpanded(requested = false, waterError = false))
    }

    @Test
    fun `initial form of a water main sport starts in the pool, and the hidden sport stays selectable once set`() {
        val initial = SessionForm.initial(profile.copy(mainSport = waterSport), Instant.EPOCH, java.time.ZoneOffset.UTC)
        assertEquals(WaterVenue.POOL, initial.waterVenue)
        assertNull(SessionForm.initial(profile, Instant.EPOCH, java.time.ZoneOffset.UTC).waterVenue)
        val offered = Sport.entries.filter { it.waterVenues.isEmpty() }
        assertEquals(offered, SessionFormLayout.sportChoices(offered, landSport))
        assertEquals(offered + waterSport, SessionFormLayout.sportChoices(offered, waterSport))
    }
}

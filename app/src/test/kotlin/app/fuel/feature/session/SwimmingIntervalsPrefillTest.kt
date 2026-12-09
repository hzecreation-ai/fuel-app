package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionPrefill
import app.fuel.domain.needsInput
import app.fuel.domain.toPrefill
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.network.intervals.IntervalsSportTypes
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
 * Ticket 084-h (CA2, CA3) : pré-remplissage d'une séance de natation Intervals.icu. `Swim` ⇒ piscine, `OpenWaterSwim`
 * ⇒ eau libre **sans** ravitaillement ; durée et niveau repris ; ni puissance, ni FTP, ni distance, ni eau saisie
 * (valeur par défaut du moteur), ni météo de l'air. Le profil a une FTP et le vélo pour sport principal : rien du vélo
 * ne doit passer à la natation.
 */
class SwimmingIntervalsPrefillTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-12-09T08:00:00Z")
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 250, weightKg = 70.0)
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    /** Séance telle que la donne le mappeur pour un type d'eau ([IntervalsSportTypes.typeOf]). */
    private fun swim(venue: WaterVenue, minutes: Int = 90) = PlannedWorkout(
        id = "83000002", name = "Traversée du lac", category = "RACE_B", typeLabel = IntervalsSportTypes.typeOf(venue),
        sport = IntervalsSportTypes.sportOf(IntervalsSportTypes.typeOf(venue)),
        start = LocalDateTime.parse("2026-12-12T09:00:00"), durationMinutes = minutes, intensityFactor = null,
        level = IntensityLevel.TEMPO, ftpWatts = null, plannedWorkJoules = null, distanceKm = 4.0,
        trainingLoad = 80, carbsPerHour = null, missing = emptySet(), waterVenue = venue
    )

    private fun form(workout: PlannedWorkout): SessionForm =
        SessionForm.initial(profile, now, zone).prefilled(workout.toPrefill(profile, zone), profile, now, zone)

    @Test
    fun `the prefill carries the venue and nothing of power or distance`() {
        val prefill = swim(WaterVenue.OPEN_WATER).toPrefill(profile, zone)

        assertEquals(waterSport, prefill.sport)
        assertEquals(WaterVenue.OPEN_WATER, prefill.waterVenue)
        assertEquals(90, prefill.durationMinutes)
        assertEquals(IntensityMode.LEVEL, prefill.intensityMode)
        assertEquals(IntensityLevel.TEMPO, prefill.level)
        assertNull(prefill.intensityFactor)
        assertNull(prefill.plannedWorkJoules)
        assertNull(prefill.blocksAveragePowerWatts)
        assertNull(prefill.distanceKm)
        assertEquals(SessionOrigin.INTERVALS, prefill.origin.origin)
        assertEquals("83000002", prefill.origin.externalId)
    }

    @Test
    fun `Swim opens a pool swim with its duration`() {
        val form = form(swim(WaterVenue.POOL, minutes = 45))

        assertEquals(waterSport, form.sport)
        assertEquals(WaterVenue.POOL, form.venue)
        assertFalse(form.feedSupport)
        assertFalse(form.feedSupportOffered)
        assertEquals("0", form.durationHoursText)
        assertEquals("45", form.durationMinutesText)
        assertEquals(IntensityMode.LEVEL, form.intensityMode)
        assertEquals(IntensityLevel.TEMPO, form.level)
    }

    @Test
    fun `OpenWaterSwim opens an open water swim without feed support`() {
        val form = form(swim(WaterVenue.OPEN_WATER))

        assertEquals(waterSport, form.sport)
        assertEquals(WaterVenue.OPEN_WATER, form.venue)
        // Ravitaillement proposé (eau libre) mais jamais déduit d'Intervals.icu : à faux.
        assertTrue(form.feedSupportOffered)
        assertFalse(form.feedSupport)
        assertEquals("1", form.durationHoursText)
        assertEquals("30", form.durationMinutesText)
    }

    @Test
    fun `the request has the venue, no feed support, the default water and no air weather`() {
        listOf(WaterVenue.POOL, WaterVenue.OPEN_WATER).forEach { venue ->
            val form = form(swim(venue))
            val request = form.toRequest(profile)!!

            assertEquals(venue, request.waterVenue)
            assertFalse(request.feedSupport)
            assertNull(request.waterTemperatureCelsius)
            assertFalse(request.wetsuit)
            assertFalse(form.usesAirWeather)
            assertEquals("", form.temperatureText)
            assertEquals("", form.humidityText)
            assertNull(request.intensityFactor)
            assertNull(request.plannedWorkJoules)
            assertNull(request.ftpWatts)
            assertEquals(90.0, request.durationMinutes!!, 0.0)
        }
    }

    @Test
    fun `a complete swim is calculated directly`() {
        assertFalse(swim(WaterVenue.POOL).needsInput(profile))
        assertFalse(swim(WaterVenue.OPEN_WATER).needsInput(profile))
    }

    @Test
    fun `a venue the sport does not offer is ignored`() {
        val land = Sport.entries.first { it.waterVenues.isEmpty() }
        val form = SessionForm.initial(profile, now, zone)
            .prefilled(SessionPrefill(sport = land, waterVenue = WaterVenue.OPEN_WATER), profile, now, zone)

        assertEquals(land, form.sport)
        assertNull(form.venue)
        assertNull(form.toRequest(profile)?.waterVenue)
    }

    @Test
    fun `a prefill without venue keeps the default pool`() {
        val form = SessionForm.initial(profile, now, zone)
            .prefilled(SessionPrefill(sport = waterSport, durationMinutes = 60), profile, now, zone)

        assertEquals(WaterVenue.POOL, form.venue)
    }
}

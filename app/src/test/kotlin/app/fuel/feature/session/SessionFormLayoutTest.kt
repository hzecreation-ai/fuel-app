package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.domain.EditUnavailable
import app.fuel.domain.SavedSessionRecord
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionRequest
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Règles pures du formulaire J (ticket 075) et du retour protégé (BUG-112). */
class SessionFormLayoutTest {
    @Test
    fun `side by side fields stack above 130 percent`() {
        assertFalse(SessionFormLayout.stacksFields(1f))
        assertFalse(SessionFormLayout.stacksFields(1.3f))
        assertTrue(SessionFormLayout.stacksFields(1.5f))
        assertTrue(SessionFormLayout.stacksFields(2f))
    }

    @Test
    fun `visible fields follow the sport and the intensity mode`() {
        val ride = SessionForm(sport = Sport.CYCLING, intensityMode = IntensityMode.IF)
        assertEquals(
            setOf(
                SessionField.START_TIME,
                SessionField.DURATION,
                SessionField.INTENSITY_FACTOR,
                SessionField.VARIABILITY_INDEX,
                SessionField.TEMPERATURE,
                SessionField.HUMIDITY
            ),
            SessionFormLayout.visibleFields(ride)
        )
        val power = SessionFormLayout.visibleFields(ride.copy(intensityMode = IntensityMode.POWER_VI))
        assertTrue(SessionField.AVERAGE_POWER in power)
        assertFalse(SessionField.INTENSITY_FACTOR in power)

        val trail = SessionFormLayout.visibleFields(SessionForm(sport = Sport.TRAIL, intensityMode = IntensityMode.RPE))
        assertTrue(SessionField.DISTANCE in trail && SessionField.ELEVATION in trail)
        assertFalse(SessionField.VARIABILITY_INDEX in trail)
    }

    @Test
    fun `engine errors go under their field, the others in the banner, never twice`() {
        val form = SessionForm(sport = Sport.CYCLING, intensityMode = IntensityMode.IF)
        val errors = listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE, InputError.FTP_OUT_OF_RANGE)

        assertEquals(
            InputError.INTENSITY_FACTOR_OUT_OF_RANGE,
            SessionFormLayout.fieldError(errors, SessionField.INTENSITY_FACTOR)
        )
        assertNull(SessionFormLayout.fieldError(errors, SessionField.DURATION))
        assertEquals(listOf(InputError.FTP_OUT_OF_RANGE), SessionFormLayout.bannerErrors(errors, form))
    }

    @Test
    fun `an error on a hidden field stays in the banner`() {
        val run = SessionForm(sport = Sport.RUNNING, intensityMode = IntensityMode.RPE)
        val errors = listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE)

        assertEquals(errors, SessionFormLayout.bannerErrors(errors, run))
    }

    @Test
    fun `leaving asks only with unsaved input, never while loading or auto calculating`() {
        val form = SessionForm()
        val pristine = NewSessionUiState(form = form, pristineForm = form)
        val changed = pristine.copy(form = form.copy(durationHoursText = "2"))

        assertFalse(SessionFormLayout.confirmsLeave(pristine))
        assertTrue(SessionFormLayout.confirmsLeave(changed))
        assertFalse(SessionFormLayout.confirmsLeave(changed.copy(autoCalculating = true)))
        assertFalse(SessionFormLayout.confirmsLeave(changed.copy(edit = SessionEditUi(sessionId = 1, loading = true))))
        assertFalse(SessionFormLayout.confirmsLeave(changed.copy(edit = SessionEditUi(sessionId = 1, deleted = true))))
        assertFalse(
            SessionFormLayout.confirmsLeave(
                changed.copy(edit = SessionEditUi(sessionId = 1, unavailable = EditUnavailable.NOT_FOUND))
            )
        )
    }

    @Test
    fun `BUG-144 an edited session opened without calculation and untouched asks nothing`() {
        val form = SessionForm(durationHoursText = "1")
        val request = SessionRequest(sport = Sport.CYCLING, intensityMode = IntensityMode.LEVEL, durationMinutes = 60.0)
        val opened = NewSessionUiState(
            form = form,
            pristineForm = form,
            savedRecord = SavedSessionRecord(7, request, 0L),
            edit = SessionEditUi(sessionId = 7)
        )
        // Sans résultat, `saveStatus` vaut CHANGED : ce n'est pas une modification.
        assertEquals(SaveStatus.CHANGED, opened.saveStatus)
        assertFalse(SessionFormLayout.confirmsLeave(opened))
        assertTrue(SessionFormLayout.confirmsLeave(opened.copy(form = form.copy(durationHoursText = "2"))))
    }

    @Test
    fun `offline and service failures read « weather unavailable », input hints do not`() {
        assertTrue(WeatherFailure.NO_NETWORK.makesWeatherUnavailable())
        assertTrue(WeatherFailure.TIMEOUT.makesWeatherUnavailable())
        assertTrue(WeatherFailure.SERVICE.makesWeatherUnavailable())
        assertTrue(WeatherFailure.PERMISSION_DENIED.makesWeatherUnavailable())
        assertFalse(WeatherFailure.START_TIME_NEEDED.makesWeatherUnavailable())
        assertFalse(WeatherFailure.DEPARTURE_CHANGED.makesWeatherUnavailable())
        assertFalse(WeatherFailure.DURATION_CHANGED.makesWeatherUnavailable())
    }
}

package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.multisport.MultisportLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Saisie d'un triathlon (ticket 085-d1) : formats préremplis (fiche 085-a, intensités du PO du 10/12/2026), remplacement
 * et confirmation, transitions, total, bornes de l'appli, entrée du moteur sans distance.
 */
class TriathlonFormTest {
    private val profile = UserProfile(ftpW = 230, weightKg = 70.0, sweatProfile = SweatProfile.HEAVY, trainedGut = true)
    private val host = SessionForm(sport = Sport.CYCLING, intensityMode = IntensityMode.IF, startTimeText = "08:00")

    private fun chosen(preset: TriathlonPreset?, hasFtp: Boolean = true) = TriathlonForm().withFormat(preset, hasFtp)

    private fun TriathlonForm.minutes(leg: MultisportLeg) = legs.leg(leg).durationMinutes

    @Test
    fun `no format is chosen at opening`() {
        val form = TriathlonForm()
        assertFalse(form.formatChosen)
        assertNull(form.toRequest(host, profile))
    }

    @Test
    fun `each preset fills exactly the durations, transitions and distances of 085-a`() {
        data class Expected(val minutes: List<Int>, val km: List<String>)
        val expected = mapOf(
            TriathlonPreset.SPRINT to Expected(listOf(18, 3, 40, 2, 27), listOf("0,75", "20", "5")),
            TriathlonPreset.STANDARD to Expected(listOf(32, 4, 75, 2, 52), listOf("1,5", "40", "10")),
            TriathlonPreset.HALF to Expected(listOf(40, 5, 175, 3, 125), listOf("1,9", "90", "21,1")),
            TriathlonPreset.FULL to Expected(listOf(80, 8, 375, 5, 285), listOf("3,8", "180", "42,2"))
        )
        expected.forEach { (preset, e) ->
            val form = chosen(preset)
            val legs = form.legs
            assertEquals(
                preset.name,
                e.minutes,
                listOf(
                    form.minutes(MultisportLeg.SWIM),
                    legs.t1Minutes,
                    form.minutes(MultisportLeg.BIKE),
                    legs.t2Minutes,
                    form.minutes(MultisportLeg.RUN)
                )
            )
            assertEquals(
                preset.name,
                e.km,
                listOf(legs.swim.distanceText, legs.bike.distanceText, legs.run.distanceText)
            )
            assertEquals(preset.name, e.minutes.sum(), legs.totalMinutes)
        }
    }

    @Test
    fun `preset intensities are those of the PO, IF on the bike only with an FTP`() {
        val expected = mapOf(
            TriathlonPreset.SPRINT to (IntensityLevel.RACE to "0,9"),
            TriathlonPreset.STANDARD to (IntensityLevel.RACE to "0,85"),
            TriathlonPreset.HALF to (IntensityLevel.THRESHOLD to "0,78"),
            TriathlonPreset.FULL to (IntensityLevel.TEMPO to "0,7")
        )
        expected.forEach { (preset, values) ->
            val (level, factor) = values
            val withFtp = chosen(preset, hasFtp = true).legs
            listOf(withFtp.swim, withFtp.run).forEach {
                assertEquals(IntensityMode.LEVEL, it.intensityMode)
                assertEquals(level, it.level)
            }
            assertEquals(IntensityMode.IF, withFtp.bike.intensityMode)
            assertEquals(factor, withFtp.bike.intensityFactorText)

            val withoutFtp = chosen(preset, hasFtp = false).legs
            assertEquals(IntensityMode.LEVEL, withoutFtp.bike.intensityMode)
            assertEquals(level, withoutFtp.bike.level)
        }
    }

    @Test
    fun `free format prefills T1 4 and T2 2 min, empty sport durations and default modes`() {
        val form = chosen(null)
        assertTrue(form.formatChosen)
        assertNull(form.preset)
        assertEquals(4, form.legs.t1Minutes)
        assertEquals(2, form.legs.t2Minutes)
        TriathlonLegs.SPORT_LEGS.forEach { leg ->
            assertNull(form.minutes(leg))
            assertEquals(SessionForm.defaultMode(leg.sport!!, true), form.legs.leg(leg).intensityMode)
        }
        assertEquals(6, form.legs.totalMinutes)
    }

    @Test
    fun `changing format without any edit replaces everything, intensities included (S to XXL)`() {
        val s = chosen(TriathlonPreset.SPRINT, hasFtp = true)
        assertFalse(s.needsReplaceConfirmation(TriathlonPreset.FULL))
        val xxl = s.withFormat(TriathlonPreset.FULL, hasFtp = true)
        assertEquals("0,7", xxl.legs.bike.intensityFactorText)
        assertEquals(IntensityLevel.TEMPO, xxl.legs.swim.level)
        assertEquals(IntensityLevel.TEMPO, xxl.legs.run.level)
        assertEquals(753, xxl.legs.totalMinutes)

        val noFtp = chosen(TriathlonPreset.SPRINT, hasFtp = false).withFormat(TriathlonPreset.FULL, hasFtp = false)
        assertEquals(IntensityMode.LEVEL, noFtp.legs.bike.intensityMode)
        assertEquals(IntensityLevel.TEMPO, noFtp.legs.bike.level)
    }

    @Test
    fun `an edited value asks for confirmation before another preset, never for free or the same one`() {
        val edited = chosen(TriathlonPreset.STANDARD).withTransition(MultisportLeg.T1, 6)
        assertTrue(edited.needsReplaceConfirmation(TriathlonPreset.HALF))
        assertFalse(edited.needsReplaceConfirmation(TriathlonPreset.STANDARD))
        assertFalse(edited.needsReplaceConfirmation(null))
        val intensity = chosen(TriathlonPreset.STANDARD).editLeg(MultisportLeg.RUN) {
            it.copy(level = IntensityLevel.TEMPO)
        }
        assertTrue(intensity.needsReplaceConfirmation(TriathlonPreset.SPRINT))
        val distance = chosen(TriathlonPreset.STANDARD).editLeg(MultisportLeg.BIKE) { it.copy(distanceText = "42") }
        assertTrue(distance.needsReplaceConfirmation(TriathlonPreset.SPRINT))
    }

    @Test
    fun `free keeps the values and only changes the label`() {
        val edited = chosen(TriathlonPreset.HALF).withTransition(MultisportLeg.T2, 9)
        val free = edited.withFormat(null, hasFtp = true)
        assertNull(free.preset)
        assertEquals(edited.legs, free.legs)
    }

    @Test
    fun `transitions are bounded from 1 to 30 min`() {
        val form = chosen(TriathlonPreset.STANDARD)
        assertEquals(1, form.withTransition(MultisportLeg.T1, 0).legs.t1Minutes)
        assertEquals(30, form.withTransition(MultisportLeg.T2, 31).legs.t2Minutes)
        assertEquals(29, form.withTransition(MultisportLeg.T2, 29).legs.t2Minutes)
    }

    @Test
    fun `only one sport leg is open and closing keeps the input`() {
        val form = chosen(TriathlonPreset.STANDARD).toggle(MultisportLeg.SWIM)
            .editLeg(MultisportLeg.SWIM) { it.copy(distanceText = "1,6") }
            .toggle(MultisportLeg.BIKE)
        assertEquals(MultisportLeg.BIKE, form.expanded)
        assertEquals("1,6", form.legs.swim.distanceText)
        assertNull(form.toggle(MultisportLeg.BIKE).expanded)
    }

    @Test
    fun `the total follows every edit`() {
        val form = chosen(TriathlonPreset.STANDARD).editLeg(MultisportLeg.RUN) {
            it.copy(durationMinutesText = "0", durationHoursText = "1")
        }
        assertEquals(32 + 4 + 75 + 2 + 60, form.legs.totalMinutes)
    }

    @Test
    fun `approximate durations of the summaries are computed (PO section 4)`() {
        assertEquals(90, TriathlonPresetValues.of(TriathlonPreset.SPRINT).approximateMinutes)
        assertEquals(165, TriathlonPresetValues.of(TriathlonPreset.STANDARD).approximateMinutes)
        assertEquals(350, TriathlonPresetValues.of(TriathlonPreset.HALF).approximateMinutes)
        assertEquals(750, TriathlonPresetValues.of(TriathlonPreset.FULL).approximateMinutes)
    }

    @Test
    fun `distance is optional and bounded by the app`() {
        val base = chosen(TriathlonPreset.STANDARD)
        val empty = base.editLeg(MultisportLeg.SWIM) { it.copy(distanceText = "") }
        assertTrue(empty.legsWithIssues().isEmpty())
        assertNull(empty.distances()[MultisportLeg.SWIM])

        listOf(
            MultisportLeg.SWIM to "10,1",
            MultisportLeg.BIKE to "400,5",
            MultisportLeg.RUN to "100,1",
            MultisportLeg.RUN to "0"
        )
            .forEach { (leg, text) ->
                val form = base.editLeg(leg) { it.copy(distanceText = text) }
                assertEquals(
                    text,
                    TriathlonFieldIssue.DISTANCE_OUT_OF_RANGE,
                    form.triathlonIssues(leg)[SessionField.DISTANCE]
                )
                assertNull(form.toRequest(host, profile))
            }
        assertTrue(base.editLeg(MultisportLeg.BIKE) { it.copy(distanceText = "400") }.legsWithIssues().isEmpty())
        val unreadable = base.editLeg(MultisportLeg.BIKE) { it.copy(distanceText = "abc") }
        assertTrue(unreadable.distanceUnreadable(MultisportLeg.BIKE))
        assertEquals(listOf(MultisportLeg.BIKE), unreadable.legsWithIssues())
    }

    @Test
    fun `swimming is limited to 6 h by the app`() {
        val base = chosen(TriathlonPreset.FULL)
        val six = base.editLeg(MultisportLeg.SWIM) { it.copy(durationHoursText = "6", durationMinutesText = "0") }
        assertTrue(six.legsWithIssues().isEmpty())
        val tooLong = base.editLeg(MultisportLeg.SWIM) { it.copy(durationHoursText = "6", durationMinutesText = "1") }
        assertEquals(
            TriathlonFieldIssue.SWIM_DURATION_TOO_LONG,
            tooLong.triathlonIssues(MultisportLeg.SWIM)[SessionField.DURATION]
        )
    }

    @Test
    fun `an empty sport duration is required`() {
        val form = chosen(null).editLeg(MultisportLeg.SWIM) { it.copy(durationMinutesText = "30") }
        assertEquals(listOf(MultisportLeg.BIKE, MultisportLeg.RUN), form.legsWithIssues())
        assertEquals(FieldIssue.REQUIRED, form.fieldIssues(MultisportLeg.BIKE)[SessionField.DURATION])
    }

    @Test
    fun `the engine request never carries a distance and takes the shared conditions once`() {
        val form = chosen(TriathlonPreset.HALF)
        val manual = host.copy(temperatureText = "24", humidityText = "55")
        val request = form.toRequest(manual, profile)!!
        listOf(request.swim, request.bike, request.run).forEach { leg ->
            assertNull(leg.distanceKm)
            assertNull(leg.elevationGainM)
            assertNull(leg.temperatureCelsius)
            assertNull(leg.bodyMassKg)
        }
        listOf(MultisportLeg.SWIM, MultisportLeg.BIKE, MultisportLeg.RUN).forEach { leg ->
            assertNull(request.segmentRequest(leg).distanceKm)
        }
        assertEquals(24.0, request.conditions.temperatureCelsius!!, 0.0)
        assertEquals(55.0, request.conditions.relativeHumidityPercent!!, 0.0)
        assertEquals(70.0, request.conditions.bodyMassKg!!, 0.0)
        assertEquals(SweatProfile.HEAVY, request.conditions.sweatProfile)
        assertTrue(request.conditions.trainedGut)
        assertEquals(TriathlonPreset.HALF, request.preset)
        assertEquals(175.0, request.bike.durationMinutes!!, 0.0)
        assertEquals(0.78, request.bike.intensityFactor!!, 1e-9)
        // Distances : dans `session_segment` seulement.
        assertEquals(
            mapOf(MultisportLeg.SWIM to 1.9, MultisportLeg.BIKE to 90.0, MultisportLeg.RUN to 21.1),
            form.distances()
        )
    }

    @Test
    fun `a saved triathlon is read back to the same input and distances`() {
        val form = chosen(TriathlonPreset.STANDARD).editLeg(MultisportLeg.BIKE) { it.copy(distanceText = "41,5") }
        val request = form.toRequest(host, profile)!!
        val back = TriathlonForm.of(request, form.distances(), hasFtp = true)
        assertEquals(request, back.toRequest(host, profile))
        assertEquals(form.distances(), back.distances())
        assertEquals(TriathlonPreset.STANDARD, back.preset)
    }
}

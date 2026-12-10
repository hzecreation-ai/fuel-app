package app.fuel.feature.profile

import app.fuel.data.model.UserProfile
import app.fuel.domain.FieldError
import app.fuel.domain.ProfileForm
import app.fuel.domain.ProfileLimits
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileFormTest {
    @Test
    fun `ftp accepts 50 to 600 W, empty is allowed`() {
        assertEquals(null, ProfileForm.parseFtp("  ").getOrThrow())
        assertEquals(50, ProfileForm.parseFtp("50").getOrThrow())
        assertEquals(600, ProfileForm.parseFtp(" 600 ").getOrThrow())
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(ftpText = "49").ftpError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(ftpText = "601").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "25O").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "250,5").ftpError)
    }

    @Test
    fun `weight accepts 30 to 200 kg with comma or dot, rounded to 0,1 kg`() {
        assertEquals(null, ProfileForm.parseWeight("").getOrThrow())
        assertEquals(61.5, ProfileForm.parseWeight("61,5").getOrThrow()!!, 0.0)
        assertEquals(61.5, ProfileForm.parseWeight("61.46").getOrThrow()!!, 0.0)
        assertEquals(30.0, ProfileForm.parseWeight("30").getOrThrow()!!, 0.0)
        assertEquals(200.0, ProfileForm.parseWeight("200,0").getOrThrow()!!, 0.0)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "29,9").weightError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "200,1").weightError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = "abc").weightError)
    }

    @Test
    fun `weight is shown with a French decimal comma`() {
        assertEquals("70", ProfileForm.formatWeight(70.0))
        assertEquals("61,5", ProfileForm.formatWeight(61.5))
    }

    @Test
    fun `main sport is required and always part of the practiced sports`() {
        assertFalse(ProfileForm().isValid)

        val form = ProfileForm().toggleSport(Sport.TRAIL).withMainSport(Sport.TRAIL).toggleSport(Sport.CYCLING)
        assertTrue(form.isValid)
        assertEquals(setOf(Sport.TRAIL, Sport.CYCLING), form.sports)
        // Décocher le sport principal est sans effet.
        assertEquals(form, form.toggleSport(Sport.TRAIL))
    }

    @Test
    fun `an out of range value is never applied`() {
        val form = ProfileForm(mainSport = Sport.CYCLING, ftpText = "700")
        assertFalse(form.isValid)
        assertThrows(IllegalStateException::class.java) { form.applyTo(UserProfile()) }
    }

    @Test
    fun `apply keeps unrelated fields and round trips`() {
        val saved = UserProfile(disclaimerAcceptedVersion = 1, reminderIntervalMin = 25, intervalsAthleteId = "0")
        val form = ProfileForm(
            mainSport = Sport.CYCLING,
            otherSports = setOf(Sport.RUNNING),
            ftpText = "265",
            weightText = "68,2",
            sweatProfile = SweatProfile.HEAVY
        )

        val profile = form.applyTo(saved)

        assertEquals(1, profile.disclaimerAcceptedVersion)
        assertEquals(25, profile.reminderIntervalMin)
        assertEquals("0", profile.intervalsAthleteId)
        assertEquals(265, profile.ftpW)
        assertEquals(68.2, profile.weightKg!!, 0.0)
        assertEquals(SweatProfile.HEAVY, profile.sweatProfile)
        assertEquals(form, ProfileForm.from(profile))
    }

    @Test
    fun `empty optional fields clear stored values`() {
        val profile = ProfileForm(mainSport = Sport.RUNNING).applyTo(UserProfile(ftpW = 250, weightKg = 70.0))
        assertNull(profile.ftpW)
        assertNull(profile.weightKg)
    }

    @Test
    fun `input bounds are the engine guard rails, as written in the help texts`() {
        val engine = EngineParameters.DEFAULT
        assertEquals(engine.cycling.minFtpWatts.toInt()..engine.cycling.maxFtpWatts.toInt(), ProfileLimits.FTP_W)
        assertEquals(engine.hydration.minBodyMassKg..engine.hydration.maxBodyMassKg, ProfileLimits.WEIGHT_KG)
        // Les textes d'aide et d'erreur (strings_onboarding.xml) citent 50–600 W et 30–200 kg : à mettre à jour
        // si ce test échoue après un changement des garde-fous du moteur.
        assertEquals(50..600, ProfileLimits.FTP_W)
        assertEquals(30.0..200.0, ProfileLimits.WEIGHT_KG)
    }

    @Test
    fun `ftp must be a whole number, weight a plain decimal`() {
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "2e2").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "+250").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = "1e2").weightError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = ",5").weightError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = "70.").weightError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "29,99").weightError)
        assertEquals(30.0, ProfileForm.parseWeight("30.00").getOrThrow()!!, 0.0)
    }

    @Test
    fun `changing the main sport keeps the previous one as a practiced sport`() {
        val form = ProfileForm().withMainSport(Sport.CYCLING).withMainSport(Sport.TRAIL)
        assertEquals(Sport.TRAIL, form.mainSport)
        assertEquals(setOf(Sport.CYCLING), form.otherSports)
        // Revenir au précédent : il quitte les autres sports, l'ancien principal y entre.
        val back = form.withMainSport(Sport.CYCLING)
        assertEquals(setOf(Sport.TRAIL), back.otherSports)
        assertEquals(back, back.withMainSport(Sport.CYCLING))
    }

    /** Ticket 028 : rythme pour boire et option « gorgées » relus et appliqués. */
    @Test
    fun `hydration rhythm and sips option round trip`() {
        val profile = UserProfile(mainSport = Sport.RUNNING, hydrationRhythmMin = 20, sipRemindersEnabled = true)
        val form = ProfileForm.from(profile)
        assertEquals(20, form.hydrationRhythmMin)
        assertTrue(form.sipRemindersEnabled)
        val applied = form.copy(hydrationRhythmMin = 15, sipRemindersEnabled = false).applyTo(profile)
        assertEquals(15, applied.hydrationRhythmMin)
        assertFalse(applied.sipRemindersEnabled)
        assertEquals(10, ProfileForm().hydrationRhythmMin)
        assertFalse(ProfileForm().sipRemindersEnabled)
    }
}

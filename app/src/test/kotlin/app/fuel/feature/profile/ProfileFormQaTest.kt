package app.fuel.feature.profile

import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cas limites ajoutés par la QA du ticket 009 (docs/tests.md § 6, cas P-Unn). */
class ProfileFormQaTest {
    /** P-U01 : saisies FTP non entières ou non numériques (vues à l'émulateur : « abc », « 210,5 »). */
    @Test
    fun `ftp rejects decimals, letters and signs out of range`() {
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "abc").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "210,5").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "210.5").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "2 10").ftpError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(ftpText = "700").ftpError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(ftpText = "-250").ftpError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(ftpText = "0").ftpError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(ftpText = "99999999999").ftpError)
        assertNull(ProfileForm(ftpText = "0250").ftpError)
    }

    /**
     * P-U02 (modifié après la revue du ticket 009, point 3) : les bornes sont vérifiées sur la valeur saisie,
     * **avant** l'arrondi à 0,1 kg ; la notation scientifique est refusée.
     */
    @Test
    fun `weight bounds are checked on the raw value, before rounding to 0,1 kg`() {
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "29,94").weightError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "29,95").weightError)
        assertEquals(30.0, ProfileForm.parseWeight("30,04").getOrThrow()!!, 0.0)
        assertEquals(200.0, ProfileForm.parseWeight("199,96").getOrThrow()!!, 0.0)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "200,04").weightError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "200,05").weightError)
        assertEquals(FieldError.OUT_OF_RANGE, ProfileForm(weightText = "-70").weightError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = "70,5,2").weightError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = "NaN").weightError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = "Infinity").weightError)
        assertEquals(FieldError.NOT_A_NUMBER, ProfileForm(weightText = "1e2").weightError)
    }

    /** P-U03 : une seule erreur suffit à bloquer l'enregistrement, et rien n'est appliqué. */
    @Test
    fun `any invalid field makes the form invalid`() {
        val base = ProfileForm(mainSport = Sport.CYCLING)
        assertTrue(base.isValid)
        assertFalse(base.copy(ftpText = "700").isValid)
        assertFalse(base.copy(weightText = "abc").isValid)
        assertFalse(base.copy(ftpText = "250", weightText = "201").isValid)
    }

    /** P-U04 : PRO-1 CA1, la FTP reste facultative même pour le vélo (hypothèse 1 du ticket). */
    @Test
    fun `cycling without FTP is valid and stores no FTP`() {
        val saved = ProfileForm(mainSport = Sport.CYCLING).applyTo(UserProfile(ftpW = 250))
        assertNull(saved.ftpW)
        assertEquals(Sport.CYCLING, saved.mainSport)
    }

    /** P-U05 : PRO-1 CA3 et PRO-2 CA1, valeurs par défaut d'un profil neuf. */
    @Test
    fun `defaults are medium sweat and ratio 1 to 0,8`() {
        val form = ProfileForm.from(UserProfile())
        assertEquals(SweatProfile.MEDIUM, form.sweatProfile)
        assertEquals(0.8, form.gelRatioFructose, 0.0)
        assertEquals("0,80", formatRatio(form.gelRatioFructose))
        assertEquals(3, SweatProfile.entries.size)
    }

    /** P-U06 : PRO-2 CA1, le ratio reste dans [1:0 ; 1:1], même depuis une valeur stockée hors bornes. */
    @Test
    fun `gel ratio is clamped to 0 and 1 and snapped to 0,05`() {
        assertEquals(1.0, ProfileForm().withGelRatio(1.4).gelRatioFructose, 0.0)
        assertEquals(0.0, ProfileForm().withGelRatio(-0.3).gelRatioFructose, 0.0)
        assertEquals(0.55, ProfileForm().withGelRatio(0.56).gelRatioFructose, 0.0)
        assertEquals(1.0, ProfileForm.from(UserProfile(gelRatioFructose = 3.0)).gelRatioFructose, 0.0)
        assertEquals("1,00", formatRatio(1.0))
        assertEquals("0,00", formatRatio(0.0))
    }

    /**
     * P-U07 (modifié après la revue du ticket 009, point 8) : changer de sport principal retire ce sport des
     * « autres sports » ; l'ancien sport principal y passe (il reste pratiqué).
     */
    @Test
    fun `promoting another sport to main removes it from the other sports`() {
        val form = ProfileForm().withMainSport(Sport.CYCLING).toggleSport(Sport.TRAIL).withMainSport(Sport.TRAIL)
        assertEquals(Sport.TRAIL, form.mainSport)
        assertEquals(setOf(Sport.CYCLING), form.otherSports)
        assertEquals(setOf(Sport.TRAIL, Sport.CYCLING), form.sports)
    }
}

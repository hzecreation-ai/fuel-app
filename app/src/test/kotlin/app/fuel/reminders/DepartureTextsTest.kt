package app.fuel.reminders

import android.content.res.Resources
import app.fuel.R
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Textes de la notification de départ (maquette 126 § 3, D126-1, D126-9) : 40 caractères au plus (RAP-2 CA2), nom
 * coupé à 18 caractères, temps écoulé aux relances, dernier rappel, tutoiement, aucun caractère spécial en tête.
 */
@RunWith(RobolectricTestRunner::class)
class DepartureTextsTest {
    private val resources: Resources = RuntimeEnvironment.getApplication().resources
    private val paris = ZoneId.of("Europe/Paris")
    private val zone: TimeZone = TimeZone.getTimeZone(paris)
    private val h = LocalDate.of(2026, 12, 28).atTime(8, 0).atZone(paris).toInstant().toEpochMilli()
    private val min = 60_000L
    private val saved = Locale.getDefault()

    @Before
    fun french() = Locale.setDefault(Locale.FRANCE)

    @After
    fun restore() = Locale.setDefault(saved)

    @Test
    fun `first reminder, relaunches and the last one (design 126 section 3)`() {
        assertEquals("Départ prévu à 08:00", DepartureTexts.title(resources, h, h, zone))
        assertEquals("Départ prévu à 08:00 · il y a 5\u00A0min", DepartureTexts.title(resources, h, h + 5 * min, zone))
        assertEquals(
            "Départ prévu à 08:00 · il y a 10\u00A0min",
            DepartureTexts.title(resources, h, h + 10 * min, zone)
        )
        assertEquals("Départ prévu à 08:00 · il y a 1\u00A0h", DepartureTexts.title(resources, h, h + 60 * min, zone))
        assertEquals(
            "Départ prévu à 08:00 · il y a 1\u00A0h 04",
            DepartureTexts.title(resources, h, h + 64 * min, zone)
        )
        // Une alarme en avance de quelques secondes donne le bon chiffre.
        assertEquals(
            "Départ prévu à 08:00 · il y a 5\u00A0min",
            DepartureTexts.title(resources, h, h + 5 * min - 900, zone)
        )
        assertEquals("Sortie longue · appuie sur Démarrer", DepartureTexts.text(resources, "Sortie longue", false))
        assertEquals("Dernier rappel · démarre depuis l'appli", DepartureTexts.text(resources, "Sortie longue", true))
    }

    @Test
    fun `a long session name is cut at 18 characters, never the rest of the text`() {
        val text = DepartureTexts.text(resources, "Sortie longue du dimanche en groupe", false)
        assertEquals("Sortie longue du… · appuie sur Démarrer", text)
        assertTrue(DepartureTexts.shortName("Sortie longue du dimanche en groupe").length <= 18)
        assertEquals("Vélo", DepartureTexts.shortName("  Vélo "))
    }

    @Test
    fun `titles and texts fit 40 characters in French and English time formats (RAP-2 CA2)`() {
        for (locale in listOf(Locale.FRANCE, Locale.US)) {
            Locale.setDefault(locale)
            // 12:00 donne l'heure la plus longue en anglais (« 12:00 PM »).
            val noon = h + 4 * 60 * min
            for (minutes in 0..65) {
                val title = DepartureTexts.title(resources, noon, noon + minutes * min, zone)
                assertTrue("$locale $title", title.length <= 40)
            }
            val text = DepartureTexts.text(resources, "Un nom de séance beaucoup trop long", false)
            assertTrue(text, text.length <= 40)
        }
        for (id in listOf(
            R.string.departure_text_last,
            R.string.departure_action_start,
            R.string.departure_action_snooze,
            R.string.departure_action_stop,
            R.string.departure_started_title,
            R.string.departure_failed_title,
            R.string.departure_failed_text,
            R.string.channel_departure_description
        )) {
            val value = resources.getString(id)
            assertTrue(value, value.length <= 40 && value.first().isLetter())
        }
        assertTrue(resources.getString(R.string.departure_started_text, "12:00 PM").length <= 40)
    }
}

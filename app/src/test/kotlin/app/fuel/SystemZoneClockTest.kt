package app.fuel

import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-190 : l'horloge commune de l'appli (`AppContainer.clock`) suit le fuseau du téléphone quand il change avec
 * l'appli en mémoire (voyage), comme l'affichage des heures (`ZoneId.systemDefault()`). Le fuseau par défaut du JVM
 * est changé pendant le test, puis restauré. Aucune lecture de l'heure : seul le fuseau est vérifié.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SystemZoneClockTest {
    private lateinit var initialZone: TimeZone

    @Before
    fun saveZone() {
        initialZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(PARIS))
    }

    @After
    fun restoreZone() {
        TimeZone.setDefault(initialZone)
    }

    @Test
    fun `the common clock follows a time zone change while the app stays in memory`() {
        val clock = (RuntimeEnvironment.getApplication() as FuelApplication).container.clock
        assertEquals(PARIS, clock.zone)

        TimeZone.setDefault(TimeZone.getTimeZone(TOKYO))

        assertSame("même instance : le conteneur n'est pas recréé", clock, container().clock)
        assertEquals(TOKYO, clock.zone)
    }

    @Test
    fun `the zone is read again at each call`() {
        assertEquals(PARIS, SystemZoneClock.zone)
        TimeZone.setDefault(TimeZone.getTimeZone(TOKYO))
        assertEquals(TOKYO, SystemZoneClock.zone)
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        assertEquals(ZoneId.of("UTC"), SystemZoneClock.zone)
    }

    @Test
    fun `withZone gives a clock fixed to the given zone`() {
        val tokyo = SystemZoneClock.withZone(TOKYO)
        assertEquals(TOKYO, tokyo.zone)

        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("America/New_York")))

        // Comme `Clock.systemDefaultZone().withZone(zone)` : le fuseau demandé, pas celui du téléphone.
        assertEquals(TOKYO, tokyo.zone)
        assertEquals(ZoneId.of("America/New_York"), SystemZoneClock.zone)
    }

    private fun container() = (RuntimeEnvironment.getApplication() as FuelApplication).container

    private companion object {
        val PARIS: ZoneId = ZoneId.of("Europe/Paris")
        val TOKYO: ZoneId = ZoneId.of("Asia/Tokyo")
    }
}

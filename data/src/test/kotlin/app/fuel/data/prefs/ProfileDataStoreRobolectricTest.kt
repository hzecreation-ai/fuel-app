package app.fuel.data.prefs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.model.Sport
import app.fuel.data.repository.ProfileRepository
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Le **vrai** DataStore de production (`Context.profileDataStore`, stockage `File`) sous Robolectric.
 * Ignoré sous Windows : le stockage `File` y échoue à la 2e écriture (renommage vers une cible existante
 * refusé par l'hôte) ; exécuté en CI Linux.
 */
@RunWith(RobolectricTestRunner::class)
class ProfileDataStoreRobolectricTest {
    @Before
    fun skipOnWindows() {
        assumeFalse(System.getProperty("os.name").orEmpty().startsWith("Windows"))
    }

    @Test
    fun `production DataStore writes the expected file and reads it back`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = ProfileRepository(context.profileDataStore)

        repository.update { it.copy(mainSport = Sport.CYCLING, ftpW = 260) }
        repository.update { it.copy(weightKg = 72.0) }

        val profile = repository.current()
        assertEquals(Sport.CYCLING, profile.mainSport)
        assertEquals(260, profile.ftpW)
        assertEquals(72.0, profile.weightKg!!, 0.0)
        // Chemin inclus dans la sauvegarde Android (règles de `:app`).
        assertTrue(File(context.filesDir, "datastore/$PROFILE_DATASTORE_NAME.preferences_pb").exists())
    }
}

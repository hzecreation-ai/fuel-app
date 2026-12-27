package app.fuel.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Test JVM pur : le DataStore Preferences n'a pas besoin d'Android.
 *
 * Stockage `OkioStorage` au lieu du stockage `File` de production : sur un poste Windows, le stockage
 * `File` échoue à la 2e écriture d'une même instance (renommage du fichier temporaire vers une cible existante
 * refusé), problème propre à l'hôte, absent sur Android et en CI Linux. La logique testée (lecture/écriture du
 * profil, persistance entre deux instances sur le même fichier) est la même.
 */
class ProfileRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `defaults when nothing is stored`() = runTest {
        withRepository(file()) { repository ->
            assertEquals(UserProfile(), repository.current())
        }
    }

    @Test
    fun `out of range intake interval falls back to 20 minutes (BUG-026)`() = runTest {
        withRepository(file()) { repository ->
            assertEquals(20, repository.update { it.copy(reminderIntervalMin = 200) }.reminderIntervalMin)
            assertEquals(20, repository.current().reminderIntervalMin)
            assertEquals(5, repository.update { it.copy(reminderIntervalMin = 5) }.reminderIntervalMin)
            assertEquals(120, repository.update { it.copy(reminderIntervalMin = 120) }.reminderIntervalMin)
            assertEquals(20, repository.update { it.copy(reminderIntervalMin = 0) }.reminderIntervalMin)
        }
    }

    @Test
    fun `hydration rhythm and sips option are stored, out of choice rhythm falls back to 10 (ticket 028)`() = runTest {
        withRepository(file()) { repository ->
            assertEquals(10, repository.current().hydrationRhythmMin)
            assertEquals(false, repository.current().sipRemindersEnabled)
            val saved = repository.update { it.copy(hydrationRhythmMin = 15, sipRemindersEnabled = true) }
            assertEquals(15, saved.hydrationRhythmMin)
            assertEquals(true, repository.current().sipRemindersEnabled)
            assertEquals(10, repository.update { it.copy(hydrationRhythmMin = 12) }.hydrationRhythmMin)
            assertEquals(10, repository.current().hydrationRhythmMin)
        }
    }

    @Test
    fun `plan products setting is off by default, stored and kept after a restart (ticket 081)`() = runTest {
        val file = file()
        withRepository(file) { repository ->
            assertEquals(false, repository.current().showPlanProducts)
            assertEquals(true, repository.update { it.copy(showPlanProducts = true) }.showPlanProducts)
            // Une autre écriture du profil (écran Profil) ne touche pas au réglage.
            repository.update { it.copy(ftpW = 240) }
            assertEquals(true, repository.current().showPlanProducts)
        }
        withRepository(file) { repository ->
            assertEquals(true, repository.current().showPlanProducts)
            repository.update { it.copy(showPlanProducts = false) }
        }
        withRepository(file) { assertEquals(false, it.current().showPlanProducts) }
    }

    @Test
    fun `trained gut setting is off by default, stored and kept after a restart (ticket 097)`() = runTest {
        val file = file()
        withRepository(file) { repository ->
            assertEquals(false, repository.current().trainedGut)
            assertEquals(true, repository.update { it.copy(trainedGut = true) }.trainedGut)
            repository.update { it.copy(ftpW = 240) }
            assertEquals(true, repository.current().trainedGut)
        }
        withRepository(file) { repository ->
            assertEquals(true, repository.current().trainedGut)
            repository.update { it.copy(trainedGut = false) }
        }
        withRepository(file) { assertEquals(false, it.current().trainedGut) }
    }

    @Test
    fun `departure reminder is on by default, stored and kept after a restart (ticket 126)`() = runTest {
        val file = file()
        withRepository(file) { repository ->
            // Installation neuve ou mise à jour : la clé n'existe pas, le rappel est actif.
            assertEquals(true, repository.current().departureReminderEnabled)
            assertEquals(
                false,
                repository.update {
                    it.copy(departureReminderEnabled = false)
                }.departureReminderEnabled
            )
            repository.update { it.copy(ftpW = 240) }
            assertEquals(false, repository.current().departureReminderEnabled)
        }
        withRepository(file) { repository ->
            assertEquals(false, repository.current().departureReminderEnabled)
            repository.update { it.copy(departureReminderEnabled = true) }
        }
        withRepository(file) { assertEquals(true, it.current().departureReminderEnabled) }
    }

    @Test
    fun `profile survives an app restart`() = runTest {
        val file = file()
        val saved = UserProfile(
            mainSport = Sport.TRAIL,
            sports = setOf(Sport.RUNNING),
            ftpW = 250,
            weightKg = 61.5,
            sweatProfile = SweatProfile.HEAVY,
            reminderIntervalMin = 25,
            disclaimerAcceptedVersion = 1,
            intervalsAthleteId = "0"
        )

        // Premier « processus » : écriture puis arrêt complet du DataStore.
        withRepository(file) { it.update { saved } }

        // Second « processus » : nouvelle instance sur le même fichier.
        withRepository(file) { repository ->
            assertEquals(saved.copy(sports = setOf(Sport.RUNNING, Sport.TRAIL)), repository.current())
        }
    }

    /** Ticket 086 : le profil de sudation écrit avant le ticket (nom de l'entrée) se relit et se réécrit à l'identique. */
    @Test
    fun `sweat profile stored before 086 is read back unchanged`() = runTest {
        val key = stringPreferencesKey("sweatProfile")
        for (profile in SweatProfile.entries) {
            val file = File(folder.root, "sweat-${profile.name}.preferences_pb")
            withDataStore(file) { store -> store.edit { it[key] = profile.name } }
            withRepository(file) { repository ->
                assertEquals(profile, repository.current().sweatProfile)
                repository.update { it.copy(ftpW = 230) }
            }
            withDataStore(file) { store -> assertEquals(profile.name, store.data.first()[key]) }
        }
    }

    /** QA 086 : une valeur inconnue (ou vide) retombe sur MEDIUM, comme avant le ticket, sans planter. */
    @Test
    fun `unknown stored sweat profile falls back to MEDIUM (QA 086)`() = runTest {
        val key = stringPreferencesKey("sweatProfile")
        listOf("EXTREME", "", "heavy").forEachIndexed { index, raw ->
            val file = File(folder.root, "sweat-unknown-$index.preferences_pb")
            withDataStore(file) { store -> store.edit { it[key] = raw } }
            withRepository(file) { repository -> assertEquals(SweatProfile.MEDIUM, repository.current().sweatProfile) }
        }
    }

    @Test
    fun `clearing optional values removes them`() = runTest {
        withRepository(file()) { repository ->
            repository.update { it.copy(ftpW = 200, weightKg = 70.0) }
            repository.update { it.copy(ftpW = null, weightKg = null) }
            val profile = repository.current()
            assertEquals(null, profile.ftpW)
            assertEquals(null, profile.weightKg)
        }
    }

    @Test
    fun `clear resets to defaults`() = runTest {
        withRepository(file()) { repository ->
            repository.update { it.copy(mainSport = Sport.CYCLING, ftpW = 280) }
            repository.clear()
            assertEquals(UserProfile(), repository.current())
        }
    }

    @Test
    fun `unreadable file is replaced by an empty profile, then writable again`() = runTest {
        val file = file().apply { writeBytes(byteArrayOf(0x7F, 0x01, 0x02, 0x03, 0x04, 0x05)) }

        withRepository(file) { repository ->
            assertEquals(UserProfile(), repository.current())
            repository.update { it.copy(mainSport = Sport.RUNNING) }
            assertEquals(Sport.RUNNING, repository.current().mainSport)
        }
        withRepository(file) { assertEquals(Sport.RUNNING, it.current().mainSport) }
    }

    /**
     * Ticket 029, CA6 : le réglage « ratio des gels maison » est retiré. Un profil qui le contient encore se relit
     * normalement, et la clé disparaît à la prochaine écriture.
     */
    @Test
    fun `legacy gel ratio is ignored, then removed at the next write`() = runTest {
        val file = file()
        val legacyKey = doublePreferencesKey("gelRatioFructose")
        withDataStore(file) { store ->
            store.edit {
                it[legacyKey] = 0.5
                it[stringPreferencesKey("mainSport")] = Sport.TRAIL.name
            }
        }
        withRepository(file) { repository ->
            assertEquals(Sport.TRAIL, repository.current().mainSport)
            repository.update { it.copy(ftpW = 230) }
        }
        withDataStore(file) { store ->
            val prefs = store.data.first()
            assertNull(prefs[legacyKey])
            assertEquals("230", prefs[intPreferencesKey("ftpW")].toString())
        }
    }

    private fun file(): File = File(folder.root, "profile.preferences_pb")

    private suspend fun withRepository(file: File, block: suspend (ProfileRepository) -> Unit) =
        withDataStore(file) { block(ProfileRepository(it)) }

    private suspend fun withDataStore(file: File, block: suspend (DataStore<Preferences>) -> Unit) {
        val job = SupervisorJob()
        val storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { file.toOkioPath() }
        val dataStore = PreferenceDataStoreFactory.create(
            storage = storage,
            corruptionHandler = profileCorruptionHandler,
            scope = CoroutineScope(Dispatchers.IO + job)
        )
        try {
            block(dataStore)
        } finally {
            job.cancelAndJoin()
        }
    }
}

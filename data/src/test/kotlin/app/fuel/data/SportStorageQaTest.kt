package app.fuel.data

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.BackupCodec
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.model.UserProfile
import app.fuel.engine.Sport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA ticket 083 : le sport, déplacé de `:data` vers `:engine`, reste stocké par son **nom** dans Room (colonne
 * `session.sport`, filtre de l'historique) et dans l'export du ticket 017, pour les trois sports (le fichier de
 * référence du 017 ne contient que du vélo).
 */
@RunWith(RobolectricTestRunner::class)
class SportStorageQaTest {
    private lateinit var db: FuelDatabase

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `room stores each sport by its name and filters by it`() = runTest {
        val ids = Sport.entries.associateWith { db.sessionDao().insertSession(TestData.session(sport = it)) }

        for ((sport, id) in ids) {
            db.openHelper.readableDatabase.query("SELECT sport FROM session WHERE id = ?", arrayOf<Any>(id)).use {
                assertTrue(it.moveToFirst())
                assertEquals(sport.name, it.getString(0))
            }
            assertEquals(sport, db.sessionDao().getSession(id)?.sport)
            val filtered = db.sessionDao().observeSessions(sport, 0L, Long.MAX_VALUE).first()
            assertEquals(listOf(id), filtered.map { it.id })
        }
    }

    @Test
    fun `backup writes each sport by its name and reads it back`() {
        val schema = FuelDatabase.SCHEMA_VERSION
        for (sport in Sport.entries) {
            val profile = UserProfile(mainSport = sport, sports = Sport.entries.toSet())
            val content = DatabaseContent(
                products = emptyList(),
                templates = listOf(PlanTemplateEntity(1, "Modèle", sport, 90, 42L)),
                templateItems = emptyList(),
                sessions = listOf(TestData.session(sport = sport).copy(id = 3)),
                sessionItems = emptyList(),
                intakes = emptyList(),
                feedbacks = emptyList()
            )
            val text = BackupCodec.encode(profile, content, schema, 1_234L)

            assertTrue(text, text.contains("\"mainSport\": \"${sport.name}\""))
            assertEquals(2, Regex("\"sport\": \"${sport.name}\"").findAll(text).count())
            val parsed = (BackupCodec.decode(text, schema) as BackupCheck.Valid).backup
            assertEquals(content, parsed.content)
            assertEquals(profile, parsed.profile.applyTo(profile))
        }
    }
}

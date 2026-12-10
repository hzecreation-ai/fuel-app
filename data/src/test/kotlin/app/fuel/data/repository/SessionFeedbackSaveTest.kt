package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.SessionUpdateResult
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Ticket 088 : le dépôt traduit le refus de la clé étrangère du ressenti en résultat typé (ADR 007). */
@RunWith(RobolectricTestRunner::class)
class SessionFeedbackSaveTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { NOW })
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `feedback of an existing session is saved, then replaced`() = runTest {
        val sessionId = sessions.create(TestData.session())

        val first = sessions.saveFeedback(feedback(sessionId, effort = 3))
        val second = sessions.saveFeedback(feedback(sessionId, effort = 5))

        assertEquals(SessionUpdateResult.UPDATED, first)
        assertEquals(SessionUpdateResult.UPDATED, second)
        assertEquals(5, sessions.getDetails(sessionId)!!.feedback!!.effort)
    }

    @Test
    fun `feedback of a deleted session is refused without exception`() = runTest {
        val sessionId = sessions.create(TestData.session())
        sessions.delete(sessionId)

        val result = sessions.saveFeedback(feedback(sessionId, effort = 3))

        assertEquals(SessionUpdateResult.NOT_FOUND, result)
        assertNull(sessions.getDetails(sessionId))
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM feedback").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
    }

    /** Ticket 106 CA3 : seul le ressenti de la séance visée disparaît ; la séance et les autres ressentis restent. */
    @Test
    fun `deleting the feedback keeps the session and the other feedbacks`() = runTest {
        val sessionId = sessions.create(TestData.session())
        val otherId = sessions.create(TestData.session())
        sessions.saveFeedback(feedback(sessionId, effort = 3))
        sessions.saveFeedback(feedback(otherId, effort = 4))

        sessions.deleteFeedback(sessionId)
        sessions.deleteFeedback(sessionId)

        val details = sessions.getDetails(sessionId)!!
        assertEquals(sessionId, details.session.id)
        assertNull(details.feedback)
        assertEquals(4, sessions.getDetails(otherId)!!.feedback!!.effort)
    }

    private fun feedback(sessionId: Long, effort: Int) =
        FeedbackEntity(sessionId, effort = effort, form = 3, digestion = 1, createdAt = NOW)

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}

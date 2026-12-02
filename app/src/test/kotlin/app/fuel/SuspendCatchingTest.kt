package app.fuel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** QA 088 : `runSuspendCatching` relance l'annulation, rattrape les `Exception`, laisse passer les `Error` (ADR 007). */
class SuspendCatchingTest {
    @Test
    fun `success and exceptions are wrapped like runCatching`() {
        assertEquals(Result.success(3), runSuspendCatching { 3 })
        val failure = IllegalStateException("x")
        assertSame(failure, runSuspendCatching { throw failure }.exceptionOrNull())
    }

    @Test
    fun `cancellation is rethrown, never swallowed`() {
        val thrown = CancellationException("annulée")
        try {
            runSuspendCatching { throw thrown }
            fail("CancellationException avalée")
        } catch (e: CancellationException) {
            assertSame(thrown, e)
        }
    }

    @Test
    fun `an Error is not caught`() {
        try {
            runSuspendCatching { throw OutOfMemoryError("simulée") }
            fail("Error rattrapée")
        } catch (e: OutOfMemoryError) {
            assertEquals("simulée", e.message)
        }
    }

    @Test
    fun `a cancelled coroutine stops at the suspend call instead of going on`() = runBlocking {
        val reached = CompletableDeferred<Unit>()
        var wentOn = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            runSuspendCatching {
                reached.complete(Unit)
                awaitCancellation()
            }
            wentOn = true
        }
        reached.await()
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertFalse("la suite a été exécutée malgré l'annulation", wentOn)
    }
}

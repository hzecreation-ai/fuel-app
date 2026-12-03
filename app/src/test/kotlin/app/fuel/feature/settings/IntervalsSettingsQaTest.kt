package app.fuel.feature.settings

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.data.secrets.SecretStore
import app.fuel.feature.session.IntervalsPlannedWorkoutSource
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsClient
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.TestClocks
import app.fuel.testing.ViewModelTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * QA du ticket 018 (ENF-5) : la clé n'apparaît dans aucun état, statut ni `toString()`, quel que soit le parcours.
 * Les tests `@Ignore` documentent des défauts ouverts.
 */
class IntervalsSettingsQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @After
    fun tearDown() = viewModels.stopAll()

    private class MemorySecretStore : SecretStore {
        val values = MutableStateFlow<Map<String, String>>(emptyMap())
        override val names = MutableStateFlow<Set<String>>(emptySet())
        override var wasReset = false

        override suspend fun get(name: String) = values.value[name]

        override suspend fun put(name: String, value: String) {
            values.value = values.value + (name to value)
            names.value = values.value.keys
        }

        override suspend fun remove(name: String) {
            values.value = values.value - name
            names.value = values.value.keys
        }

        override suspend fun clear() {
            values.value = emptyMap()
            names.value = emptySet()
        }
    }

    private val key = "qa-fake-key-0123456789"
    private val store = MemorySecretStore()
    private val account = IntervalsAccountRepository(store)
    private var answer: NetworkResult<Unit> = NetworkResult.Success(Unit)

    private fun viewModel(tester: IntervalsConnectionTester = IntervalsConnectionTester { _, _ -> answer }) =
        viewModels.track(IntervalsSettingsViewModel(account, tester, TestClocks.fixed()))

    private fun IntervalsSettingsViewModel.assertNoKey(step: String) {
        val text = state.value.toString() + state.value.status.toString()
        assertFalse("clé visible dans l'état ($step) : $text", text.contains(key))
    }

    @Test
    fun `key never appears in the state, whatever the outcome`() {
        val vm = viewModel()
        vm.assertNoKey("initial")

        val outcomes = listOf(
            NetworkResult.Success(Unit),
            NetworkResult.Failure(NetworkError.NoNetwork),
            NetworkResult.Failure(NetworkError.Timeout),
            NetworkResult.Failure(NetworkError.RateLimited(90)),
            NetworkResult.Failure(NetworkError.Http(500)),
            NetworkResult.Failure(NetworkError.Unauthorized),
            NetworkResult.Failure(NetworkError.Http(404))
        )
        outcomes.forEach { outcome ->
            answer = outcome
            vm.saveAndTest("i42", key)
            vm.assertNoKey("saveAndTest $outcome")
            vm.testSaved()
            vm.assertNoKey("testSaved $outcome")
        }
        vm.disconnect()
        vm.assertNoKey("disconnect")
    }

    @Test
    fun `credentials toString masks the key, equality still works`() {
        val credentials = IntervalsCredentials("i42", key)

        assertFalse(credentials.toString().contains(key))
        assertFalse("$credentials".contains(key))
        assertFalse(listOf(credentials).toString().contains(key))
    }

    @Test
    fun `planned workout source without key answers Unauthorized, no call`() = runBlocking {
        val source =
            IntervalsPlannedWorkoutSource(account, IntervalsClient(HttpClientFactory.create()), TestClocks.fixed())

        val result = source.week()

        assertFalse(result.toString().contains(key))
        assertEquals(NetworkResult.Failure(NetworkError.Unauthorized), result)
    }

    @Test
    fun `disconnect during a pending test does not resurrect the key`() {
        val pending = CompletableDeferred<NetworkResult<Unit>>()
        val vm = viewModel { _, _ -> pending.await() }
        runBlocking { account.save(IntervalsCredentials("0", "old-key-123456")) }

        vm.saveAndTest("0", key)
        vm.disconnect()
        pending.complete(NetworkResult.Failure(NetworkError.NoNetwork))

        assertNull(runBlocking { account.credentials() })
    }
}

package app.fuel.feature.settings

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.data.secrets.SecretStore
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.TestClocks
import app.fuel.testing.ViewModelTracker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Réglages > Intervals.icu (ticket 018, INT-1 CA1/CA3) : la clé ne va que dans le coffre. */
class IntervalsSettingsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @After
    fun tearDown() = viewModels.stopAll()

    /** Coffre en mémoire (le chiffrement réel est testé dans `:data`). */
    private class MemorySecretStore : SecretStore {
        val values = MutableStateFlow<Map<String, String>>(emptyMap())
        override val names = MutableStateFlow<Set<String>>(emptySet())
        override val wasReset = false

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

    private val store = MemorySecretStore()
    private val account = IntervalsAccountRepository(store)
    private var answer: NetworkResult<Unit> = NetworkResult.Success(Unit)
    private val tested = mutableListOf<IntervalsCredentials>()
    private val viewModel by lazy {
        viewModels.track(
            IntervalsSettingsViewModel(account, { credentials, _ ->
                tested += credentials
                answer
            }, TestClocks.fixed())
        )
    }

    private val key = "testkey123456"

    @Test
    fun `accepted key is saved encrypted and the state never holds it`() = runBlocking {
        viewModel.saveAndTest(" i42 ", key)

        assertEquals(IntervalsStatus.Connected, viewModel.state.value.status)
        assertEquals(IntervalsCredentials("i42", key), account.credentials())
        assertTrue(viewModel.state.value.connected)
        assertEquals("i42", viewModel.state.value.athleteId)
        assertFalse(viewModel.state.value.toString().contains(key))
    }

    @Test
    fun `refused key (401) or unknown athlete (404) is not saved`() = runBlocking {
        answer = NetworkResult.Failure(NetworkError.Unauthorized)
        viewModel.saveAndTest("0", key)
        assertTrue(viewModel.state.value.status is IntervalsStatus.Failed)
        assertNull(account.credentials())

        answer = NetworkResult.Failure(NetworkError.Http(404))
        viewModel.saveAndTest("0", key)
        assertNull(account.credentials())
        assertFalse(account.connected.first())
    }

    @Test
    fun `offline or rate limited test keeps the key, to be tested later`() = runBlocking {
        answer = NetworkResult.Failure(NetworkError.NoNetwork)
        viewModel.saveAndTest("", key)

        assertTrue(viewModel.state.value.status is IntervalsStatus.SavedUntested)
        assertEquals(IntervalsCredentials("0", key), account.credentials())

        answer = NetworkResult.Failure(NetworkError.RateLimited(60))
        viewModel.testSaved()
        val status = viewModel.state.value.status as IntervalsStatus.Failed
        assertEquals(60L, status.error.retryAfterSeconds)
    }

    @Test
    fun `invalid input is refused without network call`() {
        viewModel.saveAndTest("../x", key)
        assertEquals(IntervalsStatus.InvalidInput, viewModel.state.value.status)
        viewModel.saveAndTest("0", "with space")
        assertEquals(IntervalsStatus.InvalidInput, viewModel.state.value.status)
        assertTrue(tested.isEmpty())
    }

    @Test
    fun `disconnect deletes the key`() = runBlocking {
        viewModel.saveAndTest("0", key)

        viewModel.disconnect()

        assertEquals(IntervalsStatus.Disconnected, viewModel.state.value.status)
        assertNull(account.credentials())
        assertFalse(viewModel.state.value.connected)
        assertTrue(store.values.value.isEmpty())
    }
}

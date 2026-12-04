package app.fuel.feature.settings

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsAuthMode
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsOAuthClient
import app.fuel.repository.IntervalsAuthFailure
import app.fuel.repository.IntervalsAuthState
import app.fuel.repository.IntervalsAuthorizer
import app.fuel.repository.IntervalsOAuthConfig
import app.fuel.repository.IntervalsRevocation
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.TestClocks
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitValue
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Réglages › Intervals.icu en OAuth (ticket 054, CA1, CA6, CA8, CA10, CA11, CA14) : ViewModel, autoriseur réel et faux
 * serveur. Identifiant client, code et jeton inventés.
 */
class IntervalsSettingsOAuthTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = MemorySecretStore()
    private var offline = false
    private var answer: NetworkResult<Unit> = NetworkResult.Success(Unit)

    @After
    fun tearDown() {
        viewModels.stopAll()
        scope.cancel()
    }

    private val oauth = IntervalsOAuthClient(
        HttpClientFactory.create(
            MockEngine { request ->
                if (offline) throw UnknownHostException("intervals.icu")
                when (request.method) {
                    HttpMethod.Post -> respond(
                        """{"token_type":"Bearer","access_token":"$TOKEN","scope":"CALENDAR:READ",
                            "athlete":{"id":"i424242","name":"Alex Martin"}}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json")
                    )

                    else -> respond("", HttpStatusCode.OK)
                }
            }
        )
    )

    private fun viewModel(
        apiKeyEntry: Boolean = true,
        clientId: String = "fake-client-054",
        account: IntervalsAccountRepository = IntervalsAccountRepository(store, apiKeyAllowed = apiKeyEntry)
    ): Pair<IntervalsSettingsViewModel, IntervalsAccountRepository> {
        val authorizer = IntervalsAuthorizer(
            account,
            oauth,
            IntervalsOAuthConfig(clientId, REDIRECT),
            scope,
            TestClocks.fixed()
        )
        val vm = IntervalsSettingsViewModel(
            account,
            { _, _ -> answer },
            TestClocks.fixed(),
            authorizer = authorizer,
            apiKeyEntry = apiKeyEntry
        )
        return viewModels.track(vm) to account
    }

    private fun IntervalsSettingsViewModel.awaitAuth(): IntervalsAuthState = awaitValue("connexion", between = {}) {
        state.value.auth.takeIf { it is IntervalsAuthState.Connected || it is IntervalsAuthState.Failed }
    }

    private fun stateOf(url: String): String = URI(url).rawQuery.split('&')
        .first { it.startsWith("state=") }.substringAfter('=').let { URLDecoder.decode(it, "UTF-8") }

    @Test
    fun `connection through the Auth Tab result shows the athlete name, nothing secret in the state`() = runBlocking {
        val (vm, account) = viewModel()
        assertTrue(vm.state.value.oauthConfigured)

        val url = vm.prepareAuthorization()!!
        assertEquals(IntervalsAuthState.Awaiting, vm.state.value.auth)
        vm.onBrowserLaunched(BrowserKind.AUTH_TAB)
        vm.onAuthTabResult(ok = true, uri = "$REDIRECT?code=code-xyz&state=${stateOf(url)}")

        assertEquals(IntervalsAuthState.Connected, vm.awaitAuth())
        val state = awaitValue("compte affiché", between = {}) { vm.state.value.takeIf { it.athleteName != null } }
        assertEquals(IntervalsAuthMode.OAUTH, state.mode)
        assertEquals("Alex Martin", state.athleteName)
        assertTrue(state.oauthConnected)
        assertEquals(TOKEN, account.accessToken())
        listOf(TOKEN, "code-xyz", stateOf(url), url).forEach { assertFalse(state.toString().contains(it)) }
    }

    @Test
    fun `closing the tab is a cancel, no browser is reported`() = runBlocking {
        val (vm, _) = viewModel()

        vm.prepareAuthorization()
        vm.onAuthTabResult(ok = false, uri = null)
        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.CANCELLED), vm.state.value.auth)

        vm.prepareAuthorization()
        vm.onReturnedFromBrowser()
        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.CANCELLED), vm.state.value.auth)

        vm.prepareAuthorization()
        vm.onBrowserLaunched(BrowserKind.NONE)
        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.NO_BROWSER), vm.state.value.auth)
    }

    @Test
    fun `without client id the connection is not configured`() = runBlocking {
        val (vm, _) = viewModel(clientId = "")

        assertFalse(vm.state.value.oauthConfigured)
        assertNull(vm.prepareAuthorization())
    }

    @Test
    fun `release build purges a stored api key and refuses key entry`() = runBlocking {
        store.put(IntervalsAccountRepository.KEY_API_KEY, "apikey-0123456789")
        val (vm, account) = viewModel(apiKeyEntry = false)

        awaitValue("clé effacée", between = {}) { vm.state.value.keyRemoved.takeIf { it } }
        assertFalse(vm.state.value.apiKeyEntry)
        assertFalse(vm.state.value.connected)
        assertNull(store.get(IntervalsAccountRepository.KEY_API_KEY))

        vm.saveAndTest("0", "apikey-0123456789")
        assertNull(account.credentials())
        assertEquals(IntervalsStatus.Idle, vm.state.value.status)
    }

    @Test
    fun `debug build keeps the key entry`() = runBlocking {
        val (vm, account) = viewModel(apiKeyEntry = true)

        vm.saveAndTest("0", "apikey-0123456789")

        assertTrue(vm.state.value.apiKeyEntry)
        assertFalse(vm.state.value.keyRemoved)
        assertEquals(IntervalsAuthMode.API_KEY, account.credentials()?.mode)
    }

    @Test
    fun `testing a refused token marks it expired, a successful test clears it`() = runBlocking {
        val (vm, account) = viewModel()
        account.saveOAuth(TOKEN, "i1", "Alex", "CALENDAR:READ")

        answer = NetworkResult.Failure(NetworkError.Unauthorized)
        vm.testSaved()
        awaitValue("expirée", between = {}) { vm.state.value.expired.takeIf { it } }
        assertTrue(account.rejected.value)
        // Pas de « Clé API refusée » en OAuth : le bloc « expirée » suffit.
        assertEquals(IntervalsStatus.Idle, vm.state.value.status)

        answer = NetworkResult.Success(Unit)
        vm.testSaved()
        awaitValue("relancée", between = {}) { (!vm.state.value.expired).takeIf { it } }
        assertFalse(account.rejected.value)
    }

    @Test
    fun `disconnect offline erases the connection and says so`() = runBlocking {
        val (vm, account) = viewModel()
        account.saveOAuth(TOKEN, "i1", "Alex", "CALENDAR:READ")
        offline = true

        vm.disconnect()

        val state = awaitValue("déconnecté", between = {}) { vm.state.value.takeIf { it.revocation != null } }
        assertEquals(IntervalsRevocation.FAILED, state.revocation)
        assertFalse(state.disconnecting)
        assertNull(account.credentials())
    }

    @Test
    fun `disconnect online revokes`() = runBlocking {
        val (vm, account) = viewModel()
        account.saveOAuth(TOKEN, "i1", "Alex", "CALENDAR:READ")

        vm.disconnect()

        val state = awaitValue("déconnecté", between = {}) { vm.state.value.takeIf { it.revocation != null } }
        assertEquals(IntervalsRevocation.REVOKED, state.revocation)
        assertNull(account.credentials())
    }

    @Test
    fun `key credentials are typed with their mode`() {
        assertEquals(IntervalsAuthMode.API_KEY, IntervalsCredentials("0", "k").mode)
    }

    private companion object {
        const val TOKEN = "token-054-not-real-0123"
        const val REDIRECT = "com.hze.kerozen.debug:/oauth/intervals"
    }
}

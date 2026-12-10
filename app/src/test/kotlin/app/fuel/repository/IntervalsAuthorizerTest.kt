package app.fuel.repository

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsAuthMode
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.intervals.IntervalsOAuthClient
import app.fuel.network.intervals.Pkce
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.TestClocks
import app.fuel.testing.awaitValue
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Connexion OAuth Intervals.icu (ticket 054, CA5, CA6, CA7, CA11, CA13, CA15 ; ADR 008 § 1 et § 4) : autoriseur réel,
 * coffre en mémoire, faux serveur `MockEngine`. Identifiant client, codes et jetons sont inventés.
 */
class IntervalsAuthorizerTest {
    /** Horloge réglable (fixe entre deux réglages : aucune heure réelle). */
    private class MovableClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = TestClocks.PARIS

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = now
    }

    private val clock = MovableClock(TestClocks.fixed().instant())
    private val store = MemorySecretStore()
    private val account = IntervalsAccountRepository(store)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requests: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())
    private var cachesCleared = 0

    @Volatile
    private var tokenResponse: String = grant("token-new-0123456789")

    @Volatile
    private var handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { request ->
        when (request.method) {
            HttpMethod.Post -> json(tokenResponse)
            else -> respond("", HttpStatusCode.OK)
        }
    }

    private val oauth = IntervalsOAuthClient(
        HttpClientFactory.create(
            MockEngine { request ->
                requests += request
                handler(request)
            }
        )
    )

    private fun authorizer(
        config: IntervalsOAuthConfig = CONFIG,
        accountRepo: IntervalsAccountRepository = account,
        revokeTimeoutMs: Long = IntervalsAuthorizer.REVOKE_TIMEOUT_MS
    ) = IntervalsAuthorizer(
        account = accountRepo,
        oauth = oauth,
        config = config,
        appScope = scope,
        clock = clock,
        onConnectionChanged = { cachesCleared++ },
        revokeTimeoutMs = revokeTimeoutMs
    )

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun MockRequestHandleScope.json(body: String) =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun query(url: String): Map<String, String> = URI(url).rawQuery.split('&').associate {
        URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    private fun form(request: HttpRequestData): Map<String, String> =
        (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString().split('&').associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }

    /** Attend la fin du traitement d'un retour (état terminal). */
    private fun IntervalsAuthorizer.awaitDone(): IntervalsAuthState = awaitValue("retour traité", between = {}) {
        state.value.takeIf { it is IntervalsAuthState.Connected || it is IntervalsAuthState.Failed }
    }

    private fun begin(auth: IntervalsAuthorizer = authorizer()): Pair<IntervalsAuthorizer, Map<String, String>> {
        val url = runBlocking { auth.begin() }!!
        return auth to query(url)
    }

    private fun redirect(params: String) = "${CONFIG.redirectUri}?$params"

    private val posts get() = synchronized(requests) { requests.filter { it.method == HttpMethod.Post } }
    private val deletes get() = synchronized(requests) { requests.filter { it.method == HttpMethod.Delete } }

    // --- Préparation ---

    @Test
    fun `begin stores the pending attempt and returns the authorization url`() = runBlocking {
        val (auth, params) = begin()

        assertEquals(IntervalsAuthState.Awaiting, auth.state.value)
        assertEquals("fake-client-054", params["client_id"])
        assertEquals(CONFIG.redirectUri, params["redirect_uri"])
        assertEquals("CALENDAR:READ", params["scope"])
        assertEquals("S256", params["code_challenge_method"])
        val pending = account.takePending()!!
        assertEquals(params["state"], pending.state)
        assertEquals(Pkce.challenge(pending.verifier), params["code_challenge"])
        assertEquals(clock.millis(), pending.createdAtMillis)
        assertEquals(43, pending.verifier.length)
    }

    @Test
    fun `without client id nothing is prepared`() = runBlocking {
        val auth = authorizer(CONFIG.copy(clientId = ""))

        assertNull(auth.begin())
        assertFalse(auth.configured)
        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.NOT_CONFIGURED), auth.state.value)
        assertFalse(account.hasPending())
    }

    @Test
    fun `a vault failure while preparing is reported`() = runBlocking {
        val broken = IntervalsAccountRepository(BrokenStore())
        val auth = authorizer(accountRepo = broken)

        assertNull(auth.begin())
        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.SAVE_FAILED), auth.state.value)
    }

    // --- Succès ---

    @Test
    fun `valid return exchanges the code with the verifier and saves the connection`() = runBlocking {
        val (auth, params) = begin()
        val verifier = runBlocking { store.get(IntervalsAccountRepository.KEY_PENDING) }!!

        auth.complete(redirect("code=code-abc&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
        val body = form(posts.single())
        assertEquals("code-abc", body["code"])
        assertTrue(verifier.contains(body["code_verifier"]!!))
        assertFalse(body.containsKey("client_secret"))
        assertEquals(IntervalsCredentials("0", "token-new-0123456789", IntervalsAuthMode.OAUTH), account.credentials())
        assertEquals("Alex Martin", account.info()?.athleteName)
        assertFalse(account.hasPending())
        assertEquals(1, cachesCleared)
    }

    @Test
    fun `oauth replaces an api key (one mode only)`() = runBlocking {
        account.save(IntervalsCredentials("i1", "apikey-0123456789"))
        val (auth, params) = begin()

        auth.complete(redirect("code=c&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
        assertNull(store.get(IntervalsAccountRepository.KEY_API_KEY))
    }

    @Test
    fun `the same return delivered twice (Auth Tab and intent) is exchanged once and stays connected`() = runBlocking {
        val (auth, params) = begin()
        val uri = redirect("code=c&state=${params["state"]}")

        auth.complete(uri)
        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
        auth.complete(uri)

        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
        assertEquals(1, posts.size)
    }

    @Test
    fun `a new instance after process death resumes the pending attempt from the vault`() = runBlocking {
        val (_, params) = begin()

        val afterDeath = authorizer(accountRepo = IntervalsAccountRepository(store))
        afterDeath.complete(redirect("code=c&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Connected, afterDeath.awaitDone())
        assertEquals(IntervalsAuthMode.OAUTH, account.credentials()?.mode)
    }

    @Test
    fun `closing the tab shows cancelled but a late return through the intent still succeeds`() = runBlocking {
        val (auth, params) = begin()

        auth.cancelled()
        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.CANCELLED), auth.state.value)
        assertTrue(account.hasPending())

        auth.complete(redirect("code=c&state=${params["state"]}"))
        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
    }

    @Test
    fun `a cancel arriving after the return does not override it`() = runBlocking {
        val (auth, params) = begin()

        auth.complete(redirect("code=c&state=${params["state"]}"))
        auth.cancelled()

        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
    }

    // --- Retours refusés (CA6) : rien n'est enregistré, connexion existante intacte ---

    private fun assertRefused(expected: IntervalsAuthFailure, exchanges: Int = 0, uriOf: (state: String) -> String) =
        runBlocking {
            account.saveOAuth("token-old-0123456789", "i1", "Ancien", "CALENDAR:READ")
            val (auth, params) = begin()

            auth.complete(uriOf(params["state"]!!))

            assertEquals(IntervalsAuthState.Failed(expected), auth.awaitDone())
            assertEquals(exchanges, posts.size)
            assertEquals("token-old-0123456789", account.accessToken())
            assertEquals("Ancien", account.info()?.athleteName)
            assertFalse("tentative consommée", account.hasPending())
            assertEquals(0, cachesCleared)
        }

    @Test
    fun `missing state is refused`() = assertRefused(IntervalsAuthFailure.FAILED) { redirect("code=c") }

    @Test
    fun `unknown state is refused`() =
        assertRefused(IntervalsAuthFailure.FAILED) { redirect("code=c&state=${it.reversed()}") }

    @Test
    fun `another redirect address is refused`() =
        assertRefused(IntervalsAuthFailure.FAILED) { "com.evil:/oauth/intervals?code=c&state=$it" }

    @Test
    fun `access denied is a cancel`() =
        assertRefused(IntervalsAuthFailure.CANCELLED) { redirect("error=access_denied&state=$it") }

    @Test
    fun `another error is a failure`() =
        assertRefused(IntervalsAuthFailure.FAILED) { redirect("error=server_error&state=$it") }

    @Test
    fun `missing code is a failure`() = assertRefused(IntervalsAuthFailure.FAILED) { redirect("state=$it") }

    @Test
    fun `network failure of the exchange is a failure`() {
        handler = { throw UnknownHostException("intervals.icu") }
        assertRefused(IntervalsAuthFailure.FAILED, exchanges = 1) { redirect("code=c&state=$it") }
    }

    @Test
    fun `rejected exchange (400) is a failure`() {
        handler = { respond("{}", HttpStatusCode.BadRequest) }
        assertRefused(IntervalsAuthFailure.FAILED, exchanges = 1) { redirect("code=c&state=$it") }
    }

    @Test
    fun `an attempt older than 10 minutes is refused without exchange`() {
        assertRefused(IntervalsAuthFailure.FAILED) {
            clock.now = clock.now.plusMillis(IntervalsAuthorizer.PENDING_MAX_AGE_MS + 1)
            redirect("code=c&state=$it")
        }
    }

    @Test
    fun `an attempt of exactly 10 minutes is still accepted`() = runBlocking {
        val (auth, params) = begin()
        clock.now = clock.now.plusMillis(IntervalsAuthorizer.PENDING_MAX_AGE_MS)

        auth.complete(redirect("code=c&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
    }

    @Test
    fun `an already consumed state is refused`() = runBlocking {
        val (auth, params) = begin()
        auth.complete(redirect("error=server_error&state=${params["state"]}"))
        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED), auth.awaitDone())

        auth.complete(redirect("code=c&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED), auth.awaitDone())
        assertTrue(posts.isEmpty())
        assertNull(account.credentials())
    }

    @Test
    fun `insufficient scope revokes the received token and saves nothing`() = runBlocking {
        tokenResponse = grant("token-new-0123456789", scope = "WELLNESS:READ")
        account.save(IntervalsCredentials("i1", "apikey-0123456789"))
        val (auth, params) = begin()

        auth.complete(redirect("code=c&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.INSUFFICIENT_SCOPE), auth.awaitDone())
        assertEquals("Bearer token-new-0123456789", deletes.single().headers[HttpHeaders.Authorization])
        assertEquals(IntervalsAuthMode.API_KEY, account.credentials()?.mode)
    }

    @Test
    fun `vault failure while saving is reported, nothing saved`() = runBlocking {
        val failing = FailingPutAllStore()
        val repo = IntervalsAccountRepository(failing)
        val auth = authorizer(accountRepo = repo)
        val params = query(auth.begin()!!)

        auth.complete(redirect("code=c&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.SAVE_FAILED), auth.awaitDone())
        assertNull(repo.credentials())
    }

    // --- Reconnexion (CA13, deux branches du lot 0) ---

    private fun reconnect(revokePrevious: Boolean) = runBlocking {
        account.saveOAuth("token-old-0123456789", "i1", "Alex", "CALENDAR:READ")
        val (auth, params) = begin(authorizer(CONFIG.copy(revokePreviousOnReconnect = revokePrevious)))

        auth.complete(redirect("code=c&state=${params["state"]}"))

        assertEquals(IntervalsAuthState.Connected, auth.awaitDone())
        assertEquals("token-new-0123456789", account.accessToken())
    }

    @Test
    fun `reconnection when disconnect-app revokes the whole app keeps the old token unrevoked`() {
        reconnect(revokePrevious = false)
        assertTrue(deletes.isEmpty())
    }

    @Test
    fun `reconnection when disconnect-app revokes one token revokes the old one after saving`() {
        reconnect(revokePrevious = true)
        assertEquals("Bearer token-old-0123456789", deletes.single().headers[HttpHeaders.Authorization])
    }

    // --- Déconnexion (CA11) et suppression totale (CA12) ---

    @Test
    fun `disconnect online revokes then erases`() = runBlocking {
        account.saveOAuth("token-old-0123456789", "i1", "Alex", "CALENDAR:READ")

        assertEquals(IntervalsRevocation.REVOKED, authorizer().disconnect())

        assertEquals("https://intervals.icu/api/v1/disconnect-app", deletes.single().url.toString())
        assertEquals("Bearer token-old-0123456789", deletes.single().headers[HttpHeaders.Authorization])
        assertFalse(store.names.value.any { it.startsWith("intervals_") })
        assertEquals(1, cachesCleared)
    }

    @Test
    fun `disconnect offline still erases everything`() = runBlocking {
        handler = { throw UnknownHostException("intervals.icu") }
        account.saveOAuth("token-old-0123456789", "i1", "Alex", "CALENDAR:READ")

        assertEquals(IntervalsRevocation.FAILED, authorizer().disconnect())

        assertNull(account.credentials())
        assertEquals(1, deletes.size)
    }

    @Test
    fun `disconnect is bounded when Intervals does not answer`() = runBlocking {
        handler = {
            delay(60_000)
            respond("", HttpStatusCode.OK)
        }
        account.saveOAuth("token-old-0123456789", "i1", "Alex", "CALENDAR:READ")

        assertEquals(IntervalsRevocation.FAILED, authorizer(revokeTimeoutMs = 50).disconnect())

        assertNull(account.credentials())
    }

    @Test
    fun `disconnect of an api key sends nothing`() = runBlocking {
        account.save(IntervalsCredentials("i1", "apikey-0123456789"))

        assertEquals(IntervalsRevocation.NOT_NEEDED, authorizer().disconnect())

        assertTrue(requests.isEmpty())
        assertNull(account.credentials())
    }

    @Test
    fun `wipe revocation only revokes, the caller erases`() = runBlocking {
        account.saveOAuth("token-old-0123456789", "i1", "Alex", "CALENDAR:READ")

        assertEquals(IntervalsRevocation.REVOKED, authorizer().revokeForWipe())

        assertEquals("token-old-0123456789", account.accessToken())
    }

    @Test
    fun `no secret in states nor config description`() {
        val texts = listOf(
            IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED).toString(),
            IntervalsAuthState.Connected.toString(),
            CONFIG.toString()
        )
        texts.forEach { assertFalse(it, it.contains("fake-client-054")) }
    }

    /** Coffre dont toute écriture échoue (Keystore indisponible). */
    private class BrokenStore : app.fuel.data.secrets.SecretStore by MemorySecretStore() {
        override suspend fun put(name: String, value: String) = throw IllegalStateException("keystore")

        override suspend fun putAll(values: Map<String, String>, remove: Set<String>) =
            throw IllegalStateException("keystore")
    }

    /** Coffre qui garde la tentative mais refuse l'enregistrement de la connexion. */
    private class FailingPutAllStore(private val inner: MemorySecretStore = MemorySecretStore()) :
        app.fuel.data.secrets.SecretStore by inner {
        override suspend fun putAll(values: Map<String, String>, remove: Set<String>) =
            throw IllegalStateException("keystore")
    }

    private companion object {
        val CONFIG = IntervalsOAuthConfig("fake-client-054", "com.hze.kerozen.debug:/oauth/intervals")

        fun grant(token: String, scope: String = "CALENDAR:READ") =
            """{"token_type":"Bearer","access_token":"$token","scope":"$scope",
                "athlete":{"id":"i424242","name":"Alex Martin"}}"""
    }
}

package app.fuel.repository

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.intervals.IntervalsOAuthClient
import app.fuel.network.intervals.Pkce
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.TestClocks
import app.fuel.testing.awaitValue
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.net.URI
import java.net.URLDecoder
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Collections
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
import org.junit.Test

/**
 * QA du ticket 054 (`docs/tests.md` § 102) : cas non couverts par `IntervalsAuthorizerTest` — lien PKCE entre l'URL et
 * l'échange, `state` contrôlé avant l'erreur, retour sans tentative, horloge recalée, ancienne connexion intacte.
 * Identifiant client, codes et jetons inventés.
 */
class IntervalsAuthorizerQaTest {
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

    private val oauth = IntervalsOAuthClient(
        HttpClientFactory.create(
            MockEngine { request ->
                requests += request
                if (request.method == HttpMethod.Post) {
                    respond(GRANT, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                } else {
                    respond("", HttpStatusCode.OK)
                }
            }
        )
    )

    private val authorizer = IntervalsAuthorizer(account, oauth, CONFIG, scope, clock)

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun decode(raw: String): Map<String, String> = raw.split('&').filter { it.isNotEmpty() }.associate {
        URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    private fun awaitDone(): IntervalsAuthState = awaitValue("retour traité", between = {}) {
        authorizer.state.value.takeIf { it is IntervalsAuthState.Connected || it is IntervalsAuthState.Failed }
    }

    private val posts get() = synchronized(requests) { requests.filter { it.method == HttpMethod.Post } }

    @Test
    fun `the verifier sent on exchange matches the S256 challenge of the authorization url`() = runBlocking {
        val url = decode(URI(authorizer.begin()!!).rawQuery)

        authorizer.complete("${CONFIG.redirectUri}?code=c&state=${url["state"]}")
        assertEquals(IntervalsAuthState.Connected, awaitDone())

        val form = decode((posts.single().body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
        val verifier = form.getValue("code_verifier")
        assertEquals(Pkce.TOKEN_LENGTH, verifier.length)
        assertEquals(url["code_challenge"], Pkce.challenge(verifier))
        assertEquals("S256", url["code_challenge_method"])
        assertTrue("state et vérificateur distincts", url["state"] != verifier)
        assertFalse(form.keys.any { it.contains("secret") })
    }

    @Test
    fun `access_denied with a wrong state is a failure, not a cancel (state checked first)`() = runBlocking {
        val url = decode(URI(authorizer.begin()!!).rawQuery)

        authorizer.complete("${CONFIG.redirectUri}?error=access_denied&state=${url["state"]!!.reversed()}")

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED), awaitDone())
    }

    @Test
    fun `a return without any pending attempt is refused and changes nothing`() = runBlocking {
        account.saveOAuth("token-old-0123456789", "i1", "Ancien", "CALENDAR:READ")

        authorizer.complete("${CONFIG.redirectUri}?code=c&state=${"s".repeat(43)}")

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED), awaitDone())
        assertTrue(posts.isEmpty())
        assertEquals("token-old-0123456789", account.accessToken())
    }

    @Test
    fun `a clock moved back by more than one minute refuses the attempt`() = runBlocking {
        val url = decode(URI(authorizer.begin()!!).rawQuery)
        clock.now = clock.now.minusSeconds(61)

        authorizer.complete("${CONFIG.redirectUri}?code=c&state=${url["state"]}")

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED), awaitDone())
        assertTrue(posts.isEmpty())
    }

    @Test
    fun `a new attempt replaces the previous one, whose state is then refused`() = runBlocking {
        val first = decode(URI(authorizer.begin()!!).rawQuery)
        authorizer.begin()

        authorizer.complete("${CONFIG.redirectUri}?code=c&state=${first["state"]}")

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED), awaitDone())
        assertTrue(posts.isEmpty())
        assertNull(account.credentials())
    }

    @Test
    fun `a very long or garbage return address is refused without crash`() = runBlocking {
        authorizer.begin()

        authorizer.complete("${CONFIG.redirectUri}?code=${"x".repeat(100_000)}&state=%zz&&&==")

        assertEquals(IntervalsAuthState.Failed(IntervalsAuthFailure.FAILED), awaitDone())
        assertTrue(posts.isEmpty())
    }

    @Test
    fun `nothing in the vault keeps the code or the state after a success`() = runBlocking {
        val url = decode(URI(authorizer.begin()!!).rawQuery)

        authorizer.complete("${CONFIG.redirectUri}?code=code-qa-054&state=${url["state"]}")
        assertEquals(IntervalsAuthState.Connected, awaitDone())

        assertFalse(account.hasPending())
        assertEquals(
            setOf(
                "intervals_access_token",
                "intervals_athlete_id",
                "intervals_athlete_name",
                "intervals_scope",
                "intervals_auth_mode"
            ),
            store.names.value
        )
    }

    private companion object {
        val CONFIG = IntervalsOAuthConfig("fake-client-054", "com.hze.kerozen.debug:/oauth/intervals")
        const val GRANT = """{"token_type":"Bearer","access_token":"token-new-0123456789","scope":"CALENDAR:READ",
            "athlete":{"id":"i424242","name":"Alex Martin"}}"""
    }
}

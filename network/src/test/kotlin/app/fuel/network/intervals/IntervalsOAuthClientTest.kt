package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Connexion OAuth Intervals.icu sur `MockEngine` (ticket 054, CA3, CA7, CA9 ; ADR 008 § 8). Aucune valeur réelle :
 * identifiant client, code et jeton sont inventés pour le test.
 */
class IntervalsOAuthClientTest {
    private val clientId = "fake-client-054"
    private val redirect = "com.hze.kerozen:/oauth/intervals"
    private val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    private val requests = mutableListOf<HttpRequestData>()

    private fun client(
        parameters: IntervalsOAuthParameters = IntervalsOAuthParameters(),
        requestTimeoutMs: Long = HttpClientFactory.REQUEST_TIMEOUT_MS,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { json(VALID) }
    ) = IntervalsOAuthClient(
        HttpClientFactory.create(
            MockEngine { request ->
                requests += request
                handler(request)
            },
            requestTimeoutMs
        ),
        parameters
    )

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun query(url: String): Map<String, String> = URI(url).rawQuery.split('&').associate {
        URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    private fun HttpRequestData.form(): String = (body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    // --- CA3 : URL d'autorisation ---

    @Test
    fun `authorization url carries every parameter, encoded, and never a client secret`() {
        val url = client().authorizationUrl(clientId, redirect, "state-123", "challenge-456")

        assertTrue(url, url.startsWith("https://intervals.icu/oauth/authorize?"))
        assertEquals(
            mapOf(
                "client_id" to clientId,
                "redirect_uri" to redirect,
                "response_type" to "code",
                "scope" to "CALENDAR:READ",
                "state" to "state-123",
                "code_challenge" to "challenge-456",
                "code_challenge_method" to "S256"
            ),
            query(url)
        )
        // Encodage : ni « : » ni « / » en clair dans la requête, ni « + » pour une espace.
        assertTrue(url, url.contains("redirect_uri=com.hze.kerozen%3A%2Foauth%2Fintervals"))
        assertTrue(url, url.contains("scope=CALENDAR%3AREAD"))
        assertFalse(url.contains("secret", ignoreCase = true))
    }

    @Test
    fun `authorization url encodes reserved characters and spaces`() {
        val url = client().authorizationUrl("id with space&x=1", redirect, "s", "c")

        assertTrue(url, url.contains("client_id=id%20with%20space%26x%3D1"))
        assertEquals("id with space&x=1", query(url)["client_id"])
    }

    @Test
    fun `response_type can be dropped after lot 0`() {
        val url = client(IntervalsOAuthParameters(sendResponseType = false))
            .authorizationUrl(clientId, redirect, "s", "c")

        assertFalse(query(url).containsKey("response_type"))
    }

    // --- CA7 : échange du code ---

    @Test
    fun `exchange posts the exact form without client secret`() = runTest {
        val result = client().exchange(clientId, "code-abc", verifier, redirect)

        assertTrue(result is NetworkResult.Success)
        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("https://intervals.icu/api/oauth/token", request.url.toString())
        assertEquals(ContentType.Application.FormUrlEncoded, request.body.contentType?.withoutParameters())
        assertEquals(
            "client_id=fake-client-054&code=code-abc&code_verifier=$verifier" +
                "&redirect_uri=com.hze.kerozen%3A%2Foauth%2Fintervals&grant_type=authorization_code",
            request.form()
        )
        assertFalse(request.form().contains("secret"))
        assertNull(request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun `redirect_uri and grant_type can be dropped after lot 0`() = runTest {
        client(IntervalsOAuthParameters(sendRedirectUriOnExchange = false, sendGrantType = false))
            .exchange(clientId, "code-abc", verifier, redirect)

        assertEquals("client_id=fake-client-054&code=code-abc&code_verifier=$verifier", requests.single().form())
    }

    @Test
    fun `valid response gives the grant with athlete and scope`() = runTest {
        val grant = (client().exchange(clientId, "c", verifier, redirect) as NetworkResult.Success).value

        assertEquals("token-0123456789abcdef", grant.accessToken)
        assertEquals("i123456", grant.athleteId)
        assertEquals("Alex Martin", grant.athleteName)
        assertEquals("CALENDAR:READ", grant.scope)
        assertTrue(grant.canReadCalendar)
        assertFalse(grant.toString().contains("token-0123456789abcdef"))
        assertFalse(grant.toString().contains("Alex"))
    }

    @Test
    fun `numeric athlete id, lower case bearer and missing name are accepted`() = runTest {
        val body = """{"token_type":"bearer","access_token":"token-0123456789abcdef","scope":"CALENDAR:WRITE",
            "athlete":{"id":123456}}"""
        val grant = (client { json(body) }.exchange(clientId, "c", verifier, redirect) as NetworkResult.Success).value

        assertEquals("123456", grant.athleteId)
        assertNull(grant.athleteName)
        assertTrue(grant.canReadCalendar)
    }

    @Test
    fun `insufficient scope is returned as is, for the caller to revoke`() = runTest {
        val body = VALID.replace("CALENDAR:READ", "WELLNESS:READ")
        val grant = (client { json(body) }.exchange(clientId, "c", verifier, redirect) as NetworkResult.Success).value

        assertFalse(grant.canReadCalendar)
    }

    @Test
    fun `scope parsing`() {
        assertTrue(IntervalsOAuthClient.grantsCalendarRead("ACTIVITY:READ,CALENDAR:READ"))
        assertTrue(IntervalsOAuthClient.grantsCalendarRead("WELLNESS:READ CALENDAR:WRITE"))
        assertFalse(IntervalsOAuthClient.grantsCalendarRead("CALENDAR"))
        assertFalse(IntervalsOAuthClient.grantsCalendarRead(""))
        assertFalse(IntervalsOAuthClient.grantsCalendarRead("ACTIVITY:WRITE"))
    }

    @Test
    fun `incomplete or inconsistent responses are invalid`() = runTest {
        val bodies = listOf(
            VALID.replace("\"Bearer\"", "\"mac\""),
            VALID.replace("\"token_type\":\"Bearer\",", ""),
            VALID.replace("token-0123456789abcdef", "short"),
            VALID.replace("token-0123456789abcdef", "token with space 123"),
            VALID.replace("token-0123456789abcdef", "x".repeat(513)),
            VALID.replace("\"access_token\":\"token-0123456789abcdef\",", ""),
            VALID.replace("\"id\":\"i123456\",", ""),
            VALID.replace("\"i123456\"", "\"\""),
            """{"token_type":"Bearer","access_token":"token-0123456789abcdef","scope":"CALENDAR:READ"}"""
        )
        bodies.forEach { body ->
            val result = client { json(body) }.exchange(clientId, "c", verifier, redirect)
            assertEquals(body, NetworkResult.Failure(NetworkError.InvalidResponse), result)
        }
    }

    @Test
    fun `unreadable json is invalid`() = runTest {
        assertEquals(
            NetworkResult.Failure(NetworkError.InvalidResponse),
            client { json("<html>oops</html>") }.exchange(clientId, "c", verifier, redirect)
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.InvalidResponse),
            client { json("[]") }.exchange(clientId, "c", verifier, redirect)
        )
    }

    @Test
    fun `400 is an http error, 401 unauthorized`() = runTest {
        assertEquals(
            NetworkResult.Failure(NetworkError.Http(400)),
            client { json("""{"error":"invalid_grant"}""", HttpStatusCode.BadRequest) }
                .exchange(clientId, "c", verifier, redirect)
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.Unauthorized),
            client { json("{}", HttpStatusCode.Unauthorized) }.exchange(clientId, "c", verifier, redirect)
        )
    }

    @Test
    fun `offline and timeout are typed failures`() = runTest {
        assertEquals(
            NetworkResult.Failure(NetworkError.NoNetwork),
            client { throw UnknownHostException("intervals.icu") }.exchange(clientId, "c", verifier, redirect)
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.Timeout),
            client(requestTimeoutMs = 50) {
                delay(5_000)
                json(VALID)
            }.exchange(clientId, "c", verifier, redirect)
        )
    }

    @Test
    fun `nothing is sent for an empty client id, code or a bad verifier`() = runTest {
        val c = client()
        listOf(
            c.exchange("", "c", verifier, redirect),
            c.exchange(clientId, " ", verifier, redirect),
            c.exchange(clientId, "c", "short", redirect)
        ).forEach { assertEquals(NetworkResult.Failure(NetworkError.InvalidRequest), it) }
        assertTrue(requests.isEmpty())
    }

    // --- Révocation ---

    @Test
    fun `revoke sends DELETE disconnect-app with the bearer`() = runTest {
        val result = client { respond("", HttpStatusCode.OK) }.revoke(IntervalsAuth.Bearer("token-0123456789abcdef"))

        assertEquals(NetworkResult.Success(Unit), result)
        val request = requests.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertEquals("https://intervals.icu/api/v1/disconnect-app", request.url.toString())
        assertEquals("Bearer token-0123456789abcdef", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun `revoke failures are typed`() = runTest {
        assertEquals(
            NetworkResult.Failure(NetworkError.Unauthorized),
            client { respond("", HttpStatusCode.Unauthorized) }.revoke(IntervalsAuth.Bearer("token-0123456789"))
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.NoNetwork),
            client { throw UnknownHostException("x") }.revoke(IntervalsAuth.Bearer("token-0123456789"))
        )
        assertEquals(
            NetworkResult.Failure(NetworkError.InvalidRequest),
            client().revoke(IntervalsAuth.Bearer("bad token"))
        )
    }

    // --- CA9 : séances avec le Bearer ---

    @Test
    fun `planned workouts use the bearer header and athlete 0`() = runTest {
        val events = IntervalsClient(
            HttpClientFactory.create(
                MockEngine { request ->
                    requests += request
                    respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            )
        )
        val day = LocalDate.parse("2026-12-04")

        events.plannedWorkouts("0", IntervalsAuth.Bearer("token-0123456789abcdef"), day, day)
        events.testConnection("0", IntervalsAuth.Bearer("token-0123456789abcdef"), day)

        requests.forEach { request ->
            assertEquals("/api/v1/athlete/0/events", request.url.encodedPath)
            assertEquals("Bearer token-0123456789abcdef", request.headers[HttpHeaders.Authorization])
        }
        assertEquals(2, requests.size)
    }

    @Test
    fun `malformed bearer sends nothing`() = runTest {
        val events = IntervalsClient(HttpClientFactory.create(MockEngine { error("aucun appel attendu") }))
        val day = LocalDate.parse("2026-12-04")

        assertEquals(
            NetworkResult.Failure(NetworkError.InvalidRequest),
            events.plannedWorkouts("0", IntervalsAuth.Bearer("short"), day, day)
        )
    }

    // --- Retour vers l'appli ---

    @Test
    fun `redirect parsing reads code, state and error of our redirect only`() {
        val ok = IntervalsRedirect.parse("$redirect?code=abc%2Fdef&state=st-1", redirect)!!
        assertEquals("abc/def", ok.code)
        assertEquals("st-1", ok.state)
        assertNull(ok.error)

        val denied = IntervalsRedirect.parse("$redirect?error=access_denied&state=st-1#frag", redirect)!!
        assertEquals("access_denied", denied.error)
        assertNull(denied.code)

        val first = IntervalsRedirect.parse("$redirect?state=a&state=b&code=", redirect)!!
        assertEquals("a", first.state)
        assertNull(first.code)

        assertEquals("x", IntervalsRedirect.parse("COM.HZE.KEROZEN:/oauth/intervals?code=x", redirect)!!.code)
        assertNull(IntervalsRedirect.parse("com.evil:/oauth/intervals?code=x", redirect))
        assertNull(IntervalsRedirect.parse("$redirect/other?code=x", redirect))
        assertNull(IntervalsRedirect.parse("https://intervals.icu/oauth/intervals?code=x", redirect))
        assertNull(IntervalsRedirect.parse("no-scheme", redirect))
        assertNull(IntervalsRedirect.parse("$redirect?code=a", redirect)!!.state)
    }

    @Test
    fun `secrets never appear in toString`() {
        assertFalse(IntervalsAuth.Bearer("token-0123456789abcdef").toString().contains("token-0123"))
        assertFalse(IntervalsAuth.ApiKey("key-0123456789abcdef").toString().contains("key-0123"))
        val redirect = IntervalsRedirect("code-secret", "state-secret", null).toString()
        assertFalse(redirect.contains("code-secret"))
        assertFalse(redirect.contains("state-secret"))
    }

    private companion object {
        const val VALID = """{"token_type":"Bearer","access_token":"token-0123456789abcdef","scope":"CALENDAR:READ",
            "athlete":{"id":"i123456","name":"Alex Martin"}}"""
    }
}

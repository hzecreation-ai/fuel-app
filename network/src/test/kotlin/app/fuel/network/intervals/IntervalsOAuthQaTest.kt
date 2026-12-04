package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA du ticket 054 (cas limites, `docs/tests.md` § 102) : adresse de retour stricte, réponses du jeton extrêmes,
 * aucun `client_secret` dans le code livré. Valeurs inventées.
 */
class IntervalsOAuthQaTest {
    private val redirect = "com.hze.kerozen:/oauth/intervals"
    private val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"

    private fun clientAnswering(body: String) = IntervalsOAuthClient(
        HttpClientFactory.create(
            MockEngine { respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }
        )
    )

    private fun grant(token: String, name: String = "Alex", scope: String = "CALENDAR:READ") =
        """{"token_type":"Bearer","access_token":"$token","scope":"$scope","athlete":{"id":"i1","name":"$name"}}"""

    // --- Adresse de retour (CA5, CA6) ---

    @Test
    fun `only the exact private-scheme redirect is read`() {
        val query = "?code=c&state=s"
        // Forme avec hôte (« :// »), chemin différent ou prolongé, autre schéma : refusés.
        listOf(
            "com.hze.kerozen://oauth/intervals$query",
            "com.hze.kerozen:/oauth/intervals/extra$query",
            "com.hze.kerozen:/oauth/Intervals$query",
            "com.hze.kerozen.debug:/oauth/intervals$query",
            "https://intervals.icu/oauth/intervals$query",
            "/oauth/intervals$query",
            ""
        ).forEach { assertNull(it, IntervalsRedirect.parse(it, redirect)) }
        // Casse du schéma ignorée (RFC 3986 § 3.1), fragment ignoré.
        assertEquals("c", IntervalsRedirect.parse("COM.HZE.KEROZEN:/oauth/intervals$query#frag", redirect)?.code)
    }

    @Test
    fun `redirect values are decoded, the first of a repeated value wins, blanks are absent`() {
        val parsed = IntervalsRedirect.parse("$redirect?state=a%2Bb&state=evil&code=&error=%20", redirect)

        assertNotNull(parsed)
        assertEquals("a+b", parsed!!.state)
        assertNull(parsed.code)
        assertNull(parsed.error)
        // Encodage cassé : la valeur est ignorée, sans exception.
        assertNull(IntervalsRedirect.parse("$redirect?code=%zz&state=s", redirect)?.code)
    }

    // --- Réponse du jeton : très longues valeurs (CA7) ---

    @Test
    fun `a token of 512 characters is accepted, 513 is refused`() = runTest {
        val ok = clientAnswering(grant("t".repeat(512))).exchange("id", "c", verifier, redirect)
        val tooLong = clientAnswering(grant("t".repeat(513))).exchange("id", "c", verifier, redirect)
        val short = clientAnswering(grant("t".repeat(7))).exchange("id", "c", verifier, redirect)

        assertTrue(ok is NetworkResult.Success)
        assertEquals(NetworkResult.Failure(NetworkError.InvalidResponse), tooLong)
        assertEquals(NetworkResult.Failure(NetworkError.InvalidResponse), short)
    }

    @Test
    fun `a token with a space is refused`() = runTest {
        val result = clientAnswering(grant("token 0123456789")).exchange("id", "c", verifier, redirect)

        assertEquals(NetworkResult.Failure(NetworkError.InvalidResponse), result)
    }

    @Test
    fun `a very long athlete name is cut to 200 characters, a blank one is dropped`() = runTest {
        val long = clientAnswering(grant("token-0123456789", name = "A".repeat(5_000)))
            .exchange("id", "c", verifier, redirect) as NetworkResult.Success
        val blank = clientAnswering(grant("token-0123456789", name = "   "))
            .exchange("id", "c", verifier, redirect) as NetworkResult.Success

        assertEquals(200, long.value.athleteName?.length)
        assertNull(blank.value.athleteName)
    }

    @Test
    fun `null fields in the token response are invalid, not a crash`() = runTest {
        val result = clientAnswering(
            """{"token_type":null,"access_token":null,"scope":null,"athlete":null}"""
        ).exchange("id", "c", verifier, redirect)

        assertEquals(NetworkResult.Failure(NetworkError.InvalidResponse), result)
    }

    @Test
    fun `write scope includes read, other domains do not`() {
        assertTrue(IntervalsOAuthClient.grantsCalendarRead("ACTIVITY:READ, calendar:write"))
        assertTrue(!IntervalsOAuthClient.grantsCalendarRead("CALENDAR"))
        assertTrue(!IntervalsOAuthClient.grantsCalendarRead("CALENDAR:READX"))
        assertTrue(!IntervalsOAuthClient.grantsCalendarRead(""))
    }

    // --- Aucun secret client dans le code livré (CA1, CA3, CA7) ---

    @Test
    fun `no client secret parameter in the shipped code of any module`() {
        val roots = listOf("src/main", "../app/src/main", "../data/src/main").map(::File)
        assertTrue("dossiers introuvables", roots.all { it.isDirectory })
        val offenders = roots.flatMap { root ->
            root.walkTopDown()
                .filter { it.isFile && it.extension in setOf("kt", "xml", "kts", "properties") }
                .filter { file -> Regex("""["']client_secret["']|clientSecret""").containsMatchIn(file.readText()) }
                .map { it.path }
                .toList()
        }
        assertTrue("client_secret dans le code : $offenders", offenders.isEmpty())
        val buildScript = File("../app/build.gradle.kts").readText()
        assertTrue(!buildScript.contains("client_secret\""))
    }
}

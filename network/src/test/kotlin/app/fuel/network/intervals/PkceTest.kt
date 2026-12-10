package app.fuel.network.intervals

import java.security.SecureRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** PKCE S256 et `state` (ticket 054, CA2 ; ADR 008 § 1.2). */
class PkceTest {
    @Test
    fun `challenge matches the RFC 7636 appendix B vector`() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
        )
    }

    @Test
    fun `verifier and state are 43 base64url characters without padding`() {
        val alphabet = Regex("^[A-Za-z0-9_-]{43}$")
        repeat(50) {
            val verifier = Pkce.newVerifier()
            val state = Pkce.newState()
            assertTrue(verifier, alphabet.matches(verifier))
            assertTrue(state, alphabet.matches(state))
            assertTrue(Pkce.isValidVerifier(verifier))
            assertFalse(verifier.contains('='))
        }
    }

    @Test
    fun `values come from 32 random bytes of the given SecureRandom`() {
        var asked = 0
        val random = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) {
                asked = bytes.size
                bytes.fill(0)
            }
        }

        val verifier = Pkce.newVerifier(random)

        assertEquals(Pkce.RANDOM_BYTES, asked)
        assertEquals("A".repeat(43), verifier)
    }

    @Test
    fun `two draws differ, state is independent from the verifier`() {
        val values = List(20) { Pkce.newVerifier() } + List(20) { Pkce.newState() }
        assertEquals(values.size, values.toSet().size)
        assertNotEquals(Pkce.newState(), Pkce.newVerifier())
    }

    @Test
    fun `verifier validity follows RFC 7636 length and alphabet`() {
        assertFalse(Pkce.isValidVerifier("a".repeat(42)))
        assertTrue(Pkce.isValidVerifier("a".repeat(128)))
        assertFalse(Pkce.isValidVerifier("a".repeat(129)))
        assertFalse(Pkce.isValidVerifier("a".repeat(42) + "+"))
        assertTrue(Pkce.isValidVerifier("a".repeat(40) + ".~-"))
    }

    @Test
    fun `constant time comparison`() {
        assertTrue(Pkce.constantTimeEquals("abc", "abc"))
        assertFalse(Pkce.constantTimeEquals("abc", "abd"))
        assertFalse(Pkce.constantTimeEquals("abc", "abcd"))
        assertFalse(Pkce.constantTimeEquals("", "a"))
    }
}

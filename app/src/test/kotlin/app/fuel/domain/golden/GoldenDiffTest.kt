package app.fuel.domain.golden

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Règles de comparaison du corpus figé (ticket 109). */
class GoldenDiffTest {
    private fun diff(expected: String, actual: String) =
        GoldenDiff.diff("c", Json.parseToJsonElement(expected), Json.parseToJsonElement(actual))

    @Test
    fun `numbers match within 1e-9 relative, at least 1e-9 absolute`() {
        assertTrue(GoldenDiff.numbersMatch(35.0 + 3e-8, 35.0))
        assertFalse(GoldenDiff.numbersMatch(35.0 + 4e-8, 35.0))
        assertTrue(GoldenDiff.numbersMatch(1e-10, 0.0))
        assertFalse(GoldenDiff.numbersMatch(2e-9, 0.0))
        assertTrue(GoldenDiff.numbersMatch(7.0, 7.0))
        assertEquals(emptyList<String>(), diff("""{"a":7}""", """{"a":7.0}"""))
        // Relatif aussi pour les grands nombres négatifs (totaux sur 48 h).
        assertTrue(GoldenDiff.numbersMatch(-14_400.0 - 1e-5, -14_400.0))
        assertFalse(GoldenDiff.numbersMatch(-14_400.0 - 2e-5, -14_400.0))
    }

    @Test
    fun `a non-finite recalculated number is a difference`() {
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertFalse("$bad", GoldenDiff.numbersMatch(bad, 35.0))
            val differences = GoldenDiff.diff(
                "c",
                JsonObject(mapOf("a" to JsonPrimitive(35.0))),
                JsonObject(mapOf("a" to JsonPrimitive(bad)))
            )
            assertEquals("$bad", listOf("c : expected.a : attendu 35.0, obtenu $bad"), differences)
        }
    }

    @Test
    fun `codes are compared exactly and in order`() {
        assertEquals(
            listOf(
                "c : expected.w[0] : attendu \"A\", obtenu \"B\"",
                "c : expected.w[1] : attendu \"B\", obtenu \"A\""
            ),
            diff("""{"w":["A","B"]}""", """{"w":["B","A"]}""")
        )
        assertEquals(1, diff("""{"w":["A"]}""", """{"w":["A","B"]}""").size)
        assertEquals(1, diff("""{"b":true}""", """{"b":false}""").size)
        assertEquals(1, diff("""{"n":null}""", """{"n":0.0}""").size)
        assertEquals(1, diff("""{"s":"1.0"}""", """{"s":1.0}""").size)
    }

    @Test
    fun `missing and extra fields are named with their path`() {
        assertEquals(
            listOf("c : expected.x.y : attendu 1, obtenu (absent)", "c : expected.x.z : attendu (absent), obtenu 2"),
            diff("""{"x":{"y":1}}""", """{"x":{"z":2}}""")
        )
    }

    @Test
    fun `the failure message lists every difference up to 50 lines with the total`() {
        val message = GoldenDiff.message("titre", List(60) { "écart $it" })
        val lines = message.lines()
        assertEquals("titre : 60 écart(s)", lines.first())
        assertEquals(52, lines.size)
        assertEquals("… et 10 de plus", lines.last())
    }
}

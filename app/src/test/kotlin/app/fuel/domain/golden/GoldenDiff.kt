package app.fuel.domain.golden

import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Comparaison d'un instantané recalculé avec l'instantané figé (ticket 109) :
 * - codes, noms, booléens, `null` : égalité exacte ; listes : même longueur et même ordre ;
 * - nombres : `|a − b| ≤ 1e-9 × max(1, |b|)` (b = valeur figée).
 * Chaque écart est rendu `id : chemin : attendu <b>, obtenu <a>`.
 */
object GoldenDiff {
    const val RELATIVE_TOLERANCE = 1e-9

    fun numbersMatch(actual: Double, expected: Double): Boolean =
        actual == expected || abs(actual - expected) <= RELATIVE_TOLERANCE * max(1.0, abs(expected))

    /** Tous les écarts entre [expected] (figé) et [actual] (recalculé), préfixés par [id]. */
    fun diff(id: String, expected: JsonElement, actual: JsonElement): List<String> =
        mutableListOf<String>().also { compare(id, "expected", expected, actual, it) }

    private fun compare(
        id: String,
        path: String,
        expected: JsonElement,
        actual: JsonElement,
        out: MutableList<String>
    ) {
        fun report(e: Any?, a: Any?, at: String = path) {
            out += "$id : $at : attendu $e, obtenu $a"
        }
        when {
            expected is JsonObject && actual is JsonObject -> {
                for (key in expected.keys + actual.keys.filter { it !in expected.keys }) {
                    val e = expected[key]
                    val a = actual[key]
                    when {
                        e == null -> report("(absent)", a, "$path.$key")
                        a == null -> report(e, "(absent)", "$path.$key")
                        else -> compare(id, "$path.$key", e, a, out)
                    }
                }
            }

            expected is JsonArray && actual is JsonArray -> {
                if (expected.size != actual.size) {
                    report("${expected.size} éléments $expected", "${actual.size} éléments $actual")
                } else {
                    expected.indices.forEach { compare(id, "$path[$it]", expected[it], actual[it], out) }
                }
            }

            GoldenResources.isNumber(expected) && GoldenResources.isNumber(actual) -> {
                val e = (expected as JsonPrimitive).content.toDouble()
                val a = (actual as JsonPrimitive).content.toDouble()
                if (!numbersMatch(a, e)) report(expected, actual)
            }

            expected is JsonPrimitive && actual is JsonPrimitive ->
                if (expected.isString != actual.isString || expected.content != actual.content) report(expected, actual)

            else -> report(expected, actual)
        }
    }

    /** Message d'échec : tous les écarts, plafonnés à [limit] lignes, avec le total. */
    fun message(title: String, differences: List<String>, limit: Int = 50): String = buildString {
        append(title).append(" : ").append(differences.size).append(" écart(s)")
        differences.take(limit).forEach { append('\n').append(it) }
        if (differences.size > limit) append("\n… et ").append(differences.size - limit).append(" de plus")
    }
}

package app.fuel.engine.schedule

import app.fuel.engine.composition.PlanLine
import java.math.BigDecimal
import java.math.MathContext
import java.text.BreakIterator
import kotlin.math.roundToLong

/**
 * Libellé court d'une prise (RAP-2 CA2 : ≤ 40 caractères, lisible sur une montre). Le moteur ne contient pas de
 * texte : il assemble les **noms fournis par l'appli** (`names`, produits de l'utilisateur) avec des symboles
 * universels — « ×n » pour une quantité, « n mL » pour une boisson, « + » entre deux produits.
 *
 * - Quantité non entière : 2 chiffres significatifs (« ×0.04 », « ×0.96 », « ×2.5 »), plus si l'arrondi donnerait
 *   un entier (« ×2.96 ») — jamais « ×0 » ni un faux « ×1 » (BUG-010).
 * - Trop long : les noms les plus longs sont raccourcis (« … ») jusqu'à 3 graphèmes ; en dernier recours, le
 *   libellé est tronqué. Les coupes se font **par graphème** (`BreakIterator`) : un emoji n'est jamais coupé
 *   (BUG-010). Le résultat ne dépasse jamais [maxLength] unités UTF-16 (`String.length`).
 */
class IntakeLabeler(private val maxLength: Int) {

    fun label(portions: List<PlanLine>, names: Map<String, String>): String {
        val pieces = portions.map { portion ->
            val name = names[portion.item.id]?.trim()?.takeIf { it.isNotEmpty() } ?: portion.item.id
            Piece(name, amount(portion))
        }
        val shortened = pieces.map { it.name }.toMutableList()
        fun render() = pieces.indices.joinToString(SEPARATOR) { i ->
            listOf(shortened[i], pieces[i].amount).filter { it.isNotEmpty() }.joinToString(" ")
        }
        var text = render()
        while (text.length > maxLength) {
            val longest = shortened.indices.maxByOrNull { shortened[it].length } ?: break
            val name = shortened[longest]
            if (graphemeCount(name) <= MIN_NAME_GRAPHEMES) break
            shortened[longest] = dropLastGrapheme(name.removeSuffix(ELLIPSIS)) + ELLIPSIS
            text = render()
        }
        return if (text.length <= maxLength) text else takeGraphemes(text, maxLength - ELLIPSIS.length) + ELLIPSIS
    }

    private fun amount(portion: PlanLine): String {
        val q = portion.quantity
        return when {
            portion.item.isDrink -> "${(portion.item.waterMl * q).roundToLong()} mL"
            q == 1.0 -> ""
            q == Math.rint(q) -> "×${q.toLong()}"
            else -> "×" + fraction(q)
        }
    }

    /** Quantité non entière : 2 chiffres significatifs, davantage si l'arrondi tombe sur un entier. */
    private fun fraction(q: Double): String {
        for (digits in 2..MAX_SIGNIFICANT_DIGITS) {
            val rounded = BigDecimal(q).round(MathContext(digits)).stripTrailingZeros()
            if (rounded.scale() > 0) return rounded.toPlainString()
        }
        return BigDecimal(q).round(MathContext(MAX_SIGNIFICANT_DIGITS)).toPlainString()
    }

    private fun boundaries(text: String): List<Int> {
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        return generateSequence(iterator.first()) { iterator.next().takeIf { it != BreakIterator.DONE } }.toList()
    }

    private fun graphemeCount(text: String): Int = boundaries(text).size - 1

    private fun dropLastGrapheme(text: String): String {
        val b = boundaries(text)
        return if (b.size <= 1) text else text.substring(0, b[b.size - 2])
    }

    /** Plus long préfixe fait de graphèmes entiers et d'au plus [maxUnits] unités UTF-16. */
    private fun takeGraphemes(text: String, maxUnits: Int): String =
        text.substring(0, boundaries(text).last { it <= maxUnits })

    private data class Piece(val name: String, val amount: String)

    private companion object {
        const val SEPARATOR = " + "
        const val ELLIPSIS = "…"
        const val MIN_NAME_GRAPHEMES = 3
        const val MAX_SIGNIFICANT_DIGITS = 6
    }
}

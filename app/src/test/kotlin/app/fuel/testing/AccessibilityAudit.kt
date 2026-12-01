package app.fuel.testing

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * Audit automatique d'accessibilité **minimale** (ticket 020, ENF-10 / ENF-11, décision du porteur du 28/11/2026),
 * sur l'arbre sémantique fusionné (celui que lisent TalkBack et les tests) de toutes les fenêtres affichées (écran,
 * dialogues, menus) :
 * - **libellé** : tout élément actionnable (appui, appui long, case, curseur…) et toute image porteuse de sens a un
 *   texte ou une description ;
 * - **cible ≥ 48 dp** : tout élément actionnable fait au moins 48 × 48 dp (gants, mouvement).
 *
 * Les éléments de taille nulle (pas encore placés) sont ignorés. Les contrastes sont vérifiés à part, par paires de
 * couleurs du thème (`ThemeContrastTest`).
 */
object AccessibilityAudit {
    const val MIN_TARGET_DP: Float = 48f

    data class Violation(val rule: String, val node: String) {
        override fun toString() = "$rule : $node"
    }

    fun violations(provider: SemanticsNodeInteractionsProvider, density: Density): List<Violation> =
        provider.onAllNodes(isRoot()).fetchSemanticsNodes().flatMap { root -> violations(root, density) }

    fun violations(root: SemanticsNode, density: Density): List<Violation> {
        val found = mutableListOf<Violation>()
        fun visit(node: SemanticsNode) {
            check(node, density, found)
            node.children.forEach(::visit)
        }
        visit(root)
        return found
    }

    private fun check(node: SemanticsNode, density: Density, found: MutableList<Violation>) {
        val config = node.config
        if (node.size.width == 0 || node.size.height == 0) return
        val actionable = ACTIONS.any { it in config }
        val image = config.getOrNull(SemanticsProperties.Role) == Role.Image
        if ((actionable || image) && !hasLabel(node)) found += Violation("sans libellé", describe(node, density))
        if (actionable) {
            val minPx = with(density) { MIN_TARGET_DP.dp.toPx() } - PIXEL_TOLERANCE
            val (width, height) = targetSize(node)
            if (width < minPx || height < minPx) {
                found += Violation("cible < 48 dp", describe(node, density))
            }
        }
    }

    /**
     * Cible (px) : taille de l'élément, ou de son nœud de mise en page s'il est plus grand. Material 3 entoure ses
     * petits composants (bouton icône de 40 dp, puces de 32 dp) d'une marge qui porte la mise en page à 48 dp
     * (`minimumInteractiveComponentSize`) : c'est cette taille qui compte. On n'utilise pas `touchBoundsInRoot`, que
     * Compose étend à 48 dp pour tout élément cliquable, même de 24 dp : l'audit ne trouverait plus rien.
     */
    private fun targetSize(node: SemanticsNode): Pair<Float, Float> {
        val layout = node.layoutInfo
        return maxOf(layout.width, node.size.width).toFloat() to maxOf(layout.height, node.size.height).toFloat()
    }

    private fun hasLabel(node: SemanticsNode): Boolean {
        val config = node.config
        val descriptions = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        val texts = config.getOrNull(SemanticsProperties.Text).orEmpty()
        val editable = config.getOrNull(SemanticsProperties.EditableText)
        return descriptions.any { it.isNotBlank() } || texts.any { it.isNotBlank() } || !editable.isNullOrBlank()
    }

    fun describe(node: SemanticsNode, density: Density): String {
        val config = node.config
        val label = (
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            ).joinToString(" | ").ifBlank { "(aucun texte)" }
        val role = config.getOrNull(SemanticsProperties.Role)?.toString() ?: "-"
        val tag = config.getOrNull(SemanticsProperties.TestTag)?.let { " tag=$it" }.orEmpty()
        val width = with(density) { node.size.width.toDp().value }
        val height = with(density) { node.size.height.toDp().value }
        val (touchW, touchH) = targetSize(node).let { (w, h) -> with(density) { w.toDp().value to h.toDp().value } }
        return "« $label » rôle=$role$tag taille=%.0fx%.0f dp cible=%.0fx%.0f dp".format(width, height, touchW, touchH)
    }

    private val ACTIONS = listOf(
        SemanticsActions.OnClick,
        SemanticsActions.OnLongClick,
        SemanticsActions.SetProgress
    )

    /** Arrondis de mise en page : 47,9 dp compte pour 48. */
    private const val PIXEL_TOLERANCE = 0.5f
}

/** Échoue avec la liste des écarts trouvés sur [screen] ([allowed] : exceptions justifiées, par libellé exact). */
fun SemanticsNodeInteractionsProvider.assertAccessible(
    screen: String,
    density: Density,
    allowed: (AccessibilityAudit.Violation) -> Boolean = { false }
) {
    val violations = AccessibilityAudit.violations(this, density).filterNot(allowed).distinct()
    if (violations.isNotEmpty()) {
        throw AssertionError(
            "Accessibilité « $screen » : ${violations.size} écart(s)\n" + violations.joinToString("\n")
        )
    }
}

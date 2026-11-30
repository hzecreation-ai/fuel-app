package app.fuel.feature.home

/**
 * Disposition des boutons « Ravito » / « Horaires » (ticket 047, BUG-076) : côte à côte avec l'icône devant le
 * libellé, puis côte à côte avec l'icône au-dessus, puis l'un sous l'autre en pleine largeur.
 */
internal enum class StepButtonsLayout { ROW, ROW_ICON_ABOVE, STACKED }

/**
 * Choix de la disposition des boutons d'une carte de séance prévue pour qu'aucun mot ne soit coupé (BUG-076, BUG-077),
 * même approche que `TileLayout` du ticket 034 : le mot le plus large des libellés, mesuré à la taille de police du
 * téléphone, doit tenir dans la largeur de texte utile d'un bouton. Pur, testé en JVM. Largeurs en dp.
 */
internal object CardButtonLayout {
    /** Écart entre deux boutons. */
    const val SPACING_DP: Float = 8f

    /** Marge intérieure horizontale d'un bouton « Ravito » / « Horaires », de chaque côté (24 dp chez Material). */
    const val STEP_PADDING_DP: Float = 12f

    /** Icône d'état et écart avec le libellé quand elle est devant. */
    const val ICON_DP: Float = 20f
    const val ICON_GAP_DP: Float = 8f

    /** Marge intérieure horizontale d'un `TextButton` (« Modifier la séance », « Supprimer »), de chaque côté. */
    const val ACTION_PADDING_DP: Float = 12f

    /** Marge de sécurité (arrondis de mesure). */
    private const val MARGIN_DP: Float = 1f

    /** Largeur d'un bouton quand deux boutons se partagent [availableDp]. */
    private fun half(availableDp: Float): Float = (availableDp - SPACING_DP) / 2

    private fun fits(textWidthDp: Float, widestWordDp: Float) = textWidthDp >= widestWordDp + MARGIN_DP

    /** Disposition des boutons « Ravito » / « Horaires » pour une largeur [availableDp]. */
    fun stepLayout(availableDp: Float, widestWordDp: Float): StepButtonsLayout {
        val inner = half(availableDp) - 2 * STEP_PADDING_DP
        return when {
            fits(inner - ICON_DP - ICON_GAP_DP, widestWordDp) -> StepButtonsLayout.ROW
            fits(inner, widestWordDp) -> StepButtonsLayout.ROW_ICON_ABOVE
            else -> StepButtonsLayout.STACKED
        }
    }

    /** « Modifier la séance » et « Supprimer » côte à côte si leur mot le plus large tient ; sinon l'un sous l'autre. */
    fun actionsSideBySide(availableDp: Float, widestWordDp: Float): Boolean =
        fits(half(availableDp) - 2 * ACTION_PADDING_DP, widestWordDp)

    /** Mots d'un ensemble de libellés (passage à la ligne permis seulement entre eux). */
    fun words(labels: List<String>): List<String> = labels.flatMap { it.split(' ', ' ') }.filter { it.isNotEmpty() }
}

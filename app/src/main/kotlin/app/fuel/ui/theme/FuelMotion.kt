package app.fuel.ui.theme

/**
 * Mouvement de la direction J, sobre (ticket 057, `docs/design/024-j-specs.md` §1.7) : trois durées, courbes standard
 * de Material 3, pas de rebond, aucune animation continue (ENF-8).
 */
object FuelMotion {
    /** Appui sur un bouton (coins intérieurs de 10 à 16 dp). */
    const val PRESS_MS: Int = 150

    /** Changement d'état. */
    const val STATE_CHANGE_MS: Int = 200

    /** Remplissage d'une jauge, changement de largeur. */
    const val FILL_MS: Int = 300

    /**
     * Durée effective selon l'échelle d'animation du système (`Settings.Global.ANIMATOR_DURATION_SCALE`) :
     * « Supprimer les animations » (échelle 0) donne 0 ms. Une échelle négative ou invalide compte comme 1.
     */
    fun duration(baseMs: Int, animatorScale: Float = 1f): Int {
        val scale = if (animatorScale.isNaN() || animatorScale < 0f) 1f else animatorScale
        return (baseMs * scale).toInt()
    }
}

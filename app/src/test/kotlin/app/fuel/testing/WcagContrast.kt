package app.fuel.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

/**
 * Rapport de contraste WCAG 2.x entre deux couleurs (ticket 020, ENF-10) : (L1 + 0,05) / (L2 + 0,05), L étant la
 * luminance relative sRGB (`Color.luminance`, formule WCAG). Une couleur semi-transparente est d'abord posée sur
 * [ground] (fond opaque sous les deux couleurs).
 */
object WcagContrast {
    /** Texte courant (AA). */
    const val TEXT_AA: Double = 4.5

    /** Pictogrammes, bordures utiles et grands textes (AA). */
    const val NON_TEXT_AA: Double = 3.0

    fun ratio(foreground: Color, background: Color, ground: Color = Color.Black): Double {
        val back = if (background.alpha < 1f) background.compositeOver(ground) else background
        val fore = if (foreground.alpha < 1f) foreground.compositeOver(back) else foreground
        val a = fore.luminance() + 0.05
        val b = back.luminance() + 0.05
        return maxOf(a, b) / minOf(a, b)
    }
}

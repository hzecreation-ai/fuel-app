package app.fuel.ui.components

import androidx.compose.ui.graphics.Color
import app.fuel.testing.WcagContrast
import app.fuel.testing.WcagContrast.NON_TEXT_AA
import app.fuel.testing.WcagContrast.TEXT_AA
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.LightPalette
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QA du ticket 060 (§52 de `docs/tests.md`) : contrastes AA des paires de couleurs **réellement employées** par le
 * kit de saisie (`ChoiceGroup`, `QuantityStepper`, `FuelTextField`, `WeekStrip`), en clair et en sombre. Texte
 * ≥ 4,5:1, pictogramme, point et contour utile ≥ 3:1. États désactivés exclus (WCAG 1.4.3).
 *
 * BUG-106 : le contour du jour choisi posé sur la pilule d'aujourd'hui prend `onPrimary` (paire ajoutée).
 */
class KitInputsContrastQaTest {
    private data class Check(val name: String, val fore: Color, val back: Color, val min: Double)

    private fun pairs(p: FuelPalette): List<Check> {
        val grounds = listOf("surface" to p.surfaceContainer, "background" to p.background)
        fun text(name: String, f: Color, b: Color) = Check(name, f, b, TEXT_AA)
        fun shape(name: String, f: Color, b: Color) = Check(name, f, b, NON_TEXT_AA)
        return listOf(
            // ChoiceGroup : option au repos (carte), choisie tonale (libellé + coche), choisie pleine (sport).
            text("choix repos onSurface / surface", p.onSurface, p.surfaceContainer),
            text("choix tonal onContainerAccent / primaryContainer", p.onContainerAccent, p.primaryContainer),
            text("choix plein onPrimary / primary", p.onPrimary, p.primary),
            // QuantityStepper : « − » sur la piste, « + » tonal ; compteur et erreur sur le fond.
            shape("« − » onSurface / surfaceContainerHighest", p.onSurface, p.surfaceContainerHighest),
            shape("« + » onContainerAccent / primaryContainer", p.onContainerAccent, p.primaryContainer),
            // FuelTextField : valeur, libellé, unité, texte indicatif ; contours actif et erreur.
            text("champ valeur onSurface / surfaceContainerHigh", p.onSurface, p.surfaceContainerHigh),
            text("champ libellé onSurfaceVariant / surfaceContainerHigh", p.onSurfaceVariant, p.surfaceContainerHigh),
            shape("champ contour actif primary / surfaceContainerHigh", p.primary, p.surfaceContainerHigh),
            shape("champ contour erreur error / surfaceContainerHigh", p.error, p.surfaceContainerHigh),
            // WeekStrip : aujourd'hui, jour avec séance, jour vide ; points ; contour du jour choisi.
            text("jour aujourd'hui onPrimary / primary", p.onPrimary, p.primary),
            text("jour séance lettre onContainerVariant / primaryContainer", p.onContainerVariant, p.primaryContainer),
            text("jour séance numéro onPrimaryContainer / primaryContainer", p.onPrimaryContainer, p.primaryContainer),
            text("jour vide lettre onSurfaceVariant / surface", p.onSurfaceVariant, p.surfaceContainer),
            text("jour vide numéro onSurface / surface", p.onSurface, p.surfaceContainer),
            shape("point séance onContainerAccent / primaryContainer", p.onContainerAccent, p.primaryContainer),
            shape("point aujourd'hui onPrimary / primary", p.onPrimary, p.primary),
            shape("contour choisi onSurface / primaryContainer", p.onSurface, p.primaryContainer),
            shape("contour choisi onSurface / surface", p.onSurface, p.surfaceContainer),
            shape("contour choisi aujourd'hui onPrimary / primary (BUG-106)", p.onPrimary, p.primary)
        ) + grounds.flatMap { (name, ground) ->
            listOf(
                text("compteur onSurface / $name", p.onSurface, ground),
                text("compteur en erreur error / $name", p.error, ground),
                text("aide onSurfaceVariant / $name", p.onSurfaceVariant, ground),
                text("phrase d'erreur error / $name", p.error, ground)
            )
        }
    }

    @Test
    fun `kit inputs colour pairs meet AA in light and dark`() {
        val failures = listOf("clair" to LightPalette, "sombre" to DarkPalette).flatMap { (theme, palette) ->
            pairs(palette).mapNotNull { c ->
                val ratio = WcagContrast.ratio(c.fore, c.back)
                if (ratio < c.min) "$theme ${c.name} : %.2f < %.1f".format(ratio, c.min) else null
            }
        }
        assertEquals("", failures.joinToString("\n"))
    }
}

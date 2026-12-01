package app.fuel.ui.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 057 (CA1 à CA3) : jetons de la direction J conformes à `docs/design/024-j-specs.md` §1.3 à §1.7. */
class ThemeJTokensTest {
    private val density = Density(1f)

    /** Taille, interligne, graisse et famille attendues d'un style. */
    private data class Spec(val size: Float, val lineHeight: Float, val weight: Int, val rounded: Boolean)

    private val typographySpec: Map<String, Pair<TextStyle, Spec>> = with(FuelTypography) {
        mapOf(
            "displaySmall" to (displaySmall to Spec(34f, 38f, 800, true)),
            "headlineSmall" to (headlineSmall to Spec(26f, 32f, 800, true)),
            "titleLarge" to (titleLarge to Spec(22f, 28f, 800, true)),
            "titleMedium" to (titleMedium to Spec(18f, 24f, 800, true)),
            "titleSmall" to (titleSmall to Spec(16f, 22f, 700, false)),
            "bodyLarge" to (bodyLarge to Spec(16f, 24f, 400, false)),
            "bodyMedium" to (bodyMedium to Spec(15f, 20f, 400, false)),
            "bodySmall" to (bodySmall to Spec(14f, 20f, 400, false)),
            "labelLarge" to (labelLarge to Spec(14f, 18f, 700, false)),
            "labelSmall" to (labelSmall to Spec(12f, 16f, 500, false))
        )
    }

    private val figureSpec: Map<String, Spec> = mapOf(
        "displayChrono" to Spec(78f, 80f, 800, true),
        "displayCountdown" to Spec(70f, 72f, 800, true),
        "figureHero" to Spec(64f, 64f, 800, true),
        "figureLarge" to Spec(42f, 44f, 800, true),
        "figureMedium" to Spec(36f, 38f, 800, true),
        "figureSmall" to Spec(30f, 32f, 800, true),
        "figureXSmall" to Spec(24f, 28f, 800, true),
        "figureDay" to Spec(20f, 22f, 800, true)
    )

    private fun assertStyle(name: String, style: TextStyle, spec: Spec) {
        assertEquals("$name : taille", spec.size, style.fontSize.value, 0f)
        assertEquals("$name : interligne", spec.lineHeight, style.lineHeight.value, 0f)
        assertEquals("$name : graisse", FontWeight(spec.weight), style.fontWeight)
        val family = if (spec.rounded) RoundedFontFamily else TextFontFamily
        assertSame("$name : famille", family, style.fontFamily)
    }

    /** Valeur de l'axe [tag] dans les réglages d'une police de la famille. */
    private fun axis(font: ResourceFont, tag: String): Float =
        font.variationSettings.settings.single { it.axisName == tag }.toVariationValue(density)

    private fun fonts(family: FontFamily): List<ResourceFont> =
        (family as FontListFontFamily).fonts.map { it as ResourceFont }

    @Test
    fun `typography matches the J table`() {
        typographySpec.forEach { (name, pair) -> assertStyle(name, pair.first, pair.second) }
    }

    @Test
    fun `unlisted material styles follow the closest listed style`() {
        with(FuelTypography) {
            assertEquals(displaySmall, displayLarge)
            assertEquals(displaySmall, displayMedium)
            assertEquals(headlineSmall, headlineLarge)
            assertEquals(headlineSmall, headlineMedium)
            assertEquals(labelLarge, labelMedium)
        }
    }

    @Test
    fun `app figure styles match the J table and use tabular figures`() {
        val styles = FuelTextStyles().all
        assertEquals(figureSpec.keys, styles.keys)
        styles.forEach { (name, style) ->
            assertStyle(name, style, figureSpec.getValue(name))
            assertTrue("$name : chiffres tabulaires", style.fontFeatureSettings!!.contains(TABULAR_FIGURES))
        }
    }

    @Test
    fun `text styles keep proportional figures`() {
        typographySpec.forEach { (name, pair) -> assertNull(name, pair.first.fontFeatureSettings) }
    }

    @Test
    fun `nothing under 14 sp except tab labels`() {
        val all = with(FuelTypography) {
            listOf(
                displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall, titleLarge,
                titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium
            )
        } + FuelTextStyles().all.values
        all.forEach { assertTrue("${it.fontSize}", it.fontSize.value >= 14f) }
        assertEquals(12f, FuelTypography.labelSmall.fontSize.value, 0f)
    }

    @Test
    fun `both families come from the bundled variable font with the right ROND axis`() {
        val text = fonts(TextFontFamily)
        val rounded = fonts(RoundedFontFamily)
        (text + rounded).forEach { font ->
            assertEquals(R.font.google_sans_flex, font.resId)
            // Graisse déclarée = graisse appliquée à l'axe wght du fichier variable.
            assertEquals(font.weight.weight.toFloat(), axis(font, "wght"), 0f)
        }
        text.forEach { assertEquals(0f, axis(it, "ROND"), 0f) }
        rounded.forEach { assertEquals(100f, axis(it, "ROND"), 0f) }
        // Chaque graisse utilisée par un style a son entrée dans sa famille (pas de graisse synthétique).
        typographySpec.values.map { it.first }.plus(FuelTextStyles().all.values).forEach { style ->
            val family = fonts(style.fontFamily!!)
            assertTrue("${style.fontWeight}", family.any { it.weight == style.fontWeight })
        }
    }

    private fun Dp.assertIs(expected: Int, name: String) = assertEquals(name, expected.dp, this)

    @Test
    fun `dimensions match the J table`() {
        with(FuelDimens) {
            gridUnit.assertIs(4, "grille")
            screenMargin.assertIs(16, "marge d'écran")
            blockPadding.assertIs(16, "marge d'un bloc")
            blockGap.assertIs(12, "écart entre blocs")
            sectionGap.assertIs(24, "écart avant une section")
            targetGap.assertIs(8, "écart entre cibles")
            connectedTargetGap.assertIs(4, "écart dans un groupe connecté")
            minTouchTarget.assertIs(48, "cible minimale")
            buttonMedium.assertIs(48, "bouton moyen")
            buttonLarge.assertIs(56, "bouton grand")
            buttonGiant.assertIs(68, "paire d'actions, bouton géant")
            intakeAction.assertIs(76, "Pris / Sauté")
            intakeActionMin.assertIs(72, "Pris / Sauté minimal")
            listItemMin.assertIs(56, "ligne de liste")
            fabWidth.assertIs(60, "bouton + (largeur)")
            fabHeight.assertIs(64, "bouton + (hauteur)")
            floatingBarHeight.assertIs(64, "barre flottante")
            floatingBarBottomOffset.assertIs(12, "barre flottante, distance au bas")
            listEndClearance.assertIs(96, "fin de liste")
            topBarHeight.assertIs(56, "barre du haut")
            backButton.assertIs(44, "bouton retour")
            icon.assertIs(24, "icône")
            iconInBadge.assertIs(20, "icône dans un badge")
            iconInPill.assertIs(16, "icône dans une pastille")
            iconStroke.assertIs(2, "trait d'icône")
            statusPillHeight.assertIs(28, "pastille d'état")
            assertEquals(
                listOf(36, 44, 56, 92, 116).map { it.dp },
                listOf(
                    nutrientBadgeXSmall,
                    nutrientBadgeSmall,
                    nutrientBadgeMedium,
                    nutrientBadgeLarge,
                    nutrientBadgeXLarge
                )
            )
            gauge.assertIs(100, "jauge")
            assertEquals(1.15f, GAUGE_RIM_RATIO, 0f)
            floatingElevation.assertIs(6, "élévation flottante")
            blockElevationLight.assertIs(1, "élévation d'un bloc en clair")
            floatingFade.assertIs(32, "dégradé sous un élément flottant")
            // Cibles tactiles ≥ 48 dp (accessibilité minimale).
            listOf(buttonMedium, buttonLarge, buttonGiant, intakeAction, intakeActionMin, listItemMin, fabWidth)
                .forEach { assertTrue("$it", it >= minTouchTarget) }
        }
    }

    private fun RoundedCornerShape.radius(): Float = topStart.toPx(Size(1000f, 1000f), density)

    private fun CornerSize.radius(): Float = toPx(Size(1000f, 1000f), density)

    @Test
    fun `shapes match the J table and material shapes are aligned`() {
        with(FuelShapes) {
            radiusInner.assertIs(8, "intérieur")
            radiusInnerLarge.assertIs(10, "intérieur large")
            radiusBadge.assertIs(16, "badge")
            radiusFab.assertIs(20, "bouton +")
            radiusOuter.assertIs(24, "extérieur")
            radiusHero.assertIs(36, "héros")
            gapConnected.assertIs(4, "groupe connecté")
            gapConnectedDays.assertIs(3, "entre les jours")
            assertEquals(
                listOf(8f, 10f, 16f, 20f, 24f, 36f),
                listOf(inner, innerLarge, badge, fab, outer, hero).map {
                    it.radius()
                }
            )
            // 50 % d'un carré de 1000 px : demi-cercle.
            assertEquals(500f, full.radius(), 0f)
        }
        with(FuelMaterialShapes) {
            assertEquals(
                listOf(8f, 10f, 16f, 24f, 36f),
                listOf(extraSmall, small, medium, large, extraLarge).map { (it as RoundedCornerShape).radius() }
            )
        }
    }

    @Test
    fun `motion durations and reduced motion`() {
        assertEquals(150, FuelMotion.PRESS_MS)
        assertEquals(200, FuelMotion.STATE_CHANGE_MS)
        assertEquals(300, FuelMotion.FILL_MS)
        assertEquals(300, FuelMotion.duration(FuelMotion.FILL_MS))
        assertEquals(0, FuelMotion.duration(FuelMotion.FILL_MS, animatorScale = 0f))
        assertEquals(150, FuelMotion.duration(FuelMotion.FILL_MS, animatorScale = 0.5f))
        assertEquals(200, FuelMotion.duration(FuelMotion.STATE_CHANGE_MS, animatorScale = -1f))
        assertEquals(200, FuelMotion.duration(FuelMotion.STATE_CHANGE_MS, animatorScale = Float.NaN))
    }
}

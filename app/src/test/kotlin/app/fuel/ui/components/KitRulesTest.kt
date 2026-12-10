package app.fuel.ui.components

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelMotion
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LightPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 058 : règles pures du kit J (formes, mouvement, mise en page de la paire et des lignes connectées, couleurs
 * par sens). JVM seule.
 */
class KitRulesTest {
    private val palettes = listOf("clair" to LightPalette, "sombre" to DarkPalette)

    // Boutons : formes et mouvement (§1.4, §1.7)

    @Test
    fun `outer corners are half the nominal height and inner corners go from 10 to 16 dp when pressed`() {
        assertEquals(24.dp, ButtonShapes.outerRadius(FuelButtonSize.Medium))
        assertEquals(28.dp, ButtonShapes.outerRadius(FuelButtonSize.Large))
        assertEquals(34.dp, ButtonShapes.outerRadius(FuelButtonSize.Giant))
        assertEquals(10.dp, ButtonShapes.innerRadius(pressed = false))
        assertEquals(16.dp, ButtonShapes.innerRadius(pressed = true))
        assertEquals(34.dp, ButtonShapes.radius(CornerRole.Outer, 34.dp, 10.dp))
        assertEquals(10.dp, ButtonShapes.radius(CornerRole.Inner, 34.dp, 10.dp))
    }

    @Test
    fun `button sizes follow the dimension tokens`() {
        assertEquals(FuelDimens.buttonMedium, FuelButtonSize.Medium.height)
        assertEquals(FuelDimens.buttonLarge, FuelButtonSize.Large.height)
        assertEquals(FuelDimens.buttonGiant, FuelButtonSize.Giant.height)
        FuelButtonSize.entries.forEach { assertTrue(it.height >= FuelDimens.minTouchTarget) }
    }

    @Test
    fun `press animation lasts 150 ms and is instant when animations are removed`() {
        val normal = ButtonShapes.pressSpec(1f)
        assertTrue(normal is TweenSpec)
        assertEquals(FuelMotion.PRESS_MS, (normal as TweenSpec).durationMillis)
        assertEquals(150, normal.durationMillis)
        assertTrue(ButtonShapes.pressSpec(0f) is SnapSpec)
        // Échelle invalide : comptée comme 1 (FuelMotion.duration).
        assertTrue(ButtonShapes.pressSpec(-1f) is TweenSpec)
        assertTrue(ButtonShapes.pressSpec(Float.NaN) is TweenSpec)
    }

    // Paire d'actions (§2, CA3)

    @Test
    fun `pair stacks when a label exceeds two lines or a word does not fit`() {
        val ok = LabelFit(lines = 2, longestWord = 80f, available = 100f)
        assertFalse(ActionPairLayout.shouldStack(listOf(ok, ok)))
        assertTrue(ActionPairLayout.shouldStack(listOf(ok, ok.copy(lines = 3))))
        assertTrue(ActionPairLayout.shouldStack(listOf(ok.copy(longestWord = 101f), ok)))
        assertFalse(ActionPairLayout.shouldStack(listOf(ok.copy(longestWord = 100f))))
        assertFalse(ActionPairLayout.shouldStack(emptyList()))
    }

    @Test
    fun `pair splits one third and two thirds`() {
        assertEquals(2f, ActionPairLayout.PRIMARY_WEIGHT / ActionPairLayout.SECONDARY_WEIGHT)
        assertEquals(listOf("Enregistrer", "la", "séance"), ActionPairLayout.words("  Enregistrer la séance "))
        // Une espace insécable ne se coupe pas : « 6 prises » se mesure d'un bloc.
        assertEquals(listOf("Voir", "6 prises"), ActionPairLayout.words("Voir 6 prises"))
    }

    @Test
    fun `pair corners are inner where the two halves meet`() {
        val o = CornerRole.Outer
        val i = CornerRole.Inner
        val (secondary, primary) = ActionPairLayout.rowCorners(true, ActionPairPlacement.Standalone)
        assertEquals(ButtonCorners(o, i, i, o), secondary)
        assertEquals(ButtonCorners(i, o, o, i), primary)
        // Sans secondaire : pilule entière.
        assertEquals(ButtonCorners.Pill, ActionPairLayout.rowCorners(false, ActionPairPlacement.Standalone).second)
        // Base d'un bloc héros : coins du haut intérieurs.
        val (heroSecondary, heroPrimary) = ActionPairLayout.rowCorners(true, ActionPairPlacement.HeroBase)
        assertEquals(ButtonCorners(i, i, i, o), heroSecondary)
        assertEquals(ButtonCorners(i, i, o, i), heroPrimary)
        // Empilée : secondaire en haut, principal en bas.
        val (stackSecondary, stackPrimary) = ActionPairLayout.stackCorners(ActionPairPlacement.Standalone)
        assertEquals(ButtonCorners(o, o, i, i), stackSecondary)
        assertEquals(ButtonCorners(i, i, o, o), stackPrimary)
    }

    @Test
    fun `pair main action can only be primary, ravito or danger`() {
        assertEquals(
            listOf(FuelButtonVariant.Primary, FuelButtonVariant.Ravito, FuelButtonVariant.Danger),
            ActionPairPrimary.entries.map { it.variant }
        )
        assertEquals(
            listOf(FuelButtonVariant.Tonal, FuelButtonVariant.Danger),
            ActionPairSecondary.entries.map { it.variant }
        )
    }

    // Groupes connectés (§1.4, §2)

    @Test
    fun `segment position depends on index and count`() {
        assertEquals(SegmentPosition.Single, SegmentPosition.of(0, 1))
        assertEquals(SegmentPosition.First, SegmentPosition.of(0, 3))
        assertEquals(SegmentPosition.Middle, SegmentPosition.of(1, 3))
        assertEquals(SegmentPosition.Last, SegmentPosition.of(2, 3))
        assertEquals(SegmentPosition.Last, SegmentPosition.of(1, 2))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `segment position rejects an index outside the group`() {
        SegmentPosition.of(3, 3)
    }

    @Test
    fun `segment corners are 24 outside and 8 inside, 36 and 10 for a hero`() {
        assertEquals(
            FuelShapes.radiusOuter to FuelShapes.radiusInner,
            SegmentLayout.radii(SegmentPosition.First, false)
        )
        assertEquals(
            FuelShapes.radiusInner to FuelShapes.radiusInner,
            SegmentLayout.radii(SegmentPosition.Middle, false)
        )
        assertEquals(FuelShapes.radiusInner to FuelShapes.radiusOuter, SegmentLayout.radii(SegmentPosition.Last, false))
        assertEquals(
            FuelShapes.radiusOuter to FuelShapes.radiusOuter,
            SegmentLayout.radii(SegmentPosition.Single, false)
        )
        assertEquals(36.dp to 10.dp, SegmentLayout.radii(SegmentPosition.First, true))
        assertEquals(24.dp to 8.dp, SegmentLayout.radii(SegmentPosition.First, false))
    }

    @Test
    fun `trailing element goes under the title when less than 96 dp would remain for the text`() {
        // Largeur 300, début 40 + écart 12, fin 100 + écart 12 : reste 136 ≥ 96.
        assertFalse(SegmentLayout.trailingBelow(300, 40, 100, 12, 96))
        // Fin de 150 : reste 86 < 96.
        assertTrue(SegmentLayout.trailingBelow(300, 40, 150, 12, 96))
        // Sans élément de fin : jamais.
        assertFalse(SegmentLayout.trailingBelow(100, 40, 0, 12, 96))
        // Sans début : pas d'écart de début.
        assertFalse(SegmentLayout.trailingBelow(300, 0, 192, 12, 96))
        assertTrue(SegmentLayout.trailingBelow(300, 0, 193, 12, 96))
        assertEquals(96.dp, SegmentLayout.MinTextWidth)
    }

    // Couleurs par sens : contrastes AA (§1.1, §1.2)

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return maxOf(la, lb) / minOf(la, lb)
    }

    @Test
    fun `every button variant meets AA for its label and second line`() {
        palettes.forEach { (mode, palette) ->
            FuelButtonVariant.entries.forEach { variant ->
                val style = buttonStyle(variant, palette, loading = false)
                val container = style.colors.containerColor.compositeOver(palette.background)
                val label = ratio(style.colors.contentColor, container)
                assertTrue("$mode $variant libellé $label", label >= AA_TEXT)
                val second = ratio(style.secondLine, container)
                assertTrue("$mode $variant 2e ligne $second", second >= AA_TEXT)
                style.borderColor?.let {
                    val border = ratio(it, palette.background)
                    assertTrue("$mode $variant contour $border", border >= AA_GRAPHIC)
                }
            }
        }
    }

    @Test
    fun `no lemon on a disabled button and loading keeps the colors`() {
        palettes.forEach { (_, palette) ->
            FuelButtonVariant.entries.forEach { variant ->
                val style = buttonStyle(variant, palette, loading = false)
                assertTrue(style.colors.disabledContainerColor != palette.primary)
                assertTrue(style.colors.disabledContentColor != palette.primary)
                val loading = buttonStyle(variant, palette, loading = true)
                assertEquals(loading.colors.containerColor, loading.colors.disabledContainerColor)
                assertEquals(loading.colors.contentColor, loading.colors.disabledContentColor)
            }
        }
    }

    @Test
    fun `danger is never lemon and only ravito uses amber`() {
        palettes.forEach { (_, palette) ->
            val danger = buttonStyle(FuelButtonVariant.Danger, palette, loading = false)
            assertEquals(palette.error, danger.colors.contentColor)
            assertEquals(palette.error, danger.borderColor)
            FuelButtonVariant.entries.filter { it != FuelButtonVariant.Ravito }.forEach {
                assertTrue(buttonStyle(it, palette, false).colors.containerColor != palette.tertiary)
            }
            assertEquals(palette.tertiary, buttonStyle(FuelButtonVariant.Ravito, palette, false).colors.containerColor)
        }
    }

    @Test
    fun `every status pill meets AA and each state has its own icon or color`() {
        palettes.forEach { (mode, palette) ->
            StatusPillState.entries.forEach { state ->
                val (container, content) = state.colors(palette)
                val r = ratio(content, container)
                assertTrue("$mode $state $r", r >= AA_TEXT)
            }
        }
        // Prêt et Dans la cible partagent le sens (vert, coche) ; les autres états se distinguent par l'icône.
        assertEquals(StatusPillState.Ready.icon, StatusPillState.InTarget.icon)
        val icons = StatusPillState.entries.filter { it != StatusPillState.InTarget }.map { it.icon }
        assertEquals(icons.size, icons.toSet().size)
    }

    @Test
    fun `info blocks meet AA for text and 3 to 1 for the icon`() {
        palettes.forEach { (mode, palette) ->
            InfoBlockVariant.entries.forEach { variant ->
                val (container, icon) = variant.colors(palette)
                val background = container ?: palette.surfaceContainer
                assertTrue("$mode $variant texte", ratio(palette.onSurface, background) >= AA_TEXT)
                assertTrue("$mode $variant icône", ratio(icon, background) >= AA_GRAPHIC)
            }
        }
    }

    @Test
    fun `dark detection follows the background`() {
        assertTrue(DarkPalette.isDark())
        assertFalse(LightPalette.isDark())
        assertNull(InfoBlockVariant.Info.colors(LightPalette).first)
    }

    @Test
    fun `error banner and skeletons stay visible on the background`() {
        palettes.forEach { (mode, palette: FuelPalette) ->
            assertTrue("$mode erreur", ratio(palette.onSurface, palette.errorContainer) >= AA_TEXT)
            assertTrue("$mode icône d'erreur", ratio(palette.onErrorContainer, palette.errorContainer) >= AA_GRAPHIC)
            assertTrue("$mode fantôme", palette.surfaceContainerHighest != palette.background)
        }
    }

    private companion object {
        const val AA_TEXT = 4.5
        const val AA_GRAPHIC = 3.0
    }
}

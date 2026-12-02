package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.testing.TimelineFixtures
import app.fuel.ui.components.ShownNutrient
import app.fuel.ui.components.mainNutrient
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 070 (docs/tests.md §64) : frise entière de 100 à 130 % sur 360 dp (rien de rogné, heures sans
 * chevauchement, rangée Frise / Liste / Ajouter dans l'écran), liste à 200 %, « Ajouter » dans les deux vues et
 * absent en lecture seule, confirmation de suppression depuis la carte, formes des pastilles en liste, contrastes
 * des badges ambre (clair et sombre).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp")
class ScheduleTimelineJQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val start = TimelineFixtures.START_AT_MS

    private val timelinePoints = SemanticsMatcher("point de la frise") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
            it.startsWith("Prise à ") || it.startsWith("Prises regroupées")
        }
    }

    private var scale by mutableFloatStateOf(1f)

    private fun show(state: ScheduleUiState, actions: ScheduleActions = ScheduleActions(), fontScale: Float = 1f) {
        scale = fontScale
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                FuelTheme { ScheduleContent(state, actions) }
            }
        }
    }

    private fun pointDescription(intake: ScheduledIntake) = text(
        R.string.timeline_point,
        ScheduleFormat.relative(intake.atMinutes),
        ScheduleFormat.clock(start, intake.atMinutes),
        intake.label + " " + text(R.string.timeline_detail_drink)
    )

    private fun textNodes(): List<SemanticsNode> = composeRule.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
        useUnmergedTree = true
    ).fetchSemanticsNodes()

    /** Aucune ellipse, aucun texte plus large ou plus haut que son nœud, aucun mot coupé (rendu natif). */
    private fun assertNoCutText(label: String) {
        val nodes = textNodes()
        assertTrue(nodes.size > 20)
        nodes.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.forEach { layout ->
                val content = layout.layoutInput.text.text
                val ellipsized = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
                assertFalse("$label, ellipse : $content", ellipsized)
                assertFalse(
                    "$label, texte rogné : $content (${node.size}, ${layout.size})",
                    (0 until layout.lineCount).any {
                        layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 1
                    } || layout.multiParagraph.height > node.size.height + 1
                )
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    val cut = end in 1 until content.length &&
                        content[end - 1].isLetterOrDigit() && content[end].isLetterOrDigit()
                    assertFalse("$label, mot coupé : $content", cut)
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `from 100 to 130 percent on 360 dp the timeline, its hours and the view row cut nothing`() {
        val state = TimelineFixtures.state()
        val intake = state.schedule!!.intakes.first { it.atMinutes >= 60.0 }
        show(state)
        composeRule.onNodeWithContentDescription(pointDescription(intake)).performScrollTo().performClick()
        listOf(1f, 1.15f, 1.3f).forEach { scale ->
            this.scale = scale
            composeRule.waitForIdle()
            composeRule.onAllNodes(timelinePoints).assertCountEquals(state.schedule!!.intakes.size)
            composeRule.onNodeWithText(text(R.string.schedule_remove)).assertIsDisplayed()
            assertNoCutText("$scale")

            // Rangée Frise / Liste / Ajouter : dans la largeur de l'écran.
            val width = with(composeRule.density) { 360.dp.toPx() }
            listOf(R.string.timeline_view_timeline, R.string.timeline_view_list, R.string.timeline_add).forEach {
                val bounds = composeRule.onNodeWithText(text(it)).fetchSemanticsNode().boundsInRoot
                assertTrue("$scale, ${text(it)} : $bounds", bounds.left >= 0f && bounds.right <= width + 1)
            }

            // Heures sous les graduations (« 1:00 », « 10:30 ») : aucune ne chevauche sa voisine.
            val hours = Regex("^\\d{1,2}:\\d{2}$")
            val rows = textNodes()
                .filter { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { hours.matches(it.text) }
                }
                .map { it.boundsInRoot }
                .groupBy { it.top.toInt() }
                .filterValues { it.size > 2 }
            assertTrue("$scale : heures introuvables", rows.isNotEmpty())
            rows.values.forEach { row ->
                row.sortedBy { it.left }.zipWithNext().forEach { (a, b) ->
                    assertTrue("$scale, heures superposées : $a / $b", a.right <= b.left + 1)
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `at 200 percent on 360 dp the list replaces the timeline and cuts nothing`() {
        show(TimelineFixtures.state(), fontScale = 2f)
        composeRule.onAllNodes(timelinePoints).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.timeline_list_only)).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.schedule_add)).assertHeightIsAtLeast(48.dp)
        assertNoCutText("200 %")
    }

    @Test
    fun `add stays on the row in the list view, and is absent when read only`() {
        show(TimelineFixtures.state())
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performClick()
        composeRule.onAllNodes(timelinePoints).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(text(R.string.schedule_add)).assertExists()
            .assertHeightIsAtLeast(48.dp)
        // L'ancien bouton pleine largeur sous la liste n'existe plus : un seul « Ajouter une prise ».
        composeRule.onAllNodes(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf(text(R.string.schedule_add))
            )
        ).assertCountEquals(1)
    }

    @Test
    fun `read only schedules offer neither add nor move nor remove on the chosen intake`() {
        val state = TimelineFixtures.state(editable = false)
        show(state)
        val add = text(R.string.schedule_add)
        val addButtons = SemanticsMatcher("ajouter") {
            add in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        composeRule.onAllNodes(addButtons).assertCountEquals(0)
        val intake = state.schedule!!.intakes.first()
        composeRule.onNodeWithContentDescription(pointDescription(intake)).performScrollTo().performClick()
        val remove = text(R.string.schedule_remove)
        val removeButtons = SemanticsMatcher("supprimer") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == remove }
        }
        composeRule.onAllNodes(removeButtons).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.timeline_detail_close)).assertExists()
    }

    @Test
    fun `remove from the chosen intake card still asks for confirmation`() {
        val state = TimelineFixtures.state()
        val intake = state.schedule!!.intakes[1]
        val removed = mutableListOf<Int>()
        show(state, ScheduleActions(onRemove = { removed += it }))
        composeRule.onNodeWithContentDescription(pointDescription(intake)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_remove)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_remove_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_cancel)).performClick()
        assertEquals(emptyList<Int>(), removed)

        composeRule.onNodeWithText(text(R.string.schedule_remove)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_remove_confirm)).performClick()
        assertEquals(listOf(intake.index), removed)
    }

    @Test
    fun `the list view badges take the shape of the main nutrient too`() {
        val state = TimelineFixtures.state()
        show(state)
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performClick()
        val products = state.lines.associate { it.key to it.snapshot }
        val expected = state.schedule!!.intakes.flatMap { intake ->
            intakeProducts(intake, emptyMap()).mapNotNull { products[it.key]?.mainNutrient }
        }
        val shown = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(ShownNutrient), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.config[ShownNutrient] }
        Nutrient.entries.filter { it != Nutrient.WATER }.forEach { nutrient ->
            assertTrue(
                "$nutrient : attendu ${expected.count { it == nutrient }}, affiché $shown",
                shown.count { it == nutrient } >= expected.count { it == nutrient }
            )
        }
        assertTrue(expected.isNotEmpty())
    }

    @Test
    fun `amber badges, their chip and the drink sentence reach AA in light and dark`() {
        listOf("clair" to LightPalette, "sombre" to DarkPalette).forEach { (mode, p) ->
            // Badge non choisi : conteneur ambre + voile de l'icône à 14 %.
            // Pictogrammes : 3:1 (mesuré 4,19 en clair).
            val idle = p.onTertiaryContainer.copy(alpha = 0.14f).compositeOver(p.tertiaryContainer)
            val chosen = p.onTertiary.copy(alpha = 0.14f).compositeOver(p.tertiary)
            mapOf(
                "pastille +N" to contrast(p.inverseOnSurface, p.inverseSurface),
                "phrase Eau" to contrast(p.onSurfaceVariant, p.surfaceContainer)
            ).forEach { (what, ratio) -> assertTrue("$mode, $what : $ratio", ratio >= AA_TEXT) }
            // Éléments graphiques (3:1) : icônes des badges, badge choisi repérable sur la surface du bloc.
            mapOf(
                "icône badge" to contrast(p.onTertiaryContainer, idle),
                "icône badge choisi" to contrast(p.onTertiary, chosen),
                "badge choisi / bloc" to contrast(chosen, p.surfaceContainer)
            ).forEach { (what, ratio) -> assertTrue("$mode, $what : $ratio", ratio >= AA_GRAPHIC) }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private companion object {
        const val AA_TEXT = 4.5
        const val AA_GRAPHIC = 3.0
    }
}

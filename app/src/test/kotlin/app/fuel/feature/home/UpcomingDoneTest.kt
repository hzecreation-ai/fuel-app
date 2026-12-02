package app.fuel.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 045 : statut « Terminée » des vignettes Intervals.icu (libellés, couleur propre, contrastes AA, destination de
 * l'appui) et pastille « Enregistrée » (ex-« Déjà enregistrée »).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpcomingDoneTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.parse("2026-11-28")

    private fun text(id: Int, vararg args: Any) = composeRule.activity.getString(id, *args)

    private fun workout(id: String, name: String, category: String = "WORKOUT") = PlannedWorkout(
        id = id, name = name, category = category, typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.parse("2026-11-28T09:30:00"), durationMinutes = 90, intensityFactor = 0.72,
        level = null, ftpWatts = 250, plannedWorkJoules = null, distanceKm = null, trainingLoad = null,
        carbsPerHour = null, missing = emptySet()
    )

    private val toCalculate = UpcomingItem(workout("1", "Footing"), savedSessionId = null, needsInput = false)
    private val saved = UpcomingItem(workout("2", "Seuil"), savedSessionId = 7L, needsInput = false)
    private val finished =
        UpcomingItem(workout("3", "Sortie longue"), savedSessionId = 9L, needsInput = true, done = true)
    private val finishedRace =
        UpcomingItem(workout("4", "Trail", category = "RACE_B"), savedSessionId = 11L, needsInput = false, done = true)

    @Test
    fun `labels are Enregistree and Terminee, spoken text included`() {
        assertEquals("Enregistrée", text(R.string.upcoming_badge_saved))
        assertEquals("Terminée", text(R.string.upcoming_badge_done))
        assertEquals("Enregistrée. Appuie pour ouvrir la séance.", text(R.string.upcoming_card_saved))
        assertEquals("Terminée. Appuie pour ouvrir la fiche de la séance.", text(R.string.upcoming_card_done))
    }

    @Test
    fun `a finished session shows Terminee instead of Enregistree, race badge kept first`() {
        assertEquals(listOf(TileBadge.Saved), saved.badges())
        // Terminée remplace Enregistrée et prime sur « À compléter ».
        assertEquals(listOf(TileBadge.Done), finished.badges())
        assertEquals(listOf(TileBadge.Race("B"), TileBadge.Done), finishedRace.badges())
        // Sans séance liée, le drapeau seul ne suffit pas (cas impossible) : « Pas encore planifiée » (retour du porteur, 064).
        assertEquals(listOf(TileBadge.NotPlanned), toCalculate.copy(done = true).badges())
    }

    @Test
    fun `tapping a tile opens the record when finished, the session when saved, else calculates`() {
        assertEquals(UpcomingTarget.Record(9L), finished.target())
        assertEquals(UpcomingTarget.Saved(7L), saved.target())
        assertEquals(UpcomingTarget.Calculate("1"), toCalculate.target())
    }

    @Test
    fun `finished tile tells Terminee and opens it, in the strip and in the week`() {
        val ui = UpcomingUi(available = true, connected = true, loaded = true, items = listOf(saved, finished))
        val opened = mutableListOf<UpcomingItem>()
        composeRule.setContent {
            FuelTheme { UpcomingDaysHost(ui, today, onOpen = { opened += it }) }
        }

        val tile = composeRule.onNodeWithContentDescription("Sortie longue", substring = true)
        val description = tile.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            .orEmpty().joinToString()
        assertTrue(description, description.endsWith(text(R.string.upcoming_card_done)))
        assertTrue(description, !description.contains(text(R.string.upcoming_badge_saved)))
        val other = composeRule.onNodeWithContentDescription("Seuil", substring = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        assertTrue(other, other.endsWith(text(R.string.upcoming_card_saved)))

        tile.performClick()
        assertEquals(listOf("3"), opened.map { it.workout.id })
    }

    @Test
    fun `visible badges read Enregistree and Terminee`() {
        composeRule.setContent { FuelTheme { TileBadges(listOf(TileBadge.Saved, TileBadge.Done)) } }
        composeRule.onNodeWithText("Enregistrée").assertIsDisplayed()
        composeRule.onNodeWithText("Terminée").assertIsDisplayed()
    }

    @Test
    fun `done color keeps AA contrast and stays distinct from the other states, light and dark`() {
        lateinit var light: FuelPalette
        lateinit var dark: FuelPalette
        composeRule.setContent {
            FuelTheme(darkTheme = false) { light = LocalFuelPalette.current }
            FuelTheme(darkTheme = true) { dark = LocalFuelPalette.current }
        }
        composeRule.waitForIdle()
        for ((mode, p) in listOf("clair" to light, "sombre" to dark)) {
            // Texte de la pastille sur sa pastille, et la teinte seule sur la carte et le fond.
            listOf(
                "pastille" to p.doneContainer,
                "carte" to p.surfaceContainer,
                "fond" to p.background
            ).forEach { (on, bg) ->
                val ratio = contrast(p.done, bg)
                assertTrue("$mode, Terminée / $on : $ratio < 4,5", ratio >= AA_TEXT)
            }
            // Couleur propre : ni la pastille « Enregistrée », ni « À compléter », ni l'ambre, ni l'erreur.
            val others = mapOf(
                "Enregistrée" to p.onPrimaryContainer,
                "action (citron ou charbon)" to p.primary,
                "dans la cible" to p.inTarget,
                "À compléter" to p.below,
                "ambre ravito" to p.tertiary,
                "erreur" to p.error,
                "bleu canard" to p.iconTeal,
                "prune" to p.iconPlum
            )
            others.forEach { (what, color) ->
                assertNotEquals("$mode : Terminée = $what", color, p.done)
                // Ticket 056 : une couleur presque neutre (texte charbon, bouton charbon en clair) n'a pas de teinte
                // comparable ; elle se distingue de l'indigo par sa clarté (écart de teinte vérifié seulement pour les couleurs franches).
                if (chroma(color) < NEUTRAL_CHROMA) return@forEach
                val distance = hueDistance(p.done, color)
                assertTrue("$mode, Terminée trop proche de $what : $distance°", distance >= MIN_HUE_DISTANCE)
            }
            assertNotEquals(p.primaryContainer, p.doneContainer)
            assertNotEquals(p.belowContainer, p.doneContainer)
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private fun chroma(c: Color): Float = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)

    private fun hueDistance(a: Color, b: Color): Float {
        val d = abs(hue(a) - hue(b))
        return minOf(d, 360f - d)
    }

    private fun hue(c: Color): Float {
        val max = maxOf(c.red, c.green, c.blue)
        val delta = max - minOf(c.red, c.green, c.blue)
        if (delta == 0f) return 0f
        val h = when (max) {
            c.red -> ((c.green - c.blue) / delta).mod(6f)
            c.green -> (c.blue - c.red) / delta + 2f
            else -> (c.red - c.green) / delta + 4f
        }
        return h * 60f
    }

    private companion object {
        const val AA_TEXT = 4.5
        const val MIN_HUE_DISTANCE = 30f
        const val NEUTRAL_CHROMA = 0.1f
    }
}

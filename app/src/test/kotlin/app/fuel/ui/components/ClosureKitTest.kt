package app.fuel.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.feature.home.UpcomingError
import app.fuel.feature.home.actionIcon
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 080 : paire de boutons de dialogue (BUG-152) et pictogramme du bandeau d'erreur (BUG-146).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class ClosureKitTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // --- BUG-152 : règle pure ---

    @Test
    fun `dialog buttons stay side by side while both fit and stack otherwise`() {
        assertFalse(DialogButtonsLayout.shouldStack(listOf(100, 120), gap = 8, available = 228))
        assertTrue(DialogButtonsLayout.shouldStack(listOf(100, 121), gap = 8, available = 228))
        assertFalse(DialogButtonsLayout.shouldStack(listOf(300), gap = 8, available = 300))
        assertTrue(DialogButtonsLayout.shouldStack(listOf(301), gap = 8, available = 300))
        assertFalse(DialogButtonsLayout.shouldStack(emptyList(), gap = 8, available = 0))
    }

    // --- BUG-152 : rendu ---

    private fun show(fontScale: Float, width: Int, confirm: String, onConfirm: () -> Unit = {}) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme {
                    DialogButtons(
                        confirmText = confirm,
                        onConfirm = onConfirm,
                        dismissText = "Annuler",
                        onDismiss = {},
                        modifier = Modifier.width(width.dp),
                        destructive = true
                    )
                }
            }
        }
    }

    private fun bounds(label: String): Rect =
        composeRule.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode().boundsInRoot

    @Test
    fun `short labels sit side by side, cancel on the left of the action`() {
        show(fontScale = 1f, width = 280, confirm = "Supprimer")
        val action = bounds("Supprimer")
        val cancel = bounds("Annuler")
        assertEquals(action.top, cancel.top, 1f)
        assertTrue("« Annuler » à gauche de l'action", cancel.right <= action.left)
        composeRule.onNode(hasText("Supprimer") and hasClickAction()).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `a long label at 200 percent stacks the buttons, action on top, never overlapping`() {
        var confirmed = 0
        show(fontScale = 2f, width = 280, confirm = "Remplacer mes données") { confirmed++ }
        val action = bounds("Remplacer mes données")
        val cancel = bounds("Annuler")
        assertTrue("action au-dessus : $action / $cancel", action.bottom <= cancel.top)
        assertTrue("pleine largeur", action.width >= cancel.width - 1f && cancel.width > 200f)
        val overlap = action.intersect(cancel)
        assertTrue("chevauchement $overlap", overlap.width <= 0f || overlap.height <= 0f)
        composeRule.onNode(hasText("Annuler") and hasClickAction()).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Remplacer mes données").performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun `without a confirm label only the dismiss button is shown`() {
        var dismissed = 0
        composeRule.setContent {
            FuelTheme {
                DialogButtons(confirmText = null, onConfirm = {}, dismissText = "Annuler", onDismiss = { dismissed++ })
            }
        }
        composeRule.onNodeWithText("Annuler").performClick()
        assertEquals(1, dismissed)
    }

    // --- BUG-146 ---

    @Test
    fun `check the key opens the settings with a gear, not the retry arrow`() {
        assertEquals(R.drawable.ic_tab_settings, UpcomingError.UNAUTHORIZED.actionIcon())
        assertEquals(R.drawable.ic_kit_retry, UpcomingError.OFFLINE.actionIcon())
        assertEquals(R.drawable.ic_kit_retry, UpcomingError.OTHER.actionIcon())
    }

    private var bannerIcon by mutableStateOf<Int?>(R.drawable.ic_kit_retry)

    private fun buttonPixels(icon: Int?): IntArray {
        bannerIcon = icon
        composeRule.waitForIdle()
        // `captureToImage` n'aboutit pas sous Robolectric ici : on dessine la fenêtre puis on découpe le bouton.
        val b = composeRule.onNode(hasText("Vérifier la clé") and hasClickAction()).fetchSemanticsNode().boundsInWindow
        val view = composeRule.activity.window.decorView
        val window = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(window))
        val bitmap = Bitmap.createBitmap(
            window,
            b.left.toInt(),
            b.top.toInt(),
            b.width.toInt().coerceAtLeast(1),
            b.height.toInt().coerceAtLeast(1)
        )
        return IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        }
    }

    @Test
    fun `the banner button draws the icon it is given`() {
        composeRule.setContent {
            FuelTheme {
                ErrorBanner("Clé refusée", onRetry = {}, retryLabel = "Vérifier la clé", actionIcon = bannerIcon)
            }
        }
        val retry = buttonPixels(R.drawable.ic_kit_retry)
        val gear = buttonPixels(R.drawable.ic_tab_settings)
        assertFalse("engrenage et flèche dessinés pareil", retry.contentEquals(gear))
        val none = buttonPixels(null)
        assertFalse("sans icône, le bouton change", retry.contentEquals(none))
    }
}

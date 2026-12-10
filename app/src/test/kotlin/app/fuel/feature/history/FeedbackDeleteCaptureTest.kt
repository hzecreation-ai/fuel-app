package app.fuel.feature.history

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * Captures du ticket 106 (`docs/captures/106-*.png`) : modification d'un ressenti enregistré, bouton « Supprimer le
 * ressenti » en bas du formulaire, puis boîte de confirmation ; en clair et en sombre, police à 100 % et 200 %, 360 dp
 * de large. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class FeedbackDeleteCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val dark = mutableStateOf(false)
    private val fontScale = mutableFloatStateOf(1f)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        // La boîte est dans sa propre fenêtre : dessinée par-dessus, au centre, sur un voile (comme LiveSessionCancel).
        val dialog: Dialog? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        dialog?.window?.decorView?.let { dialogView ->
            canvas.drawARGB(SCRIM_ALPHA, 0, 0, 0)
            canvas.save()
            canvas.translate(
                ((view.width - dialogView.width) / 2).toFloat(),
                ((view.height - dialogView.height) / 2).toFloat()
            )
            dialogView.draw(canvas)
            canvas.restore()
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) { Surface { content() } }
            }
        }
    }

    private val feedback = FeedbackEntity(1, 2, 3, 1, null, setOf(Symptom.CRAMPS), "Chaud en fin de sortie", 0)

    private val record: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            LiveFixtures.session(id = 1, status = SessionStatus.DONE, startedAt = 0, durationMin = 90)
                .copy(endedAt = 90 * 60_000L),
            emptyList(),
            emptyList(),
            feedback
        ),
        null
    )

    private fun deleteButton() = composeRule.onNode(
        hasText(composeRule.activity.getString(R.string.feedback_delete)) and hasClickAction()
    )

    @Test
    fun `editing a saved feedback, delete button then confirmation`() {
        show {
            FeedbackContent(
                FeedbackUi(loading = false, record = record, form = FeedbackForm.of(feedback)),
                afterSession = false
            )
        }
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            composeRule.waitForIdle()
            deleteButton().performScrollTo()
            // Jusqu'en bas : le bouton sort de dessous l'action flottante (marge de fin du contenu).
            repeat(3) { composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() } }
            dark.value = false
            save("106-bouton-$label-clair.png")
            dark.value = true
            save("106-bouton-$label-sombre.png")
            deleteButton().performClick()
            dark.value = false
            save("106-boite-$label-clair.png")
            dark.value = true
            save("106-boite-$label-sombre.png")
            composeRule.onNode(
                hasText(composeRule.activity.getString(R.string.feedback_delete_cancel)) and hasClickAction()
            ).performClick()
        }
    }

    /** CA8 : fiche de la séance, « Supprimer le ressenti » à gauche de « Modifier », puis la même boîte. */
    @Test
    fun `record of the session, delete link then confirmation`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = record)) }
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            composeRule.waitForIdle()
            deleteButton().performScrollTo()
            dark.value = false
            save("106-fiche-lien-$label-clair.png")
            dark.value = true
            save("106-fiche-lien-$label-sombre.png")
            deleteButton().performClick()
            dark.value = false
            save("106-fiche-boite-$label-clair.png")
            dark.value = true
            save("106-fiche-boite-$label-sombre.png")
            composeRule.onNode(
                hasText(composeRule.activity.getString(R.string.feedback_delete_cancel)) and hasClickAction()
            ).performClick()
        }
    }

    private companion object {
        const val SCRIM_ALPHA = 0x99
    }
}

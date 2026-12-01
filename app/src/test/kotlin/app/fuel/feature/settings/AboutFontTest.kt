package app.fuel.feature.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 057 (CA4) : licence de Google Sans Flex livrée avec l'appli et citée dans « À propos ». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class AboutFontTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resources get() = RuntimeEnvironment.getApplication().resources
    private fun text(id: Int, vararg args: Any) = resources.getString(id, *args)

    private val licenseText: String
        get() = resources.openRawResource(R.raw.ofl_google_sans_flex).bufferedReader().use { it.readText() }

    @Test
    fun `font licence file is bundled and is the OFL 1_1 of Google Sans Flex`() {
        val license = licenseText
        assertTrue(license.startsWith("Copyright 2015 The Google Sans Flex Authors"))
        assertTrue(license.contains("SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007"))
        assertEquals("SIL Open Font License 1.1", Attributions.FONT_LICENSE.label)
    }

    @Test
    fun `about cites the font, its licence text and 48 dp links`() {
        val opened = mutableListOf<String>()
        composeRule.setContent { FuelTheme { AboutScreen(onBack = {}, onOpenUrl = { opened += it }) } }

        composeRule.onNodeWithText(text(R.string.about_font_title)).performScrollTo()
        composeRule.onNodeWithText("Google Sans Flex — SIL Open Font License 1.1").performScrollTo()
        composeRule.onNodeWithText(text(R.string.about_font)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.about_font_notice_intro)).performScrollTo()
        composeRule.onNodeWithText(licenseText.trim()).performScrollTo()

        listOf(
            R.string.about_font_link to "https://github.com/google/fonts/tree/main/ofl/googlesansflex",
            R.string.about_ofl_link to "https://openfontlicense.org"
        ).forEach { (label, url) ->
            composeRule.onNodeWithText(text(label))
                .performScrollTo()
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            assertEquals(url, opened.last())
        }
    }
}

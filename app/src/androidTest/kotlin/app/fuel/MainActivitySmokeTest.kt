package app.fuel

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.fuel.data.model.Sport
import app.fuel.feature.onboarding.HealthDisclaimer
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

// Test instrumenté (émulateur) : l'appli démarre et l'onglet Réglages s'ouvre. Libellés lus depuis R.string.
@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {
    /** Profil complet avant le lancement de l'activité : l'accueil (ticket 009) est déjà fait. */
    @get:Rule(order = 0)
    val completedOnboarding = object : ExternalResource() {
        override fun before() = runBlocking {
            val app = ApplicationProvider.getApplicationContext<FuelApplication>()
            app.container.data.profileRepository.update {
                it.copy(mainSport = Sport.CYCLING, disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION)
            }
            Unit
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appStartsAndSettingsTabOpens() {
        val activity = composeRule.activity
        composeRule.onNodeWithText(activity.getString(R.string.tab_home)).assertIsDisplayed()
        composeRule.onNodeWithText(activity.getString(R.string.tab_settings)).performClick()
        composeRule.onNodeWithText(activity.getString(R.string.settings_title)).assertIsDisplayed()
    }
}

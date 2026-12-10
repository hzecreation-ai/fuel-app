package app.fuel.feature.home

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import app.fuel.testing.WAIT_TIMEOUT_MS

/**
 * Attend que l'accueil soit affiché ([present]) ou quitté, repéré par l'étiquette de son titre en phrase (ticket 063 :
 * remplace la recherche du texte « Bienvenue ! », qui dépend désormais des séances).
 */
internal fun ComposeTestRule.waitForHome(present: Boolean = true, timeoutMillis: Long = WAIT_TIMEOUT_MS) =
    waitUntil(timeoutMillis) { onAllNodesWithTag(HomeTestTags.HEADLINE).fetchSemanticsNodes().isNotEmpty() == present }

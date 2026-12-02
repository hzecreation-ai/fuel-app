package app.fuel.feature.home

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag

/**
 * Attend que l'accueil soit affiché ([present]) ou quitté, repéré par l'étiquette de son titre en phrase (ticket 063 :
 * remplace la recherche du texte « Bienvenue ! », qui dépend désormais des séances).
 */
internal fun ComposeTestRule.waitForHome(present: Boolean = true, timeoutMillis: Long = 10_000) =
    waitUntil(timeoutMillis) { onAllNodesWithTag(HomeTestTags.HEADLINE).fetchSemanticsNodes().isNotEmpty() == present }

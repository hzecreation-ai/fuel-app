package app.fuel.testing

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.feature.session.NewSessionViewModel
import org.robolectric.RuntimeEnvironment

/**
 * BUG-053 : ouvre « Choisir une séance Intervals.icu » et attend que la liste soit **calculée**.
 *
 * `NewSessionViewModel.upcoming` combine le cache Intervals.icu avec les séances déjà enregistrées, lues dans Room :
 * tant que Room n'a pas émis (sur son propre fil, que Compose ne sait pas attendre), la liste reste à sa valeur
 * initiale (ni vignettes, ni chargement, ni erreur). `waitForIdle` ne suffit donc pas : sur une machine chargée
 * (tests sur plusieurs JVM), la vignette cherchée juste après le clic pouvait ne pas encore exister.
 */
fun ComposeTestRule.openIntervalsList(vm: NewSessionViewModel, timeoutMillis: Long = WAIT_TIMEOUT_MS) {
    onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.intervals_pick)).performClick()
    // `available` passe à vrai à la première valeur combinée (jamais dans la valeur initiale).
    waitUntil(timeoutMillis) { vm.upcoming.value.available }
}

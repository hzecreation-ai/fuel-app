package app.fuel.feature.fueling

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.fuel.R
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant

/**
 * Conseil de choix des produits au ravitaillement d'un sport d'eau (ticket 084-g, CA4 ; CA22 du 084, maquette 084-a
 * § 5) : « À savoir » en tête du plan et des horaires. Affiché quand le sport a des lieux de nage
 * (`Sport.waterVenues`), jamais par comparaison à un sport.
 */
@Composable
internal fun WaterFeedHint(modifier: Modifier = Modifier) {
    InfoBlock(
        variant = InfoBlockVariant.Info,
        title = stringResource(R.string.result_warnings),
        text = stringResource(R.string.schedule_water_feed_hint),
        modifier = modifier
    )
}

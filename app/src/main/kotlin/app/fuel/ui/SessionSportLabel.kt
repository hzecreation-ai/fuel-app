package app.fuel.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue

/**
 * Sport d'une séance avec sa variante d'eau (ticket 084-j, maquette 084-a § 5 : « Natation · Piscine ») ; le sport seul
 * pour un sport sans variante, ou si la variante enregistrée n'est pas une de celles du sport (catalogue). Pur.
 */
fun sportWithVenue(resources: Resources, sport: Sport, venue: WaterVenue?): String {
    val label = resources.getString(sport.labelRes())
    val shown = venue?.takeIf { it in sport.waterVenues } ?: return label
    return resources.getString(R.string.session_sport_venue, label, resources.getString(shown.labelRes()))
}

/** [sportWithVenue] d'une séance enregistrée (accueil, historique). */
@Composable
fun SessionEntity.sportLabel(): String = sportWithVenue(LocalResources.current, sport, waterVenue)

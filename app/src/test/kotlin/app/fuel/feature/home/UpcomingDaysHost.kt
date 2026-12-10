package app.fuel.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.fuel.ui.theme.FuelDimens
import java.time.LocalDate

/**
 * Ticket 082 : « Tout voir » (écran `UpcomingWeekScreen`) est retiré. Les tests qui l'utilisaient pour vérifier les
 * lignes groupées par jour (logo, ordre des heures, minuit, « Terminée ») passent par ce support, qui affiche la même
 * liste [UpcomingDays] que le choix d'une séance Intervals.icu de Nouvelle séance (076), toujours en service.
 */
@Composable
internal fun UpcomingDaysHost(ui: UpcomingUi, today: LocalDate, onOpen: (UpcomingItem) -> Unit = {}) {
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(FuelDimens.screenMargin)
    ) {
        UpcomingDays(ui.items, today, onOpen, knownTimeFirst = true)
    }
}

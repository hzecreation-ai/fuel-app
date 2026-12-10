package app.fuel.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import java.time.LocalDate

/** Données d'exemple du catalogue (ticket 060) : la semaine du lundi 30 novembre 2026, aujourd'hui mardi 1er. */
internal object KitInputsSamples {
    val today: LocalDate = LocalDate.parse("2026-12-01")
    val week: List<WeekStripDay> = listOf(
        WeekStripDay(LocalDate.parse("2026-11-30"), 0),
        WeekStripDay(LocalDate.parse("2026-12-01"), 1),
        WeekStripDay(LocalDate.parse("2026-12-02"), 2),
        WeekStripDay(LocalDate.parse("2026-12-03"), 0),
        WeekStripDay(LocalDate.parse("2026-12-04"), 1),
        WeekStripDay(LocalDate.parse("2026-12-05"), 0),
        WeekStripDay(LocalDate.parse("2026-12-06"), 1)
    )

    enum class Sport { Cycling, Running, Trail }

    val sports = listOf(
        ChoiceOption(Sport.Cycling, "Vélo", R.drawable.ic_sport_cycling),
        ChoiceOption(Sport.Running, "Course à pied", R.drawable.ic_sport_running),
        ChoiceOption(Sport.Trail, "Trail", R.drawable.ic_sport_trail)
    )

    val days = listOf(
        ChoiceOption("today", "Aujourd'hui"),
        ChoiceOption("tomorrow", "Demain"),
        ChoiceOption("other", "Autre jour", enabled = false)
    )

    val filters = listOf("Tous", "Vélo", "Course à pied", "Trail", "Autre").map { ChoiceOption(it, it) }
}

/** Catalogue des composants de saisie de J, pour les captures et les tests de grande police. */
@Composable
internal fun KitInputsCatalog() {
    var sport by remember { mutableStateOf(KitInputsSamples.Sport.Cycling) }
    var day by remember { mutableStateOf("tomorrow") }
    var filter by remember { mutableStateOf("Tous") }
    var gels by remember { mutableIntStateOf(4) }
    var bars by remember { mutableIntStateOf(0) }
    var selectedDay by remember { mutableStateOf<LocalDate?>(LocalDate.parse("2026-12-02")) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(FuelDimens.screenMargin),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)
    ) {
        Title("ChoiceGroup — sport (plein), jour (tonal, une option désactivée), filtres (défilement)")
        ChoiceGroup(
            KitInputsSamples.sports,
            sport,
            { sport = it },
            Modifier.fillMaxWidth(),
            variant = ChoiceGroupVariant.Prominent
        )
        ChoiceGroup(KitInputsSamples.days, day, { day = it }, Modifier.fillMaxWidth())
        ChoiceGroup(KitInputsSamples.filters, filter, { filter = it }, layout = ChoiceGroupLayout.Scroll)

        Title("QuantityStepper — × 4, à 0 (« − » désactivé), erreur de borne")
        Row(horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
            QuantityStepper(gels, { gels-- }, { gels++ }, "Retirer Gel 25 g", "Ajouter Gel 25 g")
            QuantityStepper(bars, { bars-- }, { bars++ }, "Retirer Barre 40 g", "Ajouter Barre 40 g")
        }
        QuantityStepper(
            count = 12,
            onDecrement = {},
            onIncrement = {},
            decrementDescription = "Retirer Bidon 500 mL",
            incrementDescription = "Ajouter Bidon 500 mL",
            incrementEnabled = false,
            error = "12 bidons au plus pour cette séance"
        )

        Title("FuelTextField / FuelNumberField — défaut, aide, erreur, désactivé")
        FuelNumberField(
            value = "0,70",
            onValueChange = {},
            label = "Facteur d'intensité (IF)",
            supportingText = "FTP du profil : 210 W",
            modifier = Modifier.fillMaxWidth()
        )
        FuelNumberField(
            value = "72",
            onValueChange = {},
            label = "Poids",
            unit = "kg",
            modifier = Modifier.fillMaxWidth()
        )
        FuelNumberField(
            value = "400",
            onValueChange = {},
            label = "Durée",
            unit = "min",
            error = "Entre 10 et 360 minutes",
            modifier = Modifier.fillMaxWidth()
        )
        FuelTextField(
            value = "Gel citron",
            onValueChange = {},
            label = "Nom du produit",
            enabled = false,
            modifier = Modifier.fillMaxWidth()
        )

        Title("WeekStrip — aujourd'hui, jours avec séance, jour vide, jour sélectionné")
        WeekStrip(
            days = KitInputsSamples.week,
            today = KitInputsSamples.today,
            selected = selectedDay,
            onDayClick = { selectedDay = it }
        )

        // BUG-106 : aujourd'hui choisi, contour `onPrimary` sur la pilule (non interactive ici).
        Title("WeekStrip — aujourd'hui choisi")
        WeekStrip(
            days = KitInputsSamples.week,
            today = KitInputsSamples.today,
            selected = KitInputsSamples.today
        )
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
}

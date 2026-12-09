package app.fuel.feature.session

import app.fuel.domain.CompanionItem
import app.fuel.domain.CompanionStop
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.feature.live.CompanionTexts
import app.fuel.ui.sportWithVenue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-j : sport et variante d'eau d'une séance (« Natation · Piscine », accueil et historique), contenu d'un
 * arrêt dans la fiche de l'historique (« 125 mL de boisson + 1 gel », note du 084-g). Espaces insécables comparés tels
 * quels.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingVisibleTextsTest {
    private val resources = RuntimeEnvironment.getApplication().resources
    private val nbsp = ' '
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    @Test
    fun `sport with venue - water variant shown, land sports unchanged`() {
        assertEquals("Natation · Piscine", sportWithVenue(resources, waterSport, WaterVenue.POOL))
        assertEquals("Natation · Eau${nbsp}libre", sportWithVenue(resources, waterSport, WaterVenue.OPEN_WATER))
        assertEquals("Natation", sportWithVenue(resources, waterSport, null))
        Sport.entries.filter { it.waterVenues.isEmpty() }.forEach { sport ->
            val alone = sportWithVenue(resources, sport, null)
            // Variante enregistrée qui n'est pas une de celles du sport : le sport seul.
            assertEquals(alone, sportWithVenue(resources, sport, WaterVenue.POOL))
        }
    }

    private fun stop(drinkMl: Double = 0.0, gels: Double = 0.0, others: List<CompanionItem> = emptyList()) =
        CompanionStop(1, 3600, drinkMl, gels, others, carbsG = 32.5, sodiumMg = 0.0, label = "Gel + bidon")

    @Test
    fun `stop content - drink, gels and other products, label only when nothing is described`() {
        assertEquals("125${nbsp}mL de boisson + 1 gel", CompanionTexts.content(resources, stop(125.0, 1.0)))
        assertEquals("2 gels", CompanionTexts.content(resources, stop(gels = 2.0)))
        assertEquals(
            "125${nbsp}mL de boisson + " + CompanionTexts.other(resources, CompanionItem("Barre", 1.0)),
            CompanionTexts.content(resources, stop(125.0, others = listOf(CompanionItem("Barre", 1.0))))
        )
        assertEquals("Gel + bidon", CompanionTexts.content(resources, stop()))
    }
}

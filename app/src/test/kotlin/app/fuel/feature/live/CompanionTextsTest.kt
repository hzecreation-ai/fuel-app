package app.fuel.feature.live

import app.fuel.domain.CompanionItem
import app.fuel.domain.CompanionStop
import app.fuel.feature.session.SessionFormat
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-g, corrections après la relecture PO des textes (09/12/2026) et BUG-206 : autres produits (« 2 × … »),
 * total sans « · 0 mL », décompte en heures à partir de 60 min, « 1 h » dans une phrase.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CompanionTextsTest {
    private val resources = RuntimeEnvironment.getApplication().resources
    private val nbsp = ' '

    private fun stop(carbs: Double, drink: Double) = CompanionStop(
        intakeId = 1,
        offsetSec = 3600,
        drinkMl = drink,
        gels = 1.0,
        others = emptyList(),
        carbsG = carbs,
        sodiumMg = 0.0,
        label = "Prise"
    )

    @Test
    fun `another product keeps its name, with a multiplication sign beyond one unit`() {
        assertEquals("1 Compote pomme", CompanionTexts.other(resources, CompanionItem("Compote pomme", 1.0)))
        assertEquals("0,5 Barre amande", CompanionTexts.other(resources, CompanionItem("Barre amande", 0.5)))
        assertEquals("2 × Compote pomme", CompanionTexts.other(resources, CompanionItem("Compote pomme", 2.0)))
        assertEquals("1,5 × Barre amande", CompanionTexts.other(resources, CompanionItem("Barre amande", 1.5)))
    }

    @Test
    fun `the total has no drink part when the plan has no drink, and matches the lines`() {
        assertEquals(
            "Total : 130${nbsp}g de glucides · 500${nbsp}mL",
            CompanionTexts.total(resources, List(4) { stop(32.5, 125.0) })
        )
        assertEquals("Total : 90${nbsp}g de glucides", CompanionTexts.total(resources, List(2) { stop(45.0, 0.0) }))
        assertEquals("32,5${nbsp}g", CompanionTexts.carbs(resources, 32.5))
        assertEquals("45${nbsp}g", CompanionTexts.carbs(resources, 45.0))
    }

    @Test
    fun `the countdown switches to hours from 60 min`() {
        assertEquals("17${nbsp}min", CompanionTexts.countdown(resources, 17))
        assertEquals("59${nbsp}min", CompanionTexts.countdown(resources, 59))
        assertEquals("1${nbsp}h", CompanionTexts.countdown(resources, 60))
        assertEquals("1${nbsp}h${nbsp}20", CompanionTexts.countdown(resources, 80))
        assertEquals("0${nbsp}min", CompanionTexts.countdown(resources, -3))
    }

    @Test
    fun `a whole hour reads 1 h in a sentence and stays 1 h 00 by default`() {
        assertEquals("1${nbsp}h", SessionFormat.duration(resources, 60.0, wholeHours = true))
        assertEquals("2${nbsp}h${nbsp}30", SessionFormat.duration(resources, 150.0, wholeHours = true))
        assertEquals("1${nbsp}h${nbsp}00", SessionFormat.duration(resources, 60.0))
        assertEquals(
            "4 prises, de 1${nbsp}h à 2${nbsp}h${nbsp}30 de nage ; rien dans les 15 dernières minutes.",
            resources.getQuantityString(
                app.fuel.R.plurals.result_stops_text,
                4,
                SessionFormat.duration(resources, 60.0, wholeHours = true),
                SessionFormat.duration(resources, 150.0, wholeHours = true),
                15,
                4
            )
        )
    }
}

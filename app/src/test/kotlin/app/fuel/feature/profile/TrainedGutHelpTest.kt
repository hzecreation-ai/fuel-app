package app.fuel.feature.profile

import app.fuel.R
import app.fuel.domain.TrainedGutFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-j (relecture PO du 084-f, Q1) : l'aide « intestin entraîné » du profil cite aussi le plafond de la natation
 * en eau libre, lu dans les règles de la natation ; sans ce plafond, l'aide du vélo seule (ticket 097).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrainedGutHelpTest {
    private val resources = RuntimeEnvironment.getApplication().resources

    @Test
    fun `swimming facts are read from the swimming rules`() {
        val facts = TrainedGutFacts.from()
        assertEquals(90.0, facts.swimmingTrainedCapGramsPerHour!!, 0.0)
        assertEquals(150.0, facts.swimmingTrainedCapAfterMinutes!!, 0.0)
        // Ticket 119 : plafond par arrêt de la natation.
        assertEquals(60.0, facts.swimmingMaxCarbsPerIntakeGrams!!, 0.0)
    }

    @Test
    fun `the help cites the cycling caps, then the open water cap beyond 2 h 30 and per stop`() {
        val text = trainedGutHelp(resources, TrainedGutFacts.from()).replace(' ', ' ')
        assertEquals(
            "Coche si tu t'es habitué à prendre beaucoup de glucides à l'effort sans troubles digestifs. À vélo " +
                "avec capteur de puissance, ta cible peut alors monter jusqu'à 120 g/h à partir de 2 h 30, au lieu " +
                "de 90 g/h ; en natation en eau libre avec ravitaillement, jusqu'à 90 g/h au-delà de 2 h 30, " +
                "dans la limite de 60 g par arrêt. Désactivé par défaut.",
            text
        )
    }

    @Test
    fun `without a swimming cap, the cycling help alone`() {
        val facts = TrainedGutFacts(90.0, 120.0, 150)
        assertEquals(
            resources.getString(R.string.profile_trained_gut_help, "90", "120", "2", "30"),
            trainedGutHelp(resources, facts)
        )
        assertTrue("natation" !in trainedGutHelp(resources, facts))
    }
}

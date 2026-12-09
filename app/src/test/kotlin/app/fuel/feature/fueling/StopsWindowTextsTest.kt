package app.fuel.feature.fueling

import app.fuel.R
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.feature.session.outsideWindowLineText
import app.fuel.feature.session.scheduleWarningText
import app.fuel.feature.session.text
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-j (relecture PO du 084-g, Q2) : textes d'une prise hors de la fenêtre des arrêts, choisis d'après les
 * réglages effectifs de l'échéancier (`windowsApplyToAllIntakes`), minutes lues dans ces réglages. Vélo, course, trail :
 * textes communs inchangés.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StopsWindowTextsTest {
    private val resources = RuntimeEnvironment.getApplication().resources
    private val parameters = EngineParameters.DEFAULT

    @Test
    fun `swimming - stops window variants with 45 and 15 minutes`() {
        val swimming = parameters.scheduleFor(Sport.SWIMMING)
        assertEquals(
            "Prise hors de la fenêtre des arrêts (avant 45 min ou dans les 15 dernières minutes) : " +
                "modification manuelle.",
            swimming.outsideWindowLineText(resources)
        )
        assertEquals(
            "Une prise tombe avant 45 min de nage ou dans les 15 dernières minutes : ces arrêts ne sont pas " +
                "prévus en natation.",
            WarningCode.INTAKE_IN_NO_CARB_WINDOW.scheduleWarningText(resources, swimming, parameters)
        )
    }

    @Test
    fun `land sports keep the common texts`() {
        listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL).forEach { sport ->
            val schedule = parameters.scheduleFor(sport)
            assertEquals(
                resources.getString(R.string.schedule_intake_no_carb_window),
                schedule.outsideWindowLineText(resources)
            )
            WarningCode.entries.forEach { code ->
                assertEquals(
                    code.text(resources, parameters),
                    code.scheduleWarningText(resources, schedule, parameters)
                )
            }
        }
    }
}

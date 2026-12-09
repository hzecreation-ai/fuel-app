package app.fuel.feature.home

import app.fuel.R
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.SessionAdvice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Arbitrage de l'architecte du 084-j (B3, `docs/revues/2026-12-09-084j-architecte.md`) : les heures que
 * [HomeAdviceModel] place sur l'accueil sont celles des moments écrits sur le résultat (`result_advice_carb_meal_moment`,
 * `result_advice_water_glass_moment`). Texte attendu écrit à partir des heures calculées : une dérive entre constante et
 * chaîne fait échouer le test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeAdviceMomentsTest {
    private val resources = RuntimeEnvironment.getApplication().resources
    private val hour = 3_600_000L
    private val start = 100 * hour

    private fun hoursBefore(ms: Long): Long {
        assertEquals("heure entière", 0L, (start - ms) % hour)
        return (start - ms) / hour
    }

    @Test
    fun `home advice hours match the moments written on the result`() {
        val timed = HomeAdviceModel.timed(
            SessionAdvice(before = listOf(BeforeAdvice.CARB_MEAL, BeforeAdvice.WATER_GLASS)),
            start
        )
        val meal = timed.single { it.advice == BeforeAdvice.CARB_MEAL }
        val water = timed.single { it.advice == BeforeAdvice.WATER_GLASS }

        // Espaces insécables ramenés à des espaces simples des deux côtés.
        assertEquals(
            "${hoursBefore(meal.toMs)} à ${hoursBefore(meal.fromMs!!)} h avant",
            resources.getString(R.string.result_advice_carb_meal_moment).replace(' ', ' ')
        )
        assertNull(water.fromMs)
        assertEquals(
            "Au moins ${hoursBefore(water.toMs)} h avant",
            resources.getString(R.string.result_advice_water_glass_moment).replace(' ', ' ')
        )
    }
}

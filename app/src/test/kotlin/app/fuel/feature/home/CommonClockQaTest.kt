package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.session.ResultSource
import app.fuel.feature.session.ResultSourceBanners
import app.fuel.feature.session.SessionCalculation
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 100 (CA4, sans appareil) : l'accueil sans `today` imposé prend le jour de l'horloge commune et repasse
 * sur le nouveau jour au passage de minuit (comme l'ancien `LocalDate.now()` par défaut) ; le bandeau Intervals.icu
 * du résultat écrit « Aujourd'hui » / « Demain » selon le jour donné par l'horloge commune, la date en entier sans
 * jour connu. Fuseau de l'horloge = fuseau du JVM, comme sur le téléphone (une seule zone pour l'affichage et l'heure).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class CommonClockQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val zone: ZoneId = ZoneId.systemDefault()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    /** Horloge réglable à la main (l'heure n'avance que quand le test la change). */
    private class SettableClock(var instant: Instant, private val zone: ZoneId) : Clock() {
        override fun getZone(): ZoneId = zone
        override fun withZone(zone: ZoneId): Clock = SettableClock(instant, zone)
        override fun instant(): Instant = instant
    }

    private fun at(date: LocalDate, hour: Int, minute: Int = 0, second: Int = 0): Instant =
        date.atTime(hour, minute, second).atZone(zone).toInstant()

    private val wednesday = LocalDate.of(2026, 12, 2)
    private val thursday = wednesday.plusDays(1)

    private fun planned(id: Long, start: Instant) = plannedFixture(id).let {
        it.copy(session = it.session.copy(plannedStartAt = start.toEpochMilli()))
    }

    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    @Test
    fun `home without today follows the common clock day and switches at midnight`() {
        val clock = SettableClock(at(wednesday, 23, 59, 30), zone)
        val sessions = listOf(planned(1, at(wednesday, 23, 0)), planned(2, at(thursday, 10, 0)))
        composeRule.setContent { FuelTheme { HomeScreen(planned = sessions, clock = clock) } }

        composeRule.onNodeWithContentDescription(text(R.string.kit_week_today, "mercredi 2 décembre, 1 séance"))
            .assert(selected)
        composeRule.onNodeWithContentDescription("jeudi 3 décembre, 1 séance").assertExists()

        // Minuit passé : à la minute pleine suivante, l'accueil relit l'horloge commune et change de jour.
        clock.instant = at(thursday, 0, 0, 30)
        composeRule.mainClock.advanceTimeBy(61_000)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(text(R.string.kit_week_today, "jeudi 3 décembre, 1 séance"))
            .assert(selected)
        composeRule.onNodeWithContentDescription("mercredi 2 décembre, 1 séance").assertExists()
    }

    private fun calculation(): SessionCalculation {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 120.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = 20.0,
                relativeHumidityPercent = 50.0
            )
        )
        return (outcome as SessionOutcome.Success).calculation
    }

    @Test
    fun `Intervals banner says today, tomorrow or the full date from the given day`() {
        val start = at(thursday, 9, 30).toEpochMilli()
        val source = ResultSource("Sortie QA 100", start, WeatherSource.MANUAL)
        val calc = calculation()
        val day = androidx.compose.runtime.mutableStateOf<LocalDate?>(thursday)
        composeRule.setContent { FuelTheme { ResultSourceBanners(source, calc, day.value) } }
        fun banner(label: String) = hasText(text(R.string.result_j_from_intervals, "$label 9:30"))

        composeRule.onNode(banner(text(R.string.upcoming_today))).assertExists()

        day.value = wednesday
        composeRule.waitForIdle()
        composeRule.onNode(banner(text(R.string.upcoming_tomorrow))).assertExists()

        day.value = thursday.plusDays(1)
        composeRule.waitForIdle()
        composeRule.onNode(banner(SessionFormat.day(thursday))).assertExists()

        // Jour inconnu (aperçus sans horloge) : date écrite en entier, jamais « Aujourd'hui ».
        day.value = null
        composeRule.waitForIdle()
        composeRule.onNode(banner(SessionFormat.day(thursday))).assertExists()
    }
}

package app.fuel.feature.session

import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.hydration.WaterSweatConditions
import app.fuel.engine.session.AdviceWarning
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.BeforeAdvice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 084-f : textes du résultat d'une séance de natation (CA2, CA2 bis, CA3, CA5, CA7). Chiffres lus dans le
 * résultat du moteur ; aucun texte sur le froid, l'hypothermie ou la désorientation (CA10 du 084) ; après la séance,
 * ni volume d'eau chiffré ni « bois beaucoup » (CA14 du 084).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingResultTextsTest {
    private val resources = RuntimeEnvironment.getApplication().resources
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private fun swim(
        minutes: Double,
        venue: WaterVenue,
        feedSupport: Boolean = false,
        level: IntensityLevel = IntensityLevel.TEMPO
    ): SessionCalculation = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = waterSport,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = minutes,
                level = level,
                waterVenue = venue,
                feedSupport = feedSupport
            )
        ) as SessionOutcome.Success
        ).calculation

    /** Espaces insécables ramenées à des espaces simples, pour comparer les textes. */
    private fun plain(text: String) = text.replace(' ', ' ').replace(' ', ' ')

    private fun rowsText(calculation: SessionCalculation, rows: List<AdviceRow>) =
        rows.map { plain(it.moment(resources, calculation)) to plain(it.action(resources, calculation)) }

    @Test
    fun `before and after lists read their numbers in the engine result (CA2)`() {
        val pool = swim(120.0, WaterVenue.POOL)

        assertEquals(
            listOf(
                "2 à 3 h avant" to "Repas ou collation riche en glucides",
                "Au moins 2 h avant" to "Un grand verre d'eau",
                "Dans les 60 min avant" to "Collation de 30 à 60 g de glucides"
            ),
            rowsText(pool, ResultScreenModel.beforeRows(pool))
        )
        assertEquals(
            listOf(
                "Dès la fin" to "Bois selon ta soif",
                "Dans les 15 min" to "24 à 30 g de glucides",
                "Ensuite" to "Ton repas habituel"
            ),
            rowsText(pool, ResultScreenModel.afterRows(pool))
        )
    }

    @Test
    fun `nothing during reasons, zero line and escort message (CA1, CA3)`() {
        val pool = swim(60.0, WaterVenue.POOL)
        assertEquals(
            "En piscine, rien n'est prévu dans l'eau : tout se joue avant et après la séance.",
            ResultScreenModel.nothingDuringReason(pool)!!.text(resources, pool)
        )
        assertEquals("0 g glucides · 0 mL eau · 0 mg sodium", plain(zeroTargetsText(resources, pool)))

        val open = swim(180.0, WaterVenue.OPEN_WATER)
        assertEquals(
            "Pas de ravitaillement prévu : en eau libre, tu ne manges ni ne bois en nageant.",
            ResultScreenModel.nothingDuringReason(open)!!.text(resources, open)
        )
        assertEquals(
            "Au-delà de 2 h sans ravitaillement, prévois un accompagnateur.",
            plain(open.advice.warnings.single().text(resources, open.rules))
        )

        val short = swim(90.0, WaterVenue.OPEN_WATER, feedSupport = true)
        assertEquals(
            "Séance de 1 h 30 ou moins : pas d'arrêt ravitaillement, tout se joue avant et après.",
            plain(ResultScreenModel.nothingDuringReason(short)!!.text(resources, short))
        )
    }

    @Test
    fun `warm water warning is the text proposed by the PO (CA2 bis)`() {
        assertEquals(
            "Eau chaude : ton corps évacue mal la chaleur, même en nageant. Ralentis et écoute les signes de " +
                "surchauffe ; boire davantage ne t'en protège pas.",
            WarningCode.WARM_WATER.text(resources)
        )
    }

    @Test
    fun `water texts name the water kept by the engine, the default matching its table (CA5)`() {
        assertEquals("22 °C, sans combinaison", plain(waterText(resources, WaterSweatConditions(22.0, false))))
        assertEquals("26,5 °C, avec combinaison", plain(waterText(resources, WaterSweatConditions(26.5, true))))
        assertEquals(
            "température non précisée (valeur par défaut), avec combinaison",
            waterText(resources, WaterSweatConditions(null, true))
        )
        // « 18 à 24 °C » écrit en dur (maquette) : lié à la ligne « sans température » de la table du moteur.
        val water = EngineParameters.DEFAULT.hydration.waterSweat
        val index = water.bands.indexOfFirst { it.sweatRateMlPerHour == water.withoutTemperatureMlPerHour }
        val range = "${SessionFormat.number(water.bands[index - 1].upToCelsius!!)} à " +
            "${SessionFormat.number(water.bands[index].upToCelsius!!)} °C"
        assertEquals(
            "$range (valeur par défaut), sans combinaison",
            plain(waterText(resources, WaterSweatConditions(null, false)))
        )
        assertEquals(
            "Estimation moyenne d'après l'eau : 22 °C, sans combinaison",
            plain(DetailNote.WaterSweat(22.0, false).text(resources, swim(60.0, WaterVenue.POOL)))
        )
    }

    @Test
    fun `capped text and cap origins are specific to swimming (notes of the 084-c review)`() {
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true, level = IntensityLevel.THRESHOLD)
        val capped = WarningCode.CAPPED_AT_SOFT_CAP.text(resources, fed)
        assertTrue(capped, plain(capped).startsWith("Ta cible est ramenée à 60 g/h"))
        assertFalse(capped, capped.contains("à pied"))
        assertEquals(
            "Plafond propre au sport (Natation) ; « intestin entraîné » non coché au profil",
            plain(DetailNote.CarbCapOrigin(CapOrigin.SPORT, 150.0).text(resources, fed))
        )
        assertEquals(
            "Plafond propre au sport (Natation), relevé par « intestin entraîné » coché au profil (au-delà de 2 h 30)",
            plain(DetailNote.CarbCapOrigin(CapOrigin.SPORT_TRAINED_GUT, 150.0).text(resources, fed))
        )
        // Part maximale de la sueur remplacée, lue dans les paramètres du calcul.
        val method = plain(MethodText.HYDRATION_WATER.text(resources, fed))
        assertTrue(method, method.contains("jamais 80 % de cette perte"))
        assertFalse(method, method.contains("humidité"))
    }

    /** Tous les textes propres à la natation et aux séances sans prise. */
    private fun swimmingTexts(): List<String> {
        val pool = swim(120.0, WaterVenue.POOL)
        val open = swim(180.0, WaterVenue.OPEN_WATER)
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
        val ids = listOf(
            R.string.result_during_label,
            R.string.result_nothing_during,
            R.string.result_nothing_during_no_feed_possible,
            R.string.result_nothing_during_no_feed_support,
            R.string.result_nothing_during_sport,
            R.string.result_feed_support_planned,
            R.string.result_feed_support_none,
            R.string.result_water_default,
            R.string.result_water_wetsuit,
            R.string.result_advice_before,
            R.string.result_advice_after,
            R.string.home_nothing_during,
            R.string.detail_cap_origin_method,
            R.string.detail_sport_water_cap,
            R.string.detail_sport_water_cap_applied,
            R.string.detail_sport_water_cap_not_reached,
            R.string.method_nothing_during,
            R.string.engine_warning_warm_water,
            R.string.engine_assumption_body_mass_used_in_water
        ).map(resources::getString)
        val computed = listOf(pool, open, fed).flatMap { calculation ->
            (ResultScreenModel.beforeRows(calculation) + ResultScreenModel.afterRows(calculation)).flatMap {
                listOf(it.moment(resources, calculation), it.action(resources, calculation))
            } + calculation.advice.warnings.map { it.text(resources, calculation.rules) } +
                listOfNotNull(ResultScreenModel.nothingDuringReason(calculation)?.text(resources, calculation)) +
                MethodText.entries.map { it.text(resources, calculation) }
        } + WarningCode.CAPPED_AT_SOFT_CAP.text(resources, fed) +
            BeforeAdvice.entries.map { it.text(resources, pool.advice.snack) } +
            AfterAdvice.entries.map { it.text(resources) } +
            AdviceWarning.entries.map { it.text(resources, fed.rules) }
        return ids + computed
    }

    @Test
    fun `no swimming text links nutrition to cold, hypothermia or disorientation (CA7)`() {
        val forbidden = Regex("froid|hypotherm|désorient|frisson|engourdi", RegexOption.IGNORE_CASE)
        swimmingTexts().forEach { text -> assertFalse(text, forbidden.containsMatchIn(text)) }
    }

    @Test
    fun `after the session, never drink a lot nor a water volume (CA2, CA14 of 084)`() {
        val pool = swim(120.0, WaterVenue.POOL)
        val after = ResultScreenModel.afterRows(pool).flatMap {
            listOf(it.moment(resources, pool), it.action(resources, pool))
        } + AfterAdvice.entries.map { it.text(resources) }
        val volume = Regex("""\d+([,.]\d+)?\s*(mL|L|litre|cl)\b""", RegexOption.IGNORE_CASE)
        after.forEach { text ->
            val plainText = plain(text)
            assertFalse(text, plainText.contains("beaucoup", ignoreCase = true))
            assertFalse(text, volume.containsMatchIn(plainText))
        }
    }
}

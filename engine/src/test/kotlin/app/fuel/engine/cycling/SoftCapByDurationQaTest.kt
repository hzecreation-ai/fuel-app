package app.fuel.engine.cycling

import app.fuel.engine.CyclingParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * QA du ticket 097 (revue + QA du 02/12/2026, `docs/tests.md` §83) : grille de l'étude du PO
 * (`docs/revues/2026-12-02-etude-calcul-glucides.md`, §1.3 et P2) recalculée avec le plafond selon la durée,
 * intestin non entraîné et entraîné ; relecture d'un bloc `cycling` de version 6 et lecture d'un bloc de version 7
 * par un lecteur qui ne connaît pas les nouvelles clés.
 */
class SoftCapByDurationQaTest {
    private val calculator = CyclingCarbCalculator()
    private val durations = listOf(45.0, 60.0, 90.0, 120.0, 180.0, 300.0)

    private fun target(ftp: Double, intensityFactor: Double, minutes: Double, trainedGut: Boolean = false): CarbResult {
        val input =
            CyclingInput(minutes, ftp, CyclingIntensity.ByIntensityFactor(intensityFactor), trainedGut = trainedGut)
        return (calculator.calculate(input) as EngineResult.Success).value
    }

    private fun assertRow(ftp: Double, intensityFactor: Double, expected: List<Int>, trainedGut: Boolean = false) {
        val actual = durations.map { target(ftp, intensityFactor, it, trainedGut).values.targetGramsPerHour }
        val label = "FTP $ftp W, IF $intensityFactor, intestin entraîné = $trainedGut : $actual"
        assertEquals(expected, actual.map { it.roundToInt() }, label)
    }

    /** Ligne FTP 210 W : seule IF 0,90 dès 3 h est ramenée (100 → 90, 120 → 90) ; le reste est inchangé (étude, P2). */
    @Test
    fun `grid FTP 210 W matches the study after P2`() {
        assertRow(210.0, 0.60, listOf(13, 17, 27, 34, 43, 51))
        assertRow(210.0, 0.76, listOf(21, 28, 45, 57, 71, 85))
        assertRow(210.0, 0.90, listOf(30, 40, 63, 80, 90, 90))
    }

    /** Ligne FTP 300 W : cases ▲ ramenées à 67–90 g/h ; 45 min et 1 h (43, 57) restent sous 60 (étude, P2). */
    @Test
    fun `grid FTP 300 W matches the study after P2`() {
        assertRow(300.0, 0.60, listOf(18, 24, 38, 49, 61, 73))
        assertRow(300.0, 0.76, listOf(30, 41, 64, 80, 90, 90))
        assertRow(300.0, 0.90, listOf(43, 57, 67, 80, 90, 90))
    }

    /** Intestin entraîné : identique jusqu'à 2 h, puis jusqu'à 120 g/h (valeurs brutes de l'étude, §1.3). */
    @Test
    fun `grid FTP 300 W with a trained gut`() {
        assertRow(300.0, 0.76, listOf(30, 41, 64, 80, 102, 120), trainedGut = true)
        assertRow(300.0, 0.90, listOf(43, 57, 67, 80, 120, 120), trainedGut = true)
        assertRow(210.0, 0.90, listOf(30, 40, 63, 80, 100, 120), trainedGut = true)
        assertRow(210.0, 0.76, listOf(21, 28, 45, 57, 71, 85), trainedGut = true)
    }

    /** CA1 de l'étude : intestin non entraîné ⇒ ≤ 60 g/h jusqu'à 1 h 15 et ≤ 90 g/h à toute durée, même FTP extrême. */
    @Test
    fun `untrained target never exceeds 60 g up to 1 h 15 nor 90 g at any duration`() {
        for (minutes in listOf(1.0, 30.0, 74.0, 75.0)) {
            val r = target(600.0, 1.2, minutes)
            assertTrue(r.values.targetGramsPerHour <= 60.0 + 1e-9, "$minutes min : ${r.values.targetGramsPerHour}")
        }
        for (minutes in listOf(76.0, 150.0, 151.0, 600.0, 24.0 * 60.0)) {
            val r = target(600.0, 1.2, minutes)
            assertTrue(r.values.targetGramsPerHour <= 90.0 + 1e-9, "$minutes min : ${r.values.targetGramsPerHour}")
        }
    }

    /** Bornes de l'interpolation : 1 h 15 pile ⇒ 60, 2 h 15 ⇒ 85 (100 si entraîné), au-delà de 24 h ⇒ dernier palier. */
    @Test
    fun `cap at the breakpoints and between them`() {
        val p = EngineParameters.DEFAULT.cycling
        assertEquals(60.0, p.softCapAt(1.25, trainedGut = false), 1e-9)
        assertEquals(60.0, p.softCapAt(1.25, trainedGut = true), 1e-9)
        assertEquals(70.0, p.softCapAt(1.625, trainedGut = false), 1e-9)
        assertEquals(85.0, p.softCapAt(2.25, trainedGut = false), 1e-9)
        assertEquals(100.0, p.softCapAt(2.25, trainedGut = true), 1e-9)
        assertEquals(90.0, p.softCapAt(48.0, trainedGut = false), 1e-9)
        assertEquals(120.0, p.softCapAt(48.0, trainedGut = true), 1e-9)
        assertEquals(60.0, p.softCapAt(0.0, trainedGut = false), 1e-9)
    }

    /** Le détail du calcul montre le plafond de la durée, et la cible ≤ plafond porte l'avertissement si elle est ramenée. */
    @Test
    fun `soft cap step shows the duration cap`() {
        val r = target(300.0, 0.90, 135.0)
        assertEquals(85.0, r.step(StepId.SOFT_CAP)!!, 1e-9)
        assertEquals(85.0, r.values.targetGramsPerHour, 1e-9)
        assertEquals(85.0 * 2.25, r.values.totalGrams, 1e-9)
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in r.warnings)

        val calm = target(210.0, 0.60, 135.0)
        assertFalse(calm.values.capped)
        assertFalse(WarningCode.CAPPED_AT_SOFT_CAP in calm.warnings)
    }

    /**
     * PRO-3 CA2 : bloc `cycling` tel qu'écrit par la version 6 (toutes ses clés, sans les deux tables), relu par
     * `PersistenceJson` (même configuration) ⇒ plafond fixe de 120 g/h ; la cible d'une sortie de 5 h à IF 0,85,
     * FTP 300 W reste celle de la version 6 (120 g/h plafonnés), contre 90 g/h en version 7.
     */
    @Test
    fun `version 6 cycling block is recalculated as in version 6`() {
        val legacyJson = persistence.encodeToString(
            EngineParameters.serializer(),
            EngineParameters.DEFAULT.copy(cycling = CyclingParameters())
        ).replace(",\"softCapByDurationHours\":null", "").replace(",\"trainedGutSoftCapByDurationHours\":null", "")
        assertFalse("SoftCapByDuration" in legacyJson)
        assertTrue("\"softCapGramsPerHour\":120.0" in legacyJson)
        val legacy = persistence.decodeFromString(EngineParameters.serializer(), legacyJson)

        val input = CyclingInput(300.0, 300.0, CyclingIntensity.ByIntensityFactor(0.85))
        val v6 = (CyclingCarbCalculator(legacy.cycling).calculate(input) as EngineResult.Success).value
        assertEquals(120.0, v6.values.targetGramsPerHour, 1e-9)
        assertEquals(120.0, v6.step(StepId.SOFT_CAP)!!, 0.0)
        val v6Trained = (
            CyclingCarbCalculator(legacy.cycling).calculate(input.copy(trainedGut = true)) as
                EngineResult.Success
            ).value
        assertEquals(v6.values, v6Trained.values)

        val v7 = (
            CyclingCarbCalculator(
                EngineParameters.DEFAULT.cycling
            ).calculate(input) as EngineResult.Success
            ).value
        assertEquals(90.0, v7.values.targetGramsPerHour, 1e-9)
    }

    /** Un bloc de version 7 relu par un lecteur qui ignore les nouvelles clés (`ignoreUnknownKeys`) reste lisible. */
    @Test
    fun `version 7 block is readable by a reader without the new keys`() {
        val current = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val old = persistence.decodeFromString(LegacyParameters.serializer(), current)
        assertEquals(120.0, old.cycling.softCapGramsPerHour, 0.0)
        // Aller-retour complet en version 7 : les tables sont conservées à l'identique.
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), current))
    }

    @Serializable
    private data class LegacyCycling(val softCapGramsPerHour: Double = 0.0)

    @Serializable
    private data class LegacyParameters(val cycling: LegacyCycling = LegacyCycling())

    private companion object {
        /** Même configuration que `PersistenceJson` du module `:data`. */
        val persistence = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
    }
}

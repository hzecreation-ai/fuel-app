package app.fuel.feature.session

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.home.HomeAgenda
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.HomeSessionsFixtures
import app.fuel.feature.home.HomeTab
import app.fuel.feature.home.IntervalsStepFormat
import app.fuel.feature.home.PlanPreviewItem
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.live.LiveScreenActions
import app.fuel.feature.live.LiveSessionContent
import app.fuel.feature.live.LiveSessionUi
import app.fuel.feature.products.ProductForm
import app.fuel.feature.products.ProductListValues
import app.fuel.feature.products.productSummary
import app.fuel.network.intervals.StepTarget
import app.fuel.network.intervals.TargetKind
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA de BUG-101 (`docs/tests.md` §91) : non-régression des arrondis (formateurs commun et Intervals.icu), formateur
 * de la liste des produits, résumé d'un produit (BUG-182), et police 200 % sur 360 dp sans nombre ni unité coupés
 * (rendu natif : vraies coupures de ligne).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi")
class ThousandsSeparatorQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nbsp = ' '
    private val narrow = ' '

    /** Échantillon large : entiers, demis (cas d'arrondi), valeurs à plusieurs décimales, négatifs. */
    private val sample: List<Double> = buildList {
        var v = 0.0
        while (v <= 2_000_000.0) {
            add(v)
            add(v + 0.5)
            add(v + 0.05)
            add(v + 0.25)
            add(v + 0.125)
            add(v + 1.0 / 3.0)
            add(-v - 0.5)
            v = if (v < 3_000.0) v + 1.0 else v * 1.013 + 3.0
        }
    }

    /** Ancienne implémentation (avant BUG-101), recopiée : CLDR, seul le séparateur des milliers doit différer. */
    private fun legacy(value: Double, decimals: Int, mode: RoundingMode): String =
        NumberFormat.getNumberInstance(Locale.FRANCE).apply {
            maximumFractionDigits = decimals
            minimumFractionDigits = 0
            roundingMode = mode
        }.format(value)

    @Test
    fun `Q91-01 common formatter - only the grouping character changed, same HALF_UP rounding`() {
        for (decimals in 0..2) {
            sample.forEach { v ->
                val expected = legacy(v, decimals, RoundingMode.HALF_UP).replace(narrow, nbsp).replace('−', '-')
                assertEquals("number($v, $decimals)", expected, SessionFormat.number(v, decimals))
            }
        }
    }

    @Test
    fun `Q91-02 Intervals formatter keeps HALF_EVEN - no visible rounding changed`() {
        sample.forEach { v ->
            val target = StepTarget(TargetKind.POWER, v, v, "w")
            val old = legacy(v, 1, RoundingMode.HALF_EVEN).replace(narrow, nbsp).replace('−', '-')
            assertEquals("target($v)", "$old${nbsp}W", IntervalsStepFormat.target(target))
            val zone = StepTarget(TargetKind.POWER, v, v, "power_zone")
            val oldZone = legacy(v, 0, RoundingMode.HALF_EVEN).replace(narrow, nbsp).replace('−', '-')
            assertEquals("zone($v)", "Z$oldZone", IntervalsStepFormat.target(zone))
        }
        // Témoins explicites de l'arrondi au pair : 2,5 → 2 ; 3,5 → 4 ; 0,25 → 0,2.
        assertEquals("Z2", IntervalsStepFormat.target(StepTarget(TargetKind.POWER, 2.5, 2.5, "power_zone")))
        assertEquals("Z4", IntervalsStepFormat.target(StepTarget(TargetKind.POWER, 3.5, 3.5, "power_zone")))
        assertEquals("0,2${nbsp}W", IntervalsStepFormat.target(StepTarget(TargetKind.POWER, 0.25, 0.25, "w")))
    }

    @Test
    fun `Q91-03 live screen and notifications - same digits as the old roundToLong for positive values`() {
        sample.filter { it >= 0.0 }.forEach { v ->
            assertEquals("$v", v.roundToLong().toString(), SessionFormat.number(v).replace(nbsp.toString(), ""))
        }
    }

    @Test
    fun `Q91-04 product list formatter - same text as the common formatter for stored values (2 decimals)`() {
        // Les valeurs d'un produit sont enregistrées à 2 décimales au plus (ProductForm, ProductLimits.DECIMALS).
        var cents = 0L
        while (cents <= 1_000_000L) {
            val v = cents / 100.0
            assertEquals("$v", SessionFormat.number(v, 2), ProductListValues.format(v))
            cents += if (cents < 200_000L) 1L else 37L
        }
        assertEquals("1${nbsp}500", ProductListValues.format(1500.0))
        assertEquals("999", ProductListValues.format(999.0))
        assertEquals("1${nbsp}234,5", ProductListValues.format(1234.5))
    }

    @Test
    fun `Q91-05 input fields stay ungrouped (CA6)`() {
        assertEquals("1500", ProductForm.formatNumber(1500.0))
        assertEquals("10000", ProductForm.formatNumber(10_000.0))
        assertEquals("1234,5", ProductForm.formatNumber(1234.5))
    }

    @Test
    fun `Q91-06 product summary groups thousands (BUG-182)`() {
        val drink = ProductSnapshot(
            "Boisson",
            ProductType.DRINK,
            carbsG = 80.0,
            sodiumMg = 1_200.0,
            volumeMl = 1_500.0
        )
        show(1f) { Text(productSummary(drink)) }
        composeRule.onAllNodesWithText("1${nbsp}500\u00A0mL", substring = true).fetchSemanticsNodes().let {
            assertTrue("« 1 500 mL » absent du résumé", it.isNotEmpty())
        }
        composeRule.onAllNodesWithText("1${nbsp}200\u00A0mg de sodium", substring = true).fetchSemanticsNodes().let {
            assertTrue("« 1 200 mg » absent du résumé", it.isNotEmpty())
        }
    }

    @Test
    fun `Q91-10 BUG-181 a per-hour unit is glued after its slash, other units untouched`() {
        assertEquals("mg/⁠h", app.fuel.ui.components.NutrientKit.unbreakableUnit("mg/h"))
        assertEquals("mL", app.fuel.ui.components.NutrientKit.unbreakableUnit("mL"))
        assertEquals(0x2060, app.fuel.ui.components.NutrientKit.WORD_JOINER.code)
    }

    @Test
    fun `Q91-07 result at 200 percent on 360 dp - no number or unit cut`() {
        show(2f) {
            ResultContent(
                longRide(),
                SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                source = ResultSource("Sortie longue", START, WeatherSource.NONE)
            )
        }
        assertNoCut()
    }

    @Test
    fun `Q91-08 live session at 200 percent on 360 dp - no number or unit cut`() {
        val min = 60_000L
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0, durationMin = 240)
                .copy(originName = "Sortie longue", targetWaterMlph = 800.0, targetSodiumMgph = 1_200.0),
            intakes = listOf(20, 40, 60, 80, 100, 120, 140, 160).mapIndexed { index, offset ->
                LiveFixtures.intake(
                    index + 1L,
                    offset,
                    if (offset <= 140) IntakeStatus.TAKEN else IntakeStatus.PENDING,
                    "Gel + sel"
                ).copy(sodiumMg = 1_100.0, waterMl = 1_150.0, carbsG = 1_025.0)
            },
            products = emptyMap()
        )
        show(2f) { LiveSessionContent(ui, 150 * min + 1, LiveScreenActions()) }
        assertNoCut()
    }

    @Test
    fun `Q91-09 home at 200 percent on 360 dp - no number or unit cut`() {
        val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
        val planned = PlannedSession(
            HomeSessionsFixtures.session(10, HomeSessionsFixtures.today, 10, 0, 180, "Sortie longue"),
            hasPlan = true,
            hasSchedule = true,
            plan = listOf(PlanPreviewItem("p1", drink, 3.0))
        )
        show(2f) {
            HomeScreen(
                planned = listOf(planned),
                agenda = HomeAgenda(sessions = listOf(planned), items = emptyList()),
                today = HomeSessionsFixtures.today,
                clock = HomeSessionsFixtures.clock,
                tab = HomeTab.LIST,
                showPlanProducts = true
            )
        }
        assertNoCut()
    }

    private fun show(fontScale: Float, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme { Surface { content() } }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Parcourt toutes les mises en page de texte affichées et vérifie chaque fin de ligne (sauf la dernière) :
     * jamais au milieu d'un nombre (chiffre suivi d'un chiffre, d'une virgule ou d'un séparateur), jamais juste après
     * une barre oblique (« mg/ » + « h »), jamais au milieu d'un mot (lettre suivie d'une lettre).
     */
    private fun assertNoCut() {
        val nodes = composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("aucun texte mesuré", nodes.isNotEmpty())
        val cuts = mutableListOf<String>()
        nodes.forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            layouts.forEach { layout ->
                val text = layout.layoutInput.text.text
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    if (end <= 0 || end >= text.length) continue
                    val before = text[end - 1]
                    val after = text[end]
                    val inNumber = before.isDigit() && (after.isDigit() || after == ',' || after == nbsp)
                    val afterSlash = before == '/'
                    val inWord = before.isLetter() && after.isLetter()
                    if (inNumber || afterSlash || inWord) {
                        cuts += "« ${text.substring(0, end)} » | « ${text.substring(end)} »"
                    }
                }
            }
        }
        assertTrue("textes coupés :\n" + cuts.joinToString("\n"), cuts.isEmpty())
    }

    private fun longRide() = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 240.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = 20.0,
                relativeHumidityPercent = 50.0
            )
        ) as SessionOutcome.Success
        ).calculation

    private companion object {
        val START: Long = java.time.Instant.parse("2030-06-01T07:30:00Z").toEpochMilli()
    }
}

package app.fuel.feature.history

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.Symptom
import app.fuel.engine.EngineParameters
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.feature.session.ReplanDay
import app.fuel.feature.session.ReplanForm
import app.fuel.testing.LiveFixtures
import app.fuel.testing.WcagContrast
import app.fuel.ui.components.GaugeState
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.components.stateColor
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 071 (revue + QA du 02/12/2026) : textes entiers à 200 % sur 360 dp (graphisme natif, vraie police),
 * jauges entières sans défiler à 360 × 780 (CA4), dernière ligne au-dessus de la barre flottante (CA3), contrastes
 * des pastilles et de la mini-jauge, cas limites du modèle des phrases d'état.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class HistoryJQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val min = 60_000L

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme(darkTheme = dark) { Surface { content() } } }
        composeRule.waitForIdle()
    }

    private fun session(
        id: Long,
        sport: Sport,
        durationMin: Int,
        actualMin: Int,
        name: String?,
        status: SessionStatus = SessionStatus.DONE
    ): SessionEntity {
        val start = Instant.parse("2026-11-28T08:30:00Z").toEpochMilli() - id * 86_400_000L
        return LiveFixtures.session(id = id, status = status, startedAt = start, durationMin = durationMin).copy(
            sport = sport,
            plannedStartAt = start,
            endedAt = start + actualMin * min,
            origin = if (name != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
            originName = name,
            targetCarbsGph = 90.0,
            startedAt = start.takeIf { status != SessionStatus.PLANNED }
        )
    }

    private fun track(totalMl: Double, carbs: Double, sodium: Double) = HydrationTrack(
        150.0, 10.0, true, false, emptyList(), totalMl, 500.0, 83.0, carbs, sodium, emptyList(), emptyList(), 3
    )

    /**
     * Ultra de 16 h, plus courte que prévu, nom de 40 caractères, milliers partout, tous les symptômes, note longue ;
     * prises nommées [intakeLabel].
     */
    private fun ultra(intakeLabel: String = "Gel"): SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(1, Sport.TRAIL, 960, 700, "Ultra des cols du Vercors, boucle nord 2"),
            emptyList(),
            (1..6).map { i ->
                LiveFixtures.intake(
                    i.toLong(),
                    i * 90,
                    if (i % 2 == 0) IntakeStatus.TAKEN else IntakeStatus.MISSED,
                    label = intakeLabel,
                    carbs = 240.0
                )
            },
            FeedbackEntity(
                1,
                effort = 5,
                form = 1,
                digestion = 4,
                symptoms = Symptom.entries.toSet(),
                comment = "Chaleur extrême à 42 °C dans la dernière montée, impossible d'avaler quoi que ce soit",
                createdAt = 0
            )
        ),
        track(totalMl = 12_000.0, carbs = 300.0, sodium = 9_600.0)
    )

    /** Séance sans boisson : eau et sodium « à la soif ». */
    private val byThirst: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(2, Sport.RUNNING, 60, 60, null),
            emptyList(),
            listOf(LiveFixtures.intake(10, 30, IntakeStatus.TAKEN, sessionId = 2)),
            null
        ),
        null
    )

    private val notStarted: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(3, Sport.CYCLING, 300, 300, "Sortie longue des cols du Vercors en vélo", SessionStatus.PLANNED),
            emptyList(),
            emptyList(),
            null
        ),
        null
    )

    private val abandoned: SessionRecord = HistoryModel.recordOf(
        SessionDetails(
            session(4, Sport.CYCLING, 120, 60, null, SessionStatus.ABANDONED),
            emptyList(),
            listOf(LiveFixtures.intake(20, 20, IntakeStatus.TAKEN, sessionId = 4)),
            null
        ),
        track(totalMl = 1_000.0, carbs = 0.0, sodium = 500.0)
    )

    // --- Textes entiers à 200 % (police réelle) ---

    /** Défauts de mise en page de chaque texte affiché (même règle que `ThemeJTextOverflowQaTest`). */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val value = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: value
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until value.length && value[end - 1].isLetterOrDigit() &&
                        value[end].isLetterOrDigit()
                    ) {
                        add("« $label » : coupé « ${value.substring(0, end)}|${value.substring(end)} »")
                    }
                }
            }
        }
    }

    private fun assertNoDefect(screen: String) {
        val defects = textDefects()
        assertTrue("$screen, textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    @Test
    fun `list at 200 percent keeps every text whole, long names and thousands`() {
        show {
            HistoryContent(
                HistoryUi(
                    loading = false,
                    filters = HistoryFilters(period = HistoryPeriod.QUARTER),
                    records = listOf(ultra(), byThirst, notStarted)
                )
            )
        }
        assertNoDefect("liste")
    }

    @Test
    @Ignore("BUG-123 : pastille « Interrompue » coupée « Interrompu|e » à 200 % dans la ligne de la liste")
    fun `list at 200 percent keeps the interrupted pill whole`() {
        show { HistoryContent(HistoryUi(loading = false, records = listOf(abandoned))) }
        assertNoDefect("liste, séance interrompue")
    }

    @Test
    fun `filters without result at 200 percent keep every text whole`() {
        show(dark = true) {
            HistoryContent(HistoryUi(loading = false, filters = HistoryFilters(Sport.TRAIL, HistoryPeriod.WEEK)))
        }
        assertNoDefect("filtres sans résultat")
    }

    @Test
    fun `ultra record at 200 percent keeps every text whole`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = ultra())) }
        assertNoDefect("fiche ultra")
    }

    @Test
    @Ignore(
        "BUG-124 : nom de prise coupé au milieu d'un mot à 200 % (« Barre amand|e »), pastille « Marquer pris » à droite"
    )
    fun `record at 200 percent keeps a two word intake name whole`() {
        val label = "Barre amande"
        show { SessionRecordContent(SessionRecordUi(loading = false, record = ultra(label))) }
        assertNoDefect("fiche, prise au nom long")
    }

    @Test
    fun `by thirst record at 200 percent keeps every text whole`() {
        show(dark = true) { SessionRecordContent(SessionRecordUi(loading = false, record = byThirst)) }
        assertNoDefect("fiche à la soif")
    }

    @Test
    fun `abandoned record at 200 percent keeps every text whole`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = abandoned)) }
        assertNoDefect("fiche interrompue")
    }

    @Test
    fun `not started record at 200 percent keeps every text whole`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = notStarted)) }
        assertNoDefect("fiche pas démarrée")
    }

    @Test
    fun `replan panel at 200 percent keeps every text whole`() {
        show(dark = true) {
            SessionRecordContent(
                SessionRecordUi(loading = false, record = notStarted),
                replan = ReplanUi(
                    form = ReplanForm(ReplanDay.OTHER, "2026-12-24", "05:30"),
                    today = LocalDate.of(2026, 12, 1)
                )
            )
        }
        assertNoDefect("replanification")
    }

    // --- CA4 et CA3 : mise en page ---

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi", fontScale = 1.0f)
    fun `CA4 the three gauges are entirely visible without scrolling at 360 x 780`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = ultra())) }
        val screen = composeRule.onRoot().getBoundsInRoot()
        listOf(R.string.nutrient_name_carbs, R.string.nutrient_name_water, R.string.nutrient_name_sodium).forEach {
            val bounds = composeRule.onNode(hasContentDescription("${text(it)} :", substring = true)).getBoundsInRoot()
            assertTrue("${text(it)} : bas ${bounds.bottom} > ${screen.bottom}", bounds.bottom <= screen.bottom)
            assertTrue("${text(it)} : haut ${bounds.top}", bounds.top >= screen.top)
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi", fontScale = 1.0f)
    fun `CA3 the last row ends above the floating bar`() {
        val clearance = 120.dp
        val records = (1L..8L).map { id ->
            HistoryModel.recordOf(
                SessionDetails(
                    session(id, Sport.CYCLING, 90, 90, "Sortie $id"),
                    emptyList(),
                    listOf(LiveFixtures.intake(100 + id, 30, IntakeStatus.TAKEN, sessionId = id)),
                    null
                ),
                null
            )
        }
        composeRule.setContent {
            FuelTheme {
                CompositionLocalProvider(LocalBottomBarClearance provides clearance) {
                    HistoryContent(HistoryUi(loading = false, records = records))
                }
            }
        }
        // Titre, filtres, puis les 8 lignes : la dernière est l'élément 9.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(9)
        composeRule.waitForIdle()
        val screen = composeRule.onRoot().getBoundsInRoot()
        val last = composeRule.onNode(hasText("Sortie 8")).getBoundsInRoot()
        assertTrue(
            "dernière ligne (bas ${last.bottom}) sous la barre (${screen.bottom - clearance})",
            last.bottom <= screen.bottom - clearance
        )
    }

    private fun hasText(value: String) = androidx.compose.ui.test.hasText(value)

    // --- Contrastes AA (clair et sombre) ---

    private fun palettes(): List<Pair<String, FuelPalette>> {
        val found = mutableListOf<Pair<String, FuelPalette>>()
        composeRule.setContent {
            FuelTheme(darkTheme = false) { found += "clair" to LocalFuelPalette.current }
            FuelTheme(darkTheme = true) { found += "sombre" to LocalFuelPalette.current }
        }
        composeRule.waitForIdle()
        return found.distinctBy { it.first }
    }

    @Test
    fun `taken toggle and mark taken pill keep AA text contrast, light and dark`() {
        palettes().forEach { (name, p) ->
            val taken = WcagContrast.ratio(p.inTarget, p.inTargetContainer)
            val mark = WcagContrast.ratio(p.onContainerAccent, p.primaryContainer)
            assertTrue("$name : « Pris » $taken", taken >= WcagContrast.TEXT_AA)
            assertTrue("$name : « Marquer pris » $mark", mark >= WcagContrast.TEXT_AA)
        }
    }

    @Test
    fun `mini gauge arrow is visible on the colored flower for below, as planned and above, light and dark`() {
        palettes().forEach { (name, p) ->
            listOf(GaugeState.Below, GaugeState.InTarget, GaugeState.Above).forEach { state ->
                val ratio = WcagContrast.ratio(p.gaugeFillText, stateColor(p, state))
                assertTrue("$name, $state : $ratio", ratio >= WcagContrast.NON_TEXT_AA)
            }
        }
    }

    // --- Cas limites du modèle ---

    @Test
    fun `negative, NaN and huge values never break the comparison`() {
        val tolerance = EngineParameters.DEFAULT.composition.inRangeTolerance
        val nan = RecordComparisonModel.compare(
            Nutrient.CARBS,
            NutrientRecord(Double.NaN, 0.0, 0.0),
            tolerance,
            tolerance
        )
        assertEquals(PlanGap.NOT_PLANNED, nan.gap)
        val negative = RecordComparisonModel.compare(
            Nutrient.WATER,
            NutrientRecord(-5.0, -3.0, 0.0),
            tolerance,
            tolerance
        )
        assertEquals(PlanGap.NOT_PLANNED, negative.gap)
        val huge = RecordComparisonModel.compare(
            Nutrient.WATER,
            NutrientRecord(12_000.0, 9_000.0, 0.0),
            tolerance,
            tolerance
        )
        assertEquals(PlanGap.LESS, huge.gap)
        assertEquals(3_000.0, huge.amount, 0.0)
    }

    @Test
    fun `a tiny planned amount rounded to zero is treated as nothing planned`() {
        val tolerance = EngineParameters.DEFAULT.composition.inRangeTolerance
        // 4 mL prévus s'affichent « 0 » : le mot ne doit pas parler d'un écart à un plan invisible.
        val tiny = RecordComparisonModel.compare(Nutrient.WATER, NutrientRecord(4.0, 0.0, 0.0), tolerance, tolerance)
        assertEquals(PlanGap.NOT_PLANNED, tiny.gap)
        val offPlan = RecordComparisonModel.compare(
            Nutrient.WATER,
            NutrientRecord(4.0, 500.0, 0.0),
            tolerance,
            tolerance
        )
        assertEquals(PlanGap.OFF_PLAN, offPlan.gap)
        assertEquals(500.0, offPlan.amount, 0.0)
    }

    @Test
    fun `an abandoned session with water only shows gauges and the unknown end, never shorter`() {
        val comparison = RecordComparisonModel.of(abandoned)
        assertTrue(comparison.showsGauges)
        val summary = comparison.summary!!
        assertTrue(summary.unknownEnd)
        assertEquals(null, summary.shorter)
        assertFalse(summary.asPlanned && summary.gaps.isNotEmpty())
    }

    @Test
    fun `a not started record keeps both actions and the delete button, no gauges`() {
        show { SessionRecordContent(SessionRecordUi(loading = false, record = notStarted)) }
        composeRule.onNode(hasText(text(R.string.record_mark_done))).assertExists()
        composeRule.onNode(hasText(text(R.string.replan_action))).assertExists()
        composeRule.onNode(hasContentDescription(text(R.string.replan_action_for, notStarted.session.originName!!)))
            .assertExists()
        composeRule.onNode(hasText(text(R.string.history_j_realized_on_planned))).assertDoesNotExist()
    }
}

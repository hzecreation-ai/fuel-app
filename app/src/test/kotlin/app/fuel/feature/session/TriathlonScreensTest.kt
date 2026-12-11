package app.fuel.feature.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.MultisportCalculation
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportConditions
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.MultisportRequest
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionRequest
import app.fuel.domain.TriathlonErrorLocation
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.toInput
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.session.SessionEngine
import app.fuel.ui.iconRes
import app.fuel.ui.labelRes
import app.fuel.ui.sessionSportLabel
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Écrans du triathlon (ticket 085-d1) sans ViewModel : saisie (format, enchaînement, transitions, météo une fois,
 * profil, erreurs situées, confirmation), résultat et détail (textes du PO), libellé et icône d'une séance enregistrée.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app = RuntimeEnvironment.getApplication()

    private fun text(id: Int, vararg args: Any) = app.getString(id, *args)

    /** Durée telle qu'affichée (espaces insécables). */
    private fun d(minutes: Int, wholeHours: Boolean = false) =
        SessionFormat.duration(app.resources, minutes.toDouble(), wholeHours)

    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")
    private val profile = UserProfile(ftpW = 230, weightKg = 70.0)

    private fun state(tri: TriathlonUi?, showErrors: Boolean = false) = NewSessionUiState(
        profile = profile,
        form = host,
        pristineForm = host,
        weatherAvailable = true,
        triathlon = tri,
        showErrors = showErrors
    )

    private fun showForm(state: NewSessionUiState, actions: TriathlonActions = TriathlonActions()) {
        composeRule.setContent {
            FuelTheme {
                SessionFormContent(
                    state = state,
                    onEdit = {},
                    onSport = {},
                    onCalculate = {},
                    onBack = {},
                    triathlonActions = actions
                )
            }
        }
    }

    private fun m(expanded: MultisportLeg? = null) =
        TriathlonForm().withFormat(TriathlonPreset.STANDARD, hasFtp = true).copy(expanded = expanded)

    private fun calculation(preset: TriathlonPreset, trainedGut: Boolean = false): MultisportCalculation {
        val request = TriathlonForm().withFormat(
            preset,
            hasFtp = true
        ).toRequest(host, profile.copy(trainedGut = trainedGut))!!
        return (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation
    }

    @Test
    fun `085-d4 - the sport group keeps its 4 tiles and gets a full width Triathlon tile`() {
        var entered = 0
        showForm(state(null), TriathlonActions(onSelect = { entered++ }))
        listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL, Sport.SWIMMING).forEach { sport ->
            composeRule.onNodeWithText(text(sport.labelRes())).assertIsEnabled()
        }
        composeRule.onNodeWithText(text(R.string.sport_cycling)).assertIsSelected()
        val tile = composeRule.onNode(hasText(text(R.string.sport_triathlon)))
        tile.performScrollTo().assertIsNotSelected().assertIsEnabled().assertHeightIsAtLeast(64.dp)
        // Pleine largeur : au moins la largeur des 4 tuiles réunies.
        val cycling = composeRule.onNodeWithText(text(R.string.sport_cycling)).fetchSemanticsNode().boundsInRoot
        val swimming = composeRule.onNodeWithText(text(R.string.sport_swimming)).fetchSemanticsNode().boundsInRoot
        val wide = tile.fetchSemanticsNode().boundsInRoot
        assertTrue("$wide", wide.width >= swimming.right - cycling.left - 1f)
        assertTrue("sous les sports", wide.top >= cycling.bottom)
        composeRule.onNode(hasText(text(R.string.session_triathlon_subtitle))).assertIsDisplayed()
        // Aucune aide de verrou pour une nouvelle séance.
        composeRule.onAllNodesWithText(text(R.string.session_triathlon_locked_to_multi)).assertCountEquals(0)
        tile.performClick()
        assertEquals(1, entered)
    }

    @Test
    fun `085-d4 - a triathlon selects its tile, not the sport, and has no water venue`() {
        showForm(state(TriathlonUi()))
        composeRule.onNode(hasText(text(R.string.sport_triathlon))).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.sport_cycling)).assertIsNotSelected().assertIsEnabled()
        composeRule.onAllNodesWithText(text(R.string.session_triathlon_locked_to_single)).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `085-d4 - at 200 percent on 360 dp - sports on 2 rows, Triathlon on a 3rd, subtitle under its title`() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme {
                    SessionFormContent(state = state(null), onEdit = {}, onSport = {}, onCalculate = {}, onBack = {})
                }
            }
        }
        fun bounds(label: String) = composeRule.onNodeWithText(
            label,
            useUnmergedTree = true
        ).performScrollTo().fetchSemanticsNode().boundsInRoot
        val cycling = bounds(text(R.string.sport_cycling))
        val trail = bounds(text(R.string.sport_trail))
        val title = bounds(text(R.string.sport_triathlon))
        val subtitle = bounds(text(R.string.session_triathlon_subtitle))
        assertTrue("sports sur 2 rangées", trail.top >= cycling.bottom)
        assertTrue("Triathlon en 3e rangée", title.top >= trail.bottom)
        assertTrue("sous-titre sous « Triathlon »", subtitle.top >= title.bottom)
    }

    @Test
    fun `085-d4 - editing a single session disables the Triathlon tile with its help`() {
        showForm(state(null).copy(edit = SessionEditUi(sessionId = 7)))
        composeRule.onNode(hasText(text(R.string.sport_triathlon))).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.sport_running)).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.session_triathlon_locked_to_multi)).assertIsDisplayed()
    }

    @Test
    fun `085-d4 - editing a triathlon disables the sport tiles with its help`() {
        showForm(state(TriathlonUi(form = m())).copy(edit = SessionEditUi(sessionId = 7)))
        listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL, Sport.SWIMMING).forEach { sport ->
            composeRule.onAllNodes(hasText(text(sport.labelRes())) and isSelectable())[0].assertIsNotEnabled()
        }
        composeRule.onNode(hasText(text(R.string.sport_triathlon))).assertIsEnabled().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.session_triathlon_locked_to_single)).assertIsDisplayed()
    }

    @Test
    fun `no format at opening - formats S M L XXL Libre, help, no chain, Triathlon tile selected`() {
        showForm(state(TriathlonUi()))
        listOf(
            R.string.session_tri_format_s,
            R.string.session_tri_format_m,
            R.string.session_tri_format_l,
            R.string.session_tri_format_xxl,
            R.string.session_tri_format_free
        ).forEach {
            composeRule.onNodeWithText(text(it)).assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithText(text(R.string.session_tri_format_none_help)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.session_tri_chain)).assertCountEquals(0)
        composeRule.onNode(hasText(text(R.string.sport_triathlon))).assertIsSelected()
    }

    @Test
    fun `calculate without format shows the format error`() {
        showForm(state(TriathlonUi(formatMissing = true)))
        composeRule.onNodeWithText(text(R.string.session_tri_format_required)).assertIsDisplayed()
    }

    @Test
    fun `M - summary, chain in fixed order, total, weather once, profile line`() {
        var chosen: TriathlonPreset? = TriathlonPreset.SPRINT
        showForm(state(TriathlonUi(form = m())), TriathlonActions(onFormat = { chosen = it }))
        composeRule.onNodeWithText(text(R.string.session_tri_format_m)).assertIsSelected()
        composeRule.onNodeWithText("Olympique · 1,5 km · 40 km · 10 km · environ ${d(165)}").assertExists()
        composeRule.onNodeWithText(text(R.string.session_tri_format_preset_help)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_tri_total, d(165))).performScrollTo().assertExists()
        val titles = listOf(
            R.string.session_tri_swim,
            R.string.session_tri_t1,
            R.string.session_tri_bike,
            R.string.session_tri_t2,
            R.string.session_tri_run
        ).map { text(it) }
        val tops = titles.map { title ->
            // Le dernier : « Natation », « Vélo », « Course à pied » sont aussi des tuiles du groupe Sport (085-d4).
            composeRule.onAllNodesWithText(
                title,
                useUnmergedTree = true
            ).onLast().performScrollTo().fetchSemanticsNode().boundsInRoot.top
        }
        assertEquals(tops.sorted(), tops)
        composeRule.onNodeWithText("${d(32)} · 1,5 km · Compétition", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("${d(75)} · 40 km · IF 0,85", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.session_tri_weather)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.session_weather)).assertCountEquals(0)
        composeRule.onNodeWithText(
            "70 kg · sudation moyenne · intestin non entraîné",
            useUnmergedTree = true
        ).assertExists()

        composeRule.onNodeWithText(text(R.string.session_tri_format_free)).performScrollTo().performClick()
        assertEquals(null, chosen)
    }

    @Test
    fun `sport rows are at least 64 dp and toggle, transitions have 48 dp steppers`() {
        var toggled: MultisportLeg? = null
        var transition: Pair<MultisportLeg, Int>? = null
        showForm(
            state(TriathlonUi(form = m())),
            TriathlonActions(onToggle = {
                toggled = it
            }, onTransition = { leg, minutes -> transition = leg to minutes })
        )
        val swim = composeRule.onNode(hasContentDescription(text(R.string.session_tri_swim), substring = true))
        swim.performScrollTo().assertHeightIsAtLeast(64.dp)
        swim.performClick()
        assertEquals(MultisportLeg.SWIM, toggled)
        val longer = text(R.string.session_tri_transition_increase, "T1")
        composeRule.onNodeWithContentDescription(longer).performScrollTo()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(MultisportLeg.T1 to 5, transition)
        composeRule.onNodeWithContentDescription(text(R.string.session_tri_transition_decrease, "T2")).assertIsEnabled()
    }

    @Test
    fun `a transition at its bound disables the button and shows the bounds`() {
        showForm(state(TriathlonUi(form = m().withTransition(MultisportLeg.T1, 1))))
        composeRule.onNodeWithContentDescription(text(R.string.session_tri_transition_decrease, "T1")).performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNode(
            hasText(text(R.string.session_tri_transition_bounds, 1, 30), substring = true),
            useUnmergedTree = true
        )
            .assertExists()
    }

    @Test
    fun `open swim leg has duration, distance and intensity only, never water fields`() {
        showForm(state(TriathlonUi(form = m(expanded = MultisportLeg.SWIM))))
        composeRule.onNodeWithText(text(R.string.session_tri_swim_help)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.session_tri_distance_help), substring = true)[0].assertExists()
        composeRule.onAllNodesWithText(text(R.string.session_water_temperature)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.session_mode_if)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.session_mode_level)).performScrollTo().assertIsSelected()
    }

    @Test
    fun `open bike leg offers the cycling modes with the profile FTP`() {
        showForm(state(TriathlonUi(form = m(expanded = MultisportLeg.BIKE))))
        composeRule.onNodeWithText(text(R.string.session_mode_if)).performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.session_mode_power)).assertExists()
        composeRule.onNode(hasText(text(R.string.session_ftp_used, 230)), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `an engine error is written under its field and other legs say to fix`() {
        val form = m(expanded = MultisportLeg.BIKE)
        val error = InputError.INTENSITY_FACTOR_OUT_OF_RANGE
        val errors = TriathlonErrorLocation(
            byLeg = mapOf(
                MultisportLeg.BIKE to listOf(error),
                MultisportLeg.RUN to listOf(InputError.DURATION_NOT_POSITIVE)
            ),
            shared = emptyList(),
            unlocated = emptyList()
        )
        showForm(state(TriathlonUi(form = form, errors = errors), showErrors = true))
        composeRule.onNode(hasText(error.text(app.resources)), useUnmergedTree = true).performScrollTo().assertExists()
        composeRule.onNode(hasContentDescription(text(R.string.session_tri_run), substring = true))
            .performScrollTo()
        val toFix = composeRule.onAllNodesWithText(text(R.string.session_tri_segment_error), useUnmergedTree = true)
        assertTrue("vélo et course à corriger", toFix.fetchSemanticsNodes().size >= 2)
    }

    @Test
    fun `replace dialog uses the PO text`() {
        showForm(state(TriathlonUi(form = m(), replaceTarget = TriathlonPreset.FULL)))
        composeRule.onNodeWithText(text(R.string.session_tri_replace_title, "XXL")).assertIsDisplayed()
        composeRule.onNodeWithText(
            "Tes durées, distances, transitions et intensités seront remplacées par celles du format XXL. La météo ne change pas."
        ).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_tri_replace_confirm)).assertIsDisplayed()
    }

    private fun showResult(
        calculation: MultisportCalculation,
        saveStatus: SaveStatus = SaveStatus.NEW,
        onCompose: (() -> Unit)? = null
    ) {
        composeRule.setContent {
            FuelTheme {
                TriathlonResultContent(
                    calculation = calculation,
                    saveStatus = saveStatus,
                    saving = false,
                    onBack = {},
                    onDetail = {},
                    onSave = {},
                    onEditParameters = {},
                    startAtMillis = null,
                    onCompose = onCompose
                )
            }
        }
    }

    @Test
    fun `M result - header, totals, catch-up, run window, snack before the start, no companion`() {
        showResult(calculation(TriathlonPreset.STANDARD))
        composeRule.onNodeWithText("Triathlon M").assertExists()
        composeRule.onNodeWithText("Triathlon · M · ${d(165)}").assertExists()
        composeRule.onNodeWithText(text(R.string.result_tri_totals_title), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.result_tri_nothing_in_swim), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(
            "Dont 1,4 g reportés de la natation, répartis sur tout le vélo.",
            useUnmergedTree = true
        )
            .assertExists()
        composeRule.onNodeWithText(
            "Pas de glucides les 10 premières ni les 15 dernières minutes.",
            useUnmergedTree = true
        )
            .assertExists()
        composeRule.onNodeWithText("Entre 1 h et 15 min avant le départ", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithText(text(R.string.schedule_companion_card)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.home_compose)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.result_advice_before)).assertCountEquals(1)
    }

    @Test
    fun `S result - short format on the bike, run without carbs with its water, sodium and PO text`() {
        val c = calculation(TriathlonPreset.SPRINT)
        showResult(c)
        composeRule.onNodeWithText(
            "Triathlon court (${d(150, wholeHours = true)} ou moins) : entre 30 et 60 g de glucides par heure.",
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithText(
            "Course de 30 min ou moins dans un triathlon court : pas de glucides. " +
                "L'eau indiquée est un repère : bois selon ta soif, sans te forcer.",
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.result_tri_no_carbs_pill), useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithText(text(R.string.result_tri_nothing_to_take), useUnmergedTree = true)
            .assertCountEquals(0)
        val run = c.segment(MultisportLeg.RUN)!!.result.hydration.values
        composeRule.onNodeWithText(
            text(R.string.result_j_total, SessionFormat.number(run.waterTotalMl), text(R.string.result_j_unit_ml)),
            useUnmergedTree = true
        ).assertExists()
    }

    /**
     * Ticket 124 (moteur v12) : marge de 2 % partagée sur tout le triathlon. L'eau des cartes du vélo et de la course
     * est celle rendue par le moteur (aucun calcul dans l'appli), plus haute que celle du segment calculé seul ; un L à
     * l'air par défaut n'est plus averti.
     */
    @Test
    fun `L result - bike and run cards show the engine v12 water of the shared margin, no loss warning`() {
        val c = calculation(TriathlonPreset.HALF)
        assertEquals(emptyList<WarningCode>(), c.result.hydrationWarnings)
        showResult(c)
        val input = c.request.toInput()
        for ((leg, segmentInput) in listOf(MultisportLeg.BIKE to input.bike, MultisportLeg.RUN to input.run)) {
            val shown = c.segment(leg)!!.result.hydration.values
            val alone = (SessionEngine().calculate(segmentInput) as EngineResult.Success).value.hydration.values
            assertTrue("$leg : ${shown.waterTotalMl} / ${alone.waterTotalMl}", shown.waterTotalMl > alone.waterTotalMl)
            composeRule.onNodeWithText(
                text(
                    R.string.result_j_total,
                    SessionFormat.number(shown.waterTotalMl),
                    text(R.string.result_j_unit_ml)
                ),
                useUnmergedTree = true
            ).assertExists()
        }
        composeRule.onAllNodesWithText(
            text(R.string.engine_warning_expected_loss_above_target_triathlon, "2"),
            useUnmergedTree = true
        ).assertCountEquals(0)
    }

    @Test
    fun `XXL untrained result - run cap sentence, detail names the triathlon run cap`() {
        val c = calculation(TriathlonPreset.FULL)
        showResult(c)
        composeRule.onNodeWithText(text(R.string.result_tri_run_cap, "60"), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.result_capped_caption, "60"), useUnmergedTree = true).assertExists()
    }

    /** Ticket 123, revue du PO du 10/12/2026 : texte propre au triathlon, une fois ; la séance simple garde le sien. */
    @Test
    fun `XXL result - cumulative loss warning uses the triathlon text once, never the simple session one`() {
        val c = calculation(TriathlonPreset.FULL)
        assertEquals(listOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET), c.result.hydrationWarnings)
        showResult(c)
        val triathlon = "Même en suivant ces repères, tu perdras probablement plus de 2 % de ton poids sur tout " +
            "le triathlon : tu ne bois ni en nageant ni dans les transitions. Ne te force pas à boire plus pour " +
            "compenser : bois selon ta soif. Ralentis si tu te sens mal, surtout à la chaleur."
        assertEquals(triathlon, text(R.string.engine_warning_expected_loss_above_target_triathlon, "2"))
        composeRule.onAllNodesWithText(triathlon, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithText(
            text(R.string.engine_warning_expected_loss_above_target, "2"),
            useUnmergedTree = true
        ).assertCountEquals(0)
        // La séance simple garde son texte ; seul le résultat du triathlon prend le nouveau.
        assertEquals(
            R.string.engine_warning_expected_loss_above_target,
            WarningCode.EXPECTED_LOSS_ABOVE_TARGET.textRes()
        )
        assertEquals(
            "Même en suivant ces conseils, tu perdras probablement plus de 2 % de ton poids. " +
                "Ralentis si tu te sens mal.",
            WarningCode.EXPECTED_LOSS_ABOVE_TARGET.text(app.resources)
        )
        assertEquals(null, TriathlonResultModel.warningTextRes(WarningCode.HEAT_STRESS))
    }

    @Test
    fun `75 min or less - no carbs at the top with the PO text, water followed per segment`() {
        val request = MultisportRequest(
            swim = SessionRequest(
                Sport.SWIMMING,
                IntensityMode.LEVEL,
                durationMinutes = 10.0,
                level = IntensityLevel.RACE
            ),
            t1Minutes = 2.0,
            bike = SessionRequest(
                Sport.CYCLING,
                IntensityMode.LEVEL,
                durationMinutes = 35.0,
                level = IntensityLevel.RACE
            ),
            t2Minutes = 2.0,
            run = SessionRequest(
                Sport.RUNNING,
                IntensityMode.LEVEL,
                durationMinutes = 20.0,
                level = IntensityLevel.RACE
            ),
            conditions = MultisportConditions(bodyMassKg = 70.0)
        )
        showResult((MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation)
        val limit = d(75, wholeHours = true)
        composeRule.onNodeWithText(
            "Triathlon de $limit ou moins : aucune prise de glucides n'est prévue pendant l'effort. " +
                "Mange bien avant et récupère après. Pour l'eau, suis le repère de chaque segment, selon ta soif.",
            useUnmergedTree = true
        ).assertExists()
        // Eau prévue : « Pas de glucides » en tête et le total, somme des cartes, reste montré.
        composeRule.onAllNodesWithText(text(R.string.result_tri_no_carbs_pill), useUnmergedTree = true)
            .assertCountEquals(3)
        composeRule.onNodeWithText(text(R.string.result_tri_totals_title), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `detail - one section per sport leg then the whole triathlon`() {
        composeRule.setContent { FuelTheme { TriathlonDetailContent(calculation(TriathlonPreset.FULL), onBack = {}) } }
        composeRule.onNodeWithText(
            text(R.string.detail_tri_section_leg, text(R.string.session_tri_bike))
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.detail_tri_section_leg, text(R.string.session_tri_run))).assertExists()
        composeRule.onNodeWithText(
            text(R.string.detail_cap_origin_tri_run, "60", "90"),
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.detail_tri_section_total)).performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.detail_tri_catch_up), useUnmergedTree = true).assertExists()
        composeRule.onNode(hasText("non atteint ici", substring = true), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.detail_tri_swim_need_note), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a saved triathlon is labelled Triathlon M with its own icon, never cycling`() {
        val entity = calculation(TriathlonPreset.STANDARD).toSessionEntity(0L, WeatherSource.NONE)
        assertEquals("Triathlon · M", sessionSportLabel(app.resources, entity))
        assertEquals(R.drawable.ic_sport_triathlon, entity.iconRes())
        assertEquals("Triathlon · M · 2 h 45", text(R.string.history_tri_line, "M", "2 h 45"))
        val free = entity.copy(inputsJson = entity.inputsJson.replace("\"preset\":\"STANDARD\",", ""))
        assertTrue(sessionSportLabel(app.resources, free).startsWith("Triathlon"))
    }

    /** Ticket 085-d2 : triathlon enregistré avec des glucides, « Composer le ravito » ouvre le ravito par segment. */
    @Test
    fun `saved M result offers Composer le ravito`() {
        var composed = false
        showResult(calculation(TriathlonPreset.STANDARD), SaveStatus.SAVED, onCompose = { composed = true })
        composeRule.onNodeWithText(text(R.string.home_compose)).performClick()
        assertTrue(composed)
        composeRule.onNodeWithText(text(R.string.result_saved)).assertExists()
    }
}

package app.fuel.feature.history

import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 034 : échelles du ressenti, libellés et émoticônes de chaque niveau, affichage des anciens ressentis. */
class FeedbackScalesTest {
    @Test
    fun `effort and form have 5 levels, digestion 4, each with its own label and icon`() {
        assertEquals(listOf(1, 2, 3, 4, 5), FeedbackScale.EFFORT.levels)
        assertEquals(listOf(1, 2, 3, 4, 5), FeedbackScale.FORM.levels)
        assertEquals(listOf(1, 2, 3, 4), FeedbackScale.DIGESTION.levels)
        FeedbackScale.entries.forEach { scale ->
            val labels = scale.levels.map { scale.labelRes(it) }
            val icons = scale.levels.map { scale.iconRes(it) }
            assertTrue("$scale : libellés", labels.all { it != null } && labels.toSet().size == labels.size)
            assertTrue("$scale : émoticônes", icons.all { it != null } && icons.toSet().size == icons.size)
        }
        // Effort et forme ne partagent aucune émoticône ; la digestion reprend celles de la forme (ticket 042).
        val effortAndForm = listOf(FeedbackScale.EFFORT, FeedbackScale.FORM).flatMap { s ->
            s.levels.map { s.iconRes(it) }
        }
        assertEquals(effortAndForm.size, effortAndForm.toSet().size)
        val formIcons = FeedbackScale.FORM.levels.map { FeedbackScale.FORM.iconRes(it) }.toSet()
        assertTrue(FeedbackScale.DIGESTION.levels.all { FeedbackScale.DIGESTION.iconRes(it) in formIcons })
    }

    @Test
    fun `levels follow the owner's decision`() {
        assertEquals(
            listOf(R.string.effort_1, R.string.effort_2, R.string.effort_3, R.string.effort_4, R.string.effort_5),
            FeedbackScale.EFFORT.levels.map { FeedbackScale.EFFORT.labelRes(it) }
        )
        assertEquals(R.string.form_3, FeedbackScale.FORM.labelRes(3))
        assertEquals(R.string.digestion_4, FeedbackScale.DIGESTION.labelRes(4))
        assertEquals(R.drawable.ic_feeling_effort_5, FeedbackScale.EFFORT.iconRes(5))
        // Ticket 042 : la digestion reprend les visages de la forme, de serein à mal en point.
        assertEquals(
            listOf(
                R.drawable.ic_feeling_form_4,
                R.drawable.ic_feeling_form_3,
                R.drawable.ic_feeling_form_2,
                R.drawable.ic_feeling_form_1
            ),
            FeedbackScale.DIGESTION.levels.map { FeedbackScale.DIGESTION.iconRes(it) }
        )
        assertNull(FeedbackScale.DIGESTION.iconRes(5))
        // Repères : effort et forme seulement.
        assertEquals(R.string.effort_hint_3, FeedbackScale.EFFORT.hintRes(3))
        assertEquals(R.string.form_hint_1, FeedbackScale.FORM.hintRes(1))
        assertNull(FeedbackScale.DIGESTION.hintRes(2))
        assertNull(FeedbackScale.EFFORT.hintRes(null))
    }

    @Test
    fun `values outside a scale have neither label nor icon`() {
        listOf(null, 0, 6, -1).forEach { value ->
            assertNull(FeedbackScale.EFFORT.labelRes(value))
            assertNull(FeedbackScale.FORM.iconRes(value))
        }
        assertNull(FeedbackScale.DIGESTION.labelRes(5))
        assertFalse(FeedbackScale.DIGESTION.accepts(5))
        assertTrue(FeedbackScale.DIGESTION.accepts(4))
        assertFalse(FeedbackScale.EFFORT.accepts(null))
    }

    @Test
    fun `a new feedback shows the three levels`() {
        val feedback = FeedbackEntity(1, effort = 4, form = 2, digestion = 1, createdAt = 0)
        assertEquals(
            listOf(
                FeelingDisplay.Level(FeedbackScale.EFFORT, 4),
                FeelingDisplay.Level(FeedbackScale.FORM, 2),
                FeelingDisplay.Level(FeedbackScale.DIGESTION, 1)
            ),
            FeelingDisplay.of(feedback)
        )
    }

    /** CA6 : énergie relue comme forme, effort « non noté », ancien confort « ancienne échelle ». */
    @Test
    fun `an old feedback shows its form, its old comfort and an unrated effort`() {
        val old = FeedbackEntity(1, form = 3, digestiveComfortLegacy = 4, createdAt = 0)
        assertEquals(
            listOf(
                FeelingDisplay.NotRated(FeedbackScale.EFFORT),
                FeelingDisplay.Level(FeedbackScale.FORM, 3),
                FeelingDisplay.LegacyComfort(4)
            ),
            FeelingDisplay.of(old)
        )
        assertEquals(R.string.comfort_4, legacyComfortLabelRes(4))
        // Nouvelle réponse prioritaire sur l'ancienne note ; valeurs abîmées jamais affichées comme un niveau.
        assertEquals(
            FeelingDisplay.Level(FeedbackScale.DIGESTION, 2),
            FeelingDisplay.of(old.copy(digestion = 2))[2]
        )
        assertEquals(
            listOf(
                FeelingDisplay.NotRated(FeedbackScale.EFFORT),
                FeelingDisplay.NotRated(FeedbackScale.FORM),
                FeelingDisplay.NotRated(FeedbackScale.DIGESTION)
            ),
            FeelingDisplay.of(FeedbackEntity(1, effort = 9, form = 0, digestiveComfortLegacy = 7, createdAt = 0))
        )
    }

    /** BUG-050 : une rangée si le mot le plus large tient, sinon deux rangées équilibrées, sinon liste verticale. */
    @Test
    fun `tile layout keeps every word whole`() {
        // 360 dp moins les marges d'écran : 328 dp ; 5 tuiles ⇒ (328 − 32) / 5 − 4 = 55,2 dp de texte.
        assertEquals(55.2f, TileLayout.textWidth(328f, 5), 0.01f)
        assertEquals(5, TileLayout.columnsFor(328f, widestWordDp = 50f, levelCount = 5))
        assertEquals(4, TileLayout.columnsFor(328f, widestWordDp = 50f, levelCount = 4))
        // Mot trop large pour une rangée : 3 + 2 ((328 − 16) / 3 − 4 = 100 dp) ou 2 + 2.
        assertEquals(3, TileLayout.columnsFor(328f, widestWordDp = 80f, levelCount = 5))
        assertEquals(2, TileLayout.columnsFor(328f, widestWordDp = 80f, levelCount = 4))
        // Plus large encore : liste verticale.
        assertNull(TileLayout.columnsFor(328f, widestWordDp = 120f, levelCount = 5))
        // Écran plus large : tout tient sur une rangée.
        assertEquals(5, TileLayout.columnsFor(600f, widestWordDp = 80f, levelCount = 5))
    }

    /** Ticket 072 (CA4) : au-delà de 130 % de police, colonne d'office, même si la place suffirait. */
    @Test
    fun `beyond 130 percent font size the choices always stack`() {
        assertEquals(false, TileLayout.stacks(1.0f))
        assertEquals(false, TileLayout.stacks(1.3f))
        assertEquals(true, TileLayout.stacks(1.5f))
        assertEquals(true, TileLayout.stacks(2.0f))
        // 1,3 : la disposition selon la place est gardée ; 2,0 : colonne même sur un écran large.
        assertEquals(5, TileLayout.columnsFor(600f, widestWordDp = 50f, levelCount = 5, fontScale = 1.3f))
        assertNull(TileLayout.columnsFor(600f, widestWordDp = 50f, levelCount = 5, fontScale = 2.0f))
        assertEquals(3, TileLayout.columnsFor(328f, widestWordDp = 80f, levelCount = 5, fontScale = 1.0f))
    }
}

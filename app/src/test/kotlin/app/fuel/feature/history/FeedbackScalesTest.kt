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
        // Aucune émoticône partagée entre deux questions.
        val all = FeedbackScale.entries.flatMap { s -> s.levels.map { s.iconRes(it) } }
        assertEquals(all.size, all.toSet().size)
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
        assertEquals(R.drawable.ic_feeling_digestion_1, FeedbackScale.DIGESTION.iconRes(1))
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
}

package app.fuel.feature.history

import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 104 : toucher la réponse déjà choisie la retire, toucher une autre la remplace ([FeedbackForm.choose]), sur
 * les trois questions ; le formulaire redevenu vide ne s'enregistre plus (comportement du 099).
 */
class FeedbackClearTest {
    @Test
    fun `choosing an answer selects it, another one replaces it, the same one clears it`() {
        FeedbackScale.entries.forEach { scale ->
            val (first, second) = scale.levels.take(2)
            val chosen = FeedbackForm().choose(scale, first)
            assertEquals("$scale choisi", first, chosen.valueOf(scale))

            val changed = chosen.choose(scale, second)
            assertEquals("$scale changé", second, changed.valueOf(scale))

            val cleared = changed.choose(scale, second)
            assertNull("$scale retiré", cleared.valueOf(scale))
            assertEquals("$scale : rien d'autre ne bouge", FeedbackForm(), cleared)

            assertEquals("$scale choisi de nouveau", second, cleared.choose(scale, second).valueOf(scale))
        }
    }

    @Test
    fun `clearing one question leaves the other answers untouched`() {
        val form =
            FeedbackForm(effort = 4, form = 2, digestion = 1, symptoms = setOf(Symptom.CRAMPS), comment = "Chaud")
        assertEquals(form.copy(form = null), form.choose(FeedbackScale.FORM, 2))
        assertEquals(form.copy(effort = null), form.choose(FeedbackScale.EFFORT, 4))
        assertEquals(form.copy(digestion = null), form.choose(FeedbackScale.DIGESTION, 1))
    }

    @Test
    fun `an out of range value never selects anything`() {
        val form = FeedbackForm(effort = 3)
        assertNull(form.choose(FeedbackScale.EFFORT, 6).effort)
        assertNull(FeedbackForm().choose(FeedbackScale.DIGESTION, 5).digestion)
    }

    @Test
    fun `removing the last answer makes the form unsavable again`() {
        val form = FeedbackForm().choose(FeedbackScale.EFFORT, 3)
        assertTrue(form.canSave)
        val empty = form.choose(FeedbackScale.EFFORT, 3)
        assertFalse(empty.hasAnswer)
        assertFalse(empty.canSave)
        assertNull(empty.toEntity(1, 0))
    }

    @Test
    fun `a symptom or a note keeps the form savable after an answer is removed`() {
        val withSymptom = FeedbackForm(effort = 3, symptoms = setOf(Symptom.NAUSEA)).choose(FeedbackScale.EFFORT, 3)
        assertTrue(withSymptom.canSave)
        assertEquals(
            FeedbackEntity(1, symptoms = setOf(Symptom.NAUSEA), createdAt = 0),
            withSymptom.toEntity(1, 0)
        )
    }

    /** Retirer la digestion garde l'ancien confort (hypothèse 1 du 099) : il n'est remplacé que par une réponse. */
    @Test
    fun `clearing the digestion keeps the legacy comfort`() {
        val form = FeedbackForm(form = 3, digestion = 2, legacyDigestiveComfort = 4)
        val cleared = form.choose(FeedbackScale.DIGESTION, 2)
        assertEquals(4, cleared.legacyDigestiveComfort)
        assertEquals(4, cleared.toEntity(1, 0)!!.digestiveComfortLegacy)
        assertNull(form.toEntity(1, 0)!!.digestiveComfortLegacy)
    }
}

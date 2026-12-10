package app.fuel.ui

import app.fuel.R
import app.fuel.engine.Sport
import app.fuel.feature.profile.SPORTS
import org.junit.Assert.assertEquals
import org.junit.Test

/** Correspondance unique sport → interface (ticket 083) : mêmes libellés, icônes, verbes et contenants qu'avant. */
class SportUiTest {
    @Test
    fun `label, icon and headline verb of each sport`() {
        assertEquals(
            listOf(
                Triple(R.string.sport_cycling, R.drawable.ic_sport_cycling, HeadlineVerb.RIDE),
                Triple(R.string.sport_running, R.drawable.ic_sport_running, HeadlineVerb.RUN),
                Triple(R.string.sport_trail, R.drawable.ic_sport_trail, HeadlineVerb.TRAIL),
                // Natation : icône originale du projet (ticket 084-j, maquette 084-a § 6), verbe « tu nages ».
                Triple(R.string.sport_swimming, R.drawable.ic_sport_swimming, HeadlineVerb.SWIM)
            ),
            Sport.entries.map { Triple(it.labelRes(), it.iconRes(), HeadlineVerb.of(it)) }
        )
    }

    @Test
    fun `unknown sport keeps the generic icon and verb`() {
        val unknown: Sport? = null
        assertEquals(R.drawable.ic_sport_other, unknown.iconRes())
        assertEquals(HeadlineVerb.TRAIN, HeadlineVerb.of(unknown))
    }

    @Test
    fun `bottles on the bike, flasks on foot, nothing in the water`() {
        val bottle = ContainerUi(
            reminderToFinish = R.string.reminder_text_bottle_to_finish,
            scheduleDone = R.string.schedule_hydration_bottle_done,
            timelineMarker = R.string.timeline_bottle_marker,
            timelineDetailDone = R.string.timeline_detail_bottle_done,
            timelinePlainWater = R.plurals.timeline_drink_bottles,
            timelineMix = R.plurals.timeline_drink_mix_bottles,
            name = R.string.container_bottle_name
        )
        val flask = ContainerUi(
            reminderToFinish = R.string.reminder_text_flask_to_finish,
            scheduleDone = R.string.schedule_hydration_flask_done,
            timelineMarker = R.string.timeline_flask_marker,
            timelineDetailDone = R.string.timeline_detail_flask_done,
            timelinePlainWater = R.plurals.timeline_drink_flasks,
            timelineMix = R.plurals.timeline_drink_mix_flasks,
            name = R.string.container_flask_name
        )

        assertEquals(
            mapOf(Sport.CYCLING to bottle, Sport.RUNNING to flask, Sport.TRAIL to flask, Sport.SWIMMING to null),
            Sport.entries.associateWith { it.ui.container }
        )
    }

    /** Ticket 084-j (CA1, CA2) : fin du masquage D6, les listes de choix proposent tout le catalogue, dans son ordre. */
    @Test
    fun `sports offered by the choice lists are the whole catalogue, in order`() {
        assertEquals(listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL, Sport.SWIMMING), SPORTS)
        assertEquals(Sport.entries, SPORTS)
    }
}

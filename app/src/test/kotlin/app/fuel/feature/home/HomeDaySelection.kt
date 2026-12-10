package app.fuel.feature.home

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.R
import app.fuel.ui.components.WeekStripModel
import java.time.LocalDate
import org.robolectric.RuntimeEnvironment

/**
 * Ticket 082 : l'onglet Liste de « Mes séances » ne montre que le jour choisi (aujourd'hui par défaut). Les tests qui
 * vérifient une ligne d'un autre jour choisissent d'abord ce jour dans la bande de la semaine, en passant aux semaines
 * suivantes ou précédentes si besoin (au plus [MAX_WEEKS]).
 */
internal fun SemanticsNodeInteractionsProvider.selectHomeDay(date: LocalDate, today: LocalDate) {
    val matcher = hasContentDescription(WeekStripModel.spokenDate(date), substring = true) and hasClickAction()
    val app = RuntimeEnvironment.getApplication()
    val previous = app.getString(R.string.home_sessions_previous_week)
    val next = app.getString(R.string.home_sessions_next_week)
    // Sens le plus probable d'abord (selon aujourd'hui), puis l'autre : la semaine affichée peut déjà être ailleurs.
    val first = if (date.isBefore(today)) previous else next
    val second = if (first == previous) next else previous
    if (onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
        val found = (1..MAX_WEEKS).any {
            onNodeWithContentDescription(first).performScrollTo().performClick()
            onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        } || (1..MAX_WEEKS * 2).any {
            onNodeWithContentDescription(second).performScrollTo().performClick()
            onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
        check(found) { "jour introuvable dans la bande : $date" }
    }
    onNode(matcher).performScrollTo().performClick()
}

private const val MAX_WEEKS = 6

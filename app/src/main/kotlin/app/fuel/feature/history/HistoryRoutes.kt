package app.fuel.feature.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Onglet « Historique » relié à son ViewModel. */
@Composable
fun HistoryRoute(viewModel: HistoryViewModel, onOpen: (Long) -> Unit) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    HistoryContent(
        ui,
        HistoryActions(
            onSelectSport = viewModel::selectSport,
            onSelectPeriod = viewModel::selectPeriod,
            onOpen = onOpen
        )
    )
}

/** Fiche d'une séance reliée à son ViewModel ; [onDeleted] seulement si la suppression a eu lieu (BUG-039). */
@Composable
fun SessionRecordRoute(
    viewModel: SessionRecordViewModel,
    onBack: () -> Unit,
    onFeedback: () -> Unit,
    onDeleted: () -> Unit,
    onOpenLive: () -> Unit = {}
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    SessionRecordContent(
        ui,
        SessionRecordActions(
            onBack = onBack,
            onSetTaken = viewModel::setTaken,
            onMarkAllTaken = viewModel::markAllTaken,
            onRecordAsDone = viewModel::recordAsDone,
            onFeedback = onFeedback,
            onDelete = { viewModel.delete { deleted -> if (deleted) onDeleted() } },
            onOpenLive = onOpenLive
        )
    )
}

/**
 * Formulaire de ressenti relié à son ViewModel. [onExit] : après l'enregistrement, « Plus tard » / « Annuler » ou le
 * retour système (rien n'est enregistré, la séance reste).
 */
@Composable
fun FeedbackRoute(viewModel: FeedbackViewModel, afterSession: Boolean, onExit: () -> Unit) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    FeedbackContent(
        ui,
        afterSession,
        FeedbackActions(
            onEnergy = viewModel::setEnergy,
            onComfort = viewModel::setDigestiveComfort,
            onToggleSymptom = viewModel::toggle,
            onComment = viewModel::setComment,
            onSave = { viewModel.save(onExit) },
            onDismiss = onExit
        )
    )
}

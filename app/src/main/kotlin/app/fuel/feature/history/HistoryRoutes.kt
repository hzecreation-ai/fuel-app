package app.fuel.feature.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Onglet « Historique » relié à son ViewModel. */
@Composable
fun HistoryRoute(viewModel: HistoryViewModel, onOpen: (Long) -> Unit) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    HistoryContent(
        ui,
        HistoryActions(
            onSelectSport = viewModel::selectSport,
            onSelectTriathlon = viewModel::selectTriathlon,
            onSelectPeriod = viewModel::selectPeriod,
            onOpen = onOpen,
            onShowAll = {
                viewModel.selectSport(null)
                viewModel.selectPeriod(HistoryPeriod.ALL)
            }
        )
    )
}

/**
 * Fiche d'une séance reliée à son ViewModel ; [onDeleted] seulement si la suppression a eu lieu (BUG-039).
 * [onReplanned] : séance « Pas démarrée » replanifiée (ticket 053), avec le message à afficher.
 */
@Composable
fun SessionRecordRoute(
    viewModel: SessionRecordViewModel,
    onBack: () -> Unit,
    onFeedback: () -> Unit,
    onDeleted: () -> Unit,
    onOpenLive: () -> Unit = {},
    replanViewModel: ReplanViewModel? = null,
    onReplanned: (message: String) -> Unit = {}
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val replan = replanViewModel?.state?.collectAsStateWithLifecycle()?.value ?: ReplanUi()
    val resources = LocalResources.current
    val done = replan.done
    LaunchedEffect(done) {
        if (done != null && replanViewModel != null) {
            replanViewModel.consumeDone()
            onReplanned(replanDoneMessage(resources, done))
        }
    }
    SessionRecordContent(
        ui,
        SessionRecordActions(
            onBack = onBack,
            onSetTaken = viewModel::setTaken,
            onMarkAllTaken = viewModel::markAllTaken,
            onRecordAsDone = viewModel::recordAsDone,
            onFeedback = onFeedback,
            onDelete = { viewModel.delete { deleted -> if (deleted) onDeleted() } },
            onDeleteFeedback = viewModel::deleteFeedback,
            onOpenLive = onOpenLive
        ),
        replan = replan,
        replanActions = replanViewModel?.let { vm ->
            ReplanActions(
                onOpen = vm::open,
                onSelectDay = vm::selectDay,
                onPickDate = vm::pickDate,
                onTime = vm::setTime,
                onConfirm = vm::confirm,
                onDismiss = vm::dismiss,
                onConfirmScheduleReset = vm::confirmScheduleReset,
                onDismissScheduleReset = vm::dismissScheduleReset
            )
        } ?: ReplanActions()
    )
}

/**
 * Formulaire de ressenti relié à son ViewModel. [onExit] : après l'enregistrement, « Plus tard » / « Annuler » ou le
 * retour système (rien n'est enregistré, la séance reste).
 * Après la suppression du ressenti (ticket 106), [onExit] aussi : retour à la fiche, la séance reste.
 */
@Composable
fun FeedbackRoute(viewModel: FeedbackViewModel, afterSession: Boolean, onExit: () -> Unit) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    FeedbackContent(
        ui,
        afterSession,
        FeedbackActions(
            onSelect = viewModel::select,
            onToggleSymptom = viewModel::toggle,
            onComment = viewModel::setComment,
            onSave = { viewModel.save(onExit) },
            onDismiss = onExit,
            onDelete = { viewModel.deleteFeedback(onExit) }
        )
    )
}

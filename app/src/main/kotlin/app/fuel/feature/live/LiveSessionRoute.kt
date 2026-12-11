package app.fuel.feature.live

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/** Rafraîchissement du chrono et du compte à rebours. */
private const val TICK_MS = 1_000L

/** Écran « Séance en cours » relié à son ViewModel ; l'heure avance chaque seconde tant que l'écran est affiché. */
@Composable
fun LiveSessionRoute(
    viewModel: LiveSessionViewModel,
    onBack: () -> Unit,
    onOpenIntakes: () -> Unit,
    onCheckReminders: () -> Unit,
    onFinished: (Long) -> Unit,
    // Ticket 040 : « Démarrer » du mode « prête » (séance prévue ouverte depuis « lecture » de l'accueil).
    onStart: () -> Unit = {},
    // BUG-155 : « Annuler la séance » confirmé : la séance redevient prévue, retour à l'accueil.
    onCancelled: () -> Unit = onBack,
    // Ticket 084-g : carte accompagnateur (menu « ⋮ » d'une séance sans rappel).
    onCompanionCard: () -> Unit = {},
    clock: () -> Long
) {
    // Fond noir : icônes claires dans la barre d'état, rétablies en quittant l'écran.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { previous?.let { controller.isAppearanceLightStatusBars = it } }
    }
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val decision by viewModel.decision.collectAsStateWithLifecycle()
    val now by produceState(clock()) {
        while (true) {
            delay(TICK_MS - value % TICK_MS)
            value = clock()
        }
    }
    LiveSessionContent(
        ui = ui,
        nowMs = now,
        decision = decision,
        actions = LiveScreenActions(
            onTaken = viewModel::taken,
            onSkipped = viewModel::skipped,
            onUndo = viewModel::undo,
            onDecisionShown = viewModel::onDecisionShown,
            onPause = viewModel::pause,
            onResume = viewModel::resume,
            onFinish = { viewModel.finish(onFinished) },
            onOpenIntakes = onOpenIntakes,
            onCheckReminders = onCheckReminders,
            onBack = onBack,
            onStart = onStart,
            onCancel = { viewModel.cancel(onCancelled) },
            onCompanionCard = onCompanionCard,
            onNextSegment = viewModel::startNextSegment
        )
    )
}

package app.fuel.feature.live

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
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
    clock: () -> Long = System::currentTimeMillis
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
            onBack = onBack
        )
    )
}

/**
 * Fin de séance (TODO 016) : point d'entrée du formulaire de ressenti du ticket 016 (design 015, « Séance terminée »).
 * Le ticket 016 remplacera ce contenu (résumé, ressenti, « Enregistrer le ressenti » / « Plus tard ») ; la séance est
 * déjà `DONE`, rien n'est perdu si l'on quitte l'écran (SEC-11).
 */
@Composable
fun SessionDoneScreen(onBack: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                stringResource(R.string.done_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }
            )
            // TODO 016 : formulaire de ressenti (énergie, estomac, soif, crampes, note) et résumé prévu / réalisé.
            Text(stringResource(R.string.done_feedback_soon), style = MaterialTheme.typography.bodyLarge)
            Button(
                onClick = onBack,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.live_back_home)) }
        }
    }
}

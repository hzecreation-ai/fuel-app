package app.fuel.feature.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.feature.session.SessionFormat
import app.fuel.reminders.ReminderPlan
import app.fuel.reminders.SegmentTimeline
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.TABULAR_FIGURES

/** Étiquette de test du bloc « segment » d'un triathlon en cours. */
const val LIVE_TRI_SEGMENT_TAG = "live_tri_segment"

/** Étiquette de test du bouton qui démarre le segment suivant. */
const val LIVE_TRI_NEXT_TAG = "live_tri_next"

private const val MS_PER_MINUTE = 60_000.0

/**
 * Segment en cours d'un triathlon (ticket 085-e, ADR 014 § 4), sous le chrono : « Vélo · 0:23 sur 1 h 15 », le passage
 * automatique au segment suivant (« Puis T2 dans 0:52 »), « Aucun rappel pendant la natation » pour un segment sans
 * rappel, puis le bouton qui **nomme le segment qu'il démarre** (« Je pars en vélo », ≥ 48 dp, libellé = texte) ; aucun
 * bouton quand tous les segments sont confirmés. Aucune confirmation demandée : le passage reste automatique.
 */
@Composable
internal fun TriathlonSegmentBlock(
    timeline: SegmentTimeline,
    session: SessionEntity,
    nowMs: Long,
    onNextSegment: () -> Unit,
    palette: FuelPalette
) {
    val resources = LocalResources.current
    val state = TriathlonLiveModel.state(timeline, LiveSessionModel.elapsedMs(session, nowMs))
    val current = state.current
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
        modifier = Modifier.fillMaxWidth().testTag(LIVE_TRI_SEGMENT_TAG)
    ) {
        Text(
            stringResource(
                R.string.live_tri_segment,
                stringResource(TriathlonLiveModel.labelRes(current)),
                ReminderPlan.formatSessionTime(state.inSegmentMs),
                SessionFormat.duration(resources, current.durationMs / MS_PER_MINUTE)
            ),
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = palette.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        state.following?.let { following ->
            Text(
                stringResource(
                    R.string.live_tri_then,
                    stringResource(TriathlonLiveModel.labelRes(following)),
                    ReminderPlan.formatSessionTime(state.followingInMs)
                ),
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = palette.onSurfaceVariant
            )
        }
        TriathlonLiveModel.quietRes(current)?.let { quiet ->
            Text(stringResource(quiet), style = MaterialTheme.typography.bodyLarge, color = palette.onSurfaceVariant)
        }
        state.next?.let { next ->
            FuelButton(
                text = stringResource(TriathlonLiveModel.startLabelRes(next)),
                onClick = onNextSegment,
                variant = FuelButtonVariant.Tonal,
                size = FuelButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(LIVE_TRI_NEXT_TAG)
            )
        }
    }
}

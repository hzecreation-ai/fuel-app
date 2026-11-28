package app.fuel.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.feature.profile.CheckRow
import app.fuel.feature.profile.MainSportSection
import app.fuel.feature.profile.MeasurementsSection
import app.fuel.feature.profile.OtherSportsSection
import app.fuel.feature.profile.ProfileForm
import app.fuel.feature.profile.SweatSection

/** Accueil relié à son ViewModel. */
@Composable
fun OnboardingRoute(viewModel: OnboardingViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    OnboardingContent(
        state = state,
        actions = OnboardingActions(
            onDisclaimerChecked = viewModel::setDisclaimerChecked,
            onAcceptDisclaimer = viewModel::acceptDisclaimer,
            onMainSport = { sport -> viewModel.edit { it.withMainSport(sport) } },
            onToggleSport = { sport -> viewModel.edit { it.toggleSport(sport) } },
            onFtp = { text -> viewModel.edit { it.copy(ftpText = text) } },
            onWeight = { text -> viewModel.edit { it.copy(weightText = text) } },
            onSweat = { level -> viewModel.edit { it.copy(sweatProfile = level) } },
            onNext = viewModel::continueFromSport,
            onBack = viewModel::back,
            onFinish = { viewModel.finish() }
        )
    )
}

/** Actions de l'accueil (écran sans état, testable). */
data class OnboardingActions(
    val onDisclaimerChecked: (Boolean) -> Unit = {},
    val onAcceptDisclaimer: () -> Unit = {},
    val onMainSport: (Sport) -> Unit = {},
    val onToggleSport: (Sport) -> Unit = {},
    val onFtp: (String) -> Unit = {},
    val onWeight: (String) -> Unit = {},
    val onSweat: (SweatProfile) -> Unit = {},
    val onNext: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onFinish: () -> Unit = {}
)

@Composable
fun OnboardingContent(state: OnboardingUiState, actions: OnboardingActions) {
    val step = state.step
    if (step == null) {
        Surface(Modifier.fillMaxSize()) {}
        return
    }
    // Retour système à l'étape 3 : retour à l'étape 2 (BUG-004). Aux étapes 1 et 2, il quitte l'appli.
    BackHandler(enabled = step == OnboardingStep.DETAILS) { actions.onBack() }
    Scaffold(
        bottomBar = { OnboardingButtons(step, state, actions) }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            // Pas de compteur quand seule une nouvelle version de l'avertissement est demandée.
            if (!state.disclaimerOnly) {
                Text(
                    text = stringResource(R.string.onboarding_progress, step.ordinal + 1, OnboardingStep.entries.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when (step) {
                OnboardingStep.DISCLAIMER -> DisclaimerStep(state, actions)
                OnboardingStep.SPORT -> SportStep(state.form, actions)
                OnboardingStep.DETAILS -> DetailsStep(state.form, actions)
            }
        }
    }
}

@Composable
private fun StepTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier
            .padding(top = 8.dp, bottom = 12.dp)
            .semantics { heading() }
    )
}

@Composable
private fun DisclaimerStep(state: OnboardingUiState, actions: OnboardingActions) {
    StepTitle(stringResource(R.string.disclaimer_title))
    DisclaimerText()
    CheckRow(
        label = stringResource(R.string.disclaimer_checkbox),
        checked = state.disclaimerChecked,
        onCheckedChange = actions.onDisclaimerChecked
    )
}

@Composable
private fun SportStep(form: ProfileForm, actions: OnboardingActions) {
    StepTitle(stringResource(R.string.onboarding_sport_title))
    Text(stringResource(R.string.onboarding_sport_intro), style = MaterialTheme.typography.bodyLarge)
    MainSportSection(selected = form.mainSport, onSelect = actions.onMainSport)
    if (form.mainSport != null) OtherSportsSection(form, actions.onToggleSport)
}

@Composable
private fun DetailsStep(form: ProfileForm, actions: OnboardingActions) {
    StepTitle(stringResource(R.string.onboarding_details_title))
    Text(stringResource(R.string.onboarding_details_intro), style = MaterialTheme.typography.bodyLarge)
    MeasurementsSection(form, onFtpChange = actions.onFtp, onWeightChange = actions.onWeight)
    SweatSection(selected = form.sweatProfile, onSelect = actions.onSweat)
}

@Composable
private fun OnboardingButtons(step: OnboardingStep, state: OnboardingUiState, actions: OnboardingActions) {
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                // Barre au-dessus du clavier (BUG-005) et de la barre de navigation.
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            if (step == OnboardingStep.DISCLAIMER && !state.disclaimerChecked) {
                Text(
                    stringResource(R.string.disclaimer_accept_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                if (step == OnboardingStep.DETAILS) {
                    OutlinedButton(onClick = actions.onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.onboarding_back))
                    }
                }
                Box(Modifier.weight(1f))
                when (step) {
                    OnboardingStep.DISCLAIMER -> PrimaryButton(
                        R.string.disclaimer_accept,
                        enabled = state.disclaimerChecked,
                        onClick = actions.onAcceptDisclaimer
                    )

                    OnboardingStep.SPORT -> PrimaryButton(
                        R.string.onboarding_next,
                        enabled = state.form.mainSport != null,
                        onClick = actions.onNext
                    )

                    OnboardingStep.DETAILS -> PrimaryButton(
                        R.string.onboarding_finish,
                        enabled = state.form.isValid,
                        onClick = actions.onFinish
                    )
                }
            }
        }
    }
}

@Composable
private fun PrimaryButton(textRes: Int, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(textRes))
    }
}

/** Texte de l'avertissement santé (INF-1), aussi affiché dans « À propos » (INF-1 CA2). */
@Composable
fun DisclaimerText() {
    listOf(
        R.string.disclaimer_estimates,
        R.string.disclaimer_not_medical,
        R.string.disclaimer_conditions,
        R.string.disclaimer_adults,
        R.string.disclaimer_water,
        R.string.disclaimer_test
    ).forEach { res ->
        Text(
            text = stringResource(res),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(bottom = 12.dp)
        )
    }
}

package app.fuel.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.engine.composition.Nutrient
import app.fuel.feature.profile.CheckRow
import app.fuel.feature.profile.MainSportSection
import app.fuel.feature.profile.MeasurementsSection
import app.fuel.feature.profile.OtherSportsSection
import app.fuel.feature.profile.ProfileForm
import app.fuel.feature.profile.SweatSection
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.FloatingBottomAction
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.NutrientShape
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.iconRes
import app.fuel.ui.components.onTapOutside
import app.fuel.ui.components.rememberDismissKeyboard
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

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

/** Étiquettes de test (structure, ADR 009 J5). */
object OnboardingTags {
    /** Illustration de l'étape (forme de nutriment tonale, décorative). */
    const val ILLUSTRATION = "onboarding_illustration"

    /** Bloc du texte de l'avertissement santé. */
    const val DISCLAIMER_BLOCK = "onboarding_disclaimer_block"
}

/** Forme de nutriment illustrant chaque étape (§3.1 : gemme, fleur, arche). Pure, testée en JVM. */
internal fun OnboardingStep.illustration(): Nutrient = when (this) {
    OnboardingStep.DISCLAIMER -> Nutrient.SODIUM
    OnboardingStep.SPORT -> Nutrient.CARBS
    OnboardingStep.DETAILS -> Nutrient.WATER
}

/**
 * Premier lancement de la direction J (ticket 077, `024-j-specs.md` §3.1) : une étape par écran, progression en texte,
 * grande forme tonale en illustration, titre en phrase (`displaySmall`), action en bas en `ActionPair` flottante
 * (`FloatingBottomAction` : au-dessus de la barre système **et du clavier**, CA2).
 */
@Composable
fun OnboardingContent(state: OnboardingUiState, actions: OnboardingActions) {
    val step = state.step
    val palette = LocalFuelPalette.current
    if (step == null) {
        Surface(Modifier.fillMaxSize(), color = palette.background) {}
        return
    }
    // Retour système à l'étape 3 : retour à l'étape 2 (BUG-004). Aux étapes 1 et 2, il quitte l'appli.
    BackHandler(enabled = step == OnboardingStep.DETAILS) { actions.onBack() }
    val dismissKeyboard = rememberDismissKeyboard()
    Surface(Modifier.fillMaxSize(), color = palette.background, contentColor = palette.onSurface) {
        FloatingBottomAction(
            action = { OnboardingAction(step, state, actions) },
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
        ) { end ->
            // Une étape = un écran : le défilement repart du haut à chaque étape.
            key(step) {
                Column(
                    Modifier
                        .fillMaxSize()
                        // BUG-055 : appui hors d'un champ ⇒ clavier fermé.
                        .onTapOutside(dismissKeyboard)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = FuelDimens.screenMargin)
                        .padding(top = FuelDimens.sectionGap)
                        .padding(end)
                ) {
                    // Pas de compteur quand seule une nouvelle version de l'avertissement est demandée.
                    if (!state.disclaimerOnly) {
                        Text(
                            text = stringResource(
                                R.string.onboarding_progress,
                                step.ordinal + 1,
                                OnboardingStep.entries.size
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.onSurfaceVariant
                        )
                    }
                    StepIllustration(step.illustration())
                    when (step) {
                        OnboardingStep.DISCLAIMER -> DisclaimerStep(state, actions)
                        OnboardingStep.SPORT -> SportStep(state.form, actions)
                        OnboardingStep.DETAILS -> DetailsStep(state.form, actions)
                    }
                }
            }
        }
    }
}

/**
 * Grande forme tonale décorative (116 dp, pictogramme du nutriment). Au-delà de 130 % de police, elle repasse à
 * 56 dp pour laisser la place au texte (même seuil que les badges de nutriment).
 */
@Composable
private fun StepIllustration(nutrient: Nutrient) {
    val palette = LocalFuelPalette.current
    val compact = NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)
    val size = if (compact) FuelDimens.nutrientBadgeMedium else FuelDimens.nutrientBadgeXLarge
    val iconSize = if (compact) FuelDimens.icon else FuelDimens.nutrientBadgeXSmall
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(top = FuelDimens.blockGap)
            .size(size)
            .clip(NutrientShape.of(nutrient))
            .background(palette.primaryContainer)
            .testTag(OnboardingTags.ILLUSTRATION)
    ) {
        Icon(
            painterResource(nutrient.iconRes()),
            contentDescription = null,
            tint = palette.onContainerAccent,
            modifier = Modifier.size(iconSize)
        )
    }
}

/** Titre en phrase de l'étape (`displaySmall`), annoncé comme titre. */
@Composable
private fun StepTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displaySmall,
        modifier = Modifier
            .padding(top = FuelDimens.blockGap, bottom = FuelDimens.blockGap)
            .semantics { heading() }
    )
}

/** Avertissement santé : texte complet dans un bloc, case obligatoire accolée (groupe connecté). */
@Composable
private fun DisclaimerStep(state: OnboardingUiState, actions: OnboardingActions) {
    StepTitle(stringResource(R.string.disclaimer_title))
    SegmentedGroup {
        SegmentedBlock(SegmentPosition.First, Modifier.testTag(OnboardingTags.DISCLAIMER_BLOCK)) {
            DisclaimerText(Modifier.padding(FuelDimens.blockPadding))
        }
        SegmentedBlock(SegmentPosition.Last) {
            CheckRow(
                label = stringResource(R.string.disclaimer_checkbox),
                checked = state.disclaimerChecked,
                onCheckedChange = actions.onDisclaimerChecked,
                modifier = Modifier.padding(horizontal = FuelDimens.gridUnit * 2)
            )
        }
    }
}

@Composable
private fun SportStep(form: ProfileForm, actions: OnboardingActions) {
    StepTitle(stringResource(R.string.onboarding_sport_title))
    Text(stringResource(R.string.onboarding_sport_intro), style = MaterialTheme.typography.bodyLarge)
    // Code des formes, dit une fois, sans écran de plus (proposition du designer).
    Text(
        stringResource(R.string.onboarding_shapes_code),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant,
        modifier = Modifier.padding(top = FuelDimens.targetGap)
    )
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

/**
 * Action du bas : « Accepter et continuer » (inactif tant que la case n'est pas cochée, avec la consigne au-dessus),
 * « Continuer » (inactif sans sport), puis « Retour » + « Terminer » (inactif si une saisie est invalide).
 */
@Composable
private fun OnboardingAction(step: OnboardingStep, state: OnboardingUiState, actions: OnboardingActions) {
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap), modifier = Modifier.fillMaxWidth()) {
        if (step == OnboardingStep.DISCLAIMER && !state.disclaimerChecked) {
            Text(
                stringResource(R.string.disclaimer_accept_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
        }
        when (step) {
            OnboardingStep.DISCLAIMER -> ActionPair(
                primaryText = stringResource(R.string.disclaimer_accept),
                onPrimary = actions.onAcceptDisclaimer,
                primaryEnabled = state.disclaimerChecked
            )

            OnboardingStep.SPORT -> ActionPair(
                primaryText = stringResource(R.string.onboarding_next),
                onPrimary = actions.onNext,
                primaryEnabled = state.form.mainSport != null
            )

            OnboardingStep.DETAILS -> ActionPair(
                primaryText = stringResource(R.string.onboarding_finish),
                onPrimary = actions.onFinish,
                primaryEnabled = state.form.isValid,
                secondaryText = stringResource(R.string.onboarding_back),
                onSecondary = actions.onBack
            )
        }
    }
}

/**
 * Texte de l'avertissement santé (INF-1), aussi affiché dans « À propos » (INF-1 CA2). Texte inchangé (CA4) ;
 * paragraphes séparés de 12 dp.
 */
@Composable
fun DisclaimerText(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
        listOf(
            R.string.disclaimer_estimates,
            R.string.disclaimer_not_medical,
            R.string.disclaimer_conditions,
            R.string.disclaimer_adults,
            R.string.disclaimer_water,
            R.string.disclaimer_test
        ).forEach { res ->
            Text(text = stringResource(res), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

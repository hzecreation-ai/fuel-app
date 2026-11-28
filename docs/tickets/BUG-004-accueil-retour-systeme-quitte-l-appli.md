# BUG-004 — Accueil : le retour système à l'étape 3 quitte l'appli et perd la saisie

- **Statut** : corrigé (25/11/2026, corrections après revue du ticket 009)
- **Gravité** : mineure (aucune donnée enregistrée n'est perdue ; l'utilisateur doit refaire l'étape « sport »)
- **Trouvé par** : qa, ticket 009
- **Environnement** : émulateur `Medium_Phone_API_36.1` (API 36, navigation par gestes) ; même code sur API 28

## Étapes
1. `adb shell pm clear app.fuel`, ouvrir l'appli.
2. Cocher la case, « Accepter et continuer ».
3. Choisir « Vélo » (et éventuellement un autre sport), « Continuer » → « Étape 3 sur 3 ».
4. Appuyer sur le **retour système** (geste ou `adb shell input keyevent KEYCODE_BACK`).
5. Rouvrir l'appli.

## Attendu
À l'étape 3, le retour système ramène à l'étape 2 (« Votre sport »), comme le bouton « Retour » de l'écran,
avec la saisie conservée. Le retour système ne quitte l'appli qu'à la première étape affichée.

## Obtenu
- L'appli passe en arrière-plan (lanceur au premier plan : `topResumedActivity=…NexusLauncherActivity`).
- À la réouverture : « Étape 2 sur 3 », **aucun sport sélectionné** (la saisie de l'étape 2 et de l'étape 3 est
  perdue). L'acceptation de l'avertissement, elle, est bien conservée.

## Analyse
`OnboardingContent` (`feature/onboarding/OnboardingScreen.kt`) n'a pas de `BackHandler` : le retour n'est pas
relié à `OnboardingViewModel.back()`. Piste : `BackHandler(enabled = step == OnboardingStep.DETAILS) { actions.onBack() }`.
La perte de saisie à la réouverture vient de l'absence de `SavedStateHandle` (limite déjà notée dans le ticket 009).

## Test
`OnboardingQaTest.relaunch after accepting resumes at the sport step` documente la reprise à l'étape 2 (formulaire
vide). Ajouter un test Compose « retour système à l'étape 3 → étape 2 » avec la correction.

## Correction (developpeur, 25/11/2026)
`BackHandler(enabled = step == DETAILS) { actions.onBack() }` dans `OnboardingContent`. Activé seulement à l'étape 3 : à l'étape 2, `back()` ne fait rien et le retour aurait été bloqué. Test : `OnboardingFlowTest.system back on step 3 returns to step 2 and keeps the input (BUG-004)`. Vérifié sur l'émulateur API 36 : étape 3, retour système, on arrive à l'étape 2 et l'appli reste au premier plan.

# BUG-054 — Séance : « Calculer » sans retour visible, écran toujours modifiable pendant le calcul

- **Statut** : en revue (30/11/2026, branche `fix/BUG-054-calcul-sans-retour-visible`) — signalé par le porteur sur le S25 (30/11/2026)
- **Gravité** : majeure (confusion, double calcul, résultat incohérent possible)
- **Lié à** : 010 (saisie, résultat), 023 (modifier une séance), BUG-033 et BUG-046 (depuis BUG-033, « Calculer » peut d'abord récupérer la nouvelle prévision météo, donc le calcul dure parfois plusieurs secondes)

## Constat (porteur)
Quand je modifie une séance et que j'appuie sur « Calculer », rien ne montre que le calcul est en cours et l'écran reste le même. On peut relancer le calcul et même modifier les champs, ce qui prête à confusion.

## Attendu (décision du porteur)
Pendant le calcul, **l'écran est bloqué** et le bouton « Calculer » devient une **icône de chargement**.

## Critères d'acceptation
- [x] CA1 : dès l'appui sur « Calculer », le bouton est remplacé par un indicateur de chargement (même taille, libellé « Calcul en cours » pour l'accessibilité). Un second appui est impossible.
- [x] CA2 : tous les champs du formulaire sont désactivés pendant le calcul : saisie, sélecteurs, météo, « Récupérer la météo ». La navigation retour reste possible et annule proprement le calcul, sans rien enregistrer.
- [x] CA3 : fin du calcul, réussi ou en erreur : l'écran est débloqué ; le résultat s'affiche, ou l'erreur est montrée et visible (BUG-016 conservé).
- [x] CA4 : même comportement en création (Nouvelle séance), en modification (023) et depuis une séance Intervals.icu pré-remplie.
- [x] CA5 : tests (indicateur visible pendant un calcul retardé, champs désactivés, double appui sans effet, retour pendant le calcul, erreur réseau météo) ; captures `docs/captures/BUG-054-*.png`.

## Correction (developpeur, 30/11/2026)

### Cause
Depuis BUG-033/BUG-044, « Calculer » peut d'abord attendre une récupération météo (`viewModelScope.launch` dans `NewSessionViewModel.calculate()`), sans aucun état exposé : le bouton restait « Calculer », les champs modifiables, et chaque appui relançait une attente (calculs en double).

### Ce qui a été fait
- **ViewModel** (`NewSessionViewModel`) :
  - nouvel état `NewSessionUiState.calculating`, vrai seulement pendant l'attente de la météo (le calcul lui-même est instantané : pas de clignotement quand aucune prévision n'est attendue) ; **non sauvegardé** dans le `SavedStateHandle` : après la mort du processus, l'écran n'est jamais bloqué, l'étape reste le formulaire ;
  - un seul calcul à la fois : `calculate()` est sans effet pendant `calculating` (ou `autoCalculating`) ; job gardé (`calculationJob`), `finally` qui débloque toujours (fin, erreur, annulation) ; le résultat ou les erreurs débloquent dans la **même** mise à jour d'état ;
  - pendant le calcul, sans effet : `edit` / `selectSport`, `fetchWeather` (la récupération interne passe par `startWeatherFetch`), `openIntervals`, `useIntervalsFtp`, `requestDelete` ;
  - `back()` pendant le calcul : annule le job, débloque, puis retour normal (sur la saisie : l'écran est quitté). Aucun résultat n'arrive ensuite, rien n'est enregistré ;
  - BUG-016 conservé (erreurs + `errorFocusRequest` après l'attente), BUG-046 conservé (relance annulée au lancement, prévision ignorée hors formulaire).
- **Écran** (`NewSessionScreens.kt`) : le bouton « Calculer » garde sa taille, devient désactivé et affiche un indicateur circulaire (anneau visible + arc animé), libellé « Calcul en cours » (`contentDescription`) ; champs, puces Aujourd'hui/Demain, choix sport/intensité/niveau, curseur RPE, « Récupérer la météo » et actions du message météo, « Choisir une séance Intervals.icu », « Utiliser la FTP », « Supprimer la séance » : désactivés. Le retour système passe par le ViewModel pendant le calcul (`BackHandler`).
- Même écran et même ViewModel en création, en modification (023) et pour une séance Intervals.icu choisie dans la liste (CA4). Le calcul direct depuis l'accueil (022) avait déjà son écran « Calcul en cours… », inchangé.
- Texte nouveau dans un fichier séparé (le ticket 041 modifie les autres) : `strings_calculating.xml` (`session_calculating` = « Calcul en cours »).

### Hors du dossier `feature/session` (à signaler)
- `feature/profile/ProfileFormFields.kt` : `ChoiceRow` accepte `enabled` (défaut `true`, aucun autre appelant modifié) ; libellés grisés (opacité 38 % de Material 3) quand il est inactif.
- `BackHandler` de `NewSessionRoute` : appelle désormais `onBack` (retour du ViewModel, sinon sortie) au lieu de `viewModel.back()` seul. Effet de bord : sur un résultat ouvert depuis l'accueil (022, `openedOnResult`), le retour système quitte bien le parcours (avant, `back()` renvoyait `false` et rien ne se passait). À vérifier par la QA.

### Tests
- `app/src/test/kotlin/app/fuel/feature/session/CalculatingLockTest.kt` (ViewModel, règle BUG-036 : `ViewModelTracker`, `stopAll()` avant `db.close()`) : écran bloqué jusqu'au résultat ; second appui, saisie, sport, météo, liste Intervals sans effet (une seule requête, un seul calcul) ; retour pendant le calcul (pas de résultat, rien en base) ; erreur réseau météo (débloqué, résultat, échec signalé) ; saisie invalide après l'attente (erreurs, focus BUG-016, débloqué) ; mort du processus pendant le calcul (jamais bloqué, recalcul possible) ; modification d'une séance enregistrée (023) avec « Supprimer » ignoré.
- `CalculatingScreenTest.kt` (Compose) : indicateur « Calcul en cours » affiché et désactivé, « Calculer » absent, champs et bouton météo désactivés, résultat affiché à la fin ; formulaire de nouveau actif ; retour (flèche) pendant le calcul quitte l'écran.
- `CalculatingCaptureTest.kt` : captures `docs/captures/BUG-054-calcul-en-cours.png` (haut du formulaire) et `docs/captures/BUG-054-calcul-en-cours-meteo.png` (météo). Dans Robolectric l'animation est figée : seul l'anneau et le début de l'arc sont visibles.
- `./gradlew spotlessCheck lint test assembleDebug` : vert.

### Comment tester
1. Nouvelle séance, départ 10:00, 2 h 30, « Récupérer la météo » (position autorisée).
2. Changer le départ en 14:00 et toucher aussitôt « Calculer » (sur réseau lent ou en mode avion pour voir l'attente).
3. Attendu : le bouton devient un indicateur de chargement, tous les champs sont grisés, un second appui ne fait rien ; puis le résultat s'affiche (ou les erreurs, écran débloqué).
4. Refaire 1-2 et toucher la flèche retour (ou retour système) pendant l'attente : l'écran se ferme, aucune séance n'est enregistrée.
5. Même chose depuis « Modifier la séance » (accueil) et après « Choisir une séance Intervals.icu ».
6. Option développeur « Ne pas conserver les activités » : pendant l'attente, passer sur une autre appli puis revenir : formulaire restauré, jamais bloqué.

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

## Revue et QA (qa, 30/11/2026)

**Verdict : favorable.** Aucun bug bloquant, aucune fiche BUG ouverte. Les 5 CA sont vérifiés en automatique (sauf l'essai sur le S25).

### Exécution
- `./gradlew spotlessCheck lint test assembleDebug` : **vert**. 1 246 tests, 36 ignorés (captures sans `FUEL_CAPTURES_DIR` et `@Ignore` antérieurs).
- Captures régénérées avec `FUEL_CAPTURES_DIR` et relues : `docs/captures/BUG-054-calcul-en-cours.png` et `docs/captures/BUG-054-calcul-en-cours-meteo.png`. Indicateur centré dans le bouton (même hauteur), champs, puces et choix grisés, « Récupération de la météo… » inactif. Le dossier `captures/` n'est pas versionné (`.gitignore`), comme pour les autres tickets.
- Tests ajoutés : `app/src/test/kotlin/app/fuel/feature/session/CalculatingQaTest.kt` (8 cas, voir `docs/tests.md` § 27).

### Critères d'acceptation
| CA | Vérification | Statut |
|---|---|---|
| CA1 | indicateur « Calcul en cours » désactivé à la place de « Calculer », second appui sans effet (une seule requête météo, un seul calcul) ; aussi après une rotation | passe |
| CA2 | heure, durée, température, puces, choix sport/intensité/niveau, curseur RPE, météo, Intervals.icu, « Utiliser la FTP », « Supprimer la séance » inactifs (écran et ViewModel) ; retour par la flèche **et** retour système : calcul annulé, écran quitté, rien en base (création et modification) | passe |
| CA3 | fin réussie, erreur réseau météo, saisie invalide (focus BUG-016) : écran débloqué dans la même mise à jour que le résultat ou les erreurs | passe |
| CA4 | création, modification d'une séance enregistrée **avec horaires** (023 : base intacte après le retour ; à l'enregistrement, la confirmation avant d'effacer les horaires est conservée), séance Intervals.icu choisie dans la liste | passe |
| CA5 | tests et captures présents | passe |

### Revue (points vérifiés sans défaut)
- **État `calculating`** : jamais écrit dans le `SavedStateHandle` ; après la mort du processus l'écran n'est jamais bloqué (test du développeur). Toujours remis à `false` dans le `finally` (fin, erreur, annulation) et dans la même mise à jour que le résultat ou les erreurs.
- **Double calcul** : `calculate()` sort tout de suite pendant `calculating` ou `autoCalculating`. Toutes les entrées publiques qui modifient la saisie sont gardées. `pickWorkout`, `refreshIntervals` et `dismissWeatherMessage` ne le sont pas, mais leurs déclencheurs sont invisibles ou inactifs pendant le calcul.
- **Sélecteur d'heure et dialogues** : le départ est un champ texte `HH:MM` (pas de sélecteur), désactivé. Les dialogues (explication de la permission météo, suppression, effacement des horaires) sont modaux et leurs boutons d'ouverture sont inactifs pendant le calcul.
- **Retour système depuis un résultat ouvert de l'accueil (022)** : l'effet de bord est **une correction**. Avec l'ancien `BackHandler`, le retour système ne faisait rien sur ce résultat. Le test QA le prouve : il échoue avec l'ancien code et passe avec le nouveau. Pas de régression : depuis le détail, retour au résultat ; après « Modifier les paramètres », retour au formulaire (022 CA3b) ; écran « séance indisponible » et calcul direct de l'accueil inchangés (`BackHandler` inactif, sortie par défaut).
- **`ChoiceRow(enabled)`** : défaut `true`, rendu inchangé pour les autres appelants (`Color.Unspecified`) ; `selectable` et `RadioButton` inactifs ensemble ; `CheckRow` non touché.
- **Accessibilité minimale** : `contentDescription` « Calcul en cours » sur le bouton, cible ≥ 48 dp conservée, anneau de suivi visible même animation figée. Un bouton désactivé n'a pas d'exigence de contraste AA.
- **Texte** : « Calcul en cours », neutre (ni tutoiement ni vouvoiement). Aucune mention d'IA dans le diff ni dans les commits.

### Remarques sans fiche de bug
- **Robustesse du `finally`** (`NewSessionViewModel.kt:443-447`) : il remet `calculationJob = null` et `calculating = false` sans vérifier qu'il s'agit encore du même calcul. Si un nouveau calcul démarrait avant la fin du calcul annulé, il pourrait être débloqué trop tôt. Ce cas n'est pas atteignable : pendant le calcul, le retour quitte toujours l'écran. Le test QA « annulé puis relancé » passe. Pour plus de sûreté, on peut garder le job local et ne nettoyer que `if (calculationJob === job)`.
- **Onglets du bas** actifs pendant le calcul. C'est cohérent avec « la navigation reste possible ». En changeant d'onglet, la pile est sauvegardée et le calcul se termine en arrière-plan (rien n'est enregistré sans « Enregistrer »).
- La récupération météo lancée par `startWeatherFetch` n'est pas annulée par le retour. C'est sans effet : le ViewModel est détruit à la sortie de l'écran.

### Non vérifié
- Essai sur le S25 (réseau lent ou mode avion, « Ne pas conserver les activités », lecture en plein soleil de l'indicateur animé) : à faire par le porteur. Dans Robolectric, l'animation est figée.

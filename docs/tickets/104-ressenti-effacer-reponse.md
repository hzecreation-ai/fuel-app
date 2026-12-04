# Ticket 104 — Ressenti : toucher la réponse choisie l'efface

- **Statut** : en revue (développeur, 04/12/2026) — décision du porteur (04/12/2026), suite de la recette PO du 099
- **Taille** : XS
- **Dépendances** : 099 (ressenti partiel)

## Besoin (porteur, 04/12/2026)
« Quand on touche la même icône ça efface, quand on touche une autre ça change. »
Aujourd'hui `FeedbackViewModel.select` (`HistoryViewModels.kt`) remplace toujours la valeur : une réponse touchée par erreur ne peut plus être retirée.

## Critères d'acceptation
- [ ] CA1 : sur chaque échelle du ressenti (effort, digestion, forme, et toute autre échelle à choix unique), toucher la réponse déjà choisie la retire (« non renseigné ») ; toucher une autre réponse la remplace. Partout où le ressenti est saisi ou modifié (écran « Séance terminée » et modification depuis la fiche).
- [ ] CA2 : retirer la dernière réponse rend le formulaire vide : le comportement d'enregistrement du 099 s'applique (rien d'enregistrable tant qu'aucune information n'est donnée).
- [ ] CA3 : la sémantique reste cohérente : l'état sélectionné est annoncé, et le libellé de la réponse choisie indique qu'on peut la retirer (accessibilité minimale).
- [ ] CA4 : tests du ViewModel (sélection, changement, retrait) et test d'interface (double appui sur la même réponse).
- [ ] CA5 : affichage inchangé ailleurs : question sans réponse → « — » ; digestion non renseignée → « Aucun symptôme » reste affiché (décision du porteur, ne pas changer).

## Réalisation (développeur, 04/12/2026)
Branche `feature/104-ressenti-effacer-reponse` (depuis `integration/021-kerozen` @ 3af0c3a).

### Fait
- **CA1** : `FeedbackForm.choose(scale, value)` (nouveau, `HistoryModel.kt`) : même réponse ⇒ question de nouveau sans réponse (`clear`), autre réponse ⇒ remplacée (`with`, inchangé). `FeedbackViewModel.select` l'utilise : c'est le seul point d'entrée du ressenti, partagé par « Séance terminée » et la modification depuis la fiche. Les trois échelles (effort, forme, digestion) sont les seules à choix unique ; les symptômes sont déjà des bascules.
- **CA2** : rien à ajouter : `canSave` suit `hasAnswer` (099). Retirer la dernière réponse ⇒ « Enregistrer le ressenti » inactif et rappel affiché ; `save` ne fait rien. En modification, une réponse retirée s'enregistre `null`. Le retrait est conservé après la mort du processus (`SavedStateHandle`).
- **CA3** : `FeelingChoice` (`FeedbackScales.kt`) passe de `selectable` à `clickable` + `semantics { selected }` (même rôle « bouton radio », même état sélectionné annoncé, même description « Effort : Difficile ») pour pouvoir donner un libellé d'action : sur la réponse choisie, l'action se lit « Retirer la réponse » (`feedback_choice_clear`) ; aucune action nommée sur les autres. Cible inchangée (≥ 56 dp de haut).
- **CA5** : aucun changement d'affichage hors du formulaire (fiche, liste, « — », « Aucun symptôme » intacts) ; aucune valeur visuelle ajoutée.

### Hypothèses
- Retirer la digestion garde l'ancien confort digestif (ressentis d'avant le 034), comme l'hypothèse 1 du 099 : il n'est remplacé que par une vraie réponse.
- Une valeur hors échelle reçue par `choose` ne sélectionne rien (comportement de `with` gardé).

### Comment tester
- Fin de séance → « Séance terminée » : toucher « Modéré » (choisi), « Facile » (remplace), « Facile » de nouveau (plus rien de choisi, bouton inactif, rappel affiché).
- Fiche d'une séance avec ressenti → « Modifier » : toucher la digestion choisie la retire ; enregistrer ; la tuile Digestion affiche « — », « Aucun symptôme » reste affiché.
- Tests : `FeedbackClearTest` (modèle : choisir, changer, retirer sur les trois échelles, autres réponses intactes, formulaire vide non enregistrable, ancien confort gardé), `HistoryViewModelTest` (2 tests : retrait puis rien d'enregistré ; retrait en modification enregistré `null` et conservé après la mort du processus), `FeedbackClearScreenTest` (double appui, état sélectionné, action « Retirer la réponse », 48 dp, bouton inactif, à 100 % et 200 % ; retrait en modification).
- Captures : `FUEL_CAPTURES_DIR=… ./gradlew :app:testDebugUnitTest --tests "*FeedbackClearCaptureTest"` → `docs/captures/104-{avant,apres}-retrait-{100,200}-{clair,sombre}.png` (non versionnées). À 200 %, la question digestion est en partie sous la barre flottante (comportement de défilement existant, pas changé ici).
- Vérification : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert.

### Libellés
- `feedback_choice_clear` : « Retirer la réponse » (action lue sur la réponse choisie).

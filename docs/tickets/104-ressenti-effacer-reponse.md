# Ticket 104 — Ressenti : toucher la réponse choisie l'efface

- **Statut** : terminé — fusionné dans develop (PR #136, 04/12/2026), essai du porteur sur le S25 sans remarque — statut précédent : revue + QA favorables (04/12/2026) — décision du porteur (04/12/2026), suite de la recette PO du 099
- **Taille** : XS
- **Dépendances** : 099 (ressenti partiel)

## Besoin (porteur, 04/12/2026)
« Quand on touche la même icône ça efface, quand on touche une autre ça change. »
Aujourd'hui `FeedbackViewModel.select` (`HistoryViewModels.kt`) remplace toujours la valeur : une réponse touchée par erreur ne peut plus être retirée.

## Critères d'acceptation
- [x] CA1 : sur chaque échelle du ressenti (effort, digestion, forme, et toute autre échelle à choix unique), toucher la réponse déjà choisie la retire (« non renseigné ») ; toucher une autre réponse la remplace. Partout où le ressenti est saisi ou modifié (écran « Séance terminée » et modification depuis la fiche).
- [x] CA2 : retirer la dernière réponse rend le formulaire vide : le comportement d'enregistrement du 099 s'applique (rien d'enregistrable tant qu'aucune information n'est donnée).
- [x] CA3 : la sémantique reste cohérente : l'état sélectionné est annoncé, et le libellé de la réponse choisie indique qu'on peut la retirer (accessibilité minimale).
- [x] CA4 : tests du ViewModel (sélection, changement, retrait) et test d'interface (double appui sur la même réponse).
- [x] CA5 : affichage inchangé ailleurs : question sans réponse → « — » ; digestion non renseignée → « Aucun symptôme » reste affiché (décision du porteur, ne pas changer).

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

## Revue et QA (04/12/2026)
**Verdict : favorable.** Aucun code de production modifié par la revue ; deux classes de tests QA ajoutées.

### Revue
- `FeedbackForm.choose` : retire seulement si la valeur est dans l'échelle **et** égale à la réponse en cours ; sinon `with` (inchangé, hors échelle ⇒ rien). `clear` ne touche ni symptômes, ni note, ni ancien confort. Correct.
- `FeedbackViewModel.select` : seul point d'entrée, partagé par « Séance terminée » et la modification ; le retrait passe par `edit`, donc `SavedStateHandle` et `KEY_LOADED` (pas de ré-pré-remplissage après la mort du processus). Correct.
- `FeelingChoice` : `clickable(role = RadioButton, onClickLabel)` + `semantics { selected }` donne le même arbre sémantique que `selectable` (rôle, état sélectionné, clic fusionné), plus le libellé d'action « Retirer la réponse » sur la seule réponse choisie. `selectableGroup` du parent gardé. Cible inchangée (≥ 48 dp vérifiés à 100 % et 200 %).
- Enregistrement d'un ressenti vidé : en création, rien n'est écrit ; en modification, l'ancien ressenti reste tel quel (bouton inactif, rappel du 099, sortie avec confirmation). Ressenti partiellement vidé : questions `null`, exportées absentes (jamais 0) et réimportées à l'identique.

### Ajouts QA
- `FeedbackClearQaTest` (ViewModel, base Room) : modification vidée de toutes ses réponses ⇒ rien d'écrit, l'enregistré reste ; « Séance terminée » choisir puis retirer ⇒ aucune saisie non enregistrée ; retrait puis mort du processus en création, réponse rechoisie ensuite ; ancien ressenti (avant 034) : forme retirée ⇒ ancien confort seul, non enregistrable, puis enregistré avec un effort en gardant l'ancien confort ; retrait en modification, export puis import sur une autre base : identique, « — » sur la fiche.
- `FeedbackClearScreenQaTest` (écran) : suite de 8 appuis ⇒ une seule réponse sélectionnée par question sur tout l'écran ; modification vidée ⇒ « Enregistrer le ressenti » inactif et rappel ; digestion retirée d'un ancien ressenti ⇒ la mention « Ancienne échelle » revient.

### Police 200 % : question digestion sous la barre flottante (signalé par le développeur)
Pas un défaut, **pas de BUG-196**. Sur `104-*-200-*.png`, « Gêne légère » est sous le **dégradé de 32 dp** posé au bas de la zone de contenu, pas sous les boutons : la capture a été prise juste après `performScrollTo`, qui amène le nœud au bord bas de la zone défilante. C'est le comportement voulu du kit J (ticket 065, `FloatingBottomAction`) : le contenu passe sous le dégradé pendant le défilement, la zone de contenu s'arrête au-dessus de l'action et la marge de fin (`floatingFade`) garantit que le dernier élément finit au-dessus du dégradé quand on défile jusqu'au bout. Rien n'est inaccessible.

### Réserves (non bloquantes)
- Un ressenti enregistré ne peut pas être **supprimé** : tout retirer rend seulement l'enregistrement impossible (règle du 099, CA2 de ce ticket). Si le porteur veut pouvoir effacer un ressenti entier, c'est un autre ticket.
- Retirer la digestion d'un ancien ressenti garde l'ancien confort (hypothèse 1 du 099, reprise ici) : cohérent, déjà validé.

### Preuves
- `./gradlew spotlessApply` puis `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL (app 2215, data 188, engine 494, network 143 tests, 0 échec). Détail : `docs/tests.md` §105.

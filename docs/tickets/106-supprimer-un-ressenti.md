# Ticket 106 — Supprimer un ressenti enregistré

- **Statut** : terminé — fusionné dans develop (PR #137, 04/12/2026), essai du porteur sur le S25 sans remarque — statut précédent : en revue — décision du porteur (04/12/2026), suite de la revue du 104
- **Taille** : S
- **Dépendances** : 099 (ressenti partiel), 104 (toucher la réponse choisie l'efface)

## Besoin (porteur, 04/12/2026)
Aujourd'hui, un ressenti enregistré ne peut pas être supprimé : retirer toutes ses réponses grise « Enregistrer » (règle du 099) et l'ancien ressenti reste. Le porteur veut un bouton « Supprimer le ressenti », **en gardant** le comportement du 104 (toucher une deuxième fois la même réponse l'efface).

## Critères d'acceptation
- [x] CA1 : en **modification** d'un ressenti enregistré (depuis la fiche de la séance), un bouton « Supprimer le ressenti » est proposé. Il n'apparaît pas à la première saisie (écran « Séance terminée »), où il n'y a rien à supprimer.
- [x] CA2 : le bouton suit le modèle des autres actions irréversibles de l'appli (BUG-163 : style corail, boîte de confirmation avec texte clair et tutoyé, « Annuler » / « Supprimer »).
- [x] CA3 : après confirmation, le ressenti est supprimé (toutes ses réponses, symptômes, note, ancien confort digestif) ; la séance reste ; la fiche et l'historique affichent l'état « sans ressenti », comme une séance jamais renseignée ; retour à l'écran précédent.
- [x] CA4 : le comportement du 104 et la règle du 099 restent inchangés (toucher la réponse choisie l'efface ; un formulaire vide ne s'enregistre pas).
- [x] CA5 : export puis import après suppression : la séance revient sans ressenti. La mort du processus pendant la boîte de confirmation ne supprime rien.
- [x] CA6 : tests du ViewModel/repository (suppression, annulation) et test d'interface (bouton visible seulement en modification, confirmation, retour) ; captures clair/sombre/200 % sur 360 dp.
- [x] CA7 : accessibilité minimale (libellé du bouton, cible ≥ 48 dp, contraste AA).
- [x] CA8 (décision du porteur, 04/12/2026) : sur la **fiche de la séance**, à gauche du lien « Modifier » du ressenti, un lien « Supprimer le ressenti » (corail, BUG-163), visible seulement quand un ressenti existe ; il ouvre la même boîte (titre seul « Supprimer ce ressenti ? », « Annuler » / « Supprimer ») et supprime le ressenti **sur place**, sans message : la fiche passe à « sans ressenti ». Le bouton de l'écran de modification est gardé. Même chemin de suppression (`SessionRepository.deleteFeedback`), cible ≥ 48 dp, tient à 200 % sur 360 dp sans texte coupé. Tests : présence / absence, confirmation, annulation, suppression sur place ; captures `106-fiche-*`.

## Réalisation (développeur, 04/12/2026)
Branche `feature/106-supprimer-ressenti` (depuis `integration/021-kerozen` @ bef3b34). Aucune migration Room : la requête `SessionDao.deleteFeedback` existait déjà (non utilisée jusqu'ici).

### Fait
- **CA1** : `FeedbackContent` (`FeedbackScreen.kt`) affiche « Supprimer le ressenti » sous la note libre seulement si `!afterSession && ui.editing` (un ressenti est enregistré pour la séance). Jamais sur « Séance terminée », même si un ressenti existe déjà ; pas non plus à la première saisie depuis la fiche.
- **CA2** : composants existants, comme « Supprimer la séance » de la fiche : `FuelButton` `Danger` pleine largeur, puis `AlertDialog` + `DialogButtons(destructive = true)` (« Annuler » / « Supprimer » en corail). Titre « Supprimer ce ressenti ? » ; message retiré en revue (décision du porteur du 04/12/2026, voir « Revue et QA »).
- **CA3** : `FeedbackViewModel.deleteFeedback(onDeleted)` appelle `SessionRepository.deleteFeedback` (ligne `feedback` entière : réponses, symptômes, note, ancien confort), vide la saisie (plus de « Quitter sans enregistrer » en sortant), puis `onExit` (`FeedbackRoute`) : retour à la fiche, qui affiche l'état « sans ressenti » existant (même rendu qu'une séance jamais renseignée), comme la liste. Enregistrer et supprimer s'excluent (`FeedbackUi.busy`) ; « Supprimer le ressenti » montre un indicateur pendant l'écriture.
- **CA4** : `select`/`choose` (104) et `canSave` (099) inchangés ; leurs tests passent toujours.
- **CA5** : l'export ne contient plus le ressenti supprimé ; aller-retour vérifié. La boîte est en `rememberSaveable` : après la mort du processus elle réapparaît et rien n'est supprimé tant que « Supprimer » n'est pas touché.
- **CA7** : libellé texte du bouton, cible ≥ 48 dp (vérifiée par les tests, y compris à 200 %), couleurs `Danger` du kit (contraste AA déjà vérifié par le kit, BUG-163).

### Hypothèses
- Une saisie non enregistrée au moment de la suppression est perdue avec le ressenti ; pas de boîte « Quitter sans enregistrer » en plus.
- Pas de message éphémère « Ressenti supprimé » sur la fiche : le bloc « sans ressenti » réapparaît et suffit (la suppression de séance affiche un message parce que la fiche disparaît). Confirmé par le porteur (04/12/2026).
- Si le ressenti a déjà disparu (double appui, séance supprimée entre-temps), rien n'est écrit et l'écran se ferme quand même.
- Pas de traitement d'erreur dédié (ADR 007 : `viewModelScope` hors périmètre), comme `save`.

### Comment tester
- Fiche d'une séance avec ressenti → « Modifier » : en bas, « Supprimer le ressenti » (corail). Le toucher → boîte ; « Annuler » : rien ne change. De nouveau → « Supprimer » : retour à la fiche, bloc « sans ressenti » ; dans l'historique, la séance est toujours là, sans ressenti.
- Fin de séance → « Séance terminée » : pas de bouton. Fiche d'une séance sans ressenti → saisie : pas de bouton.
- Boîte ouverte, tuer le processus (« Ne pas conserver les activités ») : la boîte revient, rien n'est supprimé.
- Réglages › Données : exporter après suppression, importer : la séance revient sans ressenti.
- Tests : `HistoryViewModelTest` (2 : suppression complète avec séance gardée, saisie vidée et sortie ; saisie en cours abandonnée et double suppression sans effet), `FeedbackDeleteScreenTest` (7 : bouton absent à la première saisie, depuis une fiche sans ressenti et sur « Séance terminée » ; « Annuler » ne supprime rien, 48 dp, à 100 % et 200 % ; boîte restaurée après la mort du processus sans suppression ; vrai écran + base : suppression, séance gardée, retour, pas de boîte « Quitter »), `SessionFeedbackSaveTest` (dépôt : seul le ressenti visé disparaît), `DataBackupTest` (export → import après suppression).
- Captures : `FUEL_CAPTURES_DIR=… ./gradlew :app:testDebugUnitTest --tests "*FeedbackDeleteCaptureTest"` → `docs/captures/106-{bouton,boite}-{100,200}-{clair,sombre}.png` (non versionnées, 360 dp).
- Vérification : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert (2225 tests app, 190 data, 143 network). Un premier passage a vu échouer `OnboardingFlowTest` (« Dispatchers.Main is used concurrently with setting it », test sans lien avec ce ticket) ; vert seul et au passage complet suivant (`--rerun-tasks`) : instabilité à surveiller.

### Libellés (`strings_feedback.xml`)
- `feedback_delete` : « Supprimer le ressenti »
- `feedback_delete_title` : « Supprimer ce ressenti ? »
- ~~`feedback_delete_text`~~ : retirée (décision du porteur du 04/12/2026, boîte sans message, commit 1acf77a)
- `feedback_delete_confirm` / `feedback_delete_cancel` : « Supprimer » / « Annuler »

## Décisions du porteur (04/12/2026, pendant la revue)
1. **Boîte sans message** : seulement le titre « Supprimer ce ressenti ? » et les boutons « Annuler » / « Supprimer » (inchangés). Le message « Tes réponses, tes symptômes et ta note seront effacés. La séance reste. Cette action est définitive. » et sa chaîne `feedback_delete_text` sont retirés (commit 1acf77a).
2. **Pas de message après la suppression** : la fiche revient simplement à l'état « sans ressenti ». On **n'aligne pas** sur « Supprimer la séance », qui affiche un message éphémère « Séance supprimée » (`record_deleted`, `HistoryGraph.kt`) parce que la fiche disparaît. Comportement du développeur gardé.

## Revue et QA (04/12/2026, branche `integration/vague5`)
Verdict : **validé** après application des deux décisions du porteur. Détail : `docs/tests.md` § 109.
- CA1 : bouton seulement si `!afterSession && ui.editing` ; absent à la première saisie, depuis une fiche sans ressenti et sur « Séance terminée » (`FeedbackDeleteScreenTest`).
- CA2 : `FuelButton` `Danger`, `AlertDialog` + `DialogButtons(destructive = true)`, comme « Supprimer la séance ». Textes relus : « Supprimer le ressenti », « Supprimer ce ressenti ? », « Annuler » / « Supprimer » cohérents avec les autres boîtes (« Supprimer cette séance ? », « Supprimer la séance ? ») ; plus de phrase à tutoyer dans la boîte depuis la décision 1. Le test d'écran vérifie maintenant que la boîte ne contient que le titre et les deux boutons.
- CA3 : vérifié de bout en bout par le nouveau `FeedbackDeleteNavQaTest` (appli réelle, `MainScaffold`) : fiche ⇒ « Modifier » ⇒ « Supprimer le ressenti » ⇒ « Supprimer » ⇒ retour sur la **fiche** (pas l'accueil), « Ajoute ton ressenti » affiché, plus de lien « Modifier », séance gardée (statut « terminée »), **aucun toast** (décision 2).
- CA4 : `select`/`choose` et `canSave` inchangés (diff) ; tests du 104 et du 099 verts dans le passage complet.
- CA5 : `DataBackupTest` (export → import) et boîte en `rememberSaveable` restaurée sans suppression (`FeedbackDeleteScreenTest`) : OK.
- CA6 : tests ViewModel, dépôt, écran présents ; captures `docs/captures/106-{bouton,boite}-{100,200}-{clair,sombre}.png` régénérées après la décision 1 (non versionnées) : bouton corail lisible en clair et en sombre, boîte à titre seul, rien de coupé à 200 %.
- CA7 : libellé texte, cible ≥ 48 dp à 100 % et 200 % (tests), couleurs `Danger` du kit.
- Lecture du code : `save` et `deleteFeedback` s'excluent (`busy`) ; une exception de Room dans `deleteFeedback` remonterait comme pour `save` (ADR 007, hors périmètre) ; après suppression, `edit { FeedbackForm() }` égale `FeedbackForm.of(null)` : pas de boîte « Quitter » à la sortie (testé).

## CA8 — Suppression depuis la fiche (décision du porteur, 04/12/2026 ; réalisé pendant la revue, commit 8ce0192)
- `SectionHeader` (kit) : action corail facultative (`dangerActionLabel` / `onDangerAction`, couleur `error` comme `FuelButtonVariant.DangerText`), placée à gauche du lien ; les deux liens restent groupés à droite dans un `FlowRow`. Sans action corail, rendu identique à avant (autres écrans inchangés).
- `FeedbackSection` (fiche) : « Supprimer le ressenti » seulement si un ressenti existe (et si la fiche affiche la section, séance corrigeable).
- `SessionRecordContent` : même boîte que l'écran de modification (`FeedbackDeleteDialog`, rendue `internal` et partagée), en `rememberSaveable`.
- `SessionRecordViewModel.deleteFeedback()` → `SessionRepository.deleteFeedback` (même chemin) ; la fiche repasse d'elle-même à « Ajoute ton ressenti » par le flux Room ; ni message, ni sortie de la fiche.
- **Disposition à 200 % sur 360 dp** : les deux liens ne tiennent pas à côté du titre ; ils passent sous « Ressenti », puis « Modifier » sous « Supprimer le ressenti » (empilés, alignés à gauche, entiers). À 100 % : sur la ligne du titre, « Supprimer le ressenti » puis « Modifier ».
- Tests : `FeedbackDeleteRecordTest` (6 : absent sans ressenti ; à gauche de « Modifier » sur la même ligne, 48 dp ; 200 % : entiers, dans l'écran, sans chevauchement ; boîte à titre seul, « Annuler » ne supprime rien, « Supprimer » une fois ; boîte restaurée après la mort du processus sans suppression ; vrai ViewModel + base : suppression sur place, fiche ouverte, « Ajoute ton ressenti », séance gardée). Captures `docs/captures/106-fiche-{lien,boite}-{100,200}-{clair,sombre}.png` (non versionnées).

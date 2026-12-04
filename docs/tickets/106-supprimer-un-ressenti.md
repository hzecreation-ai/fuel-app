# Ticket 106 — Supprimer un ressenti enregistré

- **Statut** : en revue — décision du porteur (04/12/2026), suite de la revue du 104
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

## Réalisation (développeur, 04/12/2026)
Branche `feature/106-supprimer-ressenti` (depuis `integration/021-kerozen` @ bef3b34). Aucune migration Room : la requête `SessionDao.deleteFeedback` existait déjà (non utilisée jusqu'ici).

### Fait
- **CA1** : `FeedbackContent` (`FeedbackScreen.kt`) affiche « Supprimer le ressenti » sous la note libre seulement si `!afterSession && ui.editing` (un ressenti est enregistré pour la séance). Jamais sur « Séance terminée », même si un ressenti existe déjà ; pas non plus à la première saisie depuis la fiche.
- **CA2** : composants existants, comme « Supprimer la séance » de la fiche : `FuelButton` `Danger` pleine largeur, puis `AlertDialog` + `DialogButtons(destructive = true)` (« Annuler » / « Supprimer » en corail). Texte tutoyé : « Supprimer ce ressenti ? — Tes réponses, tes symptômes et ta note seront effacés. La séance reste. Cette action est définitive. »
- **CA3** : `FeedbackViewModel.deleteFeedback(onDeleted)` appelle `SessionRepository.deleteFeedback` (ligne `feedback` entière : réponses, symptômes, note, ancien confort), vide la saisie (plus de « Quitter sans enregistrer » en sortant), puis `onExit` (`FeedbackRoute`) : retour à la fiche, qui affiche l'état « sans ressenti » existant (même rendu qu'une séance jamais renseignée), comme la liste. Enregistrer et supprimer s'excluent (`FeedbackUi.busy`) ; « Supprimer le ressenti » montre un indicateur pendant l'écriture.
- **CA4** : `select`/`choose` (104) et `canSave` (099) inchangés ; leurs tests passent toujours.
- **CA5** : l'export ne contient plus le ressenti supprimé ; aller-retour vérifié. La boîte est en `rememberSaveable` : après la mort du processus elle réapparaît et rien n'est supprimé tant que « Supprimer » n'est pas touché.
- **CA7** : libellé texte du bouton, cible ≥ 48 dp (vérifiée par les tests, y compris à 200 %), couleurs `Danger` du kit (contraste AA déjà vérifié par le kit, BUG-163).

### Hypothèses
- Une saisie non enregistrée au moment de la suppression est perdue avec le ressenti (la boîte dit que tout sera effacé) ; pas de boîte « Quitter sans enregistrer » en plus.
- Pas de message éphémère « Ressenti supprimé » sur la fiche : le bloc « sans ressenti » réapparaît et suffit (la suppression de séance affiche un message parce que la fiche disparaît). À ajouter si le PO le souhaite.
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
- `feedback_delete_text` : « Tes réponses, tes symptômes et ta note seront effacés. La séance reste. Cette action est définitive. »
- `feedback_delete_confirm` / `feedback_delete_cancel` : « Supprimer » / « Annuler »

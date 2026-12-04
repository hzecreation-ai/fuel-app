# Ticket 099 — Ressenti : enregistrer une réponse partielle, « non renseigné » à l'affichage, tuiles modifiables

- **Statut** : fusionné dans develop (03/12/2026), recette à faire — statut précédent : revue + QA favorable (02/12/2026), recette PO à faire — demandé par le porteur (02/12/2026), essais sur le S25
- **Taille** : S
- **Dépendances** : 034 (échelles du ressenti), 072 (écran « Séance terminée » et fiche refaits), 016 (historique)

## Besoin (porteur, 02/12/2026)
« Je dois pouvoir enregistrer même si je ne remplis pas tout le formulaire. Et pour l'affichage après : si renseigné on l'affiche, sinon on affiche .. comme valeur pour dire que ce n'est pas renseigné. Il faut aussi que ces icônes soient cliquables et ça ramène à la page pour modifier. »

Aujourd'hui l'écran « Séance terminée » bloque l'enregistrement (« Réponds aux 3 questions pour enregistrer. »).

## Critères d'acceptation
- [ ] CA1 : « Enregistrer le ressenti » est actif dès qu'**au moins une** information est donnée (effort, forme, digestion, un symptôme ou une note). Sans rien, le bouton reste inactif (« Plus tard » existe) ; le message d'aide est mis à jour au tutoiement.
- [ ] CA2 : les questions non répondues sont enregistrées vides (`null`) ; aucune valeur inventée. Le modèle le permet déjà (`FeedbackEntity`, champs facultatifs) : pas de migration. Export / import (017) : un ressenti partiel s'exporte et se réimporte à l'identique.
- [ ] CA3 : sur la fiche de la séance, une tuile (Effort, Forme, Digestion) sans réponse affiche une icône neutre et la valeur « — » (« non renseigné » pour la lecture) au lieu d'une valeur. Le porteur a écrit « .. » : le signe exact se confirme à la recette.
- [ ] CA4 : chaque tuile (Effort, Forme, Digestion) et la carte des symptômes / note sont cliquables (cible ≥ 48 dp, libellé « Modifier … ») et ouvrent l'écran de modification du ressenti, comme « Modifier ».
- [ ] CA5 : les statistiques et comparaisons qui utilisent le ressenti (historique, comparaison au record, conseils) ignorent une réponse absente au lieu de la compter comme 0 ; tests.
- [ ] CA6 : police 200 % sur 360 dp : rien de coupé ; contrastes AA clair et sombre.

## Notes
- Décision du chef de projet : au moins une information pour enregistrer (le porteur a dit « même si je ne remplis pas tout »). À confirmer à la recette.

## Réalisation (développeur, 02/12/2026)
Branche `feature/099-ressenti-partiel`.

### Fait
- **CA1** : `FeedbackForm.hasAnswer` (une réponse dans l'échelle d'une question, un symptôme coché ou une note non blanche) ; `canSave` = `hasAnswer` et note ≤ 500 caractères. Rappel sous les boutons : « Donne au moins une réponse, un symptôme ou une note pour enregistrer. » (affiché seulement quand rien n'est saisi).
- **CA2** : `FeedbackForm.toEntity` écrit `null` pour toute question sans réponse (ou hors échelle, par prudence après une restauration abîmée). Aucune migration. Export / import : `BackupFeedback` a déjà tous les champs facultatifs ; l'aller-retour de ressentis sans effort ni digestion est déjà couvert par `FeedbackBackupQaTest` (« format 1 import then format 2 export and reimport is lossless »), donc pas de changement dans `data`.
- **CA3** : tuile sans réponse de la fiche = contour de visage sans traits (`ic_feeling_none.xml`, dessin original, teinte `onSurfaceVariant`) et « — » ; lue « Effort : non renseigné ». La liste de l'historique (`FeelingStrip`) garde « Non noté » (hors périmètre de la fiche).
- **CA4** : chaque tuile (`FeelingTiles(onEdit = …)`) et la carte symptômes / note (`SegmentedBlock(onClick = …)`) ouvrent la modification du ressenti, comme le lien « Modifier » ; rôle bouton, action d'accessibilité « Modifier le ressenti », cible ≥ 48 dp. La tuile reste lue d'un seul tenant (« Forme : non renseigné »).
- **CA5** : vérification faite — aucune statistique, comparaison au record ni conseil ne lit le ressenti aujourd'hui (seuls l'affichage, le formulaire, l'export et la migration l'utilisent). L'affichage (`FeelingDisplay.of`) traite une réponse absente comme « non notée », jamais comme 0 : test ajouté.
- **CA6** : captures à 100 % et 200 %, clair et sombre (360 dp) : tuiles empilées à 200 %, rien de coupé ; « — » et l'icône neutre utilisent `onSurfaceVariant` sur `surfaceContainer`, déjà employés (et contrôlés AA) pour « Non noté ».

### Hypothèses
- L'ancien confort digestif (ressentis d'avant le 034) n'est remplacé que si la digestion reçoit une réponse ; sinon il est gardé tel quel (avant, la réponse était obligatoire, donc le cas n'existait pas ; le perdre serait une perte de donnée). L'ancien confort seul ne compte pas comme une information.
- « Aucun symptôme » reste affiché quand aucun symptôme n'est coché, même pour un ressenti partiel (on ne distingue pas « aucun » de « pas répondu » pour des cases à cocher).
- Signe « — » (tiret cadratin), à confirmer à la recette (le porteur a écrit « .. »). Il est dans `feeling_not_filled_value` : un seul endroit à changer.

### Comment tester
- Fin de séance → « Séance terminée » : sans rien toucher, « Enregistrer le ressenti » est inactif avec le rappel ; une seule réponse (ou un symptôme, ou une note) l'active ; enregistrer.
- Fiche de la séance : la tuile répondue montre son émoticône et son libellé, les autres un visage vide et « — ». Toucher une tuile ou la carte « Aucun symptôme » ouvre l'écran « Ressenti » pré-rempli.
- Police 200 % : tuiles empilées, toujours cliquables.
- Tests : `HistoryModelTest` (au moins une information, enregistrement partiel, ancien confort gardé, « non noté »), `HistoryViewModelTest` (enregistrement partiel par le ViewModel), `FeedbackPartialScreenTest` (nouveau : « — » lu « non renseigné », tuiles et carte cliquables avec l'action « Modifier le ressenti », 100 % et 200 %). Captures : `FUEL_CAPTURES_DIR=… ./gradlew :app:testDebugUnitTest --tests "*FeedbackPartialCaptureTest"` → `docs/captures/099-{avant,apres}-{fiche,formulaire,formulaire-vide}-{100,200}-{clair,sombre}.png` (dossier ignoré par Git).

### Tests modifiés (comportement changé par le ticket)
- `HistoryModelTest` : « feedback needs the three answers… » remplacé par « feedback needs at least one piece of information » ; « an old feedback keeps its form… » : la forme seule suffit désormais (`canSave` vrai).
- `HistoryScreensTest` : après effort + forme, « Enregistrer » est actif et le rappel absent ; modifier un ancien ressenti (forme notée) : « Enregistrer » actif ; tuile sans réponse lue « non renseigné » au lieu de « Non noté ».
- `HistoryQaTest` : la saisie partielle restaurée après la mort du processus peut déjà s'enregistrer.

### Libellés
- `feedback_missing` : « Donne au moins une réponse, un symptôme ou une note pour enregistrer. »
- `feeling_not_filled_value` : « — » ; `feeling_not_filled` : « non renseigné » (lecture).

## Revue + QA (02/12/2026)
Tête relue : `52b511b`. Détail des cas : `docs/tests.md` §84.

**Verdict : favorable après les corrections de QA ci-dessous** (CA1 à CA6 vérifiés ; signe « — » à confirmer à la recette).

### Revue
- Périmètre respecté : formulaire, fiche, chaînes ; aucun calcul, ni DataStore, ni schéma Room touchés. Aucune valeur visuelle en dur (tokens `FuelDimens` / palette), tutoiement respecté. Captures 100 % / 200 %, clair / sombre conformes.
- `toEntity` n'écrit jamais une valeur hors échelle ; `hasAnswer` cohérent avec `canSave`. Sémantique des tuiles correcte (une seule description, action « Modifier le ressenti », rôle bouton).
- **Hypothèse 1 (ancien confort gardé si la digestion reste sans réponse)** : approuvée. Avant 099 le cas n'existait pas (digestion obligatoire) ; l'effacer serait perdre une donnée que l'utilisateur n'a pas remplacée. La fiche et la liste l'affichent « (ancienne échelle) », pas « — » (test QA).
- Hypothèses 2 et 3 : acceptables (voir §84.1).

### Corrections faites en QA
- **BUG-174 (majeur, corrigé)** : un ressenti fait seulement de symptômes ou d'une note s'exportait, mais l'import refusait **tout** le fichier (`FeedbackEntity.hasAnyRating` exigeait une note). Devient `hasAnyInformation` (note, symptôme ou note libre non blanche) ; ressenti vide toujours refusé. CA2 n'était donc pas tenu tel que livré.
- **Liste de l'historique (point 3 du chef de projet)** : `FeelingStrip` affiche la même marque « — » (`feeling_not_filled_value`, lue « non renseigné ») que la fiche, au lieu de « Non noté ».
- **BUG-175** : `FuelingScreenTest` instable — course entre la lecture de la bibliothèque et le chargement de la séance ; le test attend désormais la fin du chargement. `FeedbackJScreenTest` non reproduit en trois suites complètes ; fiche gardée ouverte pour suivi.

### Tests ajoutés
`FeedbackPartialQaTest` (symptôme seul, note blanche / réelle, liste « — », ancien confort gardé), `FeedbackBackupQaTest` (aller-retour de ressentis partiels), `BackupFormatTest` (contrôle « au moins une information »).

### Reste à vérifier sur le S25
Fin de séance avec une seule réponse ; toucher les tuiles et la carte avec des gants ; export puis import réel d'un ressenti « symptômes seuls » ; lisibilité de « — » au soleil.

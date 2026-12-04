# BUG-112 — « Nouvelle séance », « Modifier la séance » et « Ressenti » se ferment au retour sans confirmation et perdent la saisie

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : à faire (à prendre juste après la fusion du 062, PR #76 ; avant 072 et 075)
- **Gravité** : majeure (perte de saisie, pas de risque santé)
- **Priorité** : haute — petit correctif, à faire tout de suite et non dans les tickets d'écran 072/075 (refontes visuelles plus longues) ; 072 CA3 et 075 CA5 n'auront plus qu'à **garder** cette protection
- **Lié à** : 062 (CA5, « À trancher »), BUG-029, 010, 023, HIS-2, `docs/design/024-j-specs.md` §3.3 CA4 et §3.10 ; 072, 075

## Constat
Depuis le 062, la barre d'onglets est masquée sur les écrans de détail : la boîte « Quitter sans enregistrer ? » de BUG-029 (au changement d'onglet) est devenue inatteignable et a été retirée. Or « Nouvelle séance », « Modifier la séance » et « Ressenti » n'ont **jamais** eu de confirmation au **retour** (flèche de la barre du haut ou geste/bouton retour système) : ils se ferment et perdent la saisie. Profil, ravito, horaires et éditeur de produit ont déjà la leur. Cas réel : sportif qui remplit sa séance (durée, intensité, météo, départ) dans la voiture, glisse par erreur le bord de l'écran, tout est à refaire. La spec J l'exige déjà (§3.3 CA4 « le retour ne perd pas la saisie en cours »).

## Décision (PO, 01/12/2026)
- **Confirmation au retour seulement s'il y a quelque chose à perdre**, en réutilisant les indicateurs existants :
  - Nouvelle séance / Modifier la séance : `NewSessionUiState.hasUnsavedChanges` (saisie différente de celle d'ouverture ou du dernier enregistrement, ou résultat recalculé non enregistré). Une séance pré-remplie (Intervals.icu, accueil) ouverte puis quittée sans rien toucher ne demande rien.
  - Ressenti : `FeedbackUi.hasUnsavedChanges`.
- **Uniquement quand on quitte le parcours** : le retour interne de la nouvelle séance (résultat → saisie, « Comment c'est calculé » → résultat, liste Intervals fermée, calcul annulé) reste sans boîte ; la boîte s'affiche là où `viewModel.back()` renvoie `false` (sortie vers l'écran d'origine).
- **Pas de boîte** après un enregistrement réussi, après une suppression confirmée (« Modifier la séance »), sur les écrans « séance indisponible » ou en chargement.
- **« Plus tard » du ressenti** (fin de séance) : c'est un choix explicite, mais il jette aussi la saisie ; avec des modifications, même boîte (sans modification : sortie directe, comme aujourd'hui).
- Deux choix seulement (pas de « Enregistrer » dans la boîte, contrairement au profil : le résultat d'une séance n'est enregistrable qu'après calcul valide) ; l'action destructrice n'est pas mise en avant.

### Textes (tutoiement)
| Écran | Titre | Texte | Boutons |
|---|---|---|---|
| Nouvelle séance | Quitter sans enregistrer la séance ? | Ta saisie sera perdue. | Quitter / Annuler |
| Modifier la séance | Quitter sans enregistrer les modifications ? | Les changements de cette séance seront perdus. | Quitter / Annuler |
| Ressenti | Quitter sans enregistrer le ressenti ? | Ce que tu as noté sera perdu. | Quitter / Annuler |

« Annuler » ferme la boîte et laisse l'écran tel quel (saisie, étape et défilement intacts) ; « Quitter » sort sans rien écrire en base.

## Critères d'acceptation
- [ ] CA1 : Nouvelle séance, un champ modifié, retour système ⇒ boîte « Quitter sans enregistrer la séance ? » ; « Annuler » ⇒ même écran, valeur saisie conservée ; « Quitter » ⇒ écran d'origine (Accueil, Historique ou Réglages selon le « + »), aucune séance créée (test Compose).
- [ ] CA2 : même scénario avec la **flèche « Retour »** de la barre du haut (test Compose).
- [ ] CA3 : Nouvelle séance ouverte puis quittée sans rien toucher (y compris pré-remplie depuis Intervals.icu ou l'accueil) ⇒ sortie directe, pas de boîte (test).
- [ ] CA4 : Nouvelle séance calculée, sur le résultat : retour ⇒ revient à la saisie **sans boîte** ; retour depuis la saisie modifiée ⇒ boîte. Après « Enregistrer » réussi, retour ⇒ pas de boîte (test).
- [ ] CA5 : Modifier la séance, un champ changé, retour ⇒ boîte « Quitter sans enregistrer les modifications ? » ; « Quitter » ⇒ séance inchangée en base. Après « Supprimer » confirmé, aucune boîte (test).
- [ ] CA6 : Ressenti, une réponse changée, retour (flèche et système) ⇒ boîte « Quitter sans enregistrer le ressenti ? » ; « Annuler » garde la saisie ; « Quitter » ⇒ ressenti en base inchangé. Sans modification ⇒ sortie directe (test).
- [ ] CA7 : Ressenti de fin de séance, « Plus tard » avec une réponse saisie ⇒ même boîte ; sans saisie ⇒ sortie directe comme aujourd'hui ; la séance reste terminée dans tous les cas (test).
- [ ] CA8 : après rotation ou mort du processus avec la boîte ouverte, la boîte et la saisie sont restaurées (état `rememberSaveable`, comme les écrans existants).
- [ ] CA9 : textes en ressources, au tutoiement, exactement ceux du tableau ; boutons ≥ 48 dp.
- [ ] CA10 : test manuel sur le S25 (geste retour depuis le bord, flèche) sur les trois écrans, noté ici.

## Indications
Même patron que `ScheduleScreens.kt` / `FuelingScreens.kt` (`confirmLeave` en `rememberSaveable`, `BackHandler(enabled = unsaved)`, `requestBack` pour la flèche). Pour la nouvelle séance, brancher la boîte dans `onBack` de `NewSessionRoute` (quand `viewModel.back()` renvoie `false`) et étendre la condition du `BackHandler` existant à `hasUnsavedChanges` au niveau de la saisie.

## Réalisation — partie « Ressenti » (développeur, 02/12/2026, avec le ticket 072)
- Fait dans `FeedbackScreen.kt` (`FeedbackContent`) : `confirmLeave` en `rememberSaveable`, `BackHandler(enabled = hasUnsavedChanges)`, flèche, « Plus tard » et « Annuler » passent par la même demande. Textes exacts du tableau dans `res/values/strings_feedback.xml` ; « Quitter » et « Annuler » en boutons texte de 48 dp (aucun mis en avant).
- Tests : `FeedbackJScreenTest` (CA6, CA7, CA8) ; `FeedbackScalesQaTest` et `HistoryQaScreensTest` adaptés (passent par « Quitter »).
- Reste : Nouvelle séance / Modifier la séance (CA1 à CA5, au 075) ; CA10 (S25) pour les trois écrans.
- ~~Écart relevé : la boîte des horaires (`ScheduleScreens.kt`) met « Quitter » en `Danger`, contraire à la règle « l'action destructrice n'est pas mise en avant ».~~ Corrigé au 070 (voir « Suivi ») ; noté au 080.

## Revue + QA — partie « Ressenti » (02/12/2026, avec le 072)
CA6, CA7, CA8 (rotation et mort du processus) et CA9 vérifiés par test (`FeedbackJScreenTest`, `FeedbackJQaTest`, `docs/tests.md` §65) : OK. Les deux boutons de la boîte sont des boutons texte de même poids. Libellé « Annuler » de l'écran ouvert depuis la fiche suivi d'un « Annuler » dans la boîte : BUG-133 (décision du PO). Reste : CA1 à CA5 (075) et CA10 (S25).

## Suivi
- 02/12/2026 (revue + QA du 070) : **horaires alignés au 070** — la boîte « Quitter sans enregistrer ? » des horaires (`ScheduleScreens.kt`) passe en deux boutons texte (« Quitter » n'est plus en `Danger`), comme le ressenti du 072 ; test `ScheduleBackProtectionTest` (même encre pour « Quitter » et « Annuler »).

## Réalisation — partie « Nouvelle séance / Modifier la séance » (développeur, 02/12/2026, avec le ticket 075)
- Fait dans `NewSessionScreens.kt` (`NewSessionRoute`) : `confirmLeave` en `rememberSaveable` ; la boîte s'ouvre quand `viewModel.back()` renvoie `false` et qu'il y a une saisie non enregistrée (`hasUnsavedChanges`, sauf lecture de la séance à modifier et calcul direct de l'accueil) ; `BackHandler` étendu à ce cas ; flèche et retour système passent par la même demande. Retours internes (résultat → saisie, détail → résultat, liste Intervals.icu) sans boîte ; pas de boîte après enregistrement ni suppression ni sur « séance indisponible ».
- Textes exacts du tableau dans `res/values/strings_session_form.xml` ; « Quitter » / « Annuler » en boutons texte de 48 dp, aucun mis en avant.
- Tests : `NewSessionBackTest` (CA1 à CA5, CA8), `SessionFormLayoutTest` (règle). `CalculatingScreenTest` et `CalculatingQaTest` adaptés : retour pendant le calcul avec saisie ⇒ calcul annulé puis boîte (voir hypothèse 1 du 075).
- Statut de la partie : en revue. Reste : CA10 (S25) pour les trois écrans.

## Revue + QA — partie « Nouvelle séance / Modifier la séance » (02/12/2026, avec le 075)
CA1, CA2, CA3 (nouvelle séance, y compris pré-remplie ; retour système non intercepté), CA4 (résultat ⇒ saisie sans boîte, après enregistrement pas de boîte, résultat ouvert depuis l'accueil ⇒ sortie directe), CA5, CA8 (rotation et mort du processus, nouvelle séance et modification) et CA9 (textes exacts, deux boutons texte de même poids, ≥ 48 dp à 200 %) vérifiés par test (`NewSessionBackTest`, `SessionFormQaTest`, `docs/tests.md` §69) : OK.
- **BUG-144** : « Modifier la séance » ouverte puis quittée **sans rien toucher** affiche la boîte (contraire à la décision « seulement s'il y a quelque chose à perdre »). À corriger avant la fusion du 075.
- Règle proposée pour l'hypothèse 1 du 075 : retour pendant le calcul avec une saisie ⇒ **calcul annulé, puis boîte** (c'est une sortie du parcours, pas un retour interne ; « Annuler » garde la saisie, relancer « Calculer » coûte un appui). Le « calcul annulé » de la liste des retours internes ne vise que l'annulation, pas la sortie. À acter par le PO.
- Reste : CA10 (S25) pour les trois écrans.
- 02/12/2026 : hypothèses du 075 **acceptées** (chef de projet, délégation du porteur) : retour pendant le calcul avec une saisie ⇒ calcul annulé puis boîte ; séance choisie dans la liste Intervals.icu depuis l'écran = saisie (boîte au départ). BUG-144 (boîte en modification sans changement) corrigé.

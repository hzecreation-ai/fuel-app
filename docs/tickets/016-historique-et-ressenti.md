# Ticket 016 — Historique et ressenti

- **Statut** : terminé — fusionné dans develop (PR #23, 29/11/2026) ; test chronométré (HIS-2 CA2) à faire par le porteur
- **Taille** : M
- **Dépendances** : 015
- **Réf.** : architecture §5 et §7

## User stories couvertes
HIS-1, HIS-2, HIS-3.

## Critères d'acceptation
- [x] HIS-1 CA1 : séance terminée enregistrée automatiquement ; saisie a posteriori possible.
- [x] HIS-1 CA2 : glucides / eau / sodium réellement consommés calculés à partir des prises « Pris ».
- [x] HIS-1 CA3 : modification et suppression avec confirmation.
- [x] HIS-2 CA1 : formulaire post-séance ignorable (énergie 1–5, confort digestif 1–5, symptômes à cocher, texte libre).
- [ ] HIS-2 CA2 : remplissable en ≤ 30 s (test d'usage chronométré) — **à faire par le porteur**, procédure ci-dessous.
- [x] HIS-3 CA1 : liste chronologique filtrable par sport et par période.
- [x] HIS-3 CA2 : fiche prévu vs réalisé + ressenti.
- [x] La fiche affiche l'origine de la séance (saisie manuelle ou nom de la séance Intervals.icu, ticket 018).

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **Fin de séance** : l'écran provisoire « Séance terminée » (TODO 016 du 015) est remplacé par le **formulaire de ressenti** (même route `home/session/{id}/done`). En tête, un court résumé : durée, « Prises marquées « Pris » : 3 sur 5 », glucides réalisés sur prévus, avec la part de boisson estimée. « Plus tard » ne perd rien : la séance est déjà `DONE` et le ressenti peut être noté plus tard depuis l'historique.
- **Formulaire de ressenti** (HIS-2) : énergie et confort digestif sur deux rangées de 5 grands boutons (56 dp, choix unique, chacun lu « Énergie : 4 sur 5, Bonne », libellé de la note écrit sous la rangée). Symptômes en cases à cocher (Nausée, Ballonnements, Crampes, Fringale, Envie pressante). Note libre facultative (500 caractères). « Enregistrer le ressenti » reste visible en bas et devient actif dès que les deux notes sont choisies : **deux appuis + Enregistrer suffisent**, aucun clavier obligatoire. Saisie conservée si le système tue le processus. En modification, le formulaire est pré-rempli et la date de première saisie est conservée. Confirmation BUG-029 si l'on change d'onglet avec une saisie non enregistrée.
- **Onglet Historique** (HIS-3 CA1) : remplace l'écran vide. Filtres en puces (Sport : Tous / Vélo / Course à pied / Trail ; Période : 7 jours / 30 jours / 3 mois / 1 an / Tout), conservés à la mort du processus. Liste du plus récent au plus ancien (départ réel, sinon prévu) : icône du sport, nom (Intervals.icu) ou sport, logo Intervals.icu, date, durée réelle, « Glucides : 140 g sur 190 g prévus », « Énergie 4/5 · Digestion 3/5 » ou « Ressenti à noter », badge écrit « Interrompue » / « Pas démarrée ».
- **Contenu de l'historique** : séances `DONE` et `ABANDONED`, plus les séances prévues **dont l'heure de fin prévue est passée sans démarrage** (`plannedStartAt + durée ≤ maintenant`). Les séances en cours n'y figurent pas : elles restent sur l'accueil.
- **Saisie a posteriori** (HIS-1 CA1) : sur la fiche d'une séance « Pas démarrée », le bouton « Enregistrer comme faite » la passe `DONE`, déroulée comme prévu (départ et durée prévus, sans pause). Ses prises deviennent `MISSED` (« Non confirmé ») ; il reste à les cocher, une par une ou avec « Tout marquer « Pris » ».
- **Fiche d'une séance** (HIS-3 CA2) :
  - nom, date, sport, durée réelle (et prévue) ;
  - **origine** : « Origine : saisie manuelle » ou « Origine : Intervals.icu — nom de la séance », avec le logo ;
  - carte **Prévu et réalisé** : glucides, eau et sodium. Pour chacun, le prévu, le réalisé et une barre (coins arrondis, palette validée, valeur toujours écrite) ;
  - nombre de prises « Pris », g/h réalisés comparés au besoin calculé, rappel que le réalisé est déclaratif ;
  - carte **Ressenti** avec « Noter le ressenti » ou « Modifier le ressenti » ;
  - **liste des prises** avec leur statut écrit (Pris / Non pris / Non confirmé) et le bouton « Marquer pris » / « Pas pris » (≥ 48 dp), plus « Tout marquer « Pris » » ;
  - « Supprimer la séance » derrière une **confirmation** (séance, prises et ressenti supprimés en cascade).
- **Calcul du réalisé** (décision du porteur du 29/11 : l'appli prescrit, elle ne contrôle pas), fait par `HistoryModel.recordOf`, fonction pure :
  - prévu = toutes les prises + la boisson prévue (piste du 028) ;
  - réalisé = somme des **lignes `TAKEN`**, en totaux de chaque ligne et jamais via `sessionItemId` (note du 014), + la boisson **estimée au rythme prévu**. Cette estimation vaut la piste × (durée réelle / durée prévue), bornée à 100 %. Elle est libellée « dont ~X estimé (boisson au rythme prévu) ». Aucune confirmation de boisson n'est demandée ;
  - sans plan de boisson, l'eau (et le sodium s'il ne viendrait que de la boisson) affiche « À la soif », comme pendant la séance ;
  - une séance non démarrée n'a aucun réalisé.
- **Correction d'une prise après coup** (recette PO du 015, point 2) : une prise `MISSED` ou `SKIPPED` peut passer « Pris », et inversement (« Pas pris » ⇒ `SKIPPED`). La base refuse toute correction tant que la séance n'est pas terminée ou interrompue : une séance en cours, dont les rappels tournent, n'est jamais touchée.
- **Données** (`:data`), **aucune migration** (le modèle `Feedback` existait déjà, base v6 inchangée) : `SessionDao.observeHistory`, `correctIntake`, `markAllTaken`, `recordAsDone` ; `SessionRepository.history`, `correctIntake`, `markAllTaken`, `recordAsDone`.
- Accessibilité minimale : libellés des boutons de note, des corrections de prise (« Marquer pris : Barre à 0:40 ») et des filtres ; lignes prévu/réalisé lues d'un seul tenant ; cibles ≥ 48 dp (56 dp pour les notes et « Enregistrer ») ; aucune information portée par la couleur seule.

### Fichiers
- Nouveaux : `app/src/main/kotlin/app/fuel/feature/history/` (`HistoryModel.kt`, `HistoryViewModels.kt`, `HistoryScreens.kt`, `FeedbackScreen.kt`, `HistoryRoutes.kt`), `app/src/main/res/values/strings_history.xml`.
- Modifiés : `data/.../dao/SessionDao.kt`, `data/.../repository/SessionRepository.kt`, `app/.../ui/FuelApp.kt` (onglet Historique, routes `history/session/{id}` et `history/session/{id}/feedback`, fin de séance), `app/.../feature/live/LiveSessionRoute.kt` (`SessionDoneScreen` provisoire retiré), `strings_live.xml` (chaînes provisoires retirées).
- **Hors périmètre, signalé** : `app/src/test/.../ui/FuelAppTest.kt`. Le titre « Historique » double désormais le libellé de l'onglet ; le test vise l'onglet par son rôle et attend le texte de l'historique vide.

### Écarts et points à valider
- **Formulaire ≠ maquette 015** : la maquette proposait « Estomac » en 3 niveaux, « Soif » et « Crampes » Oui/Non. J'ai suivi HIS-2 CA1 et le modèle `Feedback` de l'architecture : énergie 1–5, confort digestif 1–5, symptômes à cocher (dont crampes), texte libre. Pas de question « Soif ». À valider par le designer et le PO.
- Libellés des notes : énergie « Très faible · Faible · Correcte · Bonne · Excellente » (repris de la maquette) ; confort digestif « Très mauvais · Mauvais · Moyen · Bon · Parfait » (proposition, à valider).
- « Modification » d'une séance terminée = ressenti + statut des prises. La durée réelle et les paramètres du calcul d'une séance terminée ne sont pas modifiables (023 CA4 : calcul en lecture seule).
- « Pas pris » enregistre `SKIPPED` : l'origine `MISSED` (« Non confirmé ») d'une prise corrigée deux fois n'est pas gardée.
- Saisie a posteriori limitée aux séances prévues dans l'appli. Créer de zéro une séance passée demanderait un sélecteur de date dans « Nouvelle séance » (hors périmètre, comme au 023).
- Pas de graphique au-delà des barres prévu/réalisé (le graphique « g/h vs énergie » relève de HIS-4, V2).
- Deux avertissements lint `PluralsCandidate` (« %1$d sur %2$d ») : faux positifs, laissés.

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` — vert le 29/11/2026 (appli 554 tests dont 15 ignorés, données 74 dont 1 ignoré, moteur 316, réseau 52).
- Tests ajoutés :
  - `:data` `SessionHistoryTest` : contenu et ordre de l'historique, filtres sport/période sur le départ réel, enregistrement a posteriori, corrections refusées pendant une séance ou sur une autre séance, « tout pris », ressenti remplacé puis supprimé avec la séance ;
  - `HistoryModelTest` : prévu/réalisé, prise mixte, estimation bornée, « à la soif », pastille de sel, non démarrée, périodes en heure de Paris, formulaire ;
  - `HistoryViewModelTest` (Room en mémoire, `viewModels.track` + `stopAll()` avant `db.close()`) ;
  - `HistoryScreensTest` (deux appuis + Enregistrer, cibles ≥ 56/48 dp, « Plus tard », filtres, origine, estimation, « À la soif », confirmation de suppression, « Enregistrer comme faite »).
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*HistoryCaptureTest"` → `016-ressenti-{clair,sombre}.png`, `016-liste-{clair,sombre}.png`, `016-fiche-{clair,sombre}.png` (360 dp ; ignorées par git comme les autres captures).
- Parcours manuel : démarrer une séance courte, marquer une prise, maintenir « Terminer » ⇒ formulaire. Le remplir ou toucher « Plus tard », puis ouvrir Historique ⇒ la séance, la fiche, « Marquer pris » sur une prise non confirmée (les totaux changent), « Modifier le ressenti », « Supprimer la séance » ⇒ confirmation.

### Procédure du test d'usage chronométré (HIS-2 CA2, porteur)
1. Sur le téléphone, terminer une séance (ou, plus vite : Historique › une séance › « Noter le ressenti »).
2. Lancer un chronomètre au moment où le formulaire s'affiche.
3. Choisir l'énergie, le confort digestif, cocher un symptôme (sans note libre), toucher « Enregistrer le ressenti ».
4. Arrêter le chronomètre au retour à l'écran précédent. Attendu : ≤ 30 s. Refaire une fois avec des gants et une fois en marchant ; noter les temps ici et cocher la case si les trois essais passent.

## QA (29/11/2026, `feature/016-historique-ressenti` 18144a3)

**Verdict : non conforme.** Un bug majeur est ouvert (BUG-039) et un bug mineur (BUG-038). Tous les autres critères vérifiables passent. HIS-2 CA2 reste au porteur.

`./gradlew spotlessCheck lint test assembleDebug` est vert après les ajouts QA. Résultats : appli 580 tests dont 17 ignorés, données 74 dont 1 ignoré, moteur 316, réseau 52. Les 17 ignorés de l'appli = 15 existants + les 2 tests QA en attente des corrections BUG-038 et BUG-039. Détail des cas : `docs/tests.md` § 20.

Tests ajoutés :
- `HistoryQaTest` (20 cas, dont 2 `@Ignore`) ;
- `HistoryQaScreensTest` (6 cas).

| Critère | Vérification | Résultat |
|---|---|---|
| HIS-1 CA1 — séance terminée enregistrée automatiquement | contrôleur réel (start, prises, pause, stop) ⇒ séance dans l'historique (Q-HI01) ; interrompue listée (Q-HI05) | passe |
| HIS-1 CA1 — saisie a posteriori | prévue passée ⇒ « Pas démarrée » à la fin prévue pile (Q-HI06) ⇒ « Enregistrer comme faite » ⇒ prises à confirmer (Q-HI07) | passe |
| HIS-1 CA2 — réalisé = prises « Pris » | totaux de ligne, prise mixte, produits supprimés, boisson estimée au prorata de la durée réelle hors pauses, « À la soif » (Q-HI01 à Q-HI04) | passe. Durée faussée pour une séance interrompue : **BUG-038** (mineur) |
| HIS-1 CA3 — modification et suppression avec confirmation | MISSED ⇒ Pris ⇒ Pas pris, « Tout marquer « Pris » » (Q-HI03), refus pendant la séance et la pause (Q-HI11), suppression en cascade (Q-HI12), confirmation (test du développeur) | passe, **sauf BUG-039** (majeur) : une séance en cours ouverte depuis la fiche est montrée « Pas démarrée » et supprimable |
| HIS-2 CA1 — formulaire ignorable | 2 notes + Enregistrer, « Plus tard » (Q-HI13), retour système (Q-HI17), process death (Q-HI14), note de 500 caractères (Q-HI15), séance supprimée pendant la saisie (Q-HI16) | passe |
| HIS-2 CA2 — ≤ 30 s | test d'usage chronométré | **non vérifié** (porteur) |
| HIS-3 CA1 — liste filtrable | ordre, sport × période, minuit pile, fuseau, heure d'été (Q-HI08 à Q-HI10) | passe |
| HIS-3 CA2 — fiche prévu vs réalisé + ressenti | fiche avec estimation libellée, ressenti, prises (test du développeur, captures), valeurs extrêmes (Q-HI20) | passe |
| Origine de la séance | « Origine : Intervals.icu — nom » et logo (test du développeur, captures) | passe |
| Accessibilité minimale | zones de toucher ≥ 48 dp pour **tous** les éléments touchables en sombre (Q-HI18), contrastes AA (Q-HI19), libellés des notes, des corrections et des filtres | passe |

Remarque hors ticket : en sombre, les puces sélectionnées et « Plus tard » prennent les couleurs Material 3 par défaut (mauve et bleu), pas la palette. Cela relève du report de la palette dans le schéma M3 (ticket 024).

Non vérifié : aucun essai sur émulateur ni sur appareil. Le parcours « Terminer » ⇒ formulaire, la vraie mort de processus et le passage de minuit appli ouverte ne sont pas exercés (voir `docs/tests.md` § 20.3).

## Corrections après revue et QA (développeur, 29/11/2026)
- **BUG-039 (majeur)** : une séance `RUNNING` ou `PAUSED` donne l'état `IN_PROGRESS`. La fiche se met à jour en direct et propose « Ouvrir la séance en cours ». Elle ne propose plus ni « Enregistrer comme faite », ni corrections, ni ressenti, ni « Supprimer ». La suppression passe par `deleteIfNotActive`, transactionnelle et refusée pour une séance en cours ou en pause ; `onDeleted` n'est appelé que si la séance a bien été supprimée. Test QA réactivé. Le bug est corrigé.
- **BUG-038** : pour une séance interrompue, la durée réelle est bornée à la durée prévue et aucun g/h n'est affiché (fin réelle inconnue). Test QA réactivé. Le bug est corrigé.
- **Mineur 3** : `recordAsDone(sessionId, profile)` fige l'intervalle des prises, le rythme d'hydratation et l'option « gorgées » effectifs, comme au démarrage du 015. On garde d'abord les valeurs de la séance ; sinon, ou pour un rythme hors des choix proposés, on prend celles du profil.
- **Mineur 4** : « 3 mois » commence à `minusMonths(3).plusDays(1)` et « 1 an » à `minusYears(1).plusDays(1)`, sur le même principe que « 7 jours » (aujourd'hui inclus).
- **Mineur 5** : le KDoc de `HistoryViewModel` précise que « maintenant » n'est relu qu'au changement de filtre ou au réabonnement.
- **Mineur 6** : si la séance a été supprimée pendant la saisie du ressenti, « Enregistrer » ne fait aucune écriture et quitte l'écran. Le test QA correspondant a été adapté à ce comportement.
- **Mode sombre** : la palette validée est appliquée aux composants Material 3 des écrans 016 (`HistoryTheme` : puces, boutons, champ, barre de titre, dialogue). Les puces sélectionnées sont maintenant vert sapin, et « Plus tard » prend la couleur primaire de la palette.
- Inchangé, comme demandé : sodium « À la soif » et champs du ressenti (le choix du porteur est en attente).
- Vérifications : `spotlessCheck lint test assembleDebug` vert (appli 583 tests dont 15 ignorés, données 76 dont 1 ignoré, moteur 316, réseau 52). Les captures 016 ont été régénérées.

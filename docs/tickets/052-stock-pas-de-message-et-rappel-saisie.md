# Ticket 052 — Stock : pas de message « Stock insuffisant », rappel de saisie du stock à la création d'un produit

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — développé le 01/12/2026 (branche `feature/052-stock-message-et-saisie`)
- **Taille** : S
- **Dépendances** : 049 (stock), 050 (proposition limitée au stock)

## Décisions du porteur (01/12/2026)
1. **Limite de la proposition** : un produit ne dépasse jamais son stock **quand celui-ci est renseigné**, quel que soit le produit, sauf les boissons, qui n'ont pas de stock. Un produit dont le stock **n'est pas renseigné** reste proposable **sans limite**, comme aujourd'hui.
2. **Pas de message « Stock insuffisant »** : quand la cible n'est pas atteignable à cause du stock, **aucun message** n'est affiché, les jauges suffisent. La raison habituelle du nutriment concerné, devenue fausse, reste masquée (règle du 050). Les autres raisons, qui n'ont rien à voir avec le stock, restent affichées.
3. **Rappel à la création d'un produit** : à l'enregistrement d'un **nouveau** produit personnel (hors boisson) dont le **stock est laissé vide**, un dialogue demande :
   « Stock non renseigné : le produit sera proposé sans limite. » — **Continuer** (enregistrer sans stock) / **Annuler** (revenir au champ Stock pour le saisir).

## Critères d'acceptation
- [x] CA1 : le motif `STOCK_INSUFFICIENT`, ses textes et la liste des produits en cause sont retirés de l'écran. Le moteur peut garder le diagnostic s'il sert à masquer la raison devenue fausse, sans afficher de message. Aucun texte de stock dans la proposition.
- [x] CA2 : non-régression du 050 : stock renseigné jamais dépassé, stock vide sans limite, boissons sans limite. Tests mis à jour.
- [x] CA3 : dialogue de rappel à la création (pas à la modification) d'un produit non-boisson sans stock. « Annuler » met le focus sur le champ Stock ; « Continuer » enregistre. Une copie de générique ou de modèle est une création. Textes tutoyés, cibles ≥ 48 dp.
- [x] CA4 : tests (aucun message stock, raisons hors stock conservées, dialogue Continuer et Annuler, pas de dialogue pour une boisson ni à la modification) ; captures `docs/captures/052-*.png` (dialogue).

## Réalisation (developpeur, 01/12/2026)

### Moteur (`:engine`)
- `ProposalIssue.STOCK_INSUFFICIENT` et `PlanProposal.stockShortItemIds` **supprimés** (la recherche des produits en cause aussi).
- Le diagnostic du 050 devient `PlanComposer.withoutStockReasons` : il ne sert plus qu'à **masquer la raison devenue fausse**. Un nutriment sous sa zone dans le plan limité mais pas dans le plan sans limite (même au-dessus de la cible, BUG-080) perd sa raison habituelle (`CARB_TARGET_NOT_REACHED`, `WATER_TARGET_NOT_REACHED`, `SODIUM_TARGET_NOT_REACHED`, `SODIUM_FAVORITE_NOT_USABLE`). Aucun motif n'est ajouté ; les autres raisons restent.
- **Limites inchangées** : `unitLimits`, `inStock`, stock vide sans limite, boissons sans limite (`FuelingPlanOps.stockLimits` non modifié). Sans stock, un seul calcul, plan identique (BUG-042).
- `ENGINE_VERSION` reste à 5 (ligne d'historique ajoutée dans `EngineInfo.kt`).

### Appli
- Proposition : `FuelingUiState.stockShortNames`, le paramètre `stockShortNames` de `ProposalIssue.text`, `joinNames` et les textes `proposal_issue_stock_insufficient`, `proposal_issue_stock_insufficient_products`, `list_and` supprimés (code mort).
- Éditeur de produit :
  - `ProductForm.stockLeftEmpty` : stock possible (pas une boisson) et champ vide ;
  - `ProductEditorViewModel.save()` : en **création** (dont copie d'un générique ou d'un modèle et « Dupliquer ») avec `stockLeftEmpty`, le formulaire valide n'est pas enregistré, `stockReminder` passe à vrai (gardé dans le `SavedStateHandle`). Un formulaire invalide montre d'abord ses erreurs. Jamais en modification ;
  - `saveWithoutStock()` (« Continuer ») enregistre sans stock ; `cancelStockReminder()` (« Annuler », ou retour) ferme le dialogue et demande le focus sur le champ Stock (`focusStock`, consommé par `stockFocused()`) ;
  - écran : `StockReminderDialog` (texte « Stock non renseigné : le produit sera proposé sans limite. », boutons « Annuler » / « Continuer », ≥ 48 dp), focus par `FocusRequester` sur le champ « En stock » (`PRODUCT_STOCK_FIELD_TAG`), qui défile jusqu'à lui.
- Un stock à 0 est une valeur : pas de rappel. Après un échec d'écriture, un nouvel essai redemande la confirmation.

## Tests
- `ProposalStockTest` et `ProposalStockQaTest` mis à jour : plus aucun motif stock ; raisons fausses masquées (épuisé, BUG-080 `Q-050-1b`, tout à 0) ; raisons hors stock gardées (plafond 120 g/h, aucune boisson, sodium vrai sans limite) ; `P-050-3` réécrite (aucun motif, raison masquée quand le plan sans limite atteint la zone, déterminisme) ; `P-050-1`, `P-050-2`, `Q-050-5` (stock jamais dépassé) inchangées. Non-régression BUG-042 (`ProposalSodium*`, `ProposalProductChoiceTest`, `ProposalRealisticCasesTest`, `PlanComposer*Test`) verte sans modification.
- Appli : `FuelingViewModelTest`, `FuelingStockProposalQaTest` (aucun texte de raison ne contient « stock »), `FuelingPlanTest` (test de `joinNames` retiré).
- Nouveaux : `ProductStockReminderTest` (`stockLeftEmpty`, rappel puis Continuer, Annuler + focus, stock 0, boisson, modification, formulaire invalide, copie de modèle et « Dupliquer », mort du processus) ; `ProductStockReminderScreenTest` (dialogue affiché, boutons ≥ 48 dp, Continuer enregistre, Annuler met le focus sur le champ Stock, pas de dialogue pour une boisson ni en modification).
- Adaptés au dialogue (clic sur « Continuer ») : `ProductsViewModelsTest`, `ProductsScreenTest`, `ProductIconScreenTest`, `ProductDuplicateNavigationTest`.
- Captures (`FUEL_CAPTURES_DIR`, dossier ignoré par git) : `docs/captures/052-rappel-stock-{clair,sombre}.png` (`ProductStockReminderCaptureTest`) ; `FuelingStockCaptureTest` produit désormais `052-proposition-sans-message-stock-{100,200}-{clair,sombre}.png` (3 produits épuisés, seules « aucune boisson » et « aucun favori salé » restent).
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **vert**. `:engine` : 363 tests, 0 échec ; couverture des instructions 98,5 % (15 538 sur 15 781). `:app` : 962 tests, 53 ignorés (captures et `@Ignore` antérieurs), 0 échec.

## Comment tester
1. Cas n° 1 de BUG-042, Protein bar X à 0, « Proposer un plan » : plus de bar X, aucune ligne « Stock insuffisant » ni « plus de sel t'éloignerait… » ; la jauge sodium montre le manque.
2. Gel de 40 g seul favori, 2 en stock, séance 1 h à 150 g/h : 2 gels ; les raisons plafond 120 g/h restent.
3. Produits → nouveau gel sans stock → « Enregistrer » : dialogue. « Annuler » : le curseur est dans « En stock ». Saisir 10, enregistrer : pas de dialogue.
4. Nouveau gel sans stock → « Continuer » : enregistré sans stock. Nouvelle boisson : pas de dialogue. Modifier un produit sans stock : pas de dialogue. Copie d'un modèle ou « Dupliquer » : dialogue.

## Hors périmètre, à signaler
- `docs/tests.md` § 40 (lignes Q-050-x) décrit encore le motif `STOCK_INSUFFICIENT` : à mettre à jour par la QA.
- Fiches 050, BUG-080 et BUG-081 non modifiées (historique) : le texte de BUG-081 n'existe plus.

## Revue et QA (01/12/2026)

**Verdict : favorable, aucun bug bloquant ni mineur (pas de fiche BUG).**

### Revue
- CA1 : motif `STOCK_INSUFFICIENT`, `stockShortItemIds`, `stockShortNames`, `joinNames`, textes `proposal_issue_stock_insufficient*` et `list_and` retirés sans reste (recherche dans le code et les ressources). `withStockDiagnosis` devient `withoutStockReasons` : même condition de retrait qu'avant (plan limité sous la zone, plan libre pas sous la zone, BUG-080 compris), plus aucun ajout. Champs `favorites` de `Planned` et `amount(item, …)` supprimés proprement.
- Raisons hors stock conservées (plafond 120 g/h, aucune boisson, sodium vrai sans limite) ; limites (`unitLimits`, `FuelingPlanOps.stockLimits`) non modifiées ; `ENGINE_VERSION` inchangée, justifiée.
- Dialogue : création seulement (`mode == CREATE`, copies de générique, `copyFromId` et « Dupliquer » comprises) ; jamais pour une boisson (`Stock.tracks`), à la modification ni pour un stock à 0 ; formulaire invalide ⇒ erreurs d'abord. « Annuler » et le retour système ferment et mettent le focus sur « En stock » ; « Continuer » protégé contre le double appui (`stockReminder` remis à faux avant l'écriture). Dialogue gardé après la mort du processus. Après un échec d'écriture, un nouvel essai redemande la confirmation (choix documenté, acceptable).
- Tests adaptés non affaiblis : les assertions sur le motif sont remplacées par des assertions plus fortes (liste exacte des raisons, aucun texte contenant « stock », plan identique au plan libre ⇒ mêmes raisons).
- Textes : « Stock non renseigné : le produit sera proposé sans limite. », « Annuler », « Continuer » ; aucune mention d'IA dans le code, la fiche ou les commits.

Remarques (non bloquantes) :
- `ProductsViewModels.kt` (`cancelStockReminder`) : `focusStock` n'est pas gardé dans le `SavedStateHandle` ; une mort du processus juste après « Annuler » perd le focus. Sans conséquence.
- `PlanComposer.kt` : le KDoc de `Planned` parle encore de « diagnostic du stock (ticket 050) », toujours exact.

### QA
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : vert. `:engine` 363 tests, 0 échec, couverture 98,5 % (15 538 / 15 781) ; `:app` 968 tests (53 ignorés), 0 échec.
- Ajout : `ProductStockReminderQaTest` (Q-052-1 à Q-052-6 : double appui, stock en espaces, « Dupliquer » + mort du processus, « Annuler » + mort du processus, copie par `copyFromId`, retour système = Annuler). Tous verts.
- Captures régénérées et relues : `052-rappel-stock-{clair,sombre}.png` (dialogue lisible, deux boutons), `052-proposition-sans-message-stock-*.png` (aucun message stock, seules « aucune boisson » et « aucun favori salé »).
- `docs/tests.md` : § 40 mis à jour (motif retiré), § 41 ajouté.
- Non vérifié : essai sur le S25 (clavier au focus, défilement réel jusqu'au champ).

# Ticket 049 — Stock des produits et seuil d'alerte

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — développeur (30/11/2026), branche `feature/049-stock-produits` (PR #48) ; captures validées par le porteur (30/11/2026)
- **Taille** : M
- **Dépendances** : 012, 027 et 029 (produits), 016 (prises « Pris » en fin de séance), 017 (export et import), 032 (icônes)

## Besoin (porteur)
Dans le menu Produits, l'athlète connaît son **stock** de chaque produit et suit son **réapprovisionnement**.

## Décisions du porteur (30/11/2026)
- **Décompte automatique** : les prises marquées « **Pris** » retirent les unités consommées du stock. Le stock reste corrigeable à la main.
- **Réapprovisionnement** : un **seuil d'alerte par produit** affiche un badge « Stock bas » quand le stock passe sous ce seuil. Pas de liste de courses, ni d'historique des achats, ni d'alerte avant séance pour le moment.
- **Boissons** : **pas de gestion de stock pour les boissons**. Pour un produit de type boisson : ni section Stock ni seuil dans l'éditeur, ni « X en stock » ni badge dans la liste, aucun décompte (y compris dans une prise mixte) ; à l'import, un stock sur une boisson est ignoré sans refuser le fichier. Un produit qui passe au type boisson perd son stock et son seuil.
- **Suppression d'une séance** : supprimer une séance **ne rend pas** le stock (ce qui a été pris est consommé).
- **Retrait partiel (remarque 1 de la QA)** : accepté. Une prise qui ne peut retirer qu'une partie (stock 1, prise de 2) n'est pas signalée pour l'instant ; seul le badge « Épuisé » de la liste montre le stock à 0.
- **Revue + QA** : acceptées avec réserve ; réserve levée par la correction de BUG-078 (voir plus bas).

## Critères d'acceptation
- [x] CA1 : chaque produit personnel a un **stock** (facultatif, en unités ; **pas de stock pour une boisson**, décision du porteur du 30/11). Les génériques et modèles n'ont pas de stock.
- [x] CA2 : l'éditeur de produit permet de saisir le stock et le **seuil d'alerte** (facultatif). Des boutons rapides +1, −1 et « + N » (réception d'un achat) se trouvent sur la fiche ou dans la liste.
- [x] CA3 : dans la liste des produits, le stock s'affiche sous chaque produit (« 12 en stock »). Le badge « **Stock bas** » apparaît quand stock ≤ seuil, avec du texte : la couleur n'est jamais seule.
- [x] CA4 : **décompte automatique** quand une prise passe à « Pris » (séance en cours, notification ou montre, fiche de l'historique). On retire la quantité de ce produit dans la prise ; une prise mixte décompte chaque produit. Si la prise repasse à « Pas pris » ou est annulée, le stock est rétabli : aucun double décompte, idempotent. Le stock ne descend jamais sous 0 et l'appli le signale. Un produit sans stock renseigné n'est pas décompté.
- [x] CA5 : persistance avec une migration Room automatique (schéma exporté, test). Export et import (017) incluent le stock et le seuil ; les anciens fichiers restent importables.
- [x] CA6 : mode sombre, cibles ≥ 48 dp, textes tutoyés ; tests (décompte, annulation, prise mixte, plancher à 0, migration, import) ; captures `docs/captures/049-*.png` (liste avec stock et « Stock bas », éditeur ; clair et sombre).

## Hors périmètre (pour plus tard)
Liste de courses, historique des achats, alerte avant une séance quand le plan dépasse le stock.

## Réalisation (développeur, 30/11/2026)

### Données (`:data`, base v8, migration automatique 7 → 8)
- `ProductEntity.stock` et `stockAlertThreshold` (nullables, `null` = non suivi / aucun seuil). Un générique n'en a jamais (le DAO refuse d'écrire son stock, l'import refuse un générique avec stock).
- `ScheduledIntakeEntity.portionsJson` : liste `IntakePortion(productId, quantity, deducted?)`, une par produit de la bibliothèque présent dans la prise (prises mixtes comprises). Écrite par `ScheduleMapping.toPlannedIntakes` à l'enregistrement des horaires ; conservée quand les horaires enregistrés sont relus puis réenregistrés (`RestoredIntake.portions`).
- Décompte dans la **même transaction Room** que le changement de statut : `SessionDao.updateIntakeStatus` (séance en cours : écran, notification, montre, « Annuler »), `correctIntake` et `markAllTaken` (fiche de l'historique) sont devenus `@Transaction` et appellent `syncStock`. Vers `TAKEN` : chaque produit au stock suivi perd sa part, au plus son stock (plancher 0) ; la quantité réellement retirée est notée dans `deducted`. Depuis `TAKEN` : le produit récupère exactement `deducted`. Idempotent (une part décomptée ne l'est pas deux fois, une part non décomptée n'est jamais rendue) ; un produit sans stock n'est pas décompté.
- Calculs purs dans `Stock` (`data/model/Stock.kt`) : plancher, arrondi à 6 décimales ramené à l'entier à moins de 1e-4 près (trois tiers de bidon retirés de 3 donnent 2, pas 2,000001), parts, seuil.
- Éditeur : `ProductRepository.update` écrit le seuil mais **pas** le stock ; le stock passe par `setStock`, appelé seulement si la saisie du stock a changé. Un décompte fait pendant que l'éditeur est ouvert n'est donc pas écrasé.
- Export / import (017) : `stock`, `stockAlertThreshold` des produits et `portions` des prises, champs facultatifs, **format inchangé (2)**. Les anciens fichiers s'importent sans stock suivi. Refusés : stock ou seuil négatif, stock sur un générique, part qui désigne un produit absent du fichier ou dont le retrait dépasse la quantité. Une prise importée qui n'est pas « Pris » perd son retrait noté.

### Écrans (`feature/products`)
- Liste : « 12 en stock » sous chaque produit personnel suivi ; badge écrit « Stock bas » (stock ≤ seuil) ou « Épuisé » (stock à 0 : c'est le signal du plancher), couleurs « sous la cible » de la palette (`belowTarget` sur `belowTargetContainer`, déjà vérifiées AA). Rien pour un modèle ni pour un produit non suivi.
- Éditeur : section « Stock » en fin de fiche : « En stock (unités) » (section absente pour une boisson), boutons −1, +1, « + N » (dialogue « Ajouter un achat », quantité reçue ajoutée au stock), « Seuil d'alerte ». Boutons ≥ 48 dp avec libellé d'accessibilité. Bornes 0 à 10 000. Une copie (« Dupliquer » ou à partir d'un modèle) part sans stock, seuil gardé.

### Limites et points pour le PO / le porteur
- **Boissons** : sans stock, par décision du porteur (voir « Décisions ») ; la question des bidons de la piste hydratation (ticket 028), qui ne sont pas des prises, ne se pose donc plus.
- Prises enregistrées **avant** ce ticket (sans parts) et ajouts manuels : jamais décomptés. Réenregistrer les horaires d'une séance prévue lui donne ses parts.
- Supprimer une séance ne rend pas le stock : **décision du porteur** (30/11), comportement conservé.
- Le plancher à 0 est signalé par le badge « Épuisé » de la liste, pas par un message pendant la séance (l'écran de séance reste centré sur la prise).
- Le stock affiché est arrondi à 2 décimales (une prise peut contenir une fraction d'unité, ex. une demi-barre).

### Fichiers
- `data/` : `model/Stock.kt` (nouveau), `db/entity/ProductEntity.kt`, `db/entity/ScheduledIntakeEntity.kt`, `db/FuelDatabase.kt` (v8), `db/dao/ProductDao.kt`, `db/dao/SessionDao.kt`, `repository/ProductRepository.kt`, `backup/BackupFormat.kt`, `schemas/…/8.json` (nouveau).
- `app/` : `feature/fueling/ScheduleModel.kt`, `feature/products/ProductForm.kt`, `ProductsViewModels.kt`, `ProductsScreens.kt`, `res/values/strings_products.xml`.
- Docs : `docs/architecture.md` (§5.2, §5.4, historique 0.5), cette fiche.
- Tests ajoutés : `data` — `StockTest`, `IntakeStockTest` (décompte, répétition, Annuler, Sauté, prise mixte, plancher 0, produit sans stock, générique, corrections et « Tout marquer pris » de l'historique, éditeur qui n'écrase pas le décompte), `StockMigrationTest` (7 → 8 et 1 → 8), `StockBackupTest` (aller-retour, ancien fichier, refus) ; `app` — `ProductStockTest` (formulaire, boutons, éditeur), `ProductStockScreenTest` (liste, badges, boutons ≥ 48 dp, boisson sans stock), `ScheduleStockTest` (parts des prises mixtes, relecture), `LiveStockTest` (`decide` / `undo` du contrôleur de séance), `ProductStockCaptureTest` (captures).

## Comment tester
- Auto : `./gradlew spotlessCheck lint test assembleDebug`.
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests '*ProductStockCaptureTest'` → `docs/captures/049-liste-clair.png`, `049-liste-sombre.png`, `049-editeur-clair.png`, `049-editeur-sombre.png` (non versionnées).
- Manuel (appareil) : Produits → un gel → stock 5, seuil 3 → Enregistrer : « 5 en stock ». Composer le ravito d'une séance avec ce gel, enregistrer les horaires, démarrer la séance : « Pris » sur une prise d'un gel → 4 en stock ; « Annuler » → 5 ; « Pris » depuis la notification puis l'écran → un seul décompte. Terminer ; dans l'historique, « Non prise » puis « Pris » → le stock suit. Descendre à 3 → badge « Stock bas » ; à 0 → « Épuisé ». Exporter puis importer : stock et seuil conservés. Une boisson : pas de section Stock dans sa fiche, rien dans la liste ; un gel passé en boisson perd son stock.

## Revue et QA (30/11/2026)

**Verdict : accepté avec réserve** (un bug mineur, BUG-078 ; le décompte lié aux prises est juste). Captures à valider par le porteur.

### Revue de code
- **Décompte (OK)** : toutes les transitions passent par `SessionDao` en `@Transaction` (lecture de la prise, écriture conditionnelle du statut, `syncStock`) : « Pris », « Sauté », « Annuler » (`LiveSessionController.decide` / `undo` → `updateIntakeStatus`), MISSED (`markMissed`, `fireOrMiss` : jamais depuis `TAKEN`, donc sans effet sur le stock), corrections et « Tout marquer pris » de l'historique. L'écriture conditionnelle `status != :status` rend la répétition sans effet ; deux actions simultanées (téléphone + montre + notification) sont sérialisées par la transaction Room : un seul décompte (vérifié avec 12 appels concurrents).
- **Quantité retirée / restitution (OK)** : `deducted` mémorise ce qui a réellement été retiré (plancher 0) ; seul `deducted` est rendu ; un stock « plus suivi » entre-temps ne repart pas ; un achat saisi pendant qu'une prise est « Pris » est gardé à l'annulation. Tiers de bidon : 3 → 2 → 3 exacts.
- **Génériques, produits sans stock, prises sans parts, prises mixtes (OK)**.
- **Migration 7 → 8 (OK)** : automatique, colonnes nullables, schéma 8 exporté, test 7 → 8 et 1 → 8.
- **Export / import (OK)** : format 2 inchangé, champs facultatifs ; vrai export du 017 importé sans stock et ses prises ne décomptent jamais ; refus cohérents (stock / seuil négatif, stock sur un générique, part vers un produit absent, retrait > quantité).
- **Éditeur (réserve)** : enregistrer d'autres champs ne touche pas au stock décompté entre-temps (OK), mais +1, −1 et « + N » écrivent une valeur absolue calculée sur le stock lu à l'ouverture : un décompte concurrent est écrasé, de même après une mort du processus ⇒ **BUG-078** (`ProductForm.kt:236-241`, `ProductsViewModels.kt:154`, `:264-265`).
- **UI (OK)** : badges écrits « Stock bas » / « Épuisé » + couleur (`belowTarget` / `belowTargetContainer`) ; boutons ≥ 48 dp avec libellé ; textes tutoyés ; aucune mention d'IA (code, chaînes, commits).

### Remarques (non bloquantes, pour le PO / le développeur)
1. « Le stock ne descend jamais sous 0 et l'appli le signale » : le seul signal est le badge « Épuisé » de la liste ; une prise qui n'a pu retirer qu'une partie (stock 1, prise de 2) n'est signalée nulle part. À trancher par le PO.
2. `ProductsViewModels.kt:261-265` : `update` puis `setStock` dans deux transactions ; un échec de la seconde laisse le reste enregistré et affiche « erreur ».
3. Import : stock et seuil non bornés à 10 000 (`BackupFormat.kt:521`) ; un fichier modifié à la main à 50 000 s'importe, puis l'éditeur refuse d'enregistrer le produit tant que le stock n'est pas corrigé.
4. « + N » au-delà de 10 000 et −1 sur un produit non suivi : la valeur est ramenée en silence à 10 000 ; −1 sur un stock vide démarre le suivi à 0 (« Épuisé »).
5. Boissons de la piste hydratation (028) non décomptées : point déjà ouvert pour le PO.

### QA
- `./gradlew spotlessCheck lint test assembleDebug` : spotless, lint et assemble OK ; **1 497 tests, 1 échec, 53 ignorés**. L'échec (`TabStackQaTest`, ticket 045) est indépendant du 049 et lié à l'heure (vers 23 h UTC) ⇒ **BUG-079**.
- Tests ajoutés : `IntakeStockQaTest` (data, 8), `StockBackupQaTest` (data, 2), `ProductStockEditorQaTest` (app, 3 dont 1 `@Ignore` BUG-078). Détail : `docs/tests.md` §39.
- Non vérifié : appareil réel (S25) et montre réelle, captures `049-*.png` (non générées ici, à valider par le porteur), mode sombre à l'œil.

## Reprise après les décisions du porteur (développeur, 30/11/2026)
- Une seule règle, `Stock.tracks(type)` (tous les types sauf `DRINK`), appliquée partout :
  - éditeur : section Stock et seuil masquées pour une boisson ; `ProductForm.withType(DRINK)` vide stock et seuil ; une saisie invalide restée sur une boisson ne bloque pas l'enregistrement et n'est pas écrite ;
  - liste : ni « X en stock » ni badge pour une boisson ;
  - base : `ProductDao.updateEditable` efface stock et seuil quand le type devient boisson ; `setStock` refuse une boisson ; `ProductRepository.add` n'enregistre pas de stock pour une boisson ;
  - décompte : `SessionDao.stockOf` ignore les boissons, donc une prise mixte gel + boisson ne décompte que le gel ;
  - import : stock et seuil d'une boisson ignorés (même négatifs), le fichier reste accepté.
- Libellé « En stock (contenants) » retiré.
- Tests ajoutés : `IntakeStockTest` (boisson jamais décomptée, même dans une prise mixte ; `setStock` refusé ; passage en boisson qui efface), `StockBackupTest` (stock d'une boisson ignoré à l'import), `ProductStockTest` (formulaire et éditeur qui passent en boisson), `ProductStockScreenTest` (pas de section Stock dans l'éditeur, ni stock ni badge dans la liste).

## Suites de la revue et de la QA (développeur, 30/11/2026)
- **BUG-078 corrigé** : les boutons −1, +1, « + N » enregistrent une **variation** ajoutée à la valeur en base au moment d'enregistrer ; une valeur tapée est écrite telle quelle ; rien n'est écrit si le stock n'a pas été touché. Produit et stock sont enregistrés dans **une seule transaction** (`ProductDao.updateWithStock`, remarque 2). Après la mort du processus, la saisie restaurée est recalée sur la base (`ProductForm.rebasedOn`). Test QA réactivé.
- **BUG-079 corrigé** (indépendant du 049) : horloge de l'accueil injectable (`AppContainer.clock`), `TabStackQaTest` sur horloge fixe.
- **Remarque 3** : à l'import, stock et seuil bornés à 10 000 (un fichier retouché à la main reste enregistrable).
- **Remarque 4** : « + N » au-delà de 10 000 affiche « Le stock est limité à 10 000 : tu peux en ajouter N au plus. » et « Ajouter » reste inactif ; +1 et « + N » inactifs au plafond ; −1 inactif sur un produit non suivi (ne démarre pas le suivi) ou à 0.
- **Remarque 1** : acceptée, rien n'est signalé pour l'instant (voir « Décisions »).
- **Remarque 5** : sans objet (boissons sans stock).
- Test QA `IntakeStockQaTest` « tiers de bidon » passé sur un produit « Autre » (une boisson n'a plus de stock ; les fractions d'unité restent possibles).
- Fichiers : `data/model/Stock.kt` (`StockChange`, `Stock.MAX`, `Stock.added`), `db/dao/ProductDao.kt`, `repository/ProductRepository.kt`, `backup/BackupFormat.kt` ; `app/.../AppContainer.kt`, `ui/FuelApp.kt`, `feature/products/ProductForm.kt`, `ProductsViewModels.kt`, `ProductsScreens.kt`, `res/values/strings_products.xml` ; tests `ProductStockTest`, `ProductStockScreenTest`, `ProductStockEditorQaTest`, `IntakeStockTest`, `IntakeStockQaTest`, `StockBackupTest`, `TabStackQaTest` ; fiches BUG-078, BUG-079, `docs/tests.md` §39.3.

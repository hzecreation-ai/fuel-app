# Ticket 029 — Produits génériques = modèles de création uniquement ; saisie adaptée au type de produit

- **Statut** : terminé (fusionné, PR #14, 28–29/11/2026) ; était en revue — branche `feature/029-generiques-modeles` (29/11/2026) ; décision du porteur (28/11/2026)
- **Taille** : M
- **Dépendances** : 012 (produits), 027 (édition claire), 013 (composition), 006/BUG-030 (proposition)

## Décision du porteur
Les produits génériques **ne doivent pas être utilisés dans un plan** : leurs valeurs moyennes fausseraient le calcul. Ils servent **seulement de modèles** pour créer un vrai produit, et prennent leur sens avec un écran de création **adapté au type de produit**.

- Ratio fructose facultatif sur les boissons : validé par le porteur (29/11).

## Critères d'acceptation
- [x] CA1 : un générique n'apparaît **pas** dans « Ajouter un produit » de la composition, ne peut **pas** être mis en favori, et n'est **jamais** proposé par « Proposer un plan ».
- [x] CA2 : dans l'onglet Produits, les génériques sont regroupés dans une section « **Modèles** » distincte de « Mes produits » ; les toucher ouvre « Nouveau produit à partir de … » (027 CA4).
- [x] CA3 : **création par type** : on choisit d'abord le type (Gel, Barre, Boisson, Pastille de sel, Autre) ; l'écran n'affiche que les champs utiles et pré-remplit avec le modèle du type :
  - Gel / Barre : glucides par unité, sodium, caféine (option), ratio fructose (option) ;
  - Boisson : volume du contenant (mL) + glucides **en g/L ou par contenant**, sodium (mg/L ou par contenant), caféine (option) ;
  - Pastille de sel : sodium (et potassium en option), pas de glucides ;
  - Autre : tous les champs.
- [x] CA4 : **pas de migration de données** (porteur, 28/11 : données de test supprimées, appli non publiée) ; garde simplement un comportement défensif : si un plan contient malgré tout un générique, l'afficher avec l'avertissement « Produit modèle : remplacez-le par un de vos produits », sans planter.
- [x] CA6 (porteur, 28/11/2026) : **suppression de la partie « Gels maison »** de l'écran de composition : un gel fait maison se déclare comme un produit ordinaire (type Gel, nom significatif, ex. « Mon gel maison 25 g »). Retirer aussi le réglage « ratio des gels maison » du profil et le code devenu inutile (UI, `HomemadeGelCalculator` et ses tests côté moteur, paramètres associés) en gardant la compatibilité de lecture des séances déjà enregistrées (instantanés existants lisibles ; `ENGINE_VERSION` à incrémenter si les paramètres sérialisés changent). Mettre à jour les hypothèses D1 du ticket 006.
- [x] CA5 : si l'utilisateur n'a encore aucun produit, la composition propose « Créer mon premier produit » (à partir des modèles) au lieu d'une liste vide.
- [x] Tests : exclusion des génériques (ajout, favoris, proposition), écrans par type, conversion g/L ↔ par contenant, avertissement de migration.

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **CA1 — génériques = modèles** : `ProductDao.setFavorite` et `observeFavorites` ignorent les génériques (`isBuiltIn = 1`) ; la liste « Ajouter des produits » de la composition ne montre que les produits de l'utilisateur (`FuelingUiState.ownProducts`) ; `addProduct` refuse un modèle ; « Proposer un plan » ne part que des favoris de l'utilisateur (même si une ancienne donnée marque un modèle favori) ; un modèle resté dans un plan n'est pas repris dans un modèle de plan.
- **CA2** : onglet Produits = Favoris · Mes produits · **Modèles** (ancien « Produits génériques », badge « Modèle », sans étoile) ; toucher un modèle ouvre « Nouveau produit à partir de … » (inchangé, 027 CA4).
- **CA3 — création par type** : « Ajouter un produit » ouvre d'abord le choix du type (Gel, Barre, Boisson, Pastille de sel, Autre) ; l'éditeur part du modèle de ce type (s'il existe) et n'affiche que les champs utiles (`ProductTypeFields`) :
  - Gel / Barre : glucides, sodium, caféine, ratio ;
  - Boisson : volume du contenant, puis **« par contenant » ou « par litre »** (g/L, mg/L ; conversion `DrinkConversion`, aperçu « Soit … par contenant », enregistrement toujours par contenant), sodium, caféine, ratio ;
  - Pastille de sel : sodium obligatoire, glucides à 0 ;
  - Autre : tous les champs.
  Les champs masqués ne sont ni contrôlés ni enregistrés. Nouveau type `ProductType.SALT_TABLET` et nouveau modèle « Pastille de sel 200 mg » (créé avec la base). `FOOD` et `HOMEMADE_GEL` restent lisibles mais ne sont plus proposés (un produit de ces types s'ouvre en « Autre » / « Gel »).
- **CA4** : pas de migration ; une ligne de plan rattachée à un modèle affiche « Produit modèle : remplacez-le par un de vos produits » (`FuelingPlanOps.modelLineKeys`), sans bloquer.
- **CA5** : sans produit à soi, la composition affiche « Créer mon premier produit » (choix du type puis éditeur à partir du modèle ; retour à la composition après enregistrement).
- **CA6 — gels maison retirés** : section « Gels maison » de la composition, réglage « ratio des gels maison » du profil (clé DataStore effacée à la prochaine écriture), `HomemadeGelCalculator` + tests, `HomemadeGelParameters` et les codes moteur associés supprimés. `ENGINE_VERSION` = **2** (bloc `homemadeGel` retiré des paramètres sérialisés, aucune valeur de calcul changée) ; un ancien JSON de paramètres (v1, avec `homemadeGel`) se relit à l'identique (test). Les anciens gels maison d'un plan enregistré (éléments sans produit, type `HOMEMADE_GEL`) restent lisibles et réenregistrables (test). Hypothèses D1 du ticket 006 mises à jour.

### Écarts et points à valider (PO / porteur)
- **Ratio fructose gardé pour les boissons** (facultatif), alors que CA3 ne le liste pas : sans lui, une boisson glucose + fructose compterait comme du glucose seul et déclencherait à tort l'alerte « transporteurs multiples ».
- **Potassium de la pastille de sel non ajouté** : il demanderait une colonne Room (migration de schéma) et le moteur ne l'utilise pas ; à faire dans un ticket dédié si besoin.
- **Valeur du modèle « Pastille de sel » : 200 mg de sodium** (ordre de grandeur des capsules usuelles, ≈ 200–250 mg) — hypothèse à valider. Il n'apparaît que sur une base **créée** après ce ticket (pas de migration, CA4) ; sinon la création « Pastille de sel » part d'un formulaire vide.
- Un modèle de création copié garde le nom « … (copie) » (027 CA2) : à renommer par l'utilisateur.
- `docs/besoins.md` (RAV-3, PRO-2) et `docs/tests.md` citent encore les gels maison : à mettre à jour par l'analyste / la QA (hors périmètre du développeur). `docs/architecture.md` a été ajusté a minima (tableau du profil, §6.5, écrans).

### Comment tester
- Auto : `./gradlew spotlessCheck :engine:check :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :app:assembleDebug` (vert le 29/11/2026). Tests ajoutés : `ProductFormByTypeTest` (champs par type, conversions g/L ↔ contenant, bornes), `ProductDaoTest` (modèle jamais favori, pastille de sel), `ProductsViewModelsTest` (groupes, `modelFor`, création sans modèle), `ProductsScreenTest` (choix du type, pastille, boisson par litre, pas d'étoile sur un modèle), `FuelingViewModelTest` (modèles jamais ajoutés ni proposés, ancien gel maison relu), `FuelingScreenTest` (premier produit, avertissement modèle), `FuelingPlanTest`, `EngineParametersSerializationTest` (JSON v1), `ProfileRepositoryTest` (clé du ratio effacée).
- Manuel (appareil, base neuve) : Produits → « Ajouter un produit » → Boisson → 750 mL, « par litre », 60 g/L et 800 mg/L → l'aperçu indique 45 g et 600 mg par contenant → enregistrer ; vérifier qu'aucun modèle n'a d'étoile ; dans « Composer le ravito », la liste ne propose que vos produits ; sans produit à vous, « Créer mon premier produit » ; Réglages → Profil n'a plus de ratio des gels.

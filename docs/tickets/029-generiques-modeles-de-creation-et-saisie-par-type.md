# Ticket 029 — Produits génériques = modèles de création uniquement ; saisie adaptée au type de produit

- **Statut** : à faire — décision du porteur (28/11/2026)
- **Taille** : M
- **Dépendances** : 012 (produits), 027 (édition claire), 013 (composition), 006/BUG-030 (proposition)

## Décision du porteur
Les produits génériques **ne doivent pas être utilisés dans un plan** : leurs valeurs moyennes fausseraient le calcul. Ils servent **seulement de modèles** pour créer un vrai produit, et prennent leur sens avec un écran de création **adapté au type de produit**.

## Critères d'acceptation
- [ ] CA1 : un générique n'apparaît **pas** dans « Ajouter un produit » de la composition, ne peut **pas** être mis en favori, et n'est **jamais** proposé par « Proposer un plan ».
- [ ] CA2 : dans l'onglet Produits, les génériques sont regroupés dans une section « **Modèles** » distincte de « Mes produits » ; les toucher ouvre « Nouveau produit à partir de … » (027 CA4).
- [ ] CA3 : **création par type** : on choisit d'abord le type (Gel, Barre, Boisson, Pastille de sel, Autre) ; l'écran n'affiche que les champs utiles et pré-remplit avec le modèle du type :
  - Gel / Barre : glucides par unité, sodium, caféine (option), ratio fructose (option) ;
  - Boisson : volume du contenant (mL) + glucides **en g/L ou par contenant**, sodium (mg/L ou par contenant), caféine (option) ;
  - Pastille de sel : sodium (et potassium en option), pas de glucides ;
  - Autre : tous les champs.
- [ ] CA4 : **pas de migration de données** (porteur, 28/11 : données de test supprimées, appli non publiée) ; garde simplement un comportement défensif : si un plan contient malgré tout un générique, l'afficher avec l'avertissement « Produit modèle : remplacez-le par un de vos produits », sans planter.
- [ ] CA6 (porteur, 28/11/2026) : **suppression de la partie « Gels maison »** de l'écran de composition : un gel fait maison se déclare comme un produit ordinaire (type Gel, nom significatif, ex. « Mon gel maison 25 g »). Retirer aussi le réglage « ratio des gels maison » du profil et le code devenu inutile (UI, `HomemadeGelCalculator` et ses tests côté moteur, paramètres associés) en gardant la compatibilité de lecture des séances déjà enregistrées (instantanés existants lisibles ; `ENGINE_VERSION` à incrémenter si les paramètres sérialisés changent). Mettre à jour les hypothèses D1 du ticket 006.
- [ ] CA5 : si l'utilisateur n'a encore aucun produit, la composition propose « Créer mon premier produit » (à partir des modèles) au lieu d'une liste vide.
- [ ] Tests : exclusion des génériques (ajout, favoris, proposition), écrans par type, conversion g/L ↔ par contenant, avertissement de migration.

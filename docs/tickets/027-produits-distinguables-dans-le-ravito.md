# Ticket 027 — Produits : distinguables dans le ravito et édition claire (modifier ou copier)

- **Statut** : terminé (fusionné, PR #7, 28–29/11/2026) ; était en revue (branche `feature/027-produits-distinguables`) — issu du retour du porteur (28/11/2026, ex-BUG-032)
- **Taille** : S
- **Dépendances** : 012 (produits), 013 (composition)

## Constat
Deux produits portant le même nom (une copie d'un produit avec un sodium modifié) apparaissent comme deux lignes identiques dans le plan : impossible de voir la différence.

## Critères d'acceptation
- [x] CA1 : dans la composition du ravito (lignes du plan **et** liste « Ajouter un produit »), chaque produit affiche ses informations clés comme dans l'onglet Produits : glucides, sodium, eau/volume (boisson), caféine si renseignée, ratio fructose si connu.
- [x] CA2 : à la copie d'un produit, le nom proposé est distinct (ex. « Gel 25 g (copie) ») et l'utilisateur est invité à le renommer.
- [x] CA3 : à l'enregistrement d'un produit, si un autre produit non supprimé porte déjà le même nom, afficher un avertissement non bloquant (« Un produit porte déjà ce nom ») sur le champ Nom.
- [x] CA4 (porteur, 28/11) — **édition sans ambiguïté** : l'appui sur un produit indique clairement ce qui va se passer.
  - Produit **personnel** : écran titré « Modifier le produit » ; l'enregistrement modifie **ce** produit (message « Produit modifié ») ; s'il est utilisé dans des plans de séances prévues, le dire (lien BUG-031).
  - Produit **générique** (non modifiable) : écran titré « Nouveau produit à partir de … », bandeau « Produit générique : vos changements créeront un nouveau produit », bouton « Créer le produit ».
  - Action explicite **« Dupliquer »** sur un produit personnel, qui ouvre « Nouveau produit à partir de … » (nom avec « (copie) », CA2).
  - ~~Maquette rapide du designer UX validée avant le code~~ : levée par le porteur, réalisé d'après `docs/design/principes.md`.
- [x] Tests : affichage des détails sur une ligne du plan ; nom de copie ; avertissement de doublon ; titres et messages des deux modes d'édition ; « Dupliquer ».

## Réalisation
- CA1 : `productSummary` (onglet Produits) réutilisé pour les lignes du plan (valeurs par unité, puis total) et la liste « Ajouter un produit » (`FuelingScreens.kt`).
- CA2 : `ProductForm.copyName` (« Nom (copie) », 40 caractères au plus) ; aide « Renommez la copie… » sous le Nom ; retour en haut après « Dupliquer ».
- CA3 : `ProductEditorUiState.nameTaken` (bibliothèque suivie, casse et espaces ignorés) ⇒ « Un produit porte déjà ce nom. Vous pouvez enregistrer quand même. » ; l'enregistrement n'est pas bloqué. Choix : avertissement affiché dès la saisie (visible avant l'enregistrement, qui ferme l'écran).
- CA4 : titres « Modifier le produit » / « Nouveau produit à partir de « … » », bandeau générique, bouton « Créer le produit », toasts « Produit modifié » / « Produit créé », « Dupliquer » (l'éditeur bascule en copie, état gardé après la mort du processus), « Utilisé dans le plan de N séance(s) prévue(s) » (`ProductDao.countPlannedSessionsUsing`, sans changement de schéma). Depuis BUG-031, les plans des séances prévues reprennent les nouvelles valeurs (mention complétée).
- Tests : `ProductFormTest`, `ProductsViewModelsTest`, `ProductsScreenTest`, `FuelingScreenTest`, `ProductDaoTest`.
- Tester : copier un générique (titre, nom « (copie) », « Créer le produit ») ; modifier un produit personnel puis enregistrer (« Produit modifié ») ; « Dupliquer » ; saisir un nom existant ; dans « Composer le ravito », deux produits homonymes montrent leurs valeurs.

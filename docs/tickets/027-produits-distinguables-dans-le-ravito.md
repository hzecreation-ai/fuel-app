# Ticket 027 — Produits : distinguables dans le ravito et édition claire (modifier ou copier)

- **Statut** : à faire — issu du retour du porteur (28/11/2026, ex-BUG-032)
- **Taille** : S
- **Dépendances** : 012 (produits), 013 (composition)

## Constat
Deux produits portant le même nom (une copie d'un produit avec un sodium modifié) apparaissent comme deux lignes identiques dans le plan : impossible de voir la différence.

## Critères d'acceptation
- [ ] CA1 : dans la composition du ravito (lignes du plan **et** liste « Ajouter un produit »), chaque produit affiche ses informations clés comme dans l'onglet Produits : glucides, sodium, eau/volume (boisson), caféine si renseignée, ratio fructose si connu.
- [ ] CA2 : à la copie d'un produit, le nom proposé est distinct (ex. « Gel 25 g (copie) ») et l'utilisateur est invité à le renommer.
- [ ] CA3 : à l'enregistrement d'un produit, si un autre produit non supprimé porte déjà le même nom, afficher un avertissement non bloquant (« Un produit porte déjà ce nom ») sur le champ Nom.
- [ ] CA4 (porteur, 28/11) — **édition sans ambiguïté** : l'appui sur un produit indique clairement ce qui va se passer.
  - Produit **personnel** : écran titré « Modifier le produit » ; l'enregistrement modifie **ce** produit (message « Produit modifié ») ; s'il est utilisé dans des plans de séances prévues, le dire (lien BUG-031).
  - Produit **générique** (non modifiable) : écran titré « Nouveau produit à partir de … », bandeau « Produit générique : vos changements créeront un nouveau produit », bouton « Créer le produit ».
  - Action explicite **« Dupliquer »** sur un produit personnel, qui ouvre « Nouveau produit à partir de … » (nom avec « (copie) », CA2).
  - Maquette rapide du designer UX (liste + éditeur dans les deux modes) validée par le porteur avant le code.
- [ ] Tests : affichage des détails sur une ligne du plan ; nom de copie ; avertissement de doublon ; titres et messages des deux modes d'édition ; « Dupliquer ».

# Ticket 027 — Rendre les produits distinguables dans le ravito (détails visibles, noms uniques)

- **Statut** : à faire — issu du retour du porteur (28/11/2026, ex-BUG-032)
- **Taille** : S
- **Dépendances** : 012 (produits), 013 (composition)

## Constat
Deux produits portant le même nom (une copie d'un produit avec un sodium modifié) apparaissent comme deux lignes identiques dans le plan : impossible de voir la différence.

## Critères d'acceptation
- [ ] CA1 : dans la composition du ravito (lignes du plan **et** liste « Ajouter un produit »), chaque produit affiche ses informations clés comme dans l'onglet Produits : glucides, sodium, eau/volume (boisson), caféine si renseignée, ratio fructose si connu.
- [ ] CA2 : à la copie d'un produit, le nom proposé est distinct (ex. « Gel 25 g (copie) ») et l'utilisateur est invité à le renommer.
- [ ] CA3 : à l'enregistrement d'un produit, si un autre produit non supprimé porte déjà le même nom, afficher un avertissement non bloquant (« Un produit porte déjà ce nom ») sur le champ Nom.
- [ ] Tests : affichage des détails sur une ligne du plan ; nom de copie ; avertissement de doublon.

# Ticket 031 — Revoir l'affichage de l'accueil

- **Statut** : à faire — demande du porteur (29/11/2026) ; capture validée par le porteur avant merge
- **Taille** : M
- **Dépendances** : 022/026 (séances Intervals), 023 (cartes « Séances prévues »), 013 (plan de ravito), 032 (icônes des produits)
- **Réf.** : ENF-10, ENF-12, docs/design/principes.md

## Besoin (porteur)
Revoir la présentation de la page d'accueil (hiérarchie, lisibilité, cohérence avec la palette validée et les vignettes du 026).

## Commentaires du porteur
- Quand une séance est **prévue** et que son **plan de ravito est défini**, le bloc de la séance sur l'accueil affiche les **icônes des produits sélectionnés** pour le ravito (ex. 3 icônes gel + 1 boisson + 1 pastille, avec quantités en badge ; « +N » si trop nombreux).
- Les icônes viennent du champ « icône » des produits (ticket 032) ; à défaut, icône du type de produit.

## Critères d'acceptation
- [ ] CA1 : bloc de séance prévue avec plan défini ⇒ rangée d'icônes des produits du plan (badge de quantité, « +N » au-delà de 5 icônes) ; sans plan ⇒ invitation « Composer le ravito ».
- [ ] CA2 : refonte légère de l'accueil : ordre (séance en cours, séances Intervals en vignettes, séances prévues, accès rapides), espacements et typographie selon `principes.md`, palette appliquée aux éléments encore « provisoires » (« Nouvelle séance », accès rapides).
- [ ] CA3 : mode sombre, cibles ≥ 48 dp, aucune régression des tests de l'accueil ; captures `docs/captures/031-*.png`.

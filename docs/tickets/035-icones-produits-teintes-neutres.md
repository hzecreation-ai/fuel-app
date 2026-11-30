# Ticket 035 — Icônes des produits : couleurs d'accent sans signification d'état

- **Statut** : à faire — décision du porteur (30/11/2026)
- **Taille** : S
- **Dépendances** : 032 (icône produit)

## Besoin
Au 032, les couleurs d'accent « ocre » et « rouge » des icônes de produits reprennent les couleurs d'état « sous la cible » et « erreur ». Une pastille rouge dans les horaires ou sur l'accueil peut donc se lire comme une alerte. Le porteur a choisi de les remplacer par **deux teintes neutres propres aux icônes**, par exemple bleu canard et prune, qui n'ont aucun sens d'état.

## Critères d'acceptation
- [ ] CA1 : deux nouvelles teintes dédiées aux icônes dans la palette (`docs/design/principes.md`), en clair et en sombre. Contraste ≥ 3:1 pour le pictogramme et ≥ 4,5:1 sur la pastille teintée. Elles doivent rester distinctes des couleurs d'état et de l'ambre « ravito ».
- [ ] CA2 : les valeurs `OCHRE` et `RED` déjà enregistrées restent lisibles et s'affichent avec les nouvelles teintes, sans migration destructive. Renommer l'enum est possible, en gardant la lecture des anciens noms (base, instantanés JSON, export 017).
- [ ] CA3 : la grille de l'éditeur de produit montre les nouvelles teintes, avec des libellés à jour.
- [ ] CA4 : tests (lecture des anciens noms, contrastes) ; captures `docs/captures/035-*.png`.

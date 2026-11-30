# Ticket 043 — Accueil : quantité de chaque produit du plan toujours affichée, même « ×1 »

- **Statut** : à faire — demande du porteur (30/11/2026)
- **Taille** : XS
- **Dépendances** : 031 (rangée d'icônes des produits du plan)

## Besoin (porteur)
Sur la carte d'une séance prévue avec son ravito, **la quantité de chaque produit doit apparaître, même quand elle vaut 1**. Le 031 n'affichait aucun badge pour une seule unité.

## Critères d'acceptation
- [ ] CA1 : chaque icône de la rangée porte son badge de quantité : « ×1 », « ×3 », « ×0,5 »… Une boisson garde son volume en mL (règle du 028).
- [ ] CA2 : la disposition adaptative à la largeur (BUG-035) tient compte du badge « ×1 » : la rangée reste sur une ligne et « +N » reste juste.
- [ ] CA3 : le texte lu par l'accessibilité donne aussi la quantité 1.
- [ ] CA4 : tests mis à jour (la règle « pas de badge pour 1 » du 031 est remplacée) ; capture `docs/captures/043-*.png`.

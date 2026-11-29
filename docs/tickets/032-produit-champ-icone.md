# Ticket 032 — Nouveau champ « icône » pour les produits

- **Statut** : en cours — branche `feature/032-icone-produit` ; demande du porteur (29/11/2026)
- **Taille** : S/M
- **Dépendances** : 012/027/029 (produits), 013 (composition), 031 (accueil)

## Besoin (porteur)
Ajouter à chaque produit un champ **icône**, choisi dans une **liste proposée**, pour que l'utilisateur reconnaisse ses produits d'un coup d'œil, à force d'habitude, uniquement par leur icône.

## Critères d'acceptation
- [ ] CA1 : champ « Icône » dans l'éditeur de produit : grille d'icônes proposées (originales, cohérentes avec la palette : gel, flasque, barre, gaufre, boisson/bidon, pastille/sel, banane/fruit, compote, bonbon/pâte de fruit, caféine…) avec, si utile, quelques **couleurs** d'accent pour distinguer deux produits du même type.
- [ ] CA2 : valeur par défaut = icône du type de produit (029) ; les modèles génériques ont une icône par défaut.
- [ ] CA3 : l'icône du produit est affichée partout où le produit apparaît : liste des produits, composition du ravito, horaires, frise (030), blocs de séance de l'accueil (031), séance en cours (015).
- [ ] CA4 : persistance : nouvelle colonne nullable (migration Room automatique + schéma exporté + test) ; instantané produit (`ProductSnapshot`) incluant l'icône, anciens instantanés relisibles.
- [ ] CA5 : accessibilité minimale (libellé = nom du produit) ; tests (éditeur, affichage, migration).

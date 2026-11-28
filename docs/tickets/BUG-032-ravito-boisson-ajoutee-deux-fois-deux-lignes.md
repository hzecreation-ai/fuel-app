# BUG-032 — Ajouter deux fois une boisson crée deux lignes au lieu de « ×2 »

- **Statut** : ouvert — signalé par le porteur en test sur S25 (28/11/2026)
- **Gravité** : mineure
- **Lié à** : 013 (composition : clés de ligne, demi-bidon), 012 (type Boisson)

## Constat
Ajouter deux fois le même produit donne une seule ligne « ×2 », **sauf pour un produit Boisson (bidon) déjà présent** : deux appuis sur « Ajouter » créent deux lignes.

## Attendu
Toute réinsertion d'un produit déjà présent incrémente la ligne existante (boisson : +1 bidon ou +½ selon le pas), quel que soit le type ; test pour chaque type (gel, barre, boisson, pastille, gel maison).

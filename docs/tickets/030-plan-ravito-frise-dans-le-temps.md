# Ticket 030 — Présentation visuelle du plan de ravito : frise dans le temps avec icônes des produits

- **Statut** : à faire — demande du porteur (29/11/2026) ; **par le temps, pas par la distance** (décision du porteur, 29/11) ; capture validée par le porteur avant merge
- **Taille** : M
- **Dépendances** : 014 (horaires), 028 (boissons/hydratation), 029 (types de produits), 026 (style des graphiques)
- **Réf.** : RAV-4, ENF-10, ENF-12

## Besoin (porteur)
Retravailler la présentation du plan de ravito avec un affichage « sympa » : **une ligne qui représente la durée de la séance**, avec les **icônes des produits** (gel, barre, boisson, pastille…) placées aux **moments des prises**.

## Critères d'acceptation
- [ ] CA1 : frise horizontale (défilable si longue) de 0:00 à la fin de la séance, graduée en temps (et heures réelles si le départ est connu) ; chaque prise est un point avec l'icône du type de produit (badge si plusieurs produits) à sa minute ; l'hydratation continue (028) est représentée discrètement (ex. jalons « bidon fini »).
- [ ] CA2 : toucher un point ⇒ détail « 0:40 · 11:25 : gel + boire » (produits, glucides, eau, sodium).
- [ ] CA3 : la liste détaillée actuelle reste accessible (bascule « Frise / Liste »).
- [ ] CA4 : style original (palette validée, icônes propres à l'appli), mode sombre, cibles ≥ 48 dp ; capture `docs/captures/030-*.png` validée par le porteur.
- [ ] Tests : placement et regroupement des icônes sur la durée, bascule frise/liste.

## Hors périmètre
Frise par distance (écartée par le porteur), placement sur un tracé GPX (V2).

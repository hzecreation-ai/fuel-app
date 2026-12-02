# BUG-139 — Accueil : bouton « Démarrer » des lignes en triangle seul

- **Statut** : à corriger — demandé par le porteur sur le S25 (02/12/2026)
- **Gravité** : mineure (visuel)
- **Lié à** : 064 (lignes « Cette semaine »)

## Constat
Le bouton « Démarrer » d'une ligne de séance prête est un gros disque citron avec un triangle noir. Le porteur ne l'aime pas.

## Attendu (porteur)
« Inverser : garder l'icône triangle en vert et le reste en noir », soit **le triangle « lecture » citron seul**, sans disque plein (fond de la ligne ou transparent). La cible tactile reste ≥ 48 dp, la description « Démarrer la séance : … » est conservée. Le bouton géant « Démarrer » du bloc héros ne change pas.

## Critères d'acceptation
- [ ] CA1 : sur une ligne de séance prête, seul le triangle citron est visible (pas de disque plein).
- [ ] CA2 : cible ≥ 48 dp, même action, même description.
- [ ] CA3 : contraste du triangle ≥ 3:1 sur le fond de la ligne, en clair (citron sur blanc interdit : olive en clair) et en sombre.

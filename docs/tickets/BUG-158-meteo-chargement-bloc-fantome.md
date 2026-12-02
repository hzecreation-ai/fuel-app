# BUG-158 — Météo : pendant la récupération, un bloc vide en forme de bouton apparaît

- **Statut** : à corriger — vu par le porteur sur le S25 (02/12/2026, « Modifier la séance »)
- **Gravité** : mineure (visuel)
- **Lié à** : 075 (bloc météo J)

## Constat
Après un appui sur « Récupérer la météo », le bouton passe à « Récupération de la météo… » (grisé) et un **second bloc vide de la même forme que le bouton** s'affiche dessous (ligne fantôme de chargement). On dirait un deuxième bouton vide.

## Attendu
- Pendant la récupération, un seul élément : le bouton en état de chargement (indicateur + « Récupération de la météo… »).
- Pas de ligne fantôme en forme de bouton. Si un repère de chargement est gardé, il prend la forme de ce qui va s'afficher (les deux champs Température / Humidité), pas celle d'un bouton.
- Aucun saut de mise en page quand la météo arrive.

## Critères d'acceptation
- [ ] CA1 : pendant la récupération, aucun bloc vide en forme de bouton.
- [ ] CA2 : bouton en chargement lisible (contraste AA), cible ≥ 48 dp.
- [ ] CA3 : test Compose de l'état « chargement » ; capture avant / après.

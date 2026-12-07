# Ticket 085-d — Triathlon : saisie multi-segments et résultat

- **Statut** : À faire
- **Taille** : L
- **Dépendances** : 085-b, 085-c ; maquette `designer-ux` validée par le porteur avant le code
- **Parent** : 085 (ADR 012)

## Objectif
Permettre de saisir un triathlon à la main et d'afficher son plan par segment et au total.

## Critères d'acceptation
- [ ] Maquette du formulaire et du résultat validée par le porteur (`docs/design/`).
- [ ] Choix « Triathlon » dans la création de séance ; segments en ordre fixe natation, T1, vélo, T2, course (non réordonnables).
- [ ] Par segment sportif : durée, distance/dénivelé si pertinent, intensité selon le sport (puissance ou effort perçu au vélo ; règles 084 en natation) ; par transition : durée seule, préremplie avec la valeur par défaut.
- [ ] Conditions communes saisies une fois (météo, poids, sudation, intestin entraîné).
- [ ] Résultat : cibles par segment et total ; aucune prise affichée en natation ni en T1 ; avertissement affiché si un déficit n'a pas pu être reporté.
- [ ] Ravitaillement proposé par segment avec son contenant.
- [ ] Séance enregistrée en `MULTISPORT` avec ses segments ; rouverte depuis l'historique, elle restitue la même saisie et le même résultat.
- [ ] Cibles tactiles ≥ 48 dp, libellés sur icônes et boutons, contrastes AA.
- [ ] Le parcours d'une séance simple est inchangé (tests UI existants verts).

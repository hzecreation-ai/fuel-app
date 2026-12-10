# Ticket 085-d — Triathlon : saisie multi-segments, résultat et Horaires à segments

- **Statut** : À faire
- **Taille** : L
- **Dépendances** : 085-b, 085-c ; maquette `designer-ux` validée par le porteur avant le code
- **Parent** : 085 (ADR 014 § 3 et § 4)

## Objectif
Saisir un triathlon à la main, afficher son plan par segment et au total, et ses horaires dans l'écran Horaires commun.

## Critères d'acceptation
- [ ] Maquette du formulaire, du résultat et de l'écran Horaires à segments validée par le porteur (`docs/design/`).
- [ ] Choix « Triathlon » dans la création de séance ; segments en ordre fixe natation, T1, vélo, T2, course (non réordonnables).
- [ ] Format prérempli Sprint, M, 70.3, Ironman (distances et durées types de la fiche 085-a) ou saisie libre ; toute valeur préremplie reste modifiable.
- [ ] Par segment sportif : durée, distance / dénivelé si pertinent, intensité selon le sport (puissance ou effort perçu au vélo) ; natation : durée, distance et intensité seulement (eau libre imposée : **ni** lieu, **ni** température de l'eau, **ni** combinaison, **ni** ravitaillement) ; transitions : durée seule, préremplie.
- [ ] « Triathlon » n'est pas proposé comme sport principal du profil (porteur, 09/12/2026).
- [ ] Conditions communes saisies une fois (météo, poids, sudation, intestin entraîné).
- [ ] Résultat : cibles par segment et total ; aucune prise en natation, T1 ni T2 ; rattrapage de la natation visible sur le vélo ; avertissement si plus de 10 g n'ont pas pu être rattrapés ; conseils avant / après de la séance ; pas de message ni de carte accompagnateur.
- [ ] Ravitaillement proposé par segment avec son contenant (`session_item.segmentPosition`).
- [ ] Écran Horaires : une section par segment avec sa règle (« rien pendant » ou « toutes les N min ») et ses bornes, lues dans les propriétés du sport du segment et dans les réglages d'échéancier du segment rendus par le moteur (vélo : premiers glucides à 15 min, rien de bloqué en fin de vélo ; course : 10 / 15), jamais dans `scheduleFor(session.sport)` ni dans le nom du sport.
- [ ] Séance enregistrée en `MULTISPORT` avec ses segments ; rouverte depuis l'historique, elle restitue la même saisie et le même résultat.
- [ ] Cibles tactiles ≥ 48 dp, libellés sur icônes et boutons, contrastes AA.
- [ ] Le parcours d'une séance simple est inchangé (tests UI existants verts).

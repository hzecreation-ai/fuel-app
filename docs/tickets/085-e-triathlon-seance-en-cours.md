# Ticket 085-e — Triathlon : séance en cours à segments

- **Statut** : À faire
- **Taille** : M
- **Dépendances** : 085-d
- **Parent** : 085 (ADR 014 § 4), 015 (séance en cours), 084-g (séance sans rappel)

## Objectif
Suivre un triathlon en cours : échéancier global, passage de segment automatique et recalage manuel.

## Critères d'acceptation
- [ ] Horaires des prises sur l'axe de temps global (`scheduled_intake.plannedOffsetSec`), chaque prise rattachée à son segment (`segmentPosition`).
- [ ] `remindersDuringEffort` lu par segment : aucun rappel ni vibration pendant la natation, T1 et T2 ; premiers glucides 15 min après le début du vélo (eau possible dès le départ), rien de bloqué en fin de vélo ; course : rien les 10 premières ni les 15 dernières minutes ; réglages pris dans le résultat du segment, jamais `scheduleFor(session.sport)`.
- [ ] Passage automatique au segment suivant à la durée prévue.
- [ ] Bouton qui nomme le segment qu'il démarre (« Je pars en vélo ») : confirme le premier segment non confirmé, pose son `startedAt` et décale les prises restantes de l'écart réel / prévu (testé avec une horloge simulée, en avance et en retard) ; compatible avec la pause.
- [ ] Notification persistante : segment courant et temps écoulé ; gorgées seulement sur les segments où l'on boit.
- [ ] L'appli prescrit sans demander de confirmer les prises.
- [ ] Séance simple en cours inchangée, natation seule comprise (pas de service ni de rappel, 084-g).

# Ticket 085-e — Triathlon : séance en cours à segments

- **Statut** : À faire
- **Taille** : M
- **Dépendances** : 085-d
- **Parent** : 085 (ADR 012), 015 (séance en cours)

## Objectif
Suivre un triathlon en cours : échéancier global, passage de segment automatique et recalage manuel.

## Critères d'acceptation
- [ ] Horaires des prises calculés sur l'axe de temps global à partir des durées prévues.
- [ ] Aucun rappel ni vibration pendant la natation et T1 ; premières prises au délai réglé après le début du vélo ; puis rythme du vélo, puis rythme de la course.
- [ ] Passage automatique au segment suivant à la durée prévue.
- [ ] Bouton « Segment suivant » : enregistre `startedAt` du segment et recale les rappels restants sur l'heure réelle (testé avec une horloge simulée, en avance et en retard) ; compatible avec la pause.
- [ ] Notification persistante : segment courant et temps écoulé ; gorgées seulement sur les segments où l'on boit.
- [ ] L'appli prescrit sans demander de confirmer les prises.
- [ ] Séance simple en cours inchangée.

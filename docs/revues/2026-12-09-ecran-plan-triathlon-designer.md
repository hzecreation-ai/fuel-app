# Écran « Plan de la séance » ou écran Horaires enrichi : quel choix pour le triathlon ?

> designer-ux, 09/12/2026. Question du porteur : « faut penser qu'on va faire du triathlon. donc je sais pas quel choix nous facilite cet ajout par la suite. »
> Lu : `docs/design/084-natation.md` § 5, fiches 085 et 085-a à 085-g, `feature/fueling/Schedule*.kt`, capture `084-g-horaires-eau-libre-clair.png`.

## Ce que le triathlon demandera à cet écran
1. **Une seule séance, une seule ligne de temps** : natation, T1, vélo, T2, course se suivent ; les heures des prises sont calculées sur l'axe global (085-e). L'utilisateur veut voir d'un coup d'œil « quand je mange, dans quel segment ».
2. **La natation d'un triathlon n'a ni prise, ni accompagnateur** : c'est une plage « rien pendant », comme T1. Elle n'a donc **rien à afficher dans un plan par arrêts** ni de carte accompagnateur.
3. **Vélo et course ont des rappels**, chacun avec son rythme, son contenant (bidon, flasque) et ses bornes d'intervalle ; premières prises 10 à 15 min après T1.
4. Le même écran doit rester juste pour une séance simple (vélo, course, trail, natation seule).

## Ce que fait le code aujourd'hui (084-g / 084-j)
L'écran Horaires est déjà piloté par les **propriétés du sport**, pas par un test « est-ce de la natation ? » :
`remindersDuringEffort` (carte accompagnateur), `waterVenues` (conseil « Au ravitaillement… »), `sport.ui.container` (ligne de contenant), `intervalFor(sport)` / `scheduleFor(sport)` (intervalle et bornes). Aucune référence à `Sport.SWIMMING` dans `feature/fueling`. C'est exactement la forme qu'il faut pour des segments : il suffira d'appliquer ces mêmes propriétés **par segment** au lieu de la séance.

## Comparaison

| Critère | A — un seul écran Horaires, enrichi par sport puis par segment | B — écran dédié « Plan de la séance » natation (et un plan par segment au triathlon) |
|---|---|---|
| Besoins du triathlon | Une frise / liste continue, découpée en bandes de segment (« Natation · rien pendant », « T1 », « Vélo · toutes les 20 min », « Course · toutes les 25 min »). Répond directement au point 1. | L'écran natation ne sert à rien en triathlon (pas de prise dans l'eau). Un plan par segment éclate la séance en 3 écrans et cache l'enchaînement, qui est le cœur du triathlon. |
| Cohérence pour l'utilisateur | Un seul endroit « Horaires » pour tous les sports et le triathlon : même geste, mêmes mots, même frise. | Deux écrans qui disent presque la même chose (plan natation vs horaires), puis un troisième modèle pour le triathlon. |
| Travail et code à maintenir | Déjà fait pour la natation. Au 085-d/e : ajouter des **sections par segment** dans la liste et des **bandes** dans la frise. Un seul écran à tester. | Écran à créer maintenant pour un cas rare (eau libre **avec** ravitaillement, plus de 1 h 30), à garder aligné sur Horaires (arrêts, heures, totaux) puis à dupliquer ou abandonner au triathlon. |
| Risque de tout refaire | Faible : la logique « selon les propriétés du sport » se transpose telle quelle aux segments. | Élevé : l'écran dédié ne se réutilise pas au triathlon ; il faudrait de toute façon un écran à segments, donc refaire. |

## Ce que l'option A laisse de côté (à ne pas perdre)
La maquette 084 § 5 apportait deux choses que l'écran Horaires n'a pas :
- la ligne **« Conseils avant et après »** (accès aux conseils depuis le plan) ;
- la présentation **par arrêt** à l'heure d'horloge, qui reste disponible via la carte accompagnateur (suffisant).
Ces conseils avant/après existent aussi au triathlon (calculés une fois sur toute la séance, 085 § 2.5) : une ligne « Conseils avant et après » en bas de l'écran Horaires servirait les deux cas.

## Recommandation
Garde l'option A : un seul écran « Horaires » pour tous les sports. Au triathlon, cet écran montrera toute la séance d'un seul tenant, découpée en morceaux natation, transition, vélo et course, avec « rien pendant » sur la natation et les prises sur le vélo et la course. Un écran à part pour la natation ne servirait plus à rien au triathlon, puisqu'on n'y mange pas en nageant : on le construirait pour le jeter. Le travail fait au 084-g/084-j va donc dans le bon sens, et la maquette 084 § 5 est remplacée sur ce point par l'écran Horaires actuel.

**À changer maintenant : rien de bloquant, un petit ajustement facultatif.**
- Facultatif (petit ajustement, peut attendre) : ajouter en bas de l'écran Horaires une ligne « Conseils avant et après » qui ouvre les conseils, quand la séance en a (natation aujourd'hui, triathlon demain).
- À noter pour la maquette du 085-d/085-e (pas de ticket à créer) : l'écran Horaires à segments, avec un en-tête par segment, sa règle (« rien pendant » ou « toutes les N min ») et ses bornes d'intervalle propres ; garder la règle « on lit les propriétés du sport, jamais son nom ».
- Mettre à jour `docs/design/084-natation.md` § 5 d'une phrase : « Plan d'eau libre : remplacé par l'écran Horaires (décision du 09/12/2026) », une fois le choix confirmé par le porteur.

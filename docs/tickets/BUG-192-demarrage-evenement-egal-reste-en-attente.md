# BUG-192 — Démarrage de séance : un événement identique au précédent, arrivé pendant son traitement, reste en attente

- **Statut** : ouvert — trouvé à la revue + QA de BUG-184 (03/12/2026), commit 7748717 (branche locale `fix/BUG-184-demarrage-rotation`)
- **Gravité** : mineure (aucun plantage ni perte de donnée ; un message ou une navigation retardés, puis joués hors contexte). Régression du correctif de BUG-184 : avec l'ancien `Channel`, les deux événements étaient traités.
- **Lié à** : BUG-184, 092 (CA3), 044, ADR 007

## Étapes
Cas réel le plus probable : deux démarrages lancés presque en même temps (double appui sur « Démarrer la séance ») qui **échouent** tous les deux ; le second échec arrive pendant que la coque traite le premier (affichage du message).

Reproduit de façon déterministe sur le vrai `StartSessionEvents` : `app/src/test/kotlin/app/fuel/ui/navigation/StartSessionBug184QaTest.kt`, « an equal event arriving while the first is handled is handled too » (`@Ignore("BUG-192 …")`, retirer l'annotation pour le voir échouer ; 3 passages sur 3). Le test utilise deux `OpenLive(1, otherActive = false)` (le second libéré pendant la navigation du premier, par un écouteur du `NavController`) car le `Toast` ne permet pas d'intercaler le second échec ; le mécanisme est le même pour deux `Failed`.

## Attendu
Les deux événements sont traités (deux messages pour deux échecs), la liste en attente est vide.

## Obtenu
```
java.lang.AssertionError: événement resté en attente expected:<[]> but was:<[OpenLive(sessionId=1, otherActive=false)]>
```
Le second événement n'est traité qu'au prochain événement ou à la prochaine recréation de l'activité : par exemple le message « Cette séance ne peut pas être démarrée. » qui s'affiche après une rotation, sans rapport avec l'action du moment, ou une séance en cours rouverte.

## Cause
`StartSessionEvents` collecte `viewModel.events`, un `StateFlow<List<StartSessionEvent>>`. Un collecteur de `StateFlow` ignore une valeur **égale** à la dernière qu'il a reçue. Déroulé :
1. le collecteur reçoit `[Failed]` et commence son traitement ;
2. le second échec arrive : `[Failed, Failed]` ;
3. `consume(Failed)` retire le premier : `[Failed]` ;
4. le collecteur relit la valeur, `[Failed]`, égale à la précédente : rien n'est émis.

Même effet, fenêtre plus courte, si le second échec arrive juste après `consume` (`[]` puis `[Failed]`, relu `[Failed]`).

## Piste (pour le développeur)
Rendre chaque élément de la liste unique, par exemple un numéro croissant attribué à l'ajout (`data class Pending(val id: Long, val event: StartSessionEvent)`) et `consume(id)` ; deux listes successives ne sont alors jamais égales. Retirer ensuite le `@Ignore` du test ci-dessus.

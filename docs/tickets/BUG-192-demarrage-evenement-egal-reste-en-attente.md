# BUG-192 — Démarrage de séance : un événement identique au précédent, arrivé pendant son traitement, reste en attente

- **Statut** : en revue (03/12/2026, branche `fix/BUG-192-evenement-egal`) — trouvé à la revue + QA de BUG-184 (03/12/2026), commit 7748717 (branche locale `fix/BUG-184-demarrage-rotation`)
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

## Réalisation (développeur, 03/12/2026)
Branche locale `fix/BUG-192-evenement-egal`, partie de `integration/vague3` (8cd9f65).

**Fait** (`app/src/main/kotlin/app/fuel/ui/navigation/StartSession.kt` seulement, côté production) :
- nouvelle `data class PendingStartSessionEvent(val id: Long, val event: StartSessionEvent)` ;
- `StartSessionViewModel.events` devient un `StateFlow<List<PendingStartSessionEvent>>` ; chaque issue reçoit à l'ajout un numéro tiré d'un `AtomicLong` croissant, **jamais réutilisé** (même après acquittement : sinon `[0]` → `[]` → `[0]` reproduirait le bug quand le second événement arrive juste après `consume`) ;
- `consume(id: Long)` retire l'élément de ce numéro (un numéro inconnu ne change rien) ;
- `StartSessionEvents` lit `(id, event)` du premier élément et acquitte par `id`. Rien d'autre ne change : traitement un par un, acquittement juste après le traitement (pas de perte à la recréation, pas de rejeu), deux échecs = deux messages.

**Tests**
- `StartSessionBug184QaTest` : `@Ignore("BUG-192 …")` retiré (et l'import), KDoc mise à jour ; « an equal event arriving while the first is handled is handled too » passe.
- `StartSessionViewModelTest` adapté à la nouvelle API (comparaisons sur `events.value.map { it.event }`, `consume(id)`), aucun test retiré ; deux tests ajoutés : numéros distincts et jamais réutilisés pour deux événements égaux, `consume` d'un numéro inconnu sans effet.
- Inchangés et verts : `StartSessionShellBug184QaTest`, `Navigation092QaTest`, `StartSessionRecreationTest`, `StartSessionFailureTest`, `RoutesTest` (leurs `assertEquals(emptyList<StartSessionEvent>(), …events.value)` restent justes : listes vides égales).
- Contre-épreuve : `StartSession.kt` et `StartSessionViewModelTest` remis à l'état de 8cd9f65, `@Ignore` retiré → le test QA échoue (`événement resté en attente expected:<[]> but was:<[OpenLive(sessionId=1, otherActive=false)]>`) ; correctif réappliqué → vert.

**Comment tester**
`./gradlew :app:testDebugUnitTest --tests 'app.fuel.ui.navigation.StartSession*' --tests 'app.fuel.ui.StartSessionFailureTest' --tests '*Navigation092QaTest'`. Sur appareil : double appui rapide sur « Démarrer la séance » d'une séance qui ne peut pas démarrer → deux messages, aucun message rejoué après une rotation.

**Hypothèses** : le numéro n'a pas à survivre à la mort du processus (le ViewModel non plus). Aucun changement visible.

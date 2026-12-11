# BUG-223 — Triathlon en cours : après une relance du service par le système, la notification n'est plus rafraîchie toutes les 30 s

- **Statut** : Ouvert (trouvé le 11/12/2026 en revue + QA de BUG-221 et BUG-222, lecture de code)
- **Gravité** : mineure (cas rare : processus tué puis service relancé par Android ; la notification se remet à jour au prochain rappel, appui ou réponse)
- **Tickets liés** : 085-e (rafraîchissement `segmentTick`), BUG-221, BUG-222

## Étapes
1. Triathlon M démarré, « Je pars à vélo » ; laisser partir un rappel du vélo sans répondre.
2. Pendant le vélo, Android tue le processus puis relance `LiveSessionService` seul (`START_STICKY`, sans alarme ni ouverture de l'appli).
3. Ne plus toucher au téléphone : laisser le vélo passer seul en T2 (+ 50 %), puis T2 passer seule à la course.

## Attendu
Comme dans un processus normal : la notification de séance en cours est refaite au plus 30 s après chaque passage automatique (titre « T2 · … », « Course · … » ; « Pris » / « Sauté » qui suivent la règle de BUG-221 et BUG-222).

## Obtenu (lecture de code, non reproduit sur appareil)
`LiveSessionService.onStartCommand` ne programme `segmentTick` que si `controller.live.value?.timeline != null`. À une relance `START_STICKY` dans un nouveau processus, `live.value` est encore `null` (la relecture `reschedule()` est lancée juste après, en coroutine) : `segmentTick` n'est jamais programmé. Ensuite, `reschedule()` publie, mais `startOrUpdate` voit `running = true` et ne fait qu'un `updateLive`, sans repasser par `onStartCommand`. Le rafraîchissement toutes les 30 s ne reprend donc pas dans ce processus.

Conséquence : jusqu'au prochain événement (rappel de la course, bouton, réponse, pause), la notification garde le titre du vélo et, après le passage automatique à la course, « Pris » / « Sauté » sur la prise du vélo laissée sans réponse (ce que BUG-221 corrige partout ailleurs). Un appui marquerait la prise du vélo (pas de prise de la course touchée, rien d'ajouté).

Les autres chemins sont corrects : démarrage de la séance, alarme ou démarrage du téléphone (`startForegroundService` avec un état déjà publié), appui sur le bouton du sport.

## Piste
Dans `onStartCommand`, programmer aussi `segmentTick` quand l'état n'est pas encore chargé (`snapshot == null`), et dans `segmentTick` : état encore `null` ⇒ se reprogrammer sans rien publier ; séance simple (`timeline == null`) ⇒ s'arrêter comme aujourd'hui. Test : service sous Robolectric, relance avec `live.value == null`, puis état publié ⇒ `updateLive` appelé après 30 s.

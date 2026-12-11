# BUG-215 — Triathlon en cours : un double appui sur « Je pars à vélo » démarre aussi la course

- **Statut** : Ouvert (trouvé en revue + QA, 2e passe du ticket 085-e, 11/12/2026)
- **Gravité** : majeure (perte silencieuse de tous les rappels du vélo, sans annulation possible)
- **Ticket lié** : 085-e (décisions du porteur du 11/12/2026 : un appui par sport)

## Étapes
1. Triathlon M avec ravito et horaires, « Démarrer la séance ».
2. En sortant de l'eau (36 min), toucher deux fois de suite, rapidement, le bouton « Je pars à vélo » (doigts mouillés, gants, rebond : cas courant en T1).

## Attendu
Le vélo démarre ; le second appui, involontaire, ne fait rien (ou le bouton « Je pars courir » n'est pas actionnable dans les premiers instants du vélo).

## Obtenu
Le premier appui démarre le vélo, le bouton devient aussitôt « Je pars courir » et le second appui (300 ms plus tard) démarre la course : vélo de durée nulle, **ses 3 rappels de prise retirés** (`SegmentTimeline.prescribed` / `LiveReminders.buildTriathlon`), course recalée 41 min en avance. Aucun message « Course démarrée · Annuler » (suite proposée par le PO, non faite) : l'athlète ne s'en rend compte qu'à l'écran.

Reproduction (test temporaire sur `TriathlonLiveQaSecondPassTest`, contrôleur réel, Room en mémoire) :
```
advance(36 * min); press(id); advance(300); press(id)
TMPOUT first=true second=true bike=-300 run=0 reminders=[51.0, 71.0]
```
(`bike`/`run` = `startedAt` − maintenant en ms ; seules restent les 2 prises de la course.)

## Cause
`LiveSessionController.startNextSegment` → `SegmentTimeline.next(elapsedMs)` rend le sport après le segment en cours ; juste après « Je pars à vélo », le segment en cours est le vélo, donc `next` = la course. Aucun anti-rebond côté écran (`FuelButton`) ni garde côté contrôleur.

## Piste (à trancher par le développeur / le PO)
Garde dans `next` ou `startNextSegment` : refuser le départ du sport suivant tant que le sport en cours, démarré au bouton, a moins d'une durée minimale (ex. 1 min de séance) ; ou anti-rebond du bouton côté écran. Ajouter le test « double appui ».

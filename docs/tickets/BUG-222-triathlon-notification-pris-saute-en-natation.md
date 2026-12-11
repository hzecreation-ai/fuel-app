# BUG-222 — Triathlon en cours : la notification garde « Pris » / « Sauté » pendant la natation et les transitions

- **Statut** : Ouvert (trouvé le 11/12/2026 en revue + QA de BUG-219)
- **Gravité** : mineure (même risque d'appui involontaire que BUG-219, sur l'écran de verrouillage)
- **Tickets liés** : 085-e, BUG-219

## Étapes
1. Triathlon M avec ravito et horaires, « Démarrer la séance ».
2. Pendant la natation (ex. 12 min), regarder la notification de séance en cours (volet ou écran de verrouillage).

## Attendu
Comme sur l'écran depuis BUG-219 : pendant la natation, T1 et T2 (aucun rappel prévu), pas d'action « Pris » / « Sauté » pour une prise qui n'est pas encore due. Il reste « Pause ». Une prise **due** (rappel du vélo parti sans réponse, en T2) garde ses actions, comme sur l'écran.

## Obtenu
La notification propose « Pris », « Sauté » et « Pause ». « Pris » marquerait comme prise la première prise du vélo, une heure à l'avance, sans rien à l'écran pour le signaler.

Sondage (test temporaire retiré, jeu de données de `TriathlonLiveScreenTest` « persistent notification… ») :
```
ReminderNotifications.buildLive(context, snapshot, degraded = false, nowWallMs = t0 + 12 * min)
PROBE3 actions=[Pris, Sauté, Pause]
```

## Cause
`ReminderNotifications.buildLive` ajoute les actions dès que `snapshot.current` existe, sans tenir compte du segment en cours (`LiveSegment.remindersDuringEffort`). BUG-219 n'a corrigé que l'écran (`LiveSessionUi.quietSegment`).

## Piste
Même règle que `quietSegment` dans `buildLive` : pas d'actions de prise si le triathlon est dans un segment sans rappel et que la prise courante n'est pas due (`FIRED` ou heure atteinte). La notification est reconstruite au changement de segment (`publish` au bouton) ; vérifier qu'elle l'est aussi au passage automatique d'un segment, sinon les actions réapparaîtraient en retard. Test : actions de la notification en natation, en T1, sur le vélo et en T2 avec une prise due.

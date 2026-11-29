# BUG-037 — Séance en cours : « Annuler » après l'heure de la prise la remet en attente sans jamais la notifier

- **Statut** : corrigé (ticket 015) — trouvé en QA du ticket 015 (29/11/2026), `feature/015-seance-en-cours` (4de34d9)
- **Gravité** : mineure (cas limite de quelques secondes, provoqué par l'utilisateur ; la prise finit `MISSED` à l'arrêt ou à la reprogrammation suivante, aucune donnée perdue)
- **Lié à** : 015 (RAP-1 CA1 et CA4, SEC-4 « Annuler » 5 s), règle des 5 min (M2)

## Étapes
1. Séance en cours, prise 1 prévue à 0:20 (alarmes exactes autorisées).
2. À 0:19:58, appuyer sur « Sauté » (ou « Pris ») sur l'écran : la prise courante est la prise 1, encore `PENDING` ; son alarme est annulée.
3. À 0:20:02, dans les 5 s du message, appuyer sur « Annuler ».
4. Laisser l'appli ouverte (pas de redémarrage, pas de réouverture).

## Attendu
La prise 1 redevenue `PENDING`, échue depuis 2 s (< 5 min), est notifiée tout de suite (ou son alarme reprogrammée), comme si l'on n'avait rien fait.

## Obtenu
`undo` remet la prise à `PENDING` puis appelle `scheduleUpcoming`, qui ne programme que les rappels **futurs** (`ReminderPlan.upcoming` : heure prévue > maintenant). La prise n'a plus ni alarme ni notification. Les alarmes suivantes (`onAlarm`) ne traitent que leur propre rappel, pas les prises échues ; elle reste `PENDING`, invisible (l'écran montre la prise `FIRED` suivante), jusqu'à une reprogrammation (ouverture de l'appli, redémarrage) ou l'arrêt, qui la passent `MISSED`. Sans alarme exacte, la minuterie du mode dégradé (`fireDue`) la rattrape, d'où un comportement différent selon le mode.

Sortie du test (retirer `@Ignore`) :
```
LiveSessionControllerQaTest > undo of an early decision whose time has passed meanwhile still notifies the intake FAILED
    java.lang.AssertionError: prise annulée ni notifiée ni programmée : alarmes [i2, i3]
```

## Piste
Dans `LiveSessionController.undo`, après le retour à `PENDING`, passer les prises échues par `fireOrMiss` (comme `reschedule`) avant `scheduleUpcoming` ; ou programmer l'alarme immédiatement quand l'heure est passée de moins de 5 min (`ReminderScheduler.set` ramène déjà un délai négatif à 0).

## Test
`app/src/test/kotlin/app/fuel/reminders/LiveSessionControllerQaTest.kt` — `undo of an early decision whose time has passed meanwhile still notifies the intake` (réactivé, passe).

## Correction (développeur, 29/11/2026)
`LiveSessionController.undo` : après le retour à `PENDING`, les prises échues passent par `fireOrMiss` (règle des 5 min, comme `reschedule`) avant `scheduleUpcoming` : la prise est notifiée tout de suite si elle est échue depuis moins de 5 min (15 min en mode dégradé), sinon déclarée `MISSED`. Test QA réactivé (`@Ignore` retiré), vert.

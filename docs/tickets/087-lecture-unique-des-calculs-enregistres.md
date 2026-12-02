# Ticket 087 — Lire les calculs enregistrés d'une séance en un seul endroit

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 points 2 et 3, recommandation 4.
La lecture tolérante de `paramsJson` (repli sur `EngineParameters.DEFAULT`) est écrite 4 fois (`FuelingViewModel.kt:169`, `ScheduleViewModel.kt:188`, `RecordComparisonModel.kt:142`, `reminders/LiveReminders.kt:157`), celle de `inputsJson` 2 fois (`FuelingViewModel.kt:215`, `SessionEditing.kt:43`). `FuelingViewModel.targetsOf` (l. 210-246) recalcule la séance et compare aux cibles enregistrées dans le ViewModel. C'est la règle de reproductibilité (ENF-13).

## Critères d'acceptation
- [ ] CA1 : un accès unique, par exemple `SessionEntity.storedParameters()` / `storedRequest()` ou un `StoredCalculation`, avec le même repli tolérant ; les 6 copies l'utilisent.
- [ ] CA2 : `targetsOf` devient un service pur (par exemple `SessionTargets.of(session)`), testé, utilisable par l'historique.
- [ ] CA3 : aucun changement de comportement ; tests unitaires du repli (JSON absent, illisible, d'une version plus récente).

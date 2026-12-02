# Ticket 087 — Lire les calculs enregistrés d'une séance en un seul endroit

- **Statut** : en revue (02/12/2026, branche `feature/087-088-calculs-enregistres-et-erreurs`, PR commune avec 088) — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 points 2 et 3, recommandation 4.
La lecture tolérante de `paramsJson` (repli sur `EngineParameters.DEFAULT`) est écrite 4 fois (`FuelingViewModel.kt:169`, `ScheduleViewModel.kt:188`, `RecordComparisonModel.kt:142`, `reminders/LiveReminders.kt:157`), celle de `inputsJson` 2 fois (`FuelingViewModel.kt:215`, `SessionEditing.kt:43`). `FuelingViewModel.targetsOf` (l. 210-246) recalcule la séance et compare aux cibles enregistrées dans le ViewModel. C'est la règle de reproductibilité (ENF-13).

## Critères d'acceptation
- [x] CA1 : un accès unique, par exemple `SessionEntity.storedParameters()` / `storedRequest()` ou un `StoredCalculation`, avec le même repli tolérant ; les 6 copies l'utilisent.
- [x] CA2 : `targetsOf` devient un service pur (par exemple `SessionTargets.of(session)`), testé, utilisable par l'historique.
- [x] CA3 : aucun changement de comportement ; tests unitaires du repli (JSON absent, illisible, d'une version plus récente).

## Réalisation (développeur, 02/12/2026)

Livré avec le ticket 088 (même branche, même PR).

### Fait
- **Accès unique** : `feature/session/StoredCalculation.kt`, extensions de `SessionEntity`, seul endroit qui décode `paramsJson` / `inputsJson` (l'écriture reste dans `SessionSnapshot.kt`) :
  - `storedParametersOrNull()` / `storedParameters()` (repli `EngineParameters.DEFAULT`) ;
  - `storedRequestOrNull()` / `storedRequest()` (repli : entrée reconstruite depuis les colonnes, déplacé depuis `SessionEditing.storedRequest`, supprimé).
- **Les 6 copies l'utilisent** : `FuelingViewModel` (paramètres ; l'entrée passe par `SessionTargets`), `ScheduleViewModel`, `RecordComparisonModel.parametersOf` (garde sa signature, délègue), `LiveReminders.parametersOf`, `SessionEditing.formOf` ; appelants de l'ancien `SessionEditing.storedRequest` (`NewSessionViewModel`, `SessionReplanner`) passés à `session.storedRequest()`.
- **Service pur** : `feature/fueling/SessionTargets.kt`, `SessionTargets.of(session)` → `SessionTargets(targets, source)`. Même règle que l'ancien `FuelingViewModel.targetsOf` (recalcul depuis l'instantané, tolérances 0,5 g/h, 1 mL/h, 1 mg/h, sinon cibles enregistrées, entrée illisible ou calcul refusé ⇒ glucides seuls). Ne lit que la séance : utilisable par l'historique. `TargetsSource` et les tolérances y sont déplacées (même package, aucun import changé ailleurs).
- Aucun changement de comportement visible.

### Comment tester
- Auto : `StoredCalculationTest` (lecture, JSON absent, illisible, écrit par une version plus récente avec des champs inconnus, entrée reconstruite depuis les colonnes), `SessionTargetsTest` (recalculées, tolérances, cibles enregistrées si le calcul diffère ou si les paramètres sont absents/illisibles, glucides seuls si l'entrée est illisible ou refusée par le moteur). Non-régression : `FuelingViewModelTest` (M1), `SessionEditingTest`, `SessionEditViewModelTest`, `RecordComparisonModelTest`, tests des rappels.
- Sur téléphone : ouvrir le plan de ravitaillement et les horaires d'une séance existante, l'historique d'une séance terminée, démarrer une séance : affichages identiques à avant.

### Hypothèses
- « Version plus récente » = JSON avec des champs inconnus : lisible grâce à `ignoreUnknownKeys` de `PersistenceJson` (comportement existant, désormais testé). Un JSON d'une version future dont un champ connu changerait de type retombe sur le repli.
- `SessionTargets.of` décode les paramètres une seconde fois (déjà lus par le ViewModel pour le composeur) : coût négligeable, pour garder un service sans paramètre caché.

### Tests modifiés
- `SessionEditingTest`, `SessionEditViewModelTest` : `SessionEditing.storedRequest(x)` devient `x.storedRequest()` (4 appels), assertions inchangées. Aucun test retiré.

### Libellés
- Aucun ajouté ni renommé.

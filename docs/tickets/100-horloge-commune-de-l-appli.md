# Ticket 100 — Horloge commune de l'appli pour tous les écrans et services

- **Statut** : à faire — issu de la revue + QA du 090 (03/12/2026), accord du porteur le 03/12/2026
- **Taille** : S
- **Priorité** : 3 (basse à moyenne)
- **Dépendances** : après 090 (aide d'attente commune, `TestClocks`, garde-fou `TestClockGuardTest`)

## Contexte
Le 090 a fixé l'horloge de tous les tests. Mais plusieurs composants de l'appli lisent encore l'heure du système au lieu de l'horloge commune `AppContainer.clock`. Les parcours de l'appli complète (`MainScaffold`) restent donc calés sur midi du jour réel (`TestClocks.noonToday()`, seule exception du garde-fou). Selon l'heure du passage, une séance « à midi » est passée ou future pour ces écrans.

Composants concernés (relevés par le développeur et la QA du 090, à revérifier) :
- `HistoryViewModel`
- `NewSessionViewModel` (construit dans `FuelApp`)
- `IntervalsPick`, `IntervalsSettings`
- `ReminderScheduler`
- `ReplanViewModel`, `SessionReplanner`
- `HomeScreen` (`today = LocalDate.now()` par défaut)
- `LiveSessionService` (`System.currentTimeMillis()`)

La plupart des constructeurs ont déjà un paramètre `clock` avec une valeur par défaut : il s'agit surtout de câblage depuis `AppContainer` / `FuelApp`.

## Critères d'acceptation
- [ ] CA1 : tous ces composants reçoivent l'horloge de `AppContainer` ; plus aucune lecture de l'heure système dans le code de production hors de `AppContainer` (liste d'exceptions justifiée, par exemple l'horloge temps réel des alarmes si elle est nécessaire).
- [ ] CA2 : un garde-fou signale une lecture de l'heure système dans le code de production (même principe que `TestClockGuardTest`).
- [ ] CA3 : l'exception `TestClocks.noonToday()` disparaît ; les parcours `MainScaffold` passent à `TestClocks.fixed()`.
- [ ] CA4 : aucun changement de comportement visible ; rappels et séance en cours inchangés (vérifiés sur le S25).
- [ ] CA5 : si l'un des autres tests de durée à seuil absolu échoue en CI, la méthode du BUG-176 lui est appliquée (comparaison à une référence mesurée en alternance).

# BUG-159 — « Planifier ce jour-là » pré-remplit 09:00 : départ déjà passé pour aujourd'hui, heure inventée sinon

- **Statut** : corrigé (02/12/2026) — trouvé à la revue + QA du 082 ; décision du chef de projet (délégation du porteur) : option (b)
- **Gravité** : mineure (la séance reste modifiable avant « Calculer », mais la météo prévue et les rappels portent sur une heure fausse si le sportif ne la voit pas)
- **Lié à** : 082 (« Planifier ce jour-là »), BUG-033 (09:00 par défaut), BUG-154 (heure inventée = météo et horaires faux), formulaire initial (prochain quart d'heure)

## Constat
`FuelApp.kt`, route Nouvelle séance, argument `day` : le départ est toujours pré-rempli **ce jour-là à 09:00** (`PlannedWorkoutMapper.DEFAULT_START_TIME`), sans l'aide « heure par défaut » et sans `startTimeDefaulted`.
```kotlin
SessionPrefill(
    startAtMillis = LocalDate.ofEpochDay(day).atTime(PlannedWorkoutMapper.DEFAULT_START_TIME) ...
)
```
1. **Aujourd'hui** (le bouton est proposé pour le jour même) : après 09:00, le départ pré-rempli est **déjà passé**. Sans « Planifier ce jour-là », le formulaire propose le prochain quart d'heure (`SessionForm.initial`). Aucune validation ne refuse un départ passé : la séance enregistrée est d'emblée en retard (bloc héros, rappels déjà échus, fenêtre de météo passée).
2. **Autre jour** : 09:00 est une heure inventée, présentée comme une vraie heure. BUG-154 (décision du PO) a écarté ce principe pour les séances Intervals.icu (« une heure inventée fausserait la météo et les horaires »).

## Étapes
1. Accueil, onglet Liste, aujourd'hui sans séance, après 09:00.
2. « Planifier ce jour-là ».

## Attendu
- Aujourd'hui : même départ que « + » (prochain quart d'heure), jamais un départ passé.
- Autre jour : à trancher par le PO — (a) 09:00 gardé (simple, visible, modifiable), (b) champ heure vide à saisir (règle BUG-154, avec une aide propre : pas « Heure non précisée dans Intervals.icu »), (c) heure du prochain quart d'heure ce jour-là.

## Obtenu
Départ 09:00 dans tous les cas, y compris aujourd'hui à 15:00.

## Piste
Dans `onPlanDay`, ne passer `day` que pour un jour postérieur à aujourd'hui (aujourd'hui ⇒ `NEW_SESSION_BASE`), ou faire porter la règle par `SessionForm.prefilled` (testable en JVM, à préférer). Aucun test ne couvre la route aujourd'hui (logique dans `MainScaffold`).

## Correction (développeur, 02/12/2026)
- Décision : option (b), cohérente avec BUG-154 : le **jour** choisi est pré-rempli, l'heure reste **vide**, aucune heure inventée (aujourd'hui comme un autre jour).
- `SessionPrefill.askStartTime` (nouveau) : `SessionForm.prefilled` garde le jour (aujourd'hui, demain ou date précise) et laisse le champ heure vide (`defaultedStartTimeText = ""`, mécanisme de BUG-154) avec `startTimeAsked` ; « Calculer » signale « obligatoire » tant qu'il est vide (`FieldIssue.REQUIRED`, règle existante).
- Aide propre sous le champ : « Indique ton heure de départ. » (`session_start_time_asked`, `strings_home_calendar.xml`) au lieu de « Heure non précisée dans Intervals.icu… » ; elle disparaît dès qu'une heure est saisie.
- `FuelApp.kt` : l'argument `day` donne le début du jour et `askStartTime = true` (plus de `PlannedWorkoutMapper.DEFAULT_START_TIME`).
- Test JVM : `SessionFormPlanDayTest` (aujourd'hui à 15:07 : jour gardé, heure vide, « obligatoire » ; demain ; date précise ; heure saisie valide).

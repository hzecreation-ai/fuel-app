# BUG-201 — Composition d'une séance sans prise pendant : `PlanComposer.evaluate` et `proposePlan` plantent

- **Statut** : ouvert (08/12/2026, revue + QA du 084-c) — à corriger au plus tard au **084-g** (plan et séance en cours de la natation), **avant** le 084-j (natation visible)
- **Gravité** : majeure **latente** — plantage de l'appli (exception non rattrapée) dès qu'une séance sans prise pendant atteint l'écran « Composer le ravito » ; **inatteignable aujourd'hui** : seules les séances de natation sans ravitaillement (piscine, eau libre sans ravitaillement, ou ≤ 90 min) sont sans prise, et la natation est masquée (084-c, D6 : pas de choix dans les listes, `IntervalsSportTypes.typesOf(SWIMMING)` vide).
- **Lié à** : 084-b (CA2 : étapes `WATER_CEILING` retirées d'une séance sans prise), 084-c (règles de la natation par défaut), 084-g (CA4 composition, CA7 « une séance de piscine (aucun plan) »)

## Constat
Depuis le 084-b, une séance `IntakesDuringEffort.None` n'a plus l'étape `StepId.WATER_CEILING` dans son résultat eau / sodium (étapes de cibles retirées). Or `PlanComposer` la lit avec `requireNotNull` :
- `PlanComposer.bounds` (appelée par `proposePlan`), ligne ~301 ;
- `PlanComposer.drinkByThirst` (appelée par `evaluate` → `evaluateValid` dès que le plan n'a **pas d'eau**, donc avec un plan **vide**), ligne ~1005.

Avec le 084-c, les règles par défaut de la natation produisent ces séances : le défaut devient atteignable par `EngineParameters.DEFAULT` (il ne l'était qu'avec des règles de test au 084-b). Le développeur du 084-c n'avait signalé que `proposePlan` ; **`evaluate` avec un plan vide plante aussi**, ce qui veut dire que la simple ouverture des jauges de l'écran de composition suffirait.

## Étapes (sonde temporaire de la QA, non commitée)
Test JUnit dans `:engine` :
```kotlin
val r = SessionEngine().calculate(
    SessionInput(Sport.SWIMMING, SessionIntensity.Perceived.Rpe(5), durationMinutes = 120.0,
        water = WaterConditions(WaterVenue.POOL))
) as EngineResult.Success
PlanComposer().evaluate(emptyList(), r.value.compositionTargets())
PlanComposer().proposePlan(emptyList(), r.value.compositionTargets(), emptyMap())
```

## Attendu
Une séance sans prise pendant ne plante jamais le moteur de composition : soit l'appli n'ouvre pas la composition (bouton absent, décision de l'écran 084-g), soit `PlanComposer` rend un résultat typé (par exemple `EngineResult.Invalid` avec une erreur dédiée, ou jauges neutres « rien pendant ») — à trancher par l'architecte. Dans les deux cas, un garde-fou **dans le moteur** évite qu'un appel imprévu (restauration d'une sauvegarde, séance importée, futur écran) fasse planter l'appli.

## Obtenu
```
PROBE intakesDuring=None(reason=NO_FEED_SUPPORT) ...
PROBE evaluate(empty) => Failure(java.lang.IllegalArgumentException: hydration has no water ceiling)
PROBE proposePlan(empty) => Failure(java.lang.IllegalArgumentException: hydration has no water ceiling)
```

## Piste
Au 084-g : test `PlanComposer` avec une séance de piscine (évaluation d'un plan vide, proposition) et test d'écran « séance de piscine : aucun plan » (déjà prévu par CA7 du 084-g). Le corpus figé v8 garde `plan: null` pour ces séances (`GoldenSnapshot`, commit `e497165`), ce qui ne change pas avec la correction.

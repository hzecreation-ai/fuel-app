# BUG-201 — Composition d'une séance sans prise pendant : `PlanComposer.evaluate` et `proposePlan` plantent

- **Statut** : en revue (09/12/2026, corrigé au 084-g ; ouvert le 08/12/2026, revue + QA du 084-c)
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

## Réalisation (développeur, 09/12/2026, ticket 084-g)
Choix : **garde-fou neutre dans le moteur**, sans nouveau code d'erreur (un `InputError` de plus devrait être atteint par le corpus figé, `GoldenCorpusChecks.UNREACHABLE_ERRORS`, qui ne doit pas changer). À confirmer par l'architecte.
- `HydrationResult.waterCeilingMlPerHour()` : l'étape `WATER_CEILING` si elle existe, sinon `NO_INTAKE_WATER_CEILING_ML_PER_HOUR` = 0 (rien n'est à boire pendant une séance sans prise).
- `PlanComposer.bounds` / `drinkByThirst` et `HydrationPlanChecker` lisent cette fonction (plus de `requireNotNull`).
- Effets : plan vide ⇒ jauges neutres (eau « à la soif »), proposition = plan vide, boisson ajoutée à une séance sans prise ⇒ `PLANNED_WATER_ABOVE_RECOMMENDED_CEILING` (typé, sans exception). Avec prises, le plafond reste la valeur de l'étape (inchangé).
- Appli : la composition et les horaires ne sont plus proposés pour une séance sans prise (084-g, CA1).

Tests : `engine/.../composition/NoIntakeCompositionTest` (sonde de la fiche, plan vide, proposition, boisson, séance avec prises) ; `ScheduleSwimmingTest` (piscine : aucun plan). Corpus `golden/engine-v7` et `engine-v8` inchangés.

Comment tester : `./gradlew :engine:test --tests "*NoIntakeCompositionTest"`.

## Revue + QA (09/12/2026, ticket 084-g, tête `1e2d864`)
**Verdict : vert.**
- Sonde de la fiche rejouée par `NoIntakeCompositionTest` (`evaluate` vide et `proposePlan` ⇒ `Success`) ; jauges neutres, proposition vide, boisson ajoutée ⇒ `PLANNED_WATER_ABOVE_RECOMMENDED_CEILING`.
- **Sans effet sur vélo / course / trail** : `waterCeilingMlPerHour()` rend la valeur de l'étape `WATER_CEILING` dès qu'elle existe ; l'étape n'est retirée que par `NoIntakeScope` (séance `IntakesDuringEffort.None`, natation seulement). Test « with intakes the water ceiling is the step value ».
- **Corpus `golden/engine-v7` et `engine-v8`** : aucun fichier modifié (`git diff --name-only` sur la branche) ; suite `:engine:test` / `:engine:check` et `:app:testDebugUnitTest` (contrôles du corpus) verts.
- **`ENGINE_VERSION`** (8) : pas à changer. Aucune valeur calculée ne change (seul un chemin qui levait une exception rend maintenant un résultat), aucun paramètre par défaut ne bouge, et le corpus garde `plan: null` pour ces séances.
- **Choix « plafond 0 » plutôt qu'un code d'erreur** : raisonnable. Un `InputError` dédié aurait été plus explicite, mais il faudrait le rendre atteignable par le corpus figé ; le plafond 0 décrit bien « rien n'est prescrit pendant » et donne des avertissements typés si un plan y ajoute de l'eau. Pas de doute réel à porter à l'architecte ; à lui de le confirmer à la prochaine revue d'ADR s'il le souhaite.

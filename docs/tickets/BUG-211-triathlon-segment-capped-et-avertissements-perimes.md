# BUG-211 — Triathlon : `values.capped` et avertissements de glucides d'un segment non mis à jour après les règles du triathlon

- **Statut** : ouvert (09/12/2026, QA, revue du 085-c)
- **Gravité** : mineure — aucun chiffre prescrit faux (cible, total, étapes `SOFT_CAP` / `TARGET_PER_HOUR` / `TOTAL` justes) ; **latente** tant qu'aucun écran n'affiche un triathlon (085-d). À trancher **avant la fusion du 085-c** si la correction va dans le moteur, car elle change `multisport.jsonl` (corpus v10 pas encore poussé).
- **Lié à** : 085-c (`MultisportEngine.withCarbs`), 085-d (résultat du triathlon), BUG-172 (texte de `CAPPED_AT_SOFT_CAP`), `ResultScreenModel.cappedCaption` / `carbCapOrigin`

## Constat
`MultisportEngine.withCarbs` réécrit la cible, le total et les étapes `SOFT_CAP`, `TARGET_PER_HOUR`, `TOTAL` du segment, mais garde tels quels `CarbValues.capped`, `rawTargetGramsPerHour` et `carbs.warnings` calculés pour le segment **seul**. Le `SessionResult` du segment se contredit donc quand une règle du triathlon change la cible :
- `RUN_CAP` (course d'un Ironman, intestin non entraîné) : cible 60 g/h, étape `SOFT_CAP` 60, brut 88,75 g/h, mais `capped = false` et pas de `CAPPED_AT_SOFT_CAP` ;
- `SHORT_FORMAT_CAP` (vélo au-dessus de 60 g/h en format court) : même cas (cible ramenée à 60, `capped = false`) ;
- inverse possible : un segment dont la cible seule était plafonnée (`capped = true`, `CAPPED_AT_SOFT_CAP`) puis mis à 0 par `SHORT_SEGMENT_NO_CARBS` / `SHORT_FORMAT_NO_CARBS` garderait l'avertissement « cible ramenée au plafond » sur une cible nulle.

## Étapes
Test isolé (`MultisportFixtures`, paramètres par défaut) :
```kotlin
val r = MultisportFixtures.success(MultisportFixtures.preset(MultisportFixtures.FULL, Athlete(bodyMassKg = 70.0)))
r.run.result.carbs.values   // targetGramsPerHour = 60.0, rawTargetGramsPerHour = 88.75, capped = false
r.run.result.carbs.warnings // []
r.run.adjustments           // [RUN_CAP]
```

## Attendu
Un `SessionResult` de segment cohérent avec sa cible : soit `capped` (et l'avertissement de plafond) suit la cible retenue par le triathlon, soit le contrat de `MultisportSegmentResult.result` dit explicitement que `capped` / `warnings` des glucides sont ceux du segment seul et que l'écran doit lire `adjustments`.

## Obtenu
`capped = false` et aucun avertissement alors que la cible a été ramenée au plafond de la course (60 g/h) ; aucune documentation de ce choix.

## Impact
Le 085-d réutilisera vraisemblablement les composants du résultat d'une séance simple : `ResultScreenModel.cappedCaption` lit `values.capped` (mention « plafonné à N g/h » absente pour la course d'un Ironman), `carbCapOrigin` compare l'étape `SOFT_CAP` au plafond du sport (60 ≠ 90 : origine inconnue), et le texte de `CAPPED_AT_SOFT_CAP` lit l'étape `SOFT_CAP`.

## Pistes
1. Moteur (avant la fusion, régénération de `multisport.jsonl` à décider et noter) : dans `withCarbs`, `capped = rate < raw && rate == softCap` (ou selon `adjustments`), et retirer `CAPPED_AT_SOFT_CAP` / `SHORT_SESSION_NO_INTAKE` incohérents.
2. Ou contrat écrit (KDoc de `MultisportSegmentResult.result` et fiche 085-d) : `capped` et `warnings` des glucides = segment seul ; le 085-d affiche les règles du triathlon depuis `adjustments`. Aucun changement de corpus.

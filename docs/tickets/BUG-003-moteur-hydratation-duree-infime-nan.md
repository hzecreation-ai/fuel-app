# BUG-003 — Moteur hydratation : durée infime acceptée ⇒ eau et sodium NaN

- **Statut** : corrigé (25/11/2026, developpeur, ticket 005)
- **Gravité** : mineure (aucune saisie réaliste ne produit une telle durée ; le risque vient d'une valeur calculée ou relue d'un JSON, par ex. import ticket 017, et viole la règle « aucun NaN en sortie »)
- **Composant** : `:engine`, `HydrationCalculator.calculate` / `validate`
- **Test qui le reproduit** (`@Disabled`, à réactiver avec la correction) : `HydrationCalculatorQaTest` — `NonFiniteInputs.smallest positive duration gives finite results or a typed error` (H-I07)

## Constat

`validate` accepte toute durée `> 0`. Pour une durée inférieure à ≈ 1,5 × 10⁻³²² min (ex. `Double.MIN_VALUE`), `durationMinutes / 60` s'arrondit à **0 h**. Ensuite :

- eau nécessaire = `max(0, S × 0 − D) / 0` = `0 / 0` = **NaN** ;
- `maxOf(NaN, 300)` = NaN, `minOf(NaN, plafond)` = NaN ⇒ **eau conseillée NaN** (et aucun avertissement, car `NaN > plafond` est faux) ;
- eau totale, perte attendue, sodium (`NaN.coerceIn(200, 1500)` = NaN) et sodium total : **NaN**.

Le résultat est un `EngineResult.Success` avec des garde-fous HYD-1 CA2 non respectés (NaN n'est pas dans 300–1 200 ni 200–1 500).

## Étapes pour reproduire

```kotlin
HydrationCalculator().calculate(HydrationInput(Double.MIN_VALUE, HydrationIntensity.Level(IntensityLevel.TEMPO)))
// ⇒ Success : waterMlPerHour = NaN, sodiumMgPerHour = NaN, expectedBodyMassLossPercent = NaN
```

Les durées de 1e-300 min et plus restent finies (testé, H-I06).

## Attendu

Soit une erreur typée (`DURATION_NOT_POSITIVE`, ou une durée minimale), soit un résultat fini dans les garde-fous.

## Obtenu

`Success` avec eau, sodium, totaux et perte attendue à NaN.

## Piste (pour le développeur)

Refuser une durée en heures nulle après conversion (ou imposer une durée minimale, par ex. 1 min), ou ne pas diviser par la durée (`needed = max(0, S − D / heures)` reste problématique ; mieux vaut valider).

## Correction (developpeur, 25/11/2026)
Durée minimale `HydrationParameters.minDurationMinutes = 1.0` (finie, validée, < durée max) : en dessous, ou si la durée en heures n'est pas > 0, erreur typée `InputError.DURATION_TOO_SHORT`. Test H-I07 réactivé (attend `DURATION_TOO_SHORT`), H-I06 adapté. `:engine:check` vert (210 tests, 0 ignoré).

# BUG-010 — Échéancier : libellé « ×0 » / « ×1 » pour une fraction, et emoji coupé à la troncature

- **Statut** : corrigé (25/11/2026, developpeur, ticket 007)
- **Gravité** : mineure. La quantité affichée dans la notification est fausse (RAP-1 CA1 : « le produit et la quantité »). Les quantités calculées restent justes.
- **Composant** : `:engine`, `schedule/IntakeLabeler.kt` (`amount`, l. 38-47 ; troncature, l. 31-35)
- **Tests qui le reproduisent** (`@Disabled`) : `IntakeSchedulerQaTest` — `Labels.BUG-010 small fractions are not shown as zero or one` et `Labels.BUG-010 truncation never splits a surrogate pair`

## Constat

1. `amount` formate une quantité non entière avec `%.1f`, puis retire « .0 ». Résultat :
   - 0,04 gel donne « Gel ×0 » ;
   - 0,96 gel donne « Gel ×1 », alors que le cas `q == 1.0` affiche « Gel » sans quantité ;
   - 2,96 gels donne « ×3 ».
2. Cas réel : 2,04 gels sur 1 h 30 donnent trois prises, « Gel », « Gel » et « Gel ×0 ». La dernière vaut 1 g de glucides.
3. Le raccourcissement (`dropLast(1)`) et la troncature finale (`take(maxLength - 1)`) comptent en unités UTF-16. Un nom fait d'emoji (paire de substitution) peut être coupé au milieu d'un caractère. On obtient alors une demi-paire invalide, affichée « ? » ou « � » sur la montre.

## Étapes pour reproduire

```kotlin
IntakeLabeler(40).label(listOf(PlanLine(FuelItem("gel", 25.0), 0.04)), mapOf("gel" to "Gel")) // "Gel ×0"
IntakeLabeler(40).label(listOf(PlanLine(FuelItem("gel", 25.0), 0.96)), mapOf("gel" to "Gel")) // "Gel ×1"
IntakeScheduler().schedule(listOf(PlanLine(FuelItem("gel", 25.0), 2.04)), 90.0, mapOf("gel" to "Gel"))
// libellés : [Gel, Gel, Gel ×0]
IntakeLabeler(40).label(
    listOf(PlanLine(FuelItem("gel", 25.0), 1.0), PlanLine(FuelItem("bar", 40.0), 1.0)),
    mapOf("gel" to "🍌".repeat(30), "bar" to "🍫".repeat(30))
) // 40 caractères, se termine par une demi-paire de substitution
```

## Attendu

- Une quantité non nulle ne s'affiche jamais « ×0 ».
- Une quantité différente de 1 ne s'affiche ni « ×1 » ni sans quantité. Exemples : « ×0.04 » ou « <×0.1 », et « ×0.96 » (2 décimales), ou une autre règle décidée avec le porteur.
- Le libellé reste une chaîne Unicode valide : on ne coupe jamais au milieu d'une paire de substitution, idéalement au niveau des graphèmes.

## Obtenu

« ×0 » et « ×1 » trompeurs ; demi-paire de substitution en fin de libellé.

## Piste (pour le développeur)

- Formater avec 2 décimales significatives, en gardant au moins un chiffre non nul.
- Autre option : arrondir les fractions résiduelles en amont. Par exemple, ne pas créer d'« unité » partielle sous 0,05 et la fusionner dans la précédente.
- Couper avec `String.offsetByCodePoints` / `BreakIterator.getCharacterInstance()` plutôt que `dropLast` / `take`.

## Correction (developpeur, 25/11/2026)
Fractions à 2 chiffres significatifs (davantage si l'arrondi donnerait un entier : « ×0.04 », « ×0.96 », « ×2.96 ») ; raccourcissement et troncature par graphème (`BreakIterator`), aucun emoji coupé. Tests QA réactivés. `:engine:check` vert (312 tests, 0 ignoré).

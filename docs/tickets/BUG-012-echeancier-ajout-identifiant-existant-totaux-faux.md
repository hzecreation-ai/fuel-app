# BUG-012 — Échéancier : `add` d'un produit au même identifiant mais aux valeurs différentes ⇒ totaux faux

- **Statut** : corrigé (25/11/2026, developpeur, ticket 007)
- **Gravité** : moyenne. Les totaux de l'échéancier (glucides, eau, sodium), et donc l'historique (HIS-1 CA2), deviennent faux sans aucun signal. Cela se produit par exemple si l'utilisateur modifie un produit de sa bibliothèque (ticket 012) entre la création de l'échéancier et l'ajout manuel, ou si l'appli passe un `FuelItem` construit autrement.
- **Composant** : `:engine`, `IntakeScheduler.build` (fusion, l. 197-200) et `add` (l. 139-145)
- **Test qui le reproduit** (`@Disabled`) : `IntakeSchedulerQaTest` — `Bugs.BUG-012 add with a conflicting item is rejected or counted correctly`

## Constat

- La fusion regroupe les portions par `item.id` et garde `same.first().item` : les valeurs du produit ajouté sont remplacées par celles du produit déjà présent.
- `validateLines` ne contrôle les doublons qu'à l'intérieur des portions ajoutées, pas par rapport à l'échéancier.
- Le résultat dépend de l'instant d'ajout :
  - ajouté sur un créneau existant : compté avec les anciennes valeurs (faux) ;
  - ajouté à un autre instant : compté avec les nouvelles valeurs (juste).

## Étapes pour reproduire

```kotlin
val s = IntakeScheduler()
val base = (s.schedule(listOf(PlanLine(FuelItem("gel", 25.0), 3.0)), 90.0) as EngineResult.Success).value // 75 g
s.add(base, base.intakes[0].atMinutes, listOf(PlanLine(FuelItem("gel", 40.0), 1.0)))
// ⇒ Success, carbsGrams = 100.0 (attendu 115.0) ; ajouté à 33 min ⇒ 115.0
```

## Attendu

L'un ou l'autre :
- refus typé (`ITEM_ID_DUPLICATE` ou un nouveau code) quand un identifiant déjà présent dans l'échéancier arrive avec des valeurs différentes ;
- ou fusion par produit complet (`item` égal, pas seulement l'`id`), avec des totaux justes.

## Obtenu

`Success` avec 25 g comptés au lieu de 40 g pour l'unité ajoutée.

## Piste (pour le développeur)

Dans `add`, comparer chaque portion à l'`item` déjà présent de même `id` (dans `intakes` et `unplaced`) et refuser en cas de différence. Ou bien regrouper par `item` dans `build`, avec des libellés qui distinguent les deux.

## Correction (developpeur, 25/11/2026)
`add` refuse un identifiant déjà présent (prises ou non placés) avec d'autres valeurs : `ITEM_ID_CONFLICT` ; la fusion regroupe par produit complet. Test QA réactivé (attend `ITEM_ID_CONFLICT`). `:engine:check` vert (312 tests, 0 ignoré).

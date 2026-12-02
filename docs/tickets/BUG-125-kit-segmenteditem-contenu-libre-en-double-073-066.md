# BUG-125 — Kit J : ligne de groupe connecté « à contenu libre » écrite deux fois (073 et 066)

- **Statut** : ouvert — constaté en revue + QA du ticket 073 (PR #80), 02/12/2026, en comparant avec le worktree du 066 (ravito, en cours de développement, non poussé)
- **Gravité** : mineure (aucun effet visible ; conflit de fusion certain et composant du kit en double, contraire à la règle « pas de composant refait en double » de la consigne du 024 et à l'ADR 009)
- **Lié à** : tickets 073, 066 ; `app/src/main/kotlin/app/fuel/ui/components/SegmentedGroup.kt` ; à traiter par le second des deux tickets fusionné

## Étapes
1. Comparer `SegmentedGroup.kt` de `feature/073-produits-liste` (d0e3b8b) et de `C:\DEV\claude\fuel-066` (modifications non commitées du 02/12).
2. `git apply --3way` du diff du 066 sur la tête du 073.

## Attendu
Une seule variante « contenu libre » de la ligne de groupe connecté, partagée par la liste des produits et le plan du ravito.

## Obtenu
Les deux tickets ajoutent, **au même endroit** (après la `SegmentedItem` à titre et sous-titre, ligne 206), une fonction quasi identique :

| | 073 | 066 |
|---|---|---|
| Nom | `SegmentedItem(position, …, content: @Composable ColumnScope.() -> Unit)` (surcharge) | `SegmentedContentItem(position, …, text: @Composable () -> Unit)` |
| `selected` | oui | non |
| Corps | `SegmentSurface` + `SegmentRow` (hauteur ≥ 56, mêmes marges) + `Column(content)` | `SegmentSurface` + `SegmentRow` (mêmes valeurs) + `text` |

`git apply --3way` : « Applied patch to 'SegmentedGroup.kt' with conflicts ». Le conflit est simple à résoudre, mais en gardant les deux on obtient deux composants du kit pour le même usage.

## Piste
Le second fusionné reprend la variante du premier (celle du 073 couvre le cas du 066 : `Column` + `selected` en plus) et retire la sienne ; `SegmentedItemContentTest` (073) couvre la variante gardée. Le `ProductTypeDialog` partagé ne pose pas de conflit : signature inchangée, appelé tel quel par le ravito ; `FuelingScreenTest` (« Crée ton premier produit » du ravito ⇒ « Gel ») reste vert sur la tête du 073.

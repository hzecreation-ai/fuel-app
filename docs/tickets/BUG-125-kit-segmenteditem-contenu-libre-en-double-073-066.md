# BUG-125 — Kit J : ligne de groupe connecté « à contenu libre » écrite deux fois (073 et 066)

- **Statut** : en revue (03/12/2026, branche `fix/BUG-125-groupe-contenu-libre`) — doublon déjà résorbé sur develop ; à fermer après revue. Constaté en revue + QA du ticket 073 (PR #80), 02/12/2026, en comparant avec le worktree du 066 (ravito, en cours de développement, non poussé)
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

## Réalisation (03/12/2026)

### Constat sur develop (07a76f6)
- **Le doublon n'existe plus.** Le commit aa97e04 (« 066 : revue + QA … doublon du kit unifié avec le 073 ») a supprimé `SegmentedContentItem` du 066 et gardé la surcharge du 073 : `SegmentedItem(position, modifier, leading, trailing, onClick, selected, enabled, content: @Composable ColumnScope.() -> Unit)` (`ui/components/SegmentedGroup.kt`), comme le proposait la piste.
- Utilisateurs de la variante gardée : la liste des produits (`feature/products/ProductsScreens.kt`, ligne d'un produit) et le plan du ravito (`feature/fueling/FuelingScreens.kt`, ligne du plan avec son compteur). `grep SegmentedContentItem` : aucun résultat dans `app/src`.
- Aucune copie locale dans les écrans : les deux autres lignes hors du kit qui utilisent `FuelDimens.listItemMin` ont un autre rôle (ligne en pointillé « Crée ton premier produit » de `ProductsScreens.kt` ; ligne de l'historique posée dans un `SegmentedBlock`).

### Fait
- KDoc de la variante gardée complété : il cite les deux usages (073 et 066) et indique qu'elle est la seule variante « contenu libre » du kit. **Aucun changement de code** : rendu identique par construction, donc pas de captures avant/après à comparer (aucun écran touché).

### Comment tester
- `grep -rn "SegmentedContentItem" app/src` : aucun résultat.
- `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : vert le 03/12 (dont `SegmentedItemContentTest`, `FuelingScreenTest`, `FuelingJQaTest`).

### Hypothèses, tests modifiés
- Aucun test modifié ni retiré. Bug à fermer après relecture : aucun correctif de code n'était nécessaire.

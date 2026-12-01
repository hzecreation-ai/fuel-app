# BUG-091 — Profil d'une séance à venir : la barre neutre (intensité inconnue) n'a que 1,8:1 de contraste en thème clair

- **Statut** : corrigé (01/12/2026)
- **Gravité** : mineure (élément graphique sans information d'intensité ; la vignette est lue par sa description ; la durée reste lisible en texte).
- **Lié à** : ticket 020 (ENF-10, contrastes AA, niveau minimal), ticket 026 (profil des séances à venir), `UpcomingTiles.kt`.

## Étapes
1. Thème clair. Accueil avec Intervals.icu connecté.
2. Une séance à venir **sans étapes détaillées** (ou dont une étape n'a pas d'intensité) : le mini-graphique de la vignette affiche une barre neutre.
3. Mesurer le contraste de la barre sur le fond de la vignette (`palette.surface`).

## Attendu
≥ 3:1 (WCAG 1.4.11, élément graphique utile), comme les barres des zones 1 à 5 depuis le ticket 020 — ou une décision explicite du porteur de la considérer comme décorative.

## Obtenu
`neutralBar()` = `onSurfaceVariant` à 35 % d'opacité (`app/src/main/kotlin/app/fuel/feature/home/UpcomingTiles.kt:353`). Mesures (`ThemeContrastTest`, test `neutral bar of the upcoming workout profile is measured`) :
```
QA 020 [clair] barre neutre / surface : 1.78:1
QA 020 [sombre] barre neutre / surface : 2.22:1
```
La fiche 020 l'estimait à 1,6:1 ; la mesure donne 1,78:1. Les deux thèmes sont sous 3:1.

Test désactivé `@Ignore("BUG-091 …")` dans `app/src/test/kotlin/app/fuel/ui/theme/ThemeContrastTest.kt` : `neutral bar of the upcoming workout profile meets 3 to 1` (échoue s'il est réactivé).

## Piste (développeur, après décision du porteur)
- Opacité portée à environ 60 % (≈ 3:1 en clair, à confirmer par le test) ; ou `outline` plein si la teinte doit rester discrète.
- La formule est recopiée dans le test (`NEUTRAL_BAR_ALPHA`, fonction privée) : la rendre `internal` pour que le test lise la vraie valeur, puis réactiver le test.
- Si le porteur décide de la laisser ainsi (repère de durée décoratif) : supprimer le test ignoré et noter la décision dans la fiche 020.

## Correction (01/12/2026)
Opacité de la barre neutre passée de 35 % à 75 % (`NEUTRAL_BAR_ALPHA`, partagée avec `ThemeContrastTest`) : au-dessus de 3:1 en clair et en sombre. Le test qui était ignoré est réactivé et passe.

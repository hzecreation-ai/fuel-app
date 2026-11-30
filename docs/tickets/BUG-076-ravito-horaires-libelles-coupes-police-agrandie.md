# BUG-076 — Carte de séance prévue : « Ravito » et « Horaires » coupés au milieu du mot dès 130 % de police

- **Statut** : corrigé (ticket 047), le 30/11/2026. Trouvé en revue + QA du ticket 047 le 30/11/2026, sur `feature/047-boutons-ravito-horaires-statut` (59d3267).
- **Gravité** : majeure pour la lisibilité (principe « lisible à l'effort », même famille que BUG-050), sans perte de données. 130 % est un réglage courant (« Grande » sur Samsung). Bloque le merge du 047 tant que le porteur n'a pas tranché.
- **Lié à** : ticket 047 (CA1, CA2), BUG-050 (même défaut sur le ressenti, corrigé au 034).

## Étapes
1. Téléphone de 360 dp de large, taille de police système à 130 % (ou 200 %).
2. Accueil avec au moins une séance prévue (avec ou sans plan).

## Attendu
« Ravito » et « Horaires » se lisent en mots entiers, avec leur icône d'état ; les deux boutons restent de même taille, côte à côte, ≥ 48 dp.

## Obtenu
Chaque bouton fait environ 144 dp de large ; l'`OutlinedButton` garde 24 dp de marge intérieure de chaque côté, puis l'icône (20 dp) et son écart (8 dp) : il reste environ 68 dp pour le mot (`PlannedStepButtons.kt:90-104`). Mesuré en rendu natif (`PlannedStepButtonsWrapQaTest`), sur les trois cartes (sans plan, plan sans horaires, complète) :
- **100 %** : aucun mot coupé ;
- **130 %** : `Horaire|s` (« s » seul sur la deuxième ligne) ;
- **200 %** : `Ravit|o` et `Horai|res`.

Taille, alignement et icônes restent corrects (même hauteur, même ligne, icône entière dans le bouton).

Captures QA (scratchpad, non versionnées) : `047-qa-police-100.png`, `047-qa-police-130.png`, `047-qa-police-200.png`, régénérables avec `FUEL_CAPTURES_DIR`.

## Piste (à arbitrer avec le designer)
- Réduire la marge intérieure des boutons (`contentPadding`, par ex. 12 dp) : à 130 % « Horaires » tient alors sur une ligne.
- Au-delà, placer l'icône au-dessus du libellé (colonne) quand la place manque, ou passer les deux boutons l'un sous l'autre en pleine largeur quand le mot le plus large ne tient pas (même approche que `TileLayout.columnsFor` du 034).
- Interdire la coupure dans un mot (`LineBreak.Heading`).

## Test
`app/src/test/kotlin/app/fuel/feature/home/PlannedStepButtonsWrapQaTest.kt` :
- `at 130 percent font size labels are whole and buttons aligned` ;
- `at 200 percent font size labels are whole and buttons aligned`.

Les deux tests sont en `@Ignore("BUG-076 …")` : il faudra retirer l'annotation une fois le bug corrigé. Le cas à 100 % passe.

## Correction (développeur, 30/11/2026, ticket 047)
- `feature/home/CardButtonLayout.kt` (pur, `CardButtonLayout.stepLayout`) : le mot le plus large de « Ravito » / « Horaires », mesuré au style des boutons et à la taille de police du téléphone, doit tenir dans la largeur de texte d'un bouton. Sinon on passe de « côte à côte, icône devant » à « côte à côte, icône au-dessus », puis à « l'un sous l'autre, pleine largeur ». Même approche que `TileLayout` du 034.
- `PlannedStepButtons.kt` : marge intérieure ramenée de 24 à 12 dp, `LineBreak.Heading` sur les libellés, cibles toujours ≥ 48 dp.
- Résultat à 360 dp : 100 % et 130 % ⇒ côte à côte, icône devant ; 200 % ⇒ côte à côte, icône au-dessus. Aucun mot coupé.
- Tests : `@Ignore` retirés de `PlannedStepButtonsWrapQaTest` (100, 130 et 200 % verts) ; `CardButtonLayoutTest` (JVM, seuils des trois dispositions).

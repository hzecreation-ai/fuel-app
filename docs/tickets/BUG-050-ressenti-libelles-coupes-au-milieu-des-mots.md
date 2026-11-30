# BUG-050 — Ressenti : libellés des tuiles coupés au milieu des mots dès 130 % de police

- **Statut** : corrigé (ticket 034). Trouvé en revue + QA du ticket 034 le 30/11/2026, sur `feature/034-ressenti-effort-forme` (d1be6ec).
- **Gravité** : majeure pour la lisibilité (CA3, principe « lisible à l'effort »), sans perte de données. 130 % est un réglage courant (« Grande » sur Samsung). Le développeur l'avait signalé pour 200 % seulement.
- **Lié à** : ticket 034 (CA3, CA8), ENF-11 réduite (cibles et libellés).

## Étapes
1. Téléphone de 360 dp de large, taille de police système à 130 % (ou 200 %).
2. Terminer une séance : le formulaire de ressenti s'ouvre.

## Attendu
Chaque libellé de tuile se lit en mots entiers : il passe à la ligne entre deux mots, ou il est réduit ou abrégé, mais jamais « Modér / é ».

## Obtenu
Les tuiles font environ 55 dp de large utiles (5 tuiles par rangée : `FeedbackScreen.kt:195` ; 8 dp d'écart : ligne 47 ; 2 dp de marge intérieure : ligne 228). Le texte passe donc à la ligne au milieu des mots. Mesuré en rendu natif (`FeedbackLabelsWrapQaTest`) :
- **130 %** : `Modér|é`, `Difficil|e`, `Très difficil|e`, `Norm|ale`, `Gêne marqué|e`, `J'ai dû ralentir ou m'arrête|r` ;
- **200 %** : les 14 libellés sont coupés (`Très facil|e`, `Faci|le`, `Mod|éré`, `Diffi|cile`, `Nor|male`, `Fort|e`, `Rien à signal|er`, `Gêne marq|uée`, `J'ai dû ralent|ir ou m'arr|êter`…).

À 100 %, aucun libellé n'est coupé.

Captures QA (scratchpad, non versionnées) : `034-qa-police-100.png`, `034-qa-police-130.png` et `034-qa-police-200.png`, régénérables avec `FUEL_CAPTURES_DIR`.

## Piste (à arbitrer avec le designer)
- Passer à 2 ou 3 tuiles par rangée quand la police est agrandie, ou utiliser une liste verticale (émoticône à gauche, libellé à droite) au-delà d'un seuil de `fontScale`, ou dès que la largeur disponible par tuile est trop faible.
- Ou bien interdire la coupure dans un mot (`LineBreak.Heading` / `Hyphens.Auto`) et réduire la taille du texte des tuiles avec un plancher. Ne pas descendre sous une taille lisible à l'effort.

## Test
`app/src/test/kotlin/app/fuel/feature/history/FeedbackLabelsWrapQaTest.kt` :
- `at 130 percent font size no tile label is cut in the middle of a word` ;
- `at 200 percent font size no tile label is cut in the middle of a word`.

Les deux tests sont en `@Ignore("BUG-050 …")` : retirer l'annotation une fois le bug corrigé. Le cas à 100 % passe.

## Correction (développeur, 30/11/2026)
- `FeedbackScreen.kt` : la disposition des tuiles est choisie selon la place réelle (`TileLayout.columnsFor`). Le mot le plus large des libellés de la question est mesuré en gras, à la taille de police du téléphone.
  - S'il tient dans une tuile, toutes les tuiles restent sur une rangée.
  - Sinon, elles passent sur deux rangées équilibrées (5 niveaux ⇒ 3 + 2, 4 niveaux ⇒ 2 + 2), avec des tuiles de même largeur.
  - Sinon, elles passent en liste verticale : émoticône à gauche, libellé à droite, pleine largeur.
- Les libellés passent à la ligne entre les mots seulement (`LineBreak.Heading`, et chaque mot tient par construction). Les cibles gardent au moins 56 dp de haut et 48 dp de large.
- Résultat à 360 dp :
  - 100 % : une rangée par question (comme avant) ;
  - 130 % : 3 + 2 et 2 + 2 ;
  - 200 % : liste verticale si nécessaire.
- Tests :
  - les deux tests `FeedbackLabelsWrapQaTest` sont réactivés (`@Ignore` retiré) et verts, à 100, 130 et 200 % ;
  - nouveau test JVM `FeedbackScalesTest > tile layout keeps every word whole`.

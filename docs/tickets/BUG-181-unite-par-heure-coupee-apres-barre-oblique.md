# BUG-181 — À 200 %, l'unité par heure se coupe après la barre oblique (« 382 mg/ » + « h ») dans le badge en ligne

- **Statut** : corrigé en QA (revue + QA de BUG-101, 03/12/2026), dans la branche de BUG-101 — à relire avec elle
- **Gravité** : mineure (lisibilité à 200 % ; aucune valeur fausse)
- **Lié à** : BUG-101 (observation hors périmètre du développeur), 059 (kit : `NutrientBadge`), 065 (résultat), `docs/design/024-j-specs.md` §2 (aucun nombre coupé)

## Étapes
1. Police du téléphone à 200 %, écran de 360 dp.
2. Calculer une sortie vélo de 4 h au tempo, 20 °C, 50 % (résultat : sodium 382 mg/h).
3. Regarder le totem du résultat (badges en ligne au-delà de 130 %).

## Attendu
« Sodium — » puis, au besoin, « 382 mg/h » d'un seul tenant sur la ligne suivante.

## Obtenu
« Sodium — 382 mg/ » puis « h » seul sur la ligne suivante (capture du développeur `BUG-101-apres-resultat-200-clair.png`). Le nombre et l'unité sont liés par U+00A0, mais la règle de coupure Unicode autorise une coupure après « / ».

## Correction (QA)
- `NutrientKit.unbreakableUnit(unit)` (`ui/components/NutrientKitModel.kt`) : pose un gluon invisible U+2060 (WORD JOINER) après chaque « / » d'une unité.
- `NutrientBadge`, présentation en ligne seulement : l'unité passe par ce filtre. Les badges en forme (police ≤ 130 %) sont inchangés (unité déjà sur une ligne, `softWrap = false`).
- Effet : la seule coupure possible est avant le nombre (« Sodium — » / « 382 mg/h »). Rendu natif vérifié : aucun carré ni blanc visible à la place du gluon (Google Sans Flex embarquée).
- Le texte du nœud contient le gluon : trois tests qui cherchaient le texte exact du badge à 200 % (`ResultScreenTest` CA4 et BUG-117, `NutrientKitComposeTest` « at 200 percent badges go inline ») construisent maintenant l'attendu avec `NutrientKit.unbreakableUnit` (même intention).
- Test : `ThousandsSeparatorQaTest` Q91-07 (résultat à 200 % sur 360 dp : aucune fin de ligne après « / », dans un nombre ou dans un mot ; échouait avant la correction avec « Sodium — 382 mg/ » | « h »), Q91-10 (filtre).

## Reste (hors de cette correction)
Les unités « x/h » écrites ailleurs que dans le badge (étapes du calcul, textes des moteurs, débits de la séance en cours) gardent la coupure possible après « / » ; aucune coupure de ce genre vue sur l'accueil, la séance en cours ni le résultat à 200 %. Voir BUG-182 pour la séparation nombre / unité dans les ressources.

## À vérifier sur le téléphone
Résultat d'une sortie de 4 h, police à 200 % : « 382 mg/h » entier, aucun signe visible entre « / » et « h ».

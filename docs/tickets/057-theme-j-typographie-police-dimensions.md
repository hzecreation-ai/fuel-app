# Ticket 057 — Thème J : typographie, police Google Sans Flex, dimensions, formes, mouvement (P2)

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 024. Peut démarrer avec 056 (voir parallélisme).
- **Réf.** : ticket 024 ; ADR 009 (R1, J2) ; `docs/design/024-j-specs.md` §1.3 à §1.7 ; ENF-9, ENF-12
- **Parallélisme** : en même temps que 056 (fichiers distincts : `Type.kt`, `Dimens.kt`, `Shapes.kt`, `Motion.kt`, `res/font/`). Conflit attendu d'une ligne dans `FuelTheme` : celui qui merge en second rebase.

## Objectif
Poser les jetons de J : la police Google Sans Flex embarquée, les styles de texte, les dimensions, les rayons et les durées d'animation. Effet visible sur tous les écrans (police et tailles de texte).

## Périmètre
- **Police** : `res/font/google_sans_flex.ttf` (fichier variable officiel, **non modifié**) ; texte de la licence OFL 1.1 livré avec l'appli (`res/raw/` ou `assets/licenses/`) ; ligne « Google Sans Flex — SIL Open Font License 1.1 » dans `Attributions` (« À propos »). Vérifier dans le fichier les axes `wght` et `ROND` (0 à 100) et noter dans ce ticket : version du fichier, source officielle, poids en Ko, hausse de la taille de l'APK.
- `ui/theme/Type.kt` : deux `FontFamily` (texte : `ROND` 0 ; titres et chiffres : `ROND` 100), une entrée `Font(…, variationSettings = …)` par graisse utilisée ; `Typography` Material 3 du §1.3 (`displaySmall` … `labelSmall`, les autres styles alignés sur les plus proches) ; `FuelTextStyles` (`displayChrono`, `displayCountdown`, `figureHero`, `figureLarge`, `figureMedium`, `figureSmall`, `figureXSmall`, `figureDay`) avec `fontFeatureSettings = "tnum"` ; fourni par `LocalFuelTextStyles`, accès `FuelTheme.textStyles`.
- `ui/theme/Dimens.kt` : `FuelDimens` (§1.5). `ui/theme/Shapes.kt` : `FuelShapes` (§1.4, sans les formes de nutriment, faites au 059) et `Shapes` Material 3 alignées. `ui/theme/Motion.kt` : `FuelMotion` (150, 200, 300 ms).
- `FuelTheme` : `typography` et `shapes` passés à `MaterialTheme`, `LocalFuelTextStyles` fourni.
- `feature/settings/Attributions.kt` (+ ses textes) : mention de la police.

## Hors périmètre
Migration des 43 tailles en `sp` écrites en dur dans les écrans (faite écran par écran, garde-fou 061) ; composants (058 à 060).

## Critères d'acceptation
- [ ] CA1 : les textes de l'appli s'affichent en Google Sans Flex ; titres et chiffres avec l'arrondi (`ROND` 100), texte courant sans arrondi ; chiffres tabulaires dans les styles de chiffres (test : `fontFeatureSettings` contient `tnum`).
- [ ] CA2 : tailles, interlignes et graisses de la `Typography` et de `FuelTextStyles` conformes au §1.3 (test JVM sur les valeurs) ; aucun style sous 14 sp sauf `labelSmall` (12 sp, libellés d'onglet).
- [ ] CA3 : `FuelDimens` et `FuelShapes` contiennent toutes les valeurs des §1.4 et §1.5 (test JVM).
- [ ] CA4 : la licence de la police est livrée dans l'APK et citée dans « À propos » (test Compose sur l'écran « À propos »).
- [ ] CA5 : aucune dépendance Gradle ajoutée ; poids de la police et taille de l'APK avant / après notés ici.
- [ ] CA6 : démarrage à froid sur le S25 toujours ≤ 2 s (ENF-9), mesure notée ici.
- [ ] CA7 : la suite de tests complète passe. Si des tests de mise en page échouent parce que les textes sont plus grands (passage à la ligne, débordement), on corrige l'écran, pas le seuil du test.
- [ ] CA8 : rendu de la police par Robolectric vérifié (graisse et arrondi visibles sur une capture). S'il est faux, le noter ici : les captures des tickets suivants se feront alors sur émulateur ou sur le S25.

## Tests existants impactés
Possibles échecs de tests de mise en page ou de non-troncature (`FeedbackLabelsWrapQaTest`, `ScheduleTimelineLayoutQaTest`, tests des boutons de carte de l'accueil…) si les nouvelles tailles débordent : à corriger dans l'écran (R5).

## Captures et validation du porteur
- Captures avant / après, clair et sombre, à 100 % et à 200 % : accueil, résultat, séance en cours, réglages → `docs/captures/057-*.png`.
- Installation sur le S25 : rendu de l'arrondi, lisibilité des chiffres, à 100 % et avec la police du téléphone agrandie ; accord du porteur noté ici avant le merge.

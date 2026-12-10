# Ticket 057 — Thème J : typographie, police Google Sans Flex, dimensions, formes, mouvement (P2)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA favorable (01/12/2026), branche `feature/057-theme-j-typographie-police` ; démarrage à froid (CA6) et essai sur le S25 à faire avant le merge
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
- [x] CA1 : les textes de l'appli s'affichent en Google Sans Flex ; titres et chiffres avec l'arrondi (`ROND` 100), texte courant sans arrondi ; chiffres tabulaires dans les styles de chiffres (test : `fontFeatureSettings` contient `tnum`).
- [x] CA2 : tailles, interlignes et graisses de la `Typography` et de `FuelTextStyles` conformes au §1.3 (test JVM sur les valeurs) ; aucun style sous 14 sp sauf `labelSmall` (12 sp, libellés d'onglet).
- [x] CA3 : `FuelDimens` et `FuelShapes` contiennent toutes les valeurs des §1.4 et §1.5 (test JVM).
- [x] CA4 : la licence de la police est livrée dans l'APK et citée dans « À propos » (test Compose sur l'écran « À propos »).
- [x] CA5 : aucune dépendance Gradle ajoutée ; poids de la police et taille de l'APK avant / après notés ici.
- [ ] CA6 : démarrage à froid sur le S25 toujours ≤ 2 s (ENF-9), mesure notée ici.
- [x] CA7 : la suite de tests complète passe. Si des tests de mise en page échouent parce que les textes sont plus grands (passage à la ligne, débordement), on corrige l'écran, pas le seuil du test.
- [x] CA8 : rendu de la police par Robolectric vérifié (graisse et arrondi visibles sur une capture). S'il est faux, le noter ici : les captures des tickets suivants se feront alors sur émulateur ou sur le S25.

## Tests existants impactés
Possibles échecs de tests de mise en page ou de non-troncature (`FeedbackLabelsWrapQaTest`, `ScheduleTimelineLayoutQaTest`, tests des boutons de carte de l'accueil…) si les nouvelles tailles débordent : à corriger dans l'écran (R5).

## Captures et validation du porteur
- Captures avant / après, clair et sombre, à 100 % et à 200 % : accueil, résultat, séance en cours, réglages → `docs/captures/057-*.png`.
- Installation sur le S25 : rendu de l'arrondi, lisibilité des chiffres, à 100 % et avec la police du téléphone agrandie ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 01/12/2026)

### Police
- **Source** : dépôt officiel Google Fonts, `https://github.com/google/fonts/tree/main/ofl/googlesansflex`, fichiers pris au commit `fa826bb2a3e26df8c1bee99351fc0d039aeed7d2` (dernier commit du dossier, 14/11/2026) :
  - `GoogleSansFlex[ROND,opsz,slnt,wdth,wght].ttf` → `app/src/main/res/font/google_sans_flex.ttf`, **non modifié** (seul le nom change, exigé par Android) : **3 910 784 octets (3 819 Ko)**, empreinte git `1d8d8ae5…`, identique à celle donnée par l'API GitHub ;
  - `OFL.txt` → `app/src/main/res/raw/ofl_google_sans_flex.txt` (4 488 octets ; fins de ligne passées en LF, règle `.gitattributes` du dépôt, texte inchangé).
- **Licence vérifiée** dans `OFL.txt` (« SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007 », Copyright 2015 The Google Sans Flex Authors) et dans le fichier lui-même (table `name`, entrée 13 : « licensed under the SIL Open Font License, Version 1.1 »). `METADATA.pb` : `license: "OFL"`.
- **Version du fichier** : « Version 5.000;[cedf1e9] » (table `name`), source amont `googlefonts/googlesans-flex` v5.000.
- **Axes lus dans la table `fvar`** : `wght` 1 à 1000 (défaut 400), **`ROND` 0 à 100** (défaut 0), `opsz` 1 à 144 (défaut 18), `wdth` 25 à 151, `slnt` −10 à 0. Seuls `wght` et `ROND` sont réglés ; `opsz` reste à sa valeur par défaut (18).
- **APK debug** : 46 922 470 → 49 721 192 octets (**+2,67 Mo** ; police compressée à 1 809 451 octets dans l'APK). Aucune dépendance Gradle ajoutée (CA5).
- **Rendu Robolectric (CA8) : correct.** `FontRenderingTest` compare les pixels (police système / Google Sans Flex 400 / 800 / 800 arrondie) et la planche `docs/captures/057-robolectric-police.png` montre la police, la graisse et l'arrondi. Les captures des tickets suivants peuvent donc rester sous Robolectric (graphisme natif).
- `FontVariation.Setting("ROND", …)` est marquée expérimentale par Compose (`@OptIn(ExperimentalTextApi::class)`, limité à la fonction qui crée les polices).

### Code
- `ui/theme/Type.kt` : `TextFontFamily` (`ROND` 0, graisses 400 à 800) et `RoundedFontFamily` (`ROND` 100, 600 à 800), une `Font(…, variationSettings)` par graisse ; `FuelTypography` (§1.3 ; `displayLarge/Medium` = `displaySmall`, `headlineLarge/Medium` = `headlineSmall`, `labelMedium` = `labelLarge`) ; `FuelTextStyles` (8 styles de chiffres, `tnum`) ; `LocalFuelTextStyles` ; objet `FuelTheme.textStyles`.
- `ui/theme/FuelDimens.kt` (§1.5, plus élévations et dégradé du §1.6), `ui/theme/Shapes.kt` (`FuelShapes` du §1.4 sans les formes de nutriment, `FuelMaterialShapes` : 8 / 10 / 16 / 24 / 36 dp), `ui/theme/FuelMotion.kt` (150 / 200 / 300 ms, `duration(base, animatorScale)` : 0 ms si « Supprimer les animations »). Fichiers nommés `FuelDimens.kt` et `FuelMotion.kt` au lieu de `Dimens.kt` et `Motion.kt` : règle ktlint `filename` (une seule déclaration par fichier).
- `ui/theme/Theme.kt` : seul le composable `FuelTheme` change (3 lignes : `typography`, `shapes`, `LocalFuelTextStyles`). Couleurs non touchées (ticket 056).
- `feature/settings/Attributions.kt` : licence `OFL_1_1`, `FONT_NAME`, `FONT_LICENSE`, `FONT_URL`. `AboutScreen.kt` : section « Police » (« Google Sans Flex — SIL Open Font License 1.1 », phrase, liens « Ouvrir Google Sans Flex » et « Lire la licence SIL OFL 1.1 », texte complet de la licence lu dans `res/raw`). Textes dans `res/values/strings_about_font.xml`, au tutoiement.

### Tests
- `ThemeJTokensTest` (JVM) : tailles, interlignes, graisses et familles de la `Typography` et de `FuelTextStyles` ; `tnum` sur les chiffres et pas sur le texte ; rien sous 14 sp sauf `labelSmall` (12) ; `ROND` 0 / 100 et `wght` de chaque police ; chaque graisse utilisée a son entrée ; `FuelDimens`, `FuelShapes`, `FuelMaterialShapes`, `FuelMotion` (CA1 à CA3).
- `FontRenderingTest` (Robolectric natif, CA8) ; `AboutFontTest` (licence présente dans l'APK, section « Police » et liens ≥ 48 dp, CA4) ; `ThemeJCaptureTest` (captures, ignoré sans `FUEL_CAPTURES_DIR`).
- Suite complète : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` vert ; 1 079 tests `:app`, 0 échec. Aucun test de mise en page en échec (`FeedbackLabelsWrapQaTest`, `PlannedStepButtonsWrapQaTest`, `ScheduleTimelineLayoutQaTest`, `CardButtonLayoutTest`) : aucun écran à corriger (CA7). Lint : aucune nouvelle remarque.

### Captures (dossier `docs/captures/`, ignoré par git)
`057-{accueil,resultat,seance-en-cours,reglages}-{clair,sombre,clair-200}-{avant,apres}.png` (411 dp, police à 100 % et 200 %) et `057-robolectric-police.png`.
Commande : `FUEL_CAPTURES_DIR=docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "*ThemeJCaptureTest" --tests "*FontRenderingTest"`.

### Constats et hypothèses
- **Espace fine insécable** (séparateur de milliers, U+202F) : présente dans la police mais étroite (225 / 2000 em, environ moitié de Roboto) ; « 1 500 mL » se lit presque « 1500 mL » dans les badges de l'accueil. Dessin de la police, non modifié ici : à regarder par le designer (espace insécable U+00A0 ou espacement dans le composant de chiffre, ticket 058 à 060).
- Les 43 tailles en `sp` écrites en dur (chrono et compte à rebours de la séance en cours…) restent hors périmètre (ticket 061) : ces textes prennent la police du système tant qu'ils ne passent pas par les styles du thème.
- Hypothèse : espacement des lettres à 0 sp pour tous les styles (les valeurs Material 3 de 0,1 à 0,5 sp élargissent trop la police ; la spécification ne dit rien).
- Hypothèse : `Shapes` Material 3 alignées ainsi : `extraSmall` 8, `small` 10, `medium` 16, `large` 24, `extraLarge` 36 (le bouton « + » Material prend donc 24 dp au lieu de 20 tant que la barre flottante n'est pas faite).
- `opsz` laissé à 18 : aucune taille optique par style (la spécification n'en parle pas).

### À faire avant le merge
- **CA6** : démarrage à froid sur le S25 (aucun appareil branché pendant le développement) : `adb shell am start -W -n app.fuel/.MainActivity`, valeur `TotalTime` à noter ici (≤ 2 000 ms).
- Installation sur le S25 et accord du porteur (arrondi, chiffres, police agrandie).

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "*ThemeJTokensTest" --tests "*FontRenderingTest" --tests "*AboutFontTest"`.
2. Installer l'APK debug : les textes passent en Google Sans Flex, titres arrondis et graisse 800 (« Résultat », « Séances prévues », chiffres des cartes du résultat).
3. Réglages → À propos → section « Police » : mention, deux liens, texte de la licence.
4. Réglages du téléphone → taille de police au maximum : les écrans restent lisibles, sans texte tronqué.

## Revue + QA (01/12/2026)

**Verdict : favorable au merge, sous réserve du CA6 et de l'accord du porteur sur le S25** (déjà listés « À faire avant le merge »). Aucun défaut bloquant dans le code du ticket.

### Revue
- Conforme au §1.3 à §1.7 et à l'ADR 009 J2 : tableau du §1.3 relu ligne à ligne (tailles, interlignes, graisses, `ROND`), §1.4 sans les formes de nutriment, §1.5 complet (+ élévations et dégradé du §1.6), §1.7 (150 / 200 / 300 ms, échelle 0 ⇒ 0 ms). Graisses 600 (lien, unité) et 700 (onglet actif) bien déclarées dans la famille texte.
- **Police non modifiée** : empreinte git `1d8d8ae5…` et 3 910 784 octets identiques au dépôt `google/fonts` au commit `fa826bb` (vérifié par l'API GitHub). `res/raw/ofl_google_sans_flex.txt` identique à `OFL.txt` officiel (fins de ligne mises à part). `TRADEMARKS.md` du dépôt relu : citer le nom dans « À propos » est permis (aucune affiliation suggérée) ; pas de nom de police réservé dans l'OFL.
- **API expérimentale** : `@OptIn(ExperimentalTextApi::class)` limité à `FuelFonts.font`, seul appel à `FontVariation.Setting("ROND", …)`. Correct.
- **Noms `FuelDimens.kt` / `FuelMotion.kt`** : accepté (règle ktlint `filename`) ; les objets gardent les noms de l'ADR.
- **Espacement des lettres 0 sp** : accepté comme hypothèse ; à confirmer par le designer sur les captures du S25.
- **`Shapes` M3 alignées 8/10/16/24/36** : accepté. Remarque pour le kit : les champs de saisie Material prennent `extraSmall` (8 dp) alors que le §1.4 dit 16 dp (`radiusBadge`) ; à régler dans le composant de champ (058 à 060), pas en déplaçant `extraSmall` (menus, info-bulles).
- **Espace fine U+202F** : pas à corriger au 057 (fichier de police intouchable, caractère venu du format de la langue). À traiter au composant de chiffre du kit, décision du designer : **BUG-101** (mineure).
- **Poids de l'APK +2,67 Mo** (police compressée à 1,8 Mo) : acceptable pour une appli hors ligne. Piste plus tard : réduire le fichier (Latin seul, axes `opsz`, `wdth`, `slnt` figés) diviserait sa taille, mais c'est une version modifiée au sens de l'OFL et des marques Google : décision à part, pas au 057.
- Remarque sans suite : `FuelTextStyles()` est recréé à chaque recomposition de `FuelTheme`, mais l'égalité de la `data class` évite toute invalidation.

### QA
- CA1, CA2, CA3 : OK (`ThemeJTokensTest`, relecture des tableaux).
- CA4 : OK (`AboutFontTest` ; licence comparée à la source).
- CA5 : OK (aucun fichier Gradle touché ; APK debug après : 48 769 979 octets mesurés ici, contre 49 721 192 notés par le développeur ; écart lié à l'état du build, la police compressée pèse 1,8 Mo dans l'APK).
- **CA6 : à faire sur appareil** (S25, démarrage à froid).
- CA7 : OK, suite complète verte (voir `docs/tests.md` §49). Nouveau test `ThemeJTextOverflowQaTest` : à 200 % en 360 dp, aucun texte tronqué, débordant ou coupé au milieu d'un mot sur l'accueil, le résultat (16 h, 42 °C), les réglages et « À propos ». La séance en cours a des mots coupés (« Glucides », « Pause », « Terminer ») : **BUG-100**, **préexistant** (même constat avec la typographie d'avant 057), test ignoré jusqu'au 067.
- CA8 : OK, planche regardée : police, graisse 800 et arrondi visibles sous Robolectric.

### Bugs
- BUG-100 (moyenne, préexistant, au 067) — séance en cours à 200 % : mots coupés.
- BUG-101 (mineure, designer, au kit 058 à 060) — espace fine des milliers peu visible.

## Mesure sur le S25 (CA6, chef de projet, 01/12/2026)
Après fusion de 056 et 057, `scripts/cold-start.sh 10` sur le S25 (téléphone déverrouillé) : min 386 ms, médiane 390 ms, max 450 ms. Exigence ENF-9 (≤ 2 000 ms) tenue ; aucun effet mesurable de la police embarquée (0,39 à 0,45 s avant).

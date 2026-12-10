# BUG-182 — Espace sécable entre un nombre et son unité dans 77 textes : « 50 » en fin de ligne, « % d'humidité » à la suivante

- **Statut** : terminé (04/12/2026, fusionné dans develop par la PR #133, essais du porteur sur le S25 conformes) — statut précédent : revue + QA favorables (03/12/2026)
- **Gravité** : mineure (lisibilité, surtout à 200 % ; aucune valeur fausse)
- **Lié à** : BUG-101 (règle 4 du designer : « entre le nombre et son unité : U+00A0, inchangé »), `docs/design/024-j-specs.md` §1.3, BUG-181

## Étapes
1. Police du téléphone à 200 %, écran de 360 dp.
2. Calculer une sortie vélo de 4 h sans météo (20 °C, 50 % par défaut).
3. Regarder le conseil « À savoir » sous le totem du résultat.

## Attendu
Le nombre et son unité ne sont jamais séparés en fin de ligne (« 50 % » ensemble), comme le dit le §1.3.

## Obtenu
« Calculé pour 20 °C, 50 » puis « % d'humidité, » à la ligne suivante (capture QA `BUG-101-qa-resultat-200-*.png`, aussi chez le développeur). Le texte vient d'une ressource où l'espace entre `%2$s` et `%%` est une espace normale (sécable).

## Étendue
Recherche dans `app/src/main/res/values/*.xml` : **77 chaînes** où un paramètre est suivi d'une espace normale puis d'une unité (`g`, `mL`, `mg`, `°C`, `%%`, `W`, `kcal`, `kJ`, `km`, `m`, `L`), par exemple :
- `strings_engine.xml` : toutes les unités des étapes du calcul (`engine_unit_*` : « %1$s mg/h », « %1$s °C », « %1$s %% »…), avertissements et hypothèses ;
- `strings_result_j.xml` / `strings_home_intervals.xml` : `result_weather_unknown`, `result_weather_forecast`, le conseil du résultat ;
- `strings_fueling.xml` : jauges (« %1$s g sur %2$s g »), cibles, propositions ;
- `strings_products.xml` : résumé d'un produit (« %1$s mL », « %1$s mg de sodium »), aperçu par contenant ;
- `strings_reminders.xml` : notifications (« %1$s g glucides ») ; `strings_history.xml`, `strings_method.xml`, `strings_session.xml`.
Commande : `grep -nE '%[0-9]\$[sd] (g|mL|mg|°C|%%|W|kcal|kJ|km|m|L)([^a-zA-Z]|$)' app/src/main/res/values/*.xml`.
Les textes du kit J (`strings_result_j.xml` `nutrient_value_unit`, `strings_schedule.xml`…) utilisent déjà ` `.

## Piste
Remplacer l'espace par ` ` dans ces chaînes (mécanique, sans changer les mots), et ajouter un garde-fou JVM (aucune ressource « paramètre + espace normale + unité »). Les tests qui reconstruisent ces textes à la main avec une espace normale seront à adapter. Changement transversal sur de nombreux écrans : à valider avant (pas fait en QA de BUG-101).

## Décision du porteur (03/12/2026)
Sur proposition du chef de projet, conforme à la règle 4 du designer (BUG-101) et à `docs/design/024-j-specs.md` §1.3 : entre un nombre (paramètre `%n$s` / `%n$d` ou nombre écrit) et son unité, l'espace devient U+00A0 (insécable), dans **toutes** les ressources `app/src/main/res/values*/`.

## Réalisation (développeur, 03/12/2026)

### Ce qui a été fait
- **Ressources** : remplacement mécanique de l'espace normale par U+00A0 (caractère littéral, comme la majorité des textes existants) entre un nombre et son unité, sans changer un mot. **168 espaces dans 115 chaînes**, 11 fichiers de `res/values/` (`values-night` n'a pas de chaîne). Unités : g, mL, mg, °C, %% (et % dans les textes non formatés), W, kcal, kJ, kg, km, m, L, h, min, s, g/h, mL/h, mg/h, mg/L, g/L ; nombre = `%n$s`, `%n$d`, `%s`, `%d` ou chiffre écrit ; l'unité ne doit pas être suivie d'une lettre (« m » de « même », « s » de « séances », « min » de « minutes » ne sont pas touchés). Les 77 chaînes à paramètre de l'étendue sont toutes couvertes ; les autres sont des nombres écrits (« ± 10 % », « 1 min », « 0 à 500 g », « 4 kcal », « 120 g/h »…) et `kg` (3 chaînes, absente de la liste de départ).
- Vérifié : en remettant toutes les U+00A0 en espaces, chaque fichier modifié est identique à l'original. Commentaires XML non touchés (non affichés).
- **Durées** : `duration_h_min` devient « %1$s h %2$s » avec U+00A0 entre le nombre et « h » seulement ; l'espace entre « h » et les minutes reste normale (ce n'est pas nombre + unité). Les écrans qui remplaçaient déjà toutes les espaces de la durée par U+00A0 (accueil, historique, programme) sont inchangés.
- **Garde-fou JVM** `app/src/test/kotlin/app/fuel/NumberUnitSpaceGuardTest.kt` : aucune ressource `res/values*` (hors commentaires) ne contient « paramètre ou chiffre + espace normale + unité » ; un second test vérifie que le motif reconnaît les cas visés et ignore les mots (« %1$s mon plan », « 18 ans », « %1$d séances »). **Échouait avant le remplacement** (vérifié), passe après.
- **Code Kotlin de `app/`** : relevé fait, **aucun texte à corriger**. Les nombres + unités affichés passent tous par des ressources ou utilisent déjà U+00A0 (`IntervalsStepFormat` : h, min, s, km, m, W ; unités du kit via `nutrient_value_unit`). `engine/` non touché.

### Tests modifiés (attendu reconstruit avec U+00A0, aucun retiré)
`FuelingJScreenTest` (2), `FuelingScreenTest` (1), `FuelingViewModelTest` (5), `HomeUpcomingScreenTest` (durée « 2 h 30 » ; le motif négatif `\d\s*(g|mL|mg)` accepte aussi U+00A0, sinon il ne voyait plus rien puisque `\s` ne reconnaît pas U+00A0 en Java), `LiveSessionScreenTest` (1), `EngineStringsTest` (15), `IntervalsPickTest` (1), `ThousandsSeparatorQaTest` Q91-06 (2), `AboutMethodScreensTest` (17), `MethodAboutQaTest` (exceptions de la liste « nombre en dur » + 1 attendu), `LiveSessionControllerQaTest` (2 ; toujours ≤ 40 caractères).

### Captures (Robolectric, 360 dp, police 200 %, sortie vélo 4 h, 20 °C, 50 %)
`docs/captures/BUG-182-{avant,apres}-resultat-{100,200}-{clair,sombre}.png` (dossier non versionné), produites par `ThousandsSeparatorCaptureTest.result` puis renommées. Avant : « Calculé pour 20 °C, 50 » / « % d'humidité, ». Après : « Calculé pour 20 °C, » / « 50 % d'humidité, ».

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "app.fuel.NumberUnitSpaceGuardTest"`.
2. Captures : `FUEL_CAPTURES_DIR=<dossier> FUEL_CAPTURES_PREFIX=apres ./gradlew :app:testDebugUnitTest --tests "*ThousandsSeparatorCaptureTest.result"`.
3. Sur S25, police 200 % : résultat d'une sortie vélo de 4 h sans météo, conseil « À savoir » : « 50 % » jamais coupé.

### Hypothèses
- Les nombres écrits en dur (aides, erreurs, sources) suivent la même règle que les paramètres : c'est un nombre et son unité.
- « kg » ajouté aux unités (poids du profil) ; « ans » (« 18 ans ») n'est pas une unité de mesure : laissé.
- Unité passée en paramètre (« %1$s %2$s ») : non détectable par le garde-fou ; les deux cas existants (`history_j_estimated`, `history_j_gauge_description`) ont déjà U+00A0.

### Points à trancher
- L'heure lue par le lecteur d'écran sur les vignettes Intervals.icu (`UpcomingTiles.SPOKEN_TIME`, « 9 h 30 ») garde une espace normale : c'est une heure, uniquement dans une description (non affichée) ; laissée.
- Espace entre « h » et les minutes d'une durée (« 1 h | 25 ») : hors règle 4, laissée sécable dans `duration_h_min` (les écrans du kit la rendent déjà insécable).

### Build (03/12/2026)
`spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : **vert**. App 2 095 tests (0 échec, 153 ignorés : captures), data 174, engine 478, network 109.

## Revue + QA (03/12/2026)

Tête relue : `8b00b33` (diff `3a3ae15...HEAD`). Détail : `docs/tests.md` §97.

**Verdict : favorable à la fusion** (avec les ajouts de QA ci-dessous). Aucun bug ouvert.

- **Aucun mot changé** : U+00A0 remises en espaces, les 11 fichiers de ressources sont identiques à l'original ; les 168 caractères changés sont tous une espace devenue U+00A0, chacune entre un nombre (paramètre ou chiffre) et une unité (relevé des contextes). Aucune autre espace touchée.
- **Étendue** : plus aucun « nombre + espace normale + unité » hors commentaires XML. `values-night` sans chaîne.
- **Garde-fou** : détecte les cas visés (paramètres `%n$s` / `%d` / `%s`, chiffres, unités composées, ponctuation après l'unité) sans faux positif (« séances », « mon », « ans », « heures », « %1$s %2$s »). Limite acceptée : unité passée en paramètre.
- **Décision du chef de projet appliquée en QA** : `duration_h_min` « %1$s h %2$s » avec U+00A0 **des deux côtés** de « h » ; garde-fou étendu (durée « h + espace normale + minutes », exemples positifs et négatifs) ; attendus adaptés dans `EngineStringsTest`, `IntervalsPickTest`, `AboutMethodScreensTest` (3), `HomeUpcomingScreenTest`. Les écrans qui forçaient déjà U+00A0 dans la durée sont inchangés. `UpcomingTiles.SPOKEN_TIME` laissé (lu seulement).
- **Tests muets** : relevé de toutes les recherches à `\s` / espace normale et des recherches négatives avec « nombre + unité ». Seul autre cas : `LiveSessionNotPlannedTest` cherchait « Glucides, 0 / 0 g » avec une espace normale alors que `live_value_g` a U+00A0 avant « g » depuis le 080 : il ne pouvait pas échouer (antérieur à BUG-182). Reconstruit depuis la ressource en QA. Les « 0 h 00 » négatifs visent `SPOKEN_TIME`, inchangé : valables.
- **Code** : les découpages sur l'espace (`ActionPair.words`, `FeedbackScales`, `HomeHeadline`) ne sont pas gênés (au pire plus stricts).
- **Tests modifiés par le développeur** : attendus reconstruits, aucune assertion retirée ni affaiblie.
- **200 % sur 360 dp** : résultat (captures du développeur), ravito (10 états), programme, séance en cours (5 états) : aucun texte rogné ni coupé dans un mot.
- **Build** (`spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug --rerun-tasks`) : **vert**. `:app` 2 096 tests (153 ignorés : captures), `:data` 174, `:engine` 478, `:network` 109, 0 échec.

À vérifier sur le téléphone (S25, police 200 %) : conseil « À savoir » du résultat (« 50 % » jamais coupé), durées « 1 h 25 » d'un seul tenant (résultat, séance en cours, ravito), notification de rappel.

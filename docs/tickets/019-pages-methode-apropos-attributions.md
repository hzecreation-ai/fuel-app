# Ticket 019 — « Comment c'est calculé », À propos et attributions

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — développé le 01/12/2026 (branche `feature/019-pages-methode-apropos`)
- **Taille** : S
- **Dépendances** : 004, 005, 011
- **Réf.** : ENF-12, R7

## User stories couvertes
INF-2, INF-1 CA2.

## Critères d'acceptation
- [x] INF-2 CA1 : page décrivant en texte original chaque méthode (vélo, course/trail, eau/sodium, échéancier) avec sources citées et version du moteur.
- [x] À propos : avertissement santé, version, licences open source, attributions (Open-Meteo CC BY 4.0, Intervals.icu).
- [x] Revue d'originalité (aucun texte, nom ni design de Bike Fuel) — côté développeur ; à confirmer par la revue.
- [x] Demande en attente : mention de licence des Material Icons (Apache 2.0) dans les attributions.


## Note du ticket 011 (25/11/2026, revue R11)
- Dans « À propos / attributions », citer les données météo : « Données météo : Open-Meteo.com », sous licence **CC BY 4.0**, avec les liens https://open-meteo.com/ et https://creativecommons.org/licenses/by/4.0/. L'écran Nouvelle séance n'affiche que l'attribution courte (texte + lien), sans nommer la licence.

## Réalisation (développeur, 01/12/2026)

### Ce qui a été fait
- **Réglages** : nouvelle entrée « Comment c'est calculé » (« Méthodes, sources et version du moteur de calcul »), placée avant « À propos » ; le résumé d'« À propos » devient « Version, avertissement santé, attributions et licences ». Route `settings/method` (sous-écran de l'onglet Réglages).
- **Page « Comment c'est calculé »** (`MethodScreen.kt`, textes dans `strings_method.xml`, tutoyés) : introduction (estimations calculées hors ligne, version du moteur), puis une section par méthode :
  - vélo avec capteur : NP, IF, travail prévu Intervals.icu, 1 kJ ≈ 1 kcal, part glucidique selon l'IF, part à remplacer selon la durée, plafond 120 g/h, et un **exemple calculé par le moteur** (FTP 210 W, 1 h 25 à IF 0,7) ;
  - course, trail, vélo sans capteur : tableau durée × intensité, repères (rien jusqu'à 30 min, 2 h tempo, 4 h course), plafond 90 g/h, kilomètre-effort en trail ;
  - eau et sodium : sueur par profil, ajustements, déficit 2 %, jamais plus de 80 % de la sueur estimée (hyponatrémie), bornes 300–1 200 mL/h et 200–1 500 mg/h, météo par défaut ;
  - « Proposer un plan » : favoris seuls, pas de 250 mL, stock (050), ordre eau → glucides → sodium, fructose au-delà de 60 g/h, préférence sodium et 2 solides/h (BUG-042), essai « glucides d'abord, puis eau » (BUG-082), plafonds, jauges ± 10 % et sodium − 20 % / + 10 %, effort très court « bois selon ta soif » (BUG-082) ;
  - horaires : prises toutes les 20 min, pas de glucides dans les 10 premières ni les 15 dernières minutes, boissons en continu (10 / 15 / 20 min), « la soif reste ton guide » (028) ;
  - après l'effort : 24 à 30 g dans les 15 min ;
  - sources (13 références, reprises de `engine/SOURCES.md`) avec la mention « calibration propre à l'appli, certains seuils à faire relire par un professionnel de santé » ;
  - version du moteur et reproductibilité des séances enregistrées.
- **Aucun nombre écrit en dur dans les textes** : `MethodFacts.from(EngineParameters, ENGINE_VERSION)` lit chaque valeur dans les paramètres du moteur (et calcule l'exemple vélo avec `CyclingCarbCalculator`). Si une valeur par défaut change, la page suit.
- **À propos** (`AboutScreen.kt`, sorti de `SettingsScreens.kt`, textes dans `strings_about.xml`) : nom de l'appli (`app_name`, « Fuel », nom provisoire actuel du code), version de l'appli, **version du moteur**, avertissement santé (inchangé), puis :
  - « Données et services » : Open-Meteo.com sous licence CC BY 4.0 (liens open-meteo.com et texte de la licence) ; Intervals.icu (lien, nom et logo propriété de leur éditeur, appli ni affiliée ni approuvée) ;
  - « Pictogrammes » : Material Icons (Google), licence Apache 2.0 (lien) ; icônes produits et ressenti = dessins originaux ;
  - « Licences open source » : bibliothèques embarquées (relevé `:app:dependencies`, `releaseRuntimeClasspath`) — Android Jetpack, Kotlin/kotlinx, Ktor, OkHttp/Okio, Tink, Gson/Guava/Error Prone/JSR 305/JSpecify : Apache 2.0 ; SLF4J : MIT, avec son avis de licence reproduit tel quel (condition de la licence MIT). Liens vers les textes Apache 2.0 et MIT.
  - Liens : boutons pleine largeur ≥ 48 dp, libellés explicites ; un téléphone sans navigateur ne plante pas (`runCatching`).
- Accessibilité minimale : titres de section en `heading()`, boutons libellés ≥ 48 dp, styles Material du thème (contrastes inchangés).

### Fichiers
- Nouveaux : `app/src/main/kotlin/app/fuel/feature/settings/MethodFacts.kt`, `MethodScreen.kt`, `AboutScreen.kt`, `Attributions.kt` ; `app/src/main/res/values/strings_method.xml`, `strings_about.xml`.
- Modifiés : `feature/settings/SettingsScreens.kt` (entrée « Comment c'est calculé », `AboutScreen` déplacé), `ui/FuelApp.kt` (route `settings/method`), `res/values/strings_settings.xml` (résumé d'« À propos »).
- Tests : `app/src/test/.../feature/settings/MethodFactsTest.kt`, `AboutMethodScreensTest.kt` (nouveaux), `ui/FuelAppTest.kt` (navigation Réglages → Comment c'est calculé → retour).

### Points pour le porteur / la revue
1. **Bike Fuel non cité dans l'appli** : `docs/besoins.md` (CAL-1 CA1, CAL-3 CA1) et `engine/SOURCES.md` disent que la méthode de base et la récupération 24–30 g viennent de Bike Fuel. Pour respecter ENF-12 / R7 (aucun nom de Bike Fuel), la page cite Adam Pulford / CTS (source publiée de la méthode) et ne nomme pas Bike Fuel ; la récupération est présentée sans source dédiée (repère Kerksick 2017 dans la liste). À confirmer.
2. **Liste des licences maintenue à la main** (`Attributions.LIBRARIES`) : à tenir à jour à chaque dépendance. Pour la publication (ticket 021), un plugin générant la liste et les fichiers NOTICE (ex. « OSS Licenses » de Google) serait plus sûr : décision à prendre.
3. **Logo Intervals.icu** : la mention « nom et logo appartiennent à leur éditeur ; appli ni affiliée ni approuvée » ne remplace pas l'autorisation à vérifier avant publication (ticket 022 CA8, ticket 021).
4. **Nom de l'appli** : la page affiche `app_name` (« Fuel »), nom provisoire ; rien d'autre n'est figé.
5. Hors périmètre, relevé au passage : le résumé de l'entrée « Profil sportif » cite encore « gels maison » (retirés au ticket 029, `settings_profile_summary`). Non modifié ici.
6. La flèche retour commune (`SubScreen`) mesure 40 dp visibles ; Material 3 porte sa zone tactile à 48 dp. Non modifié (composant partagé).

### Comment tester
- `export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"` puis `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **BUILD SUCCESSFUL** (01/12/2026) — appli 990 tests (53 ignorés), moteur 386 (1 ignoré, BUG-084), 0 échec ; lint 0 erreur (5 avertissements antérieurs).
- Tests ciblés : `MethodFactsTest` (valeurs du moteur v6, exemple vélo ≈ 35 g/h et ≈ 50 g, suivi de paramètres modifiés, pourcentages, liste « 10, 15 ou 20 ») ; `AboutMethodScreensTest` (sections, valeurs dans les phrases, sources, liens ≥ 48 dp et URL ouvertes, tutoiement, aucun « Bike Fuel ») ; `FuelAppTest.settingsOpensTheMethodPageAndGoesBack`.
- Manuel (non fait, pas d'appareil) : Réglages > « Comment c'est calculé » (défilement, lisibilité à 200 % de police) ; Réglages > « À propos » : chaque bouton ouvre la bonne page dans le navigateur.

## Revue et QA (01/12/2026)

**Verdict : à corriger avant fusion** (deux défauts de texte, aucun de code). Build et tests verts.

### Commande
`./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **BUILD SUCCESSFUL** — appli 996 tests (53 ignorés, dont 6 nouveaux de QA), moteur 386 (1 ignoré, BUG-084), data 158 (1 ignoré), réseau 70 ; 0 échec ; lint 0 erreur, 5 avertissements antérieurs ; couverture moteur vérifiée.

### Critères d'acceptation
| Critère | Résultat |
|---|---|
| INF-2 CA1 : chaque méthode décrite en texte original, sources, version du moteur | **Partiel** : structure, sources et version OK ; les valeurs viennent toutes de `MethodFacts` (test anti-nombre en dur ajouté) ; vélo, course/trail, eau, horaires (028), stock (050), sodium et 2 solides/h (BUG-042), « glucides d'abord » (BUG-082) fidèles au moteur v6. **Trois phrases inexactes : BUG-085** (« eau conseillée » au lieu du « maximum conseillé » dans l'effort court et les plafonds ; plancher de sodium « 200 mg/h » pas toujours vrai). |
| À propos : avertissement santé, version, licences, attributions | **Partiel** : Open-Meteo CC BY 4.0 (liens site et licence), Intervals.icu (mention de marque, non-affiliation), version appli et moteur, avertissement santé : OK. Avis MIT de SLF4J identique au `LICENSE.txt` du jar 2.0.19 : OK. **Licences manquantes : BUG-086** (Protocol Buffers BSD 3-Clause, embarqué par DataStore et par Tink ; Public Suffix List MPL 2.0, embarquée par OkHttp). |
| Originalité (aucun texte, nom ni design de Bike Fuel) | OK : aucune occurrence de « Bike Fuel » dans `app/src/main` ; textes propres ; méthode attribuée à Pulford / CTS (point 1 de la fiche : choix à confirmer par le porteur). |
| Material Icons, licence Apache 2.0 | OK (texte + lien vers le dépôt Google). |

### Revue
- Tutoiement partout (test existant + relecture) ; aucune mention d'IA dans le code, les textes ni les commits.
- Cibles : liens `OutlinedButton` pleine largeur, `heightIn(min = 48.dp)`, vérifiés à 100 % et à 200 % de police (nouveau test). Flèche retour commune : zone tactile Material 48 dp.
- Sans navigateur : `runCatching` autour de `openUri` ; nouveau test avec un `UriHandler` qui lève `ActivityNotFoundException` sur les 6 liens : pas de plantage.
- ADR 009 (statut « proposé », règles applicables dès validation) : R1 respectée (aucune couleur ni `.sp` en dur, styles du thème). Remarques non bloquantes : `AboutHeading` / `AboutParagraph` (`AboutScreen.kt:89-104`) servent à deux écrans, candidats à `ui/components` (R2, `SectionHeader` de P3) ; `AboutScreen` lit `BuildConfig` et `ENGINE_VERSION` (`AboutScreen.kt:41,45`) et `MethodScreen` calcule ses faits par défaut (`MethodScreen.kt:25`) : écarts mineurs à R3 (calcul pur, testé).
- Nombres restant dans les phrases : échelle « de 1 à 10 », « 1 km » du km-effort, durées d'exemple (1 h, 2 h, 4 h) choisies par la page — acceptables. Dans les sources, « jusqu'à 120 g/h » et « 4 kcal » décrivent les publications citées.
- « un quart environ » (`strings_method.xml:18`) se déduit de 1 kJ ≈ 1 kcal : à relire si `kcalPerMechanicalKj` change.
- Hors périmètre, relevé : `method_hydration` (`strings_session.xml:95`, ancien texte de la séance) cite encore des nombres en dur et dit « ne dépasse jamais la perte de sueur estimée » (le moteur dit 80 %).

### Tests ajoutés
`app/src/test/kotlin/app/fuel/feature/settings/MethodAboutQaTest.kt` (6 tests) : sans navigateur, police 200 % (À propos et Méthode), aucun nombre en dur hors des paramètres, deux tests moteur qui fixent le comportement contredit par la page (BUG-085).

### Non vérifié
- Aucun essai sur téléphone (ouverture réelle des liens dans le navigateur, défilement à 200 % sur le S25).
- Licences des bibliothèques embarquées par repaquetage autres que Tink (vérification faite sur Tink et OkHttp seulement).

## Recette PO (01/12/2026)

**Verdict : favorable, sous réserve de 3 corrections de texte** (reprises dans les corrections après revue). Bike Fuel n'est pas cité, ce qui respecte la règle du projet.

1. `method_perceived_examples` : « Repères : jusqu'à %1$s min d'effort, aucun glucide n'est demandé ; 2 h en tempo donnent %2$s g/h ; 4 h au niveau course, %3$s g/h. Le plafond est de %4$s g/h. » (l'eau reste conseillée sous 30 min).
2. `method_hydration_water` : « L'eau conseillée vise à limiter la perte de poids à %1$s %% sur la séance, sans jamais dépasser %2$s %% de la sueur estimée : boire plus que ce que tu perds en sueur peut provoquer une hyponatrémie (sodium du sang trop bas), un trouble grave. Elle reste entre %3$s et %4$s mL/h, et la limite liée à ta sueur passe avant ce minimum. »
3. `method_recovery_text` : « Prends %1$s à %2$s g de glucides dans les %3$s minutes qui suivent : c'est une première collation, un repère choisi par l'appli, et ton repas suivant complète la récupération. Si tu refais une séance dans les heures qui suivent, il t'en faudra nettement plus. » Dernier item de `method_sources` : « Kerksick et al. (ISSN), J Int Soc Sports Nutr, 2017 : moment des prises, concentration des boissons, recharge en glucides après l'effort. »

**Décision du porteur (01/12/2026)** : le repère de récupération (24–30 g dans les 15 min) est gardé, présenté comme un choix de l'appli. Une relecture de la page par un professionnel de santé reste à faire avant publication (Q12/R5).

## Corrections après revue, QA et recette (développeur, 01/12/2026)
- **Recette PO** : textes appliqués tels quels — `method_perceived_examples` (« aucun glucide n'est demandé »), `method_hydration_water` (hyponatrémie expliquée : « sodium du sang trop bas »), `method_recovery_text` (« un repère choisi par l'appli », « il t'en faudra nettement plus » si une séance suit) et dernier item de `method_sources` (Kerksick 2017 : « recharge en glucides après l'effort »). Repère de récupération gardé (décision du porteur).
- **BUG-085 corrigé** : « maximum d'eau conseillé » dans `method_proposal_short` et `method_proposal_caps` ; exception du plancher de sodium dans `method_hydration_sodium`. Valeurs toujours lues dans `MethodFacts`.
- **BUG-086 corrigé** : Protocol Buffers (BSD 3-Clause, avis reproduit), Public Suffix List (MPL 2.0, lien vers la forme source), kotlinx-io, atomicfu et JetBrains annotations (Apache 2.0) ajoutés à « À propos ». Génération automatique : ticket 021.
- **ADR 009, R2** : `AboutHeading` / `AboutParagraph` déplacés dans `ui/components/SectionHeader.kt` sous les noms `SectionHeader` et `BodyParagraph` (même rendu).
- Tests : listes de liens portées à 9 (`AboutMethodScreensTest`, `MethodAboutQaTest`) ; deux tests ajoutés dans `MethodAboutQaTest` (BUG-085 et BUG-086 corrigés) ; tests moteur de la QA inchangés.
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **BUILD SUCCESSFUL** — appli 998 tests (53 ignorés), moteur 386 (1 ignoré, BUG-084), 0 échec ; lint 0 erreur (5 avertissements antérieurs).

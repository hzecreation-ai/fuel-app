# Ticket 001 — Squelette d'appli qui compile + CI

- **Statut** : terminé (25/11/2026) — réserve : premier run CI au premier push (accord du porteur)
- **Taille** : M
- **Dépendances** : aucune (architecture validée)
- **Réf.** : ADR 001, architecture §3, §4, §12 ; ENF-1, ENF-6

## Objectif
Poser un projet Android vide mais complet, qui compile, se teste et passe la CI, avec la structure de modules cible.

## User stories couvertes
Aucune directement (socle technique) ; prépare ENF-1 et ENF-6.

## Périmètre
- Projet Gradle Kotlin DSL + `gradle/libs.versions.toml` (dernières versions stables ; les noter dans ce ticket).
- Modules `:engine` (Kotlin/JVM), `:data`, `:network`, `:app` avec les règles de dépendance de l'architecture §4.
- `:app` : une Activity Compose, thème Material 3 clair/sombre, Navigation Compose avec les 4 onglets vides (Accueil, Historique, Produits, Réglages), `AppContainer` (DI manuelle) vide, `strings.xml` en français (aucun texte en dur).
- `minSdk 28` ; `targetSdk`/`compileSdk` = niveau exigé par Google Play à date (vérifier et citer la source).
- Package provisoire `app.fuel` (à remplacer quand le nom sera choisi — D4).
- Spotless + ktlint, Android Lint, un test JUnit 5 factice dans `:engine`, un test Compose factice.
- `.github/workflows/ci.yml` : `spotlessCheck lint test assembleDebug` sur push/PR, cache Gradle, artefact APK debug.
- `.gitignore` (dont `local.properties`, `*.jks`, `*.keystore`), README court de build.

## Critères d'acceptation
- [x] `./gradlew build` réussit en local et en CI sur un dépôt propre. (local : oui ; CI : workflow écrit, non exécuté — pas de push)
- [~] L'APK debug s'installe et s'ouvre sur un émulateur API 28 et sur la dernière API ; les 4 onglets sont navigables ; le mode sombre du système est suivi. (vérifié sur émulateur API 36 ; **API 28 non testé** : aucune image système 28 installée)
- [x] `:engine` n'a aucune dépendance Android (module Kotlin/JVM).
- [x] Aucun secret dans le dépôt.

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait
- Projet Gradle Kotlin DSL, wrapper Gradle 9.9.2 (somme SHA-256 de la distribution vérifiée et inscrite dans `gradle-wrapper.properties`), catalogue `gradle/libs.versions.toml`.
- Modules : `:engine` (plugin `org.jetbrains.kotlin.jvm`, aucune dépendance Android), `:data` (Android library → `:engine`), `:network` (Android library → `:data`, `:engine`), `:app` (→ les trois). Ktor, Room, DataStore ne sont **pas** encore ajoutés (tickets 008, 011, 018).
- `:app` : `FuelApplication` + `AppContainer` vide (DI manuelle), `MainActivity` Compose edge-to-edge, `FuelTheme` Material 3 clair/sombre (suit le système, pas de couleurs dynamiques), Navigation Compose avec barre du bas à 4 onglets (Accueil, Historique, Produits, Réglages) et écrans vides ; tous les textes dans `res/values/strings.xml` (français) ; icônes d'onglet et icône d'appli provisoire en vectoriel (pas de dépendance `material-icons`).
- Qualité : Spotless + ktlint 1.8.0 (style `android_studio`, `.editorconfig`), Android Lint (par défaut, `abortOnError`).
- Tests : `:engine` → `EngineInfoTest` (JUnit 5 / Jupiter 6) ; `:app` → `FuelAppTest` (Compose UI test sur JVM via Robolectric, JUnit 4, parcourt les onglets) ; `:app` androidTest → `MainActivitySmokeTest` (instrumenté).
- CI `.github/workflows/ci.yml` : push + PR, JDK 21 Temurin, `gradle/actions/setup-gradle` (cache + validation du wrapper), `spotlessCheck lint test assembleDebug`, artefact APK debug + rapports.
- `.gitignore` (build/, .gradle/, .kotlin/, local.properties, *.jks, *.keystore, .idea/ sauf codeStyles/runConfigurations…), `.gitattributes` (fins de ligne LF, sauf .bat), `README.md` de build. `local.properties` créé localement (non versionné).

### Versions retenues
| Élément | Version | Remarque |
|---|---|---|
| Gradle | 9.9.2 | dernière stable (services.gradle.org) |
| AGP | 9.5.2 | Kotlin intégré à AGP 9 : pas de plugin `kotlin-android` dans `:app`/`:data`/`:network` |
| Kotlin (+ plugin Compose) | 2.4.21 | |
| JDK de build / bytecode | JDK 17+ (JBR 21 en local, Temurin 21 en CI) / cible JVM 17 | |
| compileSdk / targetSdk / minSdk | 36 / 36 / 28 | |
| Compose BOM | 2026.06.01 (UI 1.11.4, Material 3 1.4.0) | voir écarts |
| core-ktx / activity-compose / lifecycle / navigation-compose | 1.18.0 / 1.13.0 / 2.10.0 / 2.9.8 | voir écarts |
| Spotless / ktlint | 8.12.0 / 1.8.0 | |
| JUnit Jupiter (BOM) / JUnit 4 / Robolectric | 6.1.3 / 4.13.2 / 4.18.1 | |

**targetSdk 36** — source : https://developer.android.com/google/play/requirements/target-sdk (lu le 25/11/2026) : « Starting August 31 2026: New apps and app updates must target Android 16 (API level 36) or higher ».

### Écarts / points d'attention
- **Versions AndroidX non « dernières »** : les toutes dernières (core 1.19, lifecycle 2.11, navigation 2.10, Compose BOM ≥ 2026.08 / Material 3 1.5) exigent `compileSdk 37` (vérifié dans les métadonnées AAR, `minCompileSdk=37`). La plateforme 37 n'est pas installée et le ticket fixe compileSdk = niveau Play (36) : on a pris les dernières versions compatibles 36. Monter plus tard = passer `compileSdk` à 37 (sans changer `targetSdk`) puis les versions.
- **Lint** : 3 avertissements non bloquants attendus — `GradleDependency` (versions plus récentes existent, cf. ci-dessus) et `OldTargetApi` (API 37 existe ; 36 = exigence Play).
- **Test Compose sur JVM** : Robolectric impose JUnit 4 dans `:app` (JUnit 5 reste la règle pour `:engine`). API de test `v2` (`androidx.compose.ui.test.junit4.v2`).
- **Émulateur API 28 non testé** (pas d'image système 28 sur la machine) ; testé sur l'AVD `Medium_Phone_API_36.1` : installation, démarrage à froid, onglets (test instrumenté), mode sombre (capture).
- **CI non exécutée** (pas de push). Le bit exécutable de `gradlew` peut manquer (dépôt créé sous Windows) : la CI fait `chmod +x gradlew` ; on peut aussi faire `git update-index --chmod=+x gradlew` au premier commit.
- `org.gradle.configuration-cache=true` dans `gradle.properties` : les plugins/tâches ajoutés ensuite doivent y être compatibles.

### Comment tester
```sh
# Windows / Git Bash, avec le JDK d'Android Studio
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew build                                   # BUILD SUCCESSFUL
./gradlew spotlessCheck lint test assembleDebug   # commande de la CI
./gradlew installDebug                            # émulateur démarré → l'appli « Fuel » s'ouvre sur Accueil
./gradlew :app:connectedDebugAndroidTest          # test instrumenté (1 test)
```
Vérifier à la main : les 4 onglets se sélectionnent ; basculer le mode sombre du système (`adb shell cmd uimode night yes`) → l'appli passe en sombre.

## Revue (relecteur, 25/11/2026)

Verdict : **prêt, aucun bloquant**. Ticket maintenu « en revue » tant que les points ci-dessous ne sont pas levés.

Corrigés par le chef de projet (25/11/2026) :
- [x] `.gitignore` : ajout `.env.*`, `secrets.properties`, `*service-account*.json`.
- [x] CI : `push` limité à `main` ; `build-tools` retiré de l'étape sdkmanager (AGP installe la version attendue).
- [x] `gradle.properties` : suppression de `kotlin.code.style=official` (alignement sur `.editorconfig` / ktlint android_studio).

À faire après les tickets 002 et 003 (fichiers en cours de modification par eux) :
- [x] **Important** — `AndroidManifest.xml` : `allowBackup="true"` sans règles. **Fait au ticket 002** : `data_extraction_rules.xml` + `backup_rules.xml` référencés ; exclusions du PoC des rappels ; emplacements réservés en commentaire pour le coffre et le keyset Tink (à activer au ticket 018). Ajouter `res/xml/data_extraction_rules.xml` (API 31+) et `res/xml/backup_rules.xml` (API 28–30), excluant le DataStore du coffre et les SharedPreferences du keyset Tink (cf. ADR 002). Sinon : critère d'acceptation explicite du ticket 018.
- [x] (fait au ticket 003 : `-Xjdk-release=17` + `options.release = 17`) `engine/build.gradle.kts` : `kotlin { jvmToolchain(17) }` ou `-Xjdk-release=17` pour interdire les API JDK > 17.
- [x] Tests `FuelAppTest` / `MainActivitySmokeTest` : libellés lus depuis `R.string` ; `@Config(sdk = [36])` (supporté par Robolectric 4.18.1). **Fait au ticket 002** (`MainActivitySmokeTest` à relancer sur émulateur).

À vérifier par la qa :
- [ ] Émulateur API 28 : installer `system-images;android-28;google_apis;x86_64`, puis `installDebug` + `connectedDebugAndroidTest`.
- [ ] Premier run CI vert (au premier push, avec l'accord du porteur) ; confirmer les versions des actions GitHub.

## QA (qa, 25/11/2026)

Environnement : Windows 11, JBR 21 d'Android Studio, Gradle 9.9.2 ; émulateurs seulement (`ANDROID_SERIAL=emulator-5554`), aucun appareil physique utilisé.

### Commandes et résultats réels
| Commande | Résultat |
|---|---|
| `./gradlew spotlessCheck` | **ÉCHEC** — violations de format uniquement dans `data/` (`ProfilePreferences.kt`, `PlanTemplateRepository.kt`, `SessionRepository.kt`) : travail **en cours** du ticket 008, non imputable à 001/002. `:app`, `:engine` (Kotlin) et scripts Gradle : conformes. À revérifier à la livraison du 008 (sinon la CI sera rouge). |
| `./gradlew :app:lintDebug` | OK — 0 erreur, 3 avertissements connus (`GradleDependency`, `OldTargetApi`, `PluralsCandidate`) |
| `./gradlew :app:testDebugUnitTest` | OK — 29/29 (`ReminderControllerTest` 14, `ReminderLogCsvTest` 6, `ReminderPlanTest` 8, `FuelAppTest` 1) |
| `./gradlew :app:assembleDebug` | OK |
| `:app:connectedDebugAndroidTest` sur `Medium_Phone_API_36.1` (Android 16) | OK — `MainActivitySmokeTest` 1/1 |
| Image `system-images;android-28;google_apis;x86_64` (sdkmanager) + AVD `QA_API_28` (profil pixel_6) | installée en ~2 min (licences déjà acceptées) |
| `:app:installDebug` + `:app:connectedDebugAndroidTest` sur `QA_API_28` (Android 9) | OK — `MainActivitySmokeTest` 1/1 |

### Critères d'acceptation
- [~] `./gradlew build` en local et en CI : `:app` vert ; `spotlessCheck` global rouge à cause de `data/` en cours (008) ; CI toujours **non exécutée** (pas de push).
- [x] APK debug installé et ouvert sur **API 28** et API 36 ; 4 onglets navigables (test instrumenté sur les deux) ; mode sombre suivi (capture API 28 avec `cmd uimode night yes`, API 36 vérifié par le développeur). Démarrage à froid API 28 : 0,6–0,7 s (`am start -W`), hors tout premier lancement après démarrage de l'AVD (40 s, compilation initiale — sans signification).
- [x] `:engine` sans dépendance Android (non re-vérifié en détail, inchangé).
- [x] Aucun secret constaté.

Restent ouverts (hors QA) : premier run CI vert au premier push (accord du porteur) ; `jvmToolchain(17)` dans `engine/build.gradle.kts` (revue). Bugs : aucun.

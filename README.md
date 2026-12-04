# Kerozen

Appli Android de nutrition pour sportifs d'endurance (identifiant Play `com.hze.kerozen`, package du code `app.fuel`). Documentation projet : `docs/` (besoins, architecture, ADR, tickets) ; build et publication : `docs/deploiement.md`.

## Prérequis

- JDK 17 ou plus récent (celui d'Android Studio convient : `C:\Program Files\Android\Android Studio\jbr`).
- SDK Android avec la plateforme 36 ; chemin indiqué dans `local.properties` (non versionné) :
  `sdk.dir=C\:/Users/<vous>/AppData/Local/Android/Sdk` — Android Studio le crée tout seul.

## Commandes

```sh
./gradlew build                 # tout : compilation, lint, tests unitaires, APK debug et release
./gradlew spotlessCheck lint test assembleDebug   # ce que lance la CI
./gradlew spotlessApply         # reformate le code (ktlint)
./gradlew :engine:test          # tests du moteur de calcul (JVM pur, rapides)
./gradlew installDebug          # installe l'APK debug sur l'appareil / l'émulateur connecté
./gradlew connectedDebugAndroidTest   # tests instrumentés (émulateur requis)
```

Sous Windows : `gradlew.bat` (ou `./gradlew` dans Git Bash). Si le `java` du PATH n'est pas un JDK 17–21,
définir `JAVA_HOME` vers le JDK d'Android Studio.

APK debug : `app/build/outputs/apk/debug/app-debug.apk`.

## Modules

| Module | Type | Rôle |
|---|---|---|
| `:engine` | Kotlin/JVM pur | Moteur de calcul (aucune dépendance Android) |
| `:data` | Android library | Room, DataStore, coffre à secrets, export/import |
| `:network` | Android library | Clients Intervals.icu et Open-Meteo |
| `:app` | Application | UI Compose, rappels, DI manuelle (`AppContainer`) |

Dépendances autorisées : `app → network → data → engine`, `app → data`, `app → engine`.
Versions : `gradle/libs.versions.toml`.

Aucun secret (clé API, keystore, mot de passe) ne doit être versionné.

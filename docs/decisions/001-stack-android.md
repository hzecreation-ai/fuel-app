# ADR 001 — Stack Android, modules et outillage

- **Statut** : proposé (24/11/2026) — à valider avec `docs/architecture.md`
- **Contexte besoins** : ENF-1 (Android natif, Android 9+), ENF-2 (hors-ligne), ENF-9 (démarrage ≤ 2 s), ENF-13 (calculs testés) ; développement par des agents sans mémoire ⇒ privilégier le standard et le lisible.

## Contexte
Appli Android seule (iOS et web hors périmètre), ≈ 15 écrans, un moteur de calcul à fiabiliser, des rappels temps réel, 4 intégrations HTTP. Équipe = agents IA + porteur non développeur Android à plein temps.

## Options
1. **Kotlin + Jetpack Compose** (natif, standard Google).
2. Kotlin + vues XML (ancien standard, plus verbeux).
3. Flutter / React Native (multi-plateforme : inutile ici, et les rappels/alarmes exigent de toute façon du code natif).
4. Kotlin Multiplatform (utile seulement si iOS un jour ; complexité de build immédiate).

DI : Hilt / Koin / manuelle. Réseau : Retrofit + Moshi / Ktor + kotlinx.serialization.

## Décision
- **Kotlin + Jetpack Compose (Material 3)**, une Activity, Navigation Compose, MVVM (`ViewModel` + `StateFlow`), coroutines/Flow.
- `minSdk 28` (Android 9, Q9), `targetSdk`/`compileSdk` = niveau exigé par Google Play au moment du ticket 001 (vérifier ; 36 attendu).
- **Modules** : `:engine` (Kotlin/JVM pur), `:data`, `:network` (clients Intervals.icu et Open-Meteo), `:app`. Pas de découpage plus fin au MVP.
- **DI manuelle** (`AppContainer`) : pas de génération de code, graphe petit, démarrage rapide. Réévaluer Hilt si > ~30 dépendances injectées.
- **Ktor Client (OkHttp) + kotlinx.serialization** : une seule bibliothèque de sérialisation partagée avec l'export JSON et les paramètres du moteur ; `MockEngine` pour les tests.
- Qualité : Android Lint + ktlint (Spotless) en CI ; JUnit 5, Turbine, Robolectric, Compose UI Test.
- CI : GitHub Actions ; versions figées dans `gradle/libs.versions.toml`.
- Le moteur pur JVM garde ouverte une future cible KMP (Connect IQ n'en profitera pas : Monkey C).

## Conséquences
- + Standard documenté, nombreux exemples, outillage Google ; tests du moteur ultra-rapides sans émulateur.
- + Pas d'annotation processing pour la DI ; Room reste en KSP.
- − DI manuelle = un peu de code de câblage à tenir à jour (fabriques de ViewModel).
- − Compose impose Android 5+ (OK) et une taille d'APK un peu supérieure (sans importance).

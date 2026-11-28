# Ticket 011 — Météo automatique (Open-Meteo) et localisation

- **Statut** : terminé (25/11/2026). Revue et QA passées ; BUG-019 à BUG-022 et remarques R3, R4, R7 à R11 corrigés.
- **Taille** : S
- **Dépendances** : 010
- **Réf.** : ADR 005, architecture §8.2 ; ENF-3, R8

## User stories couvertes
HYD-2 (CA1 à CA3).

## Critères d'acceptation
- [x] HYD-2 CA1 : avec réseau et autorisation de localisation **approximative**, température et humidité prévues pour l'heure de départ pré-remplies (Open-Meteo, `timezone=auto`, ≤ 16 jours). — *émulateur : 5,6 °C / 91 % à Paris, capture `docs/captures/011-meteo-auto.png`*
- [x] HYD-2 CA2 : sans réseau, sans autorisation ou en erreur ⇒ saisie manuelle proposée, calcul possible. — *émulateur en mode avion : « Pas de connexion… », valeurs conservées ; tests ViewModel par cause + calcul*
- [x] HYD-2 CA3 : coordonnées arrondies (~1 km) et jamais persistées ; seules température, humidité et source sont stockées dans la séance. — *arrondi dans le client ; coordonnées = variables locales de `fetchWeather()` (ni état, ni `SavedStateHandle`, ni base — testé)*
- [x] Valeurs pré-remplies modifiables ; attribution « Données météo : Open-Meteo.com » visible (CC BY 4.0). — *lien vers open-meteo.com sous les champs quand la source est `AUTO` ; une modification repasse en `MANUAL`*
- [x] Client testé avec `MockEngine` (succès, 4xx/5xx, timeout).

## Phase 1 — fait (module `:network` uniquement)

### API vérifiée (25/11/2026, https://open-meteo.com/en/docs + appels réels)
`GET https://api.open-meteo.com/v1/forecast?latitude=48.86&longitude=2.35&hourly=temperature_2m,relative_humidity_2m&timezone=auto&timeformat=unixtime&past_hours=1&forecast_hours=N`, sans clé.
- `timeformat=unixtime` : créneaux en secondes UTC ⇒ comparaison directe avec l'heure de départ (`Instant`), sans conversion de fuseau ni piège de changement d'heure. `timezone=auto` conservé (fuseau du lieu dans la réponse).
- `forecast_hours` (0 à 384 = 16 jours, refus 400 au-delà — vérifié) compte depuis l'heure courante : on demande seulement les heures jusqu'au départ (+2), au lieu de 16 jours entiers. Les derniers créneaux de l'horizon valent `null` (constaté).
- Erreur : statut 400 + `{"error":true,"reason":"…"}`.
- `apparent_temperature` / `dew_point_2m` (cités en §8.2) **non demandés** : le moteur n'utilise que température et humidité (hypothèse ; ajout trivial si besoin).

### Comportement du client
- Créneau retenu = heure ronde la plus proche du départ (10 h 40 ⇒ 11 h).
- Départ > 16 jours ou plus d'1 h dans le passé ⇒ `NoData` **sans appel** ; coordonnées hors bornes / NaN ⇒ `InvalidRequest` sans appel.
- Coordonnées arrondies à 2 décimales (~1 km) avant envoi, jamais stockées ni journalisées (aucun plugin `Logging`).
- Résultat typé `NetworkResult<WeatherForecast>` ; jamais d'exception hors annulation : `NoNetwork`, `Timeout` (connexion 10 s, lecture 10 s, requête 15 s), `Unauthorized` (401/403), `RateLimited` (429), `Http(code)`, `InvalidResponse` (JSON invalide, tableaux de tailles différentes, `hourly` absent), `NoData` (créneau absent ou température `null`), `InvalidRequest`, `Unexpected`. Humidité `null` ou hors 0–100 ⇒ `null` (température conservée).

### Fichiers
- `gradle/libs.versions.toml` : `ktor = "3.6.1"` (29/10/2026, compilé Kotlin 2.3.21, compatible 2.4.21 ; 3.6.2 publiée le jour même écartée), `ktor-client-core`, `ktor-client-okhttp`, `ktor-client-mock` ; `okhttp = "5.4.0"` **forcé** (`strictly`) car OkHttp 5.5.1 tiré par Ktor 3.6 exige compileSdk 37 (5.4.0 : minCompileSdk 36, vérifié dans l'AAR). À remonter avec compileSdk 37. Pas de `content-negotiation` : décodage explicite avec `kotlinx.serialization.json`.
- `network/build.gradle.kts` : plugin serialization, Ktor (`api` core), OkHttp, tests JUnit 4 + MockEngine.
- `network/src/main/kotlin/app/fuel/network/common/NetworkResult.kt` : `NetworkResult`, `NetworkError` (communs au ticket 018).
- `network/src/main/kotlin/app/fuel/network/common/HttpClientFactory.kt` : client OkHttp + `HttpTimeout`, `safeGet` (mapping erreurs).
- `network/src/main/kotlin/app/fuel/network/weather/WeatherProvider.kt` : interface remplaçable (ADR 005) + `WeatherForecast`.
- `network/src/main/kotlin/app/fuel/network/weather/OpenMeteoClient.kt` : client, `ATTRIBUTION_URL`.
- `network/src/test/kotlin/app/fuel/network/weather/OpenMeteoClientTest.kt` : 15 tests.
- `network/src/test/resources/openmeteo/` : réponses **réelles** enregistrées le 25/11/2026 14 h 22 UTC (Paris, point public) : `forecast_paris_6h.json`, `forecast_paris_384h.json` (avec `null` en fin d'horizon), `error_400_latitude.json`.
- Supprimé : `network/.../NetworkModule.kt` (point d'entrée provisoire, non référencé).

### Comment tester
`JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"` puis `gradlew :network:testDebugUnitTest :network:lintDebug` (vert : 15/15, lint sans erreur — seul avertissement : compileSdk 37 disponible). `spotlessCheck` : fichiers du ticket propres (des fichiers de `app/feature/session` et `ui/components` d'autres tickets ne le sont pas).

## Phase 2 — fait (`:app`)

### Décision localisation (vie privée ENF-3)
**Position approximative `ACCESS_COARSE_LOCATION` uniquement, demandée au premier appui sur « Récupérer la météo »**, après une explication dans l'appli (position ~1 km, utilisée une seule fois, jamais enregistrée ; « Saisir à la main » possible). Pas de `ACCESS_FINE_LOCATION`, pas d'arrière-plan : sur Android 14, la boîte système ne propose que « position approximative » (vérifié).
- Justification : CA1 (« sans rien saisir ») avec le minimum de données ; la précision ~2 km d'Android suffit pour une prévision ; la position ne sert qu'à l'appel, arrondie, puis oubliée.
- **Saisie de ville écartée au MVP** : il faudrait un 2e service (géocodage) et une saisie, alors que la saisie manuelle de la température reste toujours possible (CA2). Option V2 (séance loin de chez soi).
- `LocationManager` de la plateforme via `LocationManagerCompat.getCurrentLocation` (rétroporté pour API 28-29), **sans Google Play Services**. Les fournisseurs fused (API 31+), réseau, GPS et passif sont interrogés **en parallèle** : le premier qui répond l'emporte, 10 s au total ; sinon on prend la dernière position connue. Sur l'émulateur, seul le GPS répond, d'où le parallèle. Avant Android 12, le GPS exige la permission précise : la `SecurityException` est interceptée et ce fournisseur est ignoré.
- Hypothèse : si la séance n'a pas lieu là où se trouve l'utilisateur, il corrige les valeurs (modifiables).

### Fichiers
- `app/src/main/AndroidManifest.xml` : `INTERNET`, `ACCESS_COARSE_LOCATION`. Pas de `network_security_config` ajouté : avec targetSdk 36, le trafic en clair est déjà refusé par défaut (le client n'utilise que HTTPS).
- `app/.../AppContainer.kt` : `httpClient` unique (aussi pour le ticket 018), `weatherProvider` (`OpenMeteoClient`) et `locationProvider`.
- `app/.../ui/FuelApp.kt` : branchement des deux fournisseurs dans `NewSessionViewModel` (modification ciblée).
- `app/.../location/CoarseLocationProvider.kt` : interface + `AndroidCoarseLocationProvider`.
- `app/.../feature/session/NewSessionViewModel.kt` : paramètres facultatifs `weatherProvider` / `locationProvider` (les appels existants et les tests restent inchangés), `fetchWeather()` → `form.withWeather(...)` (source `AUTO`), `onLocationPermissionDenied()`, `dismissWeatherMessage()`, état `weather` / `weatherAvailable`.
- `app/.../feature/session/WeatherFetch.kt` : `WeatherFetch` (Idle/Loading/Failed) et `WeatherFailure` (message par cause).
- `app/.../feature/session/WeatherSection.kt` : bouton (≥ 48 dp), dialogue d'explication, demande de permission, carte d'échec annoncée par TalkBack (« Autoriser dans les réglages » en cas de refus), attribution avec lien.
- `app/.../feature/session/NewSessionScreens.kt` : la section est insérée dans la partie Météo (paramètre `weatherActions` avec une valeur par défaut).
- `app/src/main/res/values/strings_session.xml` : textes `weather_*`.
- `app/src/test/.../feature/session/WeatherFetchTest.kt` : 7 tests (succès `AUTO` et heure de départ en UTC ; coordonnées absentes de l'état sauvegardé ; modification ⇒ `MANUAL` ; 5 erreurs réseau ⇒ message, valeurs gardées, calcul possible ; refus, position absente ou heure manquante ⇒ aucun appel ; sans fournisseur ⇒ pas de bouton ; Compose : bouton ⇒ valeurs et attribution, échec ⇒ message sans attribution).
- `docs/captures/011-meteo-auto.png`.

### Comment tester
- `gradlew :network:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` : vert (app : 153 tests, 0 échec). Dans `:app`, OkHttp se résout bien en 5.4.0 (`okhttp:5.5.1 -> 5.4.0`).
- `spotlessCheck` : tous les fichiers du ticket sont propres. Seul `data/src/test/.../db/MigrationQaTest.kt` (hors périmètre, QA) est en écart de format.
- Émulateur dédié `Pixel_6` (API 34, port 5604 ; jamais le Samsung) : `adb emu geo fix 2.35 48.85`, Nouvelle séance → « Récupérer la météo » → explication → « Continuer » → « Only this time » ⇒ 5,6 °C / 91 % + attribution. En mode avion ⇒ « Pas de connexion : saisissez la température à la main. », valeurs conservées.
- Non vérifié sur appareil réel : la position via le fournisseur fused/réseau (sur l'émulateur, seul le GPS répond) ; refus définitif puis lien vers les réglages.

## Revue + QA (25/11/2026)

**Verdict** : rien de bloquant ; 5 points importants dont 3 bugs ouverts (BUG-019, BUG-020, BUG-021) à corriger
avant de clore. Vie privée et robustesse réseau conformes sur l'essentiel.

### Revue — conforme
- Permission `ACCESS_COARSE_LOCATION` seule, demandée au besoin après une explication ; coordonnées = variables
  locales de `fetchWeather()`, arrondies à 2 décimales dans le client, aucun plugin `Logging` (vérifié aussi dans
  `logcat` et les fichiers de l'appli sur émulateur).
- HTTPS seul, redirections sans rétrogradation (défaut Ktor), User-Agent par défaut (`ktor-client`/OkHttp, sans
  donnée personnelle) ; délais 10/10/15 s ; `CancellationException` relancée, tout le reste typé (test d'annulation
  ajouté) ; `expectSuccess = false`.
- Heure : `timeformat=unixtime`, heure ronde la plus proche, `null` en fin d'horizon ⇒ `NoData`, passé > 1 h et
  > 16 j refusés sans appel, bornes 383/384 h testées.
- Échec non bloquant, valeurs modifiables, `MANUAL` après édition, attribution avec lien quand `AUTO`.
- Ktor 3.6.1 / OkHttp `strictly` 5.4.0 : résolu `5.5.1 -> 5.4.0`, GET réel fonctionnel sur émulateur.

### Remarques
| # | Gravité | Fichier:ligne | Remarque | Correction proposée |
|---|---|---|---|---|
| R1 | important | `SessionForm.kt:98`, `NewSessionScreens.kt:273,281` | BUG-019 : la prévision reste `AUTO` (« Prévision pour l'heure de départ ») après un changement d'heure ou de jour | mémoriser le départ de la prévision dans `SessionForm` ; `AUTO` seulement s'il est inchangé |
| R2 | important | `OpenMeteoClient.kt:59,73` | BUG-021 : avec `timezone=auto`, créneaux à la demi-heure UTC dans les fuseaux non entiers ⇒ toujours `NoData` | `timezone=GMT` (vérifié) ou créneau le plus proche à ±30 min |
| R3 | important | `CoarseLocationProvider.kt:60-63` | dernière position connue prise **sans âge maximal** (peut dater de jours, autre ville) et comparée sur `Location.time` (horloge murale) | ne garder que les positions de moins de ~1 h via `SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos`, trier sur `elapsedRealtimeNanos` ; sinon `NO_LOCATION` |
| R4 | important | `strings_session.xml:104` | « Elle n'est ni enregistrée ni partagée » est inexact : la position arrondie (et l'adresse IP) part chez Open-Meteo | « …est envoyée arrondie au service Open-Meteo pour la prévision, puis oubliée ; elle n'est pas enregistrée. » ; à reporter dans la politique de confidentialité et la section « Sécurité des données » (ENF-4, ticket 021) |
| R5 | important | `NewSessionViewModel.kt:273-281` | BUG-020 : la réponse écrase une saisie faite pendant le chargement (et applique la prévision d'un départ modifié) | n'appliquer que si formulaire météo et départ inchangés depuis le lancement |
| R6 | mineur | `WeatherFetch.kt:21`, `strings_session.xml:114` | BUG-022 : tout `NoData` ⇒ « au-delà de 16 jours », y compris départ passé | message neutre ou cause dédiée |
| R7 | mineur | `NewSessionViewModel.kt:254-265` | départ hors horizon détecté seulement après la recherche de position (~10 s d'attente inutile) | vérifier [−1 h ; +16 j] avant `location.current()` |
| R8 | mineur | `WeatherSection.kt:204` | après refus définitif, l'explication s'affiche encore puis « Continuer » échoue aussitôt | si la demande a déjà été refusée et `shouldShowRequestPermissionRationale` est faux, afficher directement le message avec « Autoriser dans les réglages » |
| R9 | mineur | ADR 005, architecture §8.2 et §10 | citent `forecast_days`, `apparent_temperature`, `dew_point_2m` et un `network_security_config` non ajouté | aligner la doc sur l'implémentation (`forecast_hours`, `unixtime`, défaut targetSdk 36) |
| R10 | mineur | `gradle/libs.versions.toml:46` | OkHttp rétrogradé sous un Ktor compilé contre 5.5.1 : risque `NoSuchMethodError` sur un chemin non exercé (seul le GET est vérifié) | garder le commentaire, rejouer un appel réel à chaque montée Ktor, lever `strictly` avec compileSdk 37 |
| R11 | mineur | `WeatherSection.kt:254` | attribution conforme (texte + lien) ; la licence CC BY 4.0 n'est nommée nulle part dans l'appli | la citer avec lien dans « À propos / attributions » (ticket 019) |

### QA — résultats réels
- `spotlessCheck` OK ; `:app:lintDebug` 0 erreur, 3 avertissements connus ; `:app:assembleDebug` OK ;
  `:network:testDebugUnitTest` 18 tests, 0 échec, 1 ignoré (BUG-021) ; `:app:testDebugUnitTest` 162 tests, 0 échec,
  2 ignorés (BUG-019, BUG-020).
- Tests ajoutés : `network/src/test/.../weather/OpenMeteoClientQaTest.kt` (3), `app/src/test/.../feature/session/WeatherFetchQaTest.kt` (4) ;
  les `@Ignore` échouent sans correction (vérifié).
- Émulateur `Pixel_6` API 34 : détail dans `docs/tests.md` §11.2 (QA-WM01 à QA-WM12).

### Critères d'acceptation
| Critère | Statut |
|---|---|
| HYD-2 CA1 (pré-rempli, approximative, `timezone=auto`, ≤ 16 j) | **OK en France** (5,6 °C / 91 % aujourd'hui, 5,1 °C / 68 % demain, = appels directs) ; KO dans les fuseaux à demi-heure (BUG-021) ; valeurs fausses après changement du départ (BUG-019) |
| HYD-2 CA2 (sans réseau / autorisation / en erreur ⇒ manuel, calcul possible) | OK (mode avion, refus simple et définitif, localisation coupée ; calcul et enregistrement hors ligne) ; message trompeur pour un départ passé (BUG-022) |
| HYD-2 CA3 (arrondi, jamais persistées) | OK (code, tests, `logcat`, fichiers de l'appli) ; texte d'explication à corriger (R4) |
| Valeurs modifiables, attribution visible | OK ; saisie écrasée si faite pendant le chargement (BUG-020) |
| Client testé avec `MockEngine` (succès, 4xx/5xx, timeout) | OK (+ annulation, bornes d'horizon) |

Non vérifié : départ ≥ 3 jours dans l'interface (impossible à saisir : Aujourd'hui/Demain seulement ; couvert en JVM) ;
fournisseurs fused/réseau et dernière position ancienne (appareil réel) ; API 28-30 ; TalkBack.

## Corrections après revue + QA (25/11/2026)
| # | Correction |
|---|---|
| BUG-019 (R1) | `SessionForm.forecastDeparture` (jour + heure lue) ; `AUTO` seulement si le départ est inchangé (`forecastOutdated`), sinon `MANUAL`, valeurs gardées et « Départ modifié : récupérez à nouveau la météo, ou vérifiez les valeurs. » à la place de « Prévision pour l'heure de départ ». L'attribution reste affichée tant que les valeurs viennent du service. |
| BUG-020 (R5) | `SessionForm.weatherFetchKey` retenue au lancement ; la réponse n'est appliquée que si départ et météo sont inchangés (saisie pendant le chargement ⇒ ignorée ; départ modifié ⇒ ignorée + message). |
| BUG-021 (R2) | `timezone=GMT` **et** créneau le plus proche à ±30 min ; fixtures réelles New Delhi / Katmandou (GMT) et Katmandou (`auto`, créneaux à :15 UTC). |
| BUG-022 (R6) | `WeatherProvider.coverage()` : « Ce départ est déjà passé… » / « … au-delà de 16 jours » ; `NoData` du service ⇒ message neutre. |
| R3 | Dernière position connue seulement si âgée de moins d'une heure (`elapsedRealtimeNanos`, horloge monotone), sinon `NO_LOCATION`. |
| R4 | Explication : position « envoyée arrondie (à environ 1 km près) au service Open-Meteo pour la prévision, puis oubliée : elle n'est pas enregistrée ». Note pour la politique de confidentialité et la « Sécurité des données » dans le ticket 021. |
| R7 | Horizon vérifié avant la recherche de position (plus d'attente de ~10 s). |
| R8 | Refus définitif (permission déjà demandée et `shouldShowRequestPermissionRationale` à `false`) ⇒ message direct avec « Autoriser dans les réglages », sans l'explication. Indicateur « déjà demandée » dans les SharedPreferences `weather_permission` (aucune donnée personnelle). |
| R9 | ADR 005 et architecture §8.2 / §10 alignés : paramètres réels ; pas de `network_security_config`, car le trafic en clair est refusé par défaut avec targetSdk 36. |
| R10 | Notes dans le catalogue et le ticket 020 : rejouer un appel réel à chaque montée de Ktor ou d'OkHttp ; lever `strictly` avec compileSdk 37. |
| R11 | Note dans le ticket 019 : licence CC BY 4.0 avec lien dans « À propos / attributions ». |

**Fichiers** : `network/.../weather/OpenMeteoClient.kt`, `WeatherProvider.kt` ; fixtures `forecast_delhi_gmt_6h.json`, `forecast_kathmandu_gmt_6h.json`, `forecast_kathmandu_auto_6h.json` ; `OpenMeteoClientTest.kt` (+4 tests) ; `OpenMeteoClientQaTest.kt` (`@Ignore` retiré) ; `app/.../feature/session/SessionForm.kt`, `NewSessionViewModel.kt`, `NewSessionScreens.kt` (2 lignes), `WeatherFetch.kt`, `WeatherSection.kt` ; `app/.../location/CoarseLocationProvider.kt` ; `strings_session.xml` ; `WeatherFetchTest.kt` (+4 tests) ; `WeatherFetchQaTest.kt` (2 `@Ignore` retirés) ; `gradle/libs.versions.toml` (commentaire) ; docs : ADR 005, `architecture.md`, `tests.md`, tickets 019, 020, 021 et BUG-019 à BUG-022 (« corrigé »). `FuelApp.kt` et `feature/products/` non touchés.

**Vérifications** : `spotlessCheck`, `:app:lintDebug`, `:app:testDebugUnitTest` (166 tests, 0 échec, 0 ignoré), `:network:testDebugUnitTest` (22, 0 échec, 0 ignoré) et `:app:assembleDebug` passent. Émulateur dédié `Pixel_6` (port 5604, jamais le Samsung) : nouvelle explication affichée ; 5,8 °C / 93 % ; « Demain » ⇒ « Départ modifié… » (capture `docs/captures/011-meteo-depart-modifie.png`) ; départ à 08:00 aujourd'hui ⇒ « Ce départ est déjà passé… », message immédiat.
Non vérifié sur l'émulateur : le refus définitif suivi du lien direct vers les réglages (R8, logique d'interface sans test automatique), et la position ancienne de plus d'une heure (appareil réel).

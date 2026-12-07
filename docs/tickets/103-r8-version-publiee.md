# Ticket 103 — Activer R8 (réduction du code) sur la version publiée

- **Statut** : terminé — fusionné dans develop (PR #136, 04/12/2026) ; CA6 : version release essayée par le porteur sur le S25 sans plantage (04/12/2026) ; BUG-195 corrigé (PR #137) — statut précédent : revue et QA faites (04/12/2026), reste CA6 (porteur) et BUG-195 — décision du porteur (04/12/2026), préalable au test fermé (ticket 021)
- **Taille** : S à M
- **Priorité** : 1 (avant la publication)
- **Dépendances** : 021 (build release signé, `release.yml`), 054 (clé API désactivée en release)

## Contexte
`app/build.gradle.kts` a `isMinifyEnabled = false` en release. Le porteur a validé l'activation de R8 : code inutilisé retiré (notamment la saisie de clé API Intervals.icu, désactivée par un booléen de build en release, cf. revue du 054 point 4), appli plus légère, code renommé. Risque : R8 retire ou renomme du code utilisé par réflexion (Room, Ktor, sérialisation JSON de l'export `app.fuel.backup`, DataStore, WorkManager/notifications, Navigation à routes typées, Compose) et l'appli plante seulement en release.

## Critères d'acceptation
- [x] CA1 : release avec `isMinifyEnabled = true` et `isShrinkResources = true` ; debug inchangé.
- [x] CA2 : `app/proguard-rules.pro` (et règles des modules `data`, `network`, `engine` via `consumerProguardFiles` si utile) ne garde que le nécessaire, chaque règle commentée (pourquoi). Pas de `-dontobfuscate` ni de `-keep class app.fuel.** { *; }` global.
- [x] CA3 : `:app:assembleRelease`/`bundleRelease` passe en local (signature absente : build non signé ou plan B `-Pintervals.disabled=true` / `INTERVALS_CLIENT_ID` factice), sans avertissement R8 bloquant ; `mapping.txt` produit et conservé en artefact dans `release.yml` (pour lire les plantages du Play Store), jamais commité.
- [x] CA4 : preuve que le code de saisie de la clé API est absent de l'APK release (ex. recherche dans `mapping.txt`/`usage.txt` ou dans le dex).
- [x] CA5 : test automatisé ou script qui démarre l'APK release minifié sur un émulateur / Robolectric n'est pas exigé ; à défaut, une **liste d'essais manuels** sur le S25 (lancement, créer une séance, plan, notifications, export puis import, Réglages › Intervals.icu, À propos) est écrite pour le porteur, et l'essai est noté comme réserve (CA6).
- [ ] CA6 : essai du parcours complet en release minifiée sur le S25 par le porteur (plus tard).
- [x] CA7 : taille de l'APK/AAB release avant/après notée dans la fiche.
- [x] CA8 : la CI (`android.yml`) construit aussi la release minifiée (non signée) pour attraper une régression R8 sur chaque PR, si le coût en temps reste raisonnable (le noter).

## Réalisation (devops, 04/12/2026, branche `build/103-r8`)

### Fait
- `app/build.gradle.kts` : release `isMinifyEnabled = true`, `isShrinkResources = true` (avec `proguard-android-optimize.txt` + `proguard-rules.pro`). Debug inchangé (ni minifié, ni réduit).
- `app/proguard-rules.pro` : pas de keep global, pas de `-dontobfuscate`. Les bibliothèques utilisant la réflexion apportent leurs règles (Room : `FuelDatabase_Impl` ; kotlinx.serialization : `Companion`/`INSTANCE`/`serializer()` ; Ktor, OkHttp, DataStore, Tink, Navigation, Compose) : vérifié dans `configuration.txt`. Règles propres, chacune commentée :
  - `-keep enum app.fuel.data.model.ProductType` et `app.fuel.engine.Sport` : enums passés en argument des routes typées (`Routes.ProductEditor.type`, `Routes.NewSession.sport`) ; Navigation les retrouve par `Class.forName`. **Sans cette règle, la release plantait dès l'accueil** (constaté sur émulateur : `IllegalArgumentException: Cannot find class with name "app.fuel.data.model.ProductType?"`, à la construction du graphe de navigation).
  - `-keepattributes SourceFile,LineNumberTable` + `-renamesourcefileattribute SourceFile` : traces retraduisibles.
  - `-checkdiscard` sur `IntervalsSettingsKt.DevKeySection(...)` et `IntervalsSettingsViewModel.saveAndTest(...)` : garde-fou du CA4 (la release échoue si la saisie de clé API redevient atteignable). Vérifié en négatif : un `-checkdiscard` sur une méthode conservée fait bien échouer `minifyReleaseWithR8` (« Discard checks failed »).
- `data/consumer-rules.pro`, `network/consumer-rules.pro` : sans règle, avec un commentaire disant pourquoi ; `engine` (module JVM) n'en a pas besoin.
- `.github/workflows/release.yml` : nouvel artefact `kerozen-X.Y.Z-N-mapping` (`mapping.txt`, 90 jours, `if-no-files-found: error`). Note : l'AAB contient déjà la table (`BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`), la Play Console s'en sert seule.
- `.github/workflows/ci.yml` (le workflow s'appelle `ci.yml`, pas `android.yml`) : étape « Construire la release minifiée (contrôle R8) » après les vérifications, `:app:assembleRelease` avec `INTERVALS_CLIENT_ID=ci-r8-check` (factice, limité à l'étape pour ne pas toucher aux tests ; pas le plan B, qui ferait retirer tout Intervals.icu par R8).
- `docs/deploiement.md` : section « R8 : réduction du code en release » (règles, fichiers produits, retrace, essai de la release sans clé d'upload, CI et coût), commandes locales, « Points à trancher » mis à jour.

### Tailles (CA7, versionCode 1, `INTERVALS_CLIENT_ID` factice)
| | Avant (sans R8) | Après (R8) |
|---|---|---|
| APK release non signé | 39 575 415 o (39,6 Mo ; 4 dex = 35,7 Mo) | 7 735 093 o (7,7 Mo ; 1 dex = 4,8 Mo) |
| AAB release | 15 025 810 o (15,0 Mo) | 9 307 576 o (9,3 Mo), dont `proguard.map` 64 Mo décompressé |
| `resources.arsc` | 1,10 Mo | 0,82 Mo |

### CA4 : saisie de la clé API absente de la release
- `usage.txt` (code retiré) contient `IntervalsSettingsKt.DevKeySection(...)`, `DevKeySection$lambda$1` et `IntervalsSettingsViewModel.saveAndTest` ; aucun des deux n'est dans `mapping.txt` (code gardé).
- `resources.txt` : les 9 chaînes de la saisie (`intervals_dev_key_*`, `intervals_settings_key`, `_key_help`, `_athlete`, `_save`, `_privacy`) sont « not reachable » (vidées par la réduction des ressources).
- Restent, voulu : `IntervalsAccountRepository.purgeDisallowedApiKey` (efface en release une clé enregistrée par un ancien build, ADR 008 § 5), `IntervalsAuth.ApiKey` et `isValidApiKey` (lecture d'une connexion enregistrée en mode clé, purgée au premier accès).
- Sur émulateur, Réglages › Intervals.icu en release ne montre que « Se connecter à Intervals.icu » (aucun champ de clé).
- ~~`-checkdiscard` (ci-dessus) rend cette preuve permanente~~ : faux pour une méthode inlinée (BUG-195). Remplacé par la tâche `:app:checkReleaseApiKeyEntryAbsent` (contrôle du `mapping.txt`), lancée par chaque build release (CI incluse) ; voir `docs/deploiement.md` § « R8 ».

### Essai sur émulateur (CA5, fait par le devops)
APK release minifié signé avec la clé de debug locale (rien de commité), installé sur l'AVD « Medium_Phone_API_36.1 » (API 36, mode avion), `INTERVALS_CLIENT_ID=fake-103`. Parcours sans plantage après la règle enum : accueil (3 étapes), créer une séance (vélo 2 h, IF 0,75) › résultat › « Comment c'est calculé » › enregistrer › composer le ravito › créer un produit (modèle Gel, route `ProductEditor` avec enum) › ajouter au plan › horaires › démarrer la séance (service de premier plan et notification « live_session » présents, 2 alarmes `REMINDER` programmées) › « Pris » › terminer (appui long) › ressenti ; Historique › détail de la séance ; Produits › modifier ; Réglages › Intervals.icu (navigateur ouvert ; retour OAuth simulé avec un mauvais `state` : « Connexion échouée, réessaie. ») ; Mes données › Exporter (JSON `app.fuel.backup` lisible, noms de champs intacts) puis Importer ce fichier (« Import terminé. Produits : 1 · Modèles : 0 · Séances : 1. ») ; À propos (version 0.1.0) ; Rappels & batterie › « Tester un rappel dans 1 min » (notification `intakes` reçue) ; montre ; arrêt forcé puis relance (données relues). Non essayés : rappel de prise réel pendant une séance (40 min d'attente), actions de la notification, redémarrage du téléphone (`BootReceiver`), météo (réseau coupé), connexion Intervals.icu réelle.

### Comment tester
```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
INTERVALS_CLIENT_ID=essai ./gradlew :app:assembleRelease :app:bundleRelease
ls app/build/outputs/mapping/release/          # mapping.txt, usage.txt, configuration.txt…
cat app/build/reports/apiKeyEntry/release.txt   # « OK : aucun cadre… » (BUG-195 ; usage.txt n'est pas une preuve : une méthode inlinée y figure aussi)
grep -E "^app\.fuel\.(data\.model\.ProductType|engine\.Sport) ->" app/build/outputs/mapping/release/mapping.txt  # noms gardés
```
Installer sur un émulateur : `docs/deploiement.md` § « R8 », « Essayer la release minifiée sans clé d'upload ».

### Liste d'essais manuels pour le porteur sur le S25 (CA6)
À faire avec l'AAB du workflow Release déposé en **test interne / fermé** (version Play `com.hze.kerozen`), ou, avant, avec l'APK d'essai de `docs/deploiement.md` (à désinstaller avant d'installer la version Play : signatures différentes). Le debug « Kerozen dev » n'est pas concerné.
1. Lancement à froid : accueil (avertissement, sport, précisions) ; puis relance : l'accueil ne revient pas.
2. Nouvelle séance (vélo et course à pied), « Calculer », « Comment c'est calculé », enregistrer.
3. Produits : créer un produit à partir d'un modèle (choix du type), en modifier un, favori.
4. Composer le ravito : « Proposer un plan », ajouter un produit, enregistrer comme modèle puis « Utiliser un modèle ».
5. Horaires des prises, démarrer la séance : notification persistante, écran éteint ; attendre un **rappel de prise** réel (vibration, son), utiliser les **actions de la notification** ; pause, reprise, terminer, ressenti.
6. Historique : détail, comparaison, recalcul (« Replanifier ») si disponible.
7. Météo sur une nouvelle séance (position approximative).
8. Réglages › Intervals.icu : connexion OAuth réelle (si l'identifiant client est accordé, sinon plan B), séance planifiée choisie dans « Nouvelle séance », test de la connexion, déconnexion ; vérifier qu'**aucun champ de clé API** n'apparaît.
9. Réglages › Mes données : exporter, puis importer le fichier ; « Effacer ce téléphone » en dernier si souhaité.
10. Réglages › Rappels & batterie › « Tester un rappel » ; À propos (version, lien politique de confidentialité) ; Comment c'est calculé ; Profil ; montre.
11. Redémarrer le téléphone pendant une séance programmée : les rappels reviennent (`BootReceiver`).
En cas de plantage : noter l'heure et l'écran ; la Play Console (Qualité › Plantages et ANR) affiche la trace déjà retraduite.

### Vérifications
- `./gradlew spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL (2 min 28 s).
- `INTERVALS_CLIENT_ID=ci-r8-check ./gradlew :app:assembleRelease :app:bundleRelease` : BUILD SUCCESSFUL (10 min 48 s sur une machine partagée avec d’autres builds, `lintVitalRelease` compris), aucun avertissement R8 ; plan B `-Pintervals.disabled=true` sans identifiant : BUILD SUCCESSFUL (1 min 30 s, APK 7,69 Mo) ; sans identifiant ni plan B : échec explicite attendu (ticket 054).
- Durée de R8 seul (`minifyReleaseWithR8 --rerun`) : ~38 s en local (24 cœurs).

### Hypothèses
- Le workflow CI s'appelle `.github/workflows/ci.yml` (le CA8 parle d'`android.yml`).
- `mapping.txt` gardé 90 jours en artefact (l'AAB, gardé 30 jours, le contient aussi) ; l'archivage durable reste au porteur, avec l'AAB.
- La règle enum est écrite par nom de classe (pas de règle générique « tout enum des routes » : R8 ne sait pas l'exprimer).

### Réserves
- **CA6** : parcours complet sur le S25 par le porteur, en particulier rappels réels, actions de notification, redémarrage, météo et OAuth réel (non essayables sur l'émulateur hors ligne).
- **Coût CI** (CA8) : estimé +3 à 5 min par run sur un runner GitHub (compilation release des modules + R8), à mesurer sur les premiers runs ; repli prévu dans `docs/deploiement.md` (étape limitée aux push `develop`/`main`).
- La CI attrape les erreurs de construction R8, **pas** les plantages à l'exécution (ex. un nouvel enum en argument de route sans règle) : un test qui démarre l'APK release (instrumenté sur émulateur) serait le vrai filet ; non fait (non exigé, coût CI élevé).
- Les noms de classes dans le journal local (`BackgroundErrors` : `javaClass.name`) sont désormais renommés en release : à retraduire avec le `mapping.txt` de la version.

## Revue et QA (04/12/2026, branche `build/103-r8`)

**Verdict** : favorable avec réserves. R8 et la réduction des ressources sont en place, la release se construit sans avertissement, les règles sont minimales et commentées, aucun secret n'est ajouté. Restent : CA6 (essai S25 du porteur) et BUG-195 (garde-fou `-checkdiscard` partiel, mineur). Détail des cas : `docs/tests.md` § 103.

### Revue
- Règles : `-keep enum` ciblés sur les deux enums d'arguments de route (le minimum : nom de classe seul, `values()`/`valueOf` déjà gardés par `proguard-android-optimize`) ; aucun keep global, pas de `-dontobfuscate`. Les règles des bibliothèques (Room, kotlinx.serialization pour l'export `app.fuel.backup` et les routes, Ktor/OkHttp, DataStore, Tink, Navigation, Compose) sont bien appliquées (`configuration.txt`). Pas de WorkManager dans l'appli ; service, récepteurs et activités gardés par AAPT. Aucune réflexion maison hors `javaClass.name` du journal (réserve déjà notée).
- `mapping.txt` : sous `build/` (ignoré), jamais commité ; `bundleRelease` seul le produit bien au chemin de l'artefact de `release.yml` (vérifié). Il pèse 64 Mo car il inclut la table des clés de groupes Compose (`ComposeStackTrace -> $$compose`).
- Workflows : aucun secret nouveau ni affiché. L'identifiant factice `ci-r8-check` est limité à l'étape de `ci.yml`, l'APK release de la CI n'est pas publié, et `release.yml` (workflow séparé) lit `secrets.INTERVALS_CLIENT_ID` et échoue s'il manque : le factice ne peut pas finir dans une publication.
- Précision sur « CA4 » ci-dessus : `DevKeySection` figure dans `mapping.txt`, mais seulement dans la table synthétique Compose (aucun code) ; `usage.txt` n'est pas une preuve suffisante seule (une méthode inlinée y figure aussi comme « retirée », BUG-195). La preuve fiable est l'absence de cadre, même inline, dans `mapping.txt` hors de cette table : vérifiée par la QA. Le nom `saveAndTest` reste dans le dex comme métadonnée de la référence `viewModel::saveAndTest` (sans code).

### QA
- CA1, CA2, CA3, CA4 (preuve), CA5, CA7, CA8 : vérifiés. CA6 : non fait (porteur). Release reconstruite : `INTERVALS_CLIENT_ID=fake-qa103 ./gradlew :app:assembleRelease` vert en 2 min 20 s, APK 7 735 093 o ; `:app:bundleRelease` vert, AAB 9 307 993 o. Aucun émulateur ni appareil disponible pendant la QA : pas de nouveau parcours (celui du devops fait foi), rien branché sur le S25.
- **Garde-fou ajouté contre le plantage trouvé** : `app/src/test/kotlin/app/fuel/navigation/RouteEnumKeepRulesTest.kt` (JVM, sans Robolectric, dans `testDebugUnitTest` donc dans la CI). Méthode : réflexion sur les classes de `Routes`, puis parcours des descripteurs kotlinx.serialization — la même information que lit Navigation (`Class.forName(serialName)` des éléments `SerialKind.ENUM`), listes et classes imbriquées comprises — comparée aux `-keep enum` actifs de `app/proguard-rules.pro`. Contrôles annexes : `serialName` d'enum = nom de classe, règle `-keep enum` périmée, route d'essai (enum nullable et en liste), et toute destination `composable<…>`/`dialog<…>`/`navigation<…>` du source doit être une classe de `Routes`. Vérifié en négatif (règle `Sport` retirée → échec explicite).
- Correction QA dans `app/build.gradle.kts` : `proguard-rules.pro` déclaré en entrée des tests unitaires. Sans elle, retirer une règle laissait `testDebugUnitTest` UP-TO-DATE (et la CI, avec le cache de build, aurait repris le résultat vert) — constaté.
- `-checkdiscard` : vérifié en négatif en passant `INTERVALS_API_KEY_ENTRY` à `true` en release → échec sur `DevKeySection` (bon). Mais sur `saveAndTest`, la méthode atteignable est inlinée par R8 et le contrôle passe : **BUG-195** (pistes dans la fiche ; l'essai `-keep,allowshrinking` donne un faux positif sur `saveAndTest`).
- Docs : `docs/deploiement.md` (mention du test et limite du `-checkdiscard`), `app/proguard-rules.pro` (commentaire renvoyant au test), `docs/tests.md` § 103.
- Suite : `spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL (2 min 18 s).

### Points à trancher
- BUG-195 : corriger avant la publication (contrôle sur `mapping.txt` recommandé) ou accepter le garde-fou partiel (la preuve actuelle de l'absence reste valable pour ce commit).
- Coût CI de l'étape release (CA8) à mesurer sur les premiers runs.

# Build, CI et déploiement

> Document tenu par le devops. Build release signé et publication : section « Publication (ticket 021) » en fin de document. Comptes, clés et mots de passe restent gérés par le porteur uniquement.

L'appli s'appelle **Kerozen**, identifiant Play **`com.hze.kerozen`** (décision D4, 04/12/2026). Le package du code reste `app.fuel` (`namespace`, packages Kotlin, classes `Fuel*`) : invisible pour l'utilisateur.

## Builder et tester en local

Prérequis : JDK 21 (celui d'Android Studio convient : `export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`), SDK Android avec la plateforme 36 (`local.properties` avec `sdk.dir`, non versionné).

```bash
./gradlew spotlessCheck lint test assembleDebug   # exactement ce que lance le job CI `build`
./gradlew spotlessApply                           # corrige la mise en forme
./gradlew :app:installDebug                       # installe « Kerozen dev » (com.hze.kerozen.debug) sur le téléphone branché
./gradlew :app:bundleRelease                      # AAB release minifié par R8 (non signé sans clé, voir « Publication »)
INTERVALS_CLIENT_ID=essai ./gradlew :app:assembleRelease   # APK release minifié sans identifiant réel (voir « R8 »)
```

Versions et signature se règlent par propriétés Gradle / variables d'environnement : voir « Publication (ticket 021) ». Sans aucune de ces variables, tout le build local marche comme avant.

Captures d'écran des tests Robolectric (`*CaptureTest`) : désactivées par défaut, activées en définissant `FUEL_CAPTURES_DIR` (dossier de sortie des PNG).

## Intégration continue (GitHub Actions)

Fichier : `.github/workflows/ci.yml`. Trois jobs sur `ubuntu-latest` (ticket 118) :
1. `changes` (« Filtrer les chemins », ~10 s) : liste les fichiers modifiés (API GitHub) et décide si l'appli doit être construite.
2. `build` : `./gradlew spotlessCheck lint test assembleDebug` ; rapports (lint, tests) en artefact **seulement en cas d'échec** ; APK debug en artefact **seulement sur lancement à la demande**.
3. `release-r8` (« Release minifiée (R8) »), **en parallèle** de `build` : `:app:assembleRelease` (release minifiée par R8, non signée, identifiant Intervals.icu factice ; ticket 103, section « R8 »).

`build` et `release-r8` ne démarrent qu'après `changes` et sont sautés si seuls `docs/`, `site/` ou des `*.md` à la racine changent.

### Déclenchement
- **Pull request** : à chaque push. Un nouveau push annule le run en cours de la même PR.
- **Push sur `develop` et `main`** (en pratique : le merge d'une PR). Ces runs ne sont pas annulés : ce sont eux qui **écrivent le cache** relu par les PR.
- **À la demande** : Actions > CI > *Run workflow*, choisir la branche. Construit tout et publie l'APK debug (3 jours).
- **Filtre de chemins** (job `changes`) : si **tous** les fichiers modifiés sont sous `docs/` ou `site/`, ou des `*.md` à la racine (`README.md`), `build` et `release-r8` sont **sautés** (le run dure ~15 s). Un `*.md` dans un module (ex. `app/src/test/resources/.../README.md`), `.editorconfig` (lu par ktlint), `scripts/`, `.github/` ou tout autre fichier déclenche la construction complète. Les renommages comptent par leurs deux chemins. En cas de doute (API indisponible, nouvelle branche, plus de 300 fichiers dans un push), tout est construit ; si le job `changes` échoue lui-même, `build` et `release-r8` tournent quand même.
- **Pourquoi pas `paths-ignore`** (utilisé jusqu'au ticket 118, qui oubliait `site/`) : un workflow non déclenché laisse ses checks « en attente », ce qui bloquerait la fusion si une protection de branche les rend obligatoires. Un job **sauté** par `if:` compte au contraire comme réussi. Aujourd'hui (dépôt privé, offre gratuite) aucune protection de branche n'existe ; une fois le dépôt public, le porteur peut exiger les checks `build` et `Release minifiée (R8)` sur `develop` et `main` sans gêner les PR « docs » ou « site ».

### Caches
| Cache | Contenu | Écrit par | Lu par |
|---|---|---|---|
| `gradle/actions/setup-gradle` | Gradle User Home : distribution Gradle, dépendances, transformations d'AAR (dex, desugaring), build cache local | push `develop` / `main` | tous les runs (une PR lit les caches de sa branche cible et de `main`) |
| `actions/cache/restore` + `save` `robolectric-<version>` | jars Android de Robolectric (`~/.m2/repository/org/robolectric`, ~200 Mo pour l'API 36), téléchargés hors de Gradle ; clé = version de Robolectric du catalogue | push `develop` / `main` | tous les runs |
| Cache de configuration Gradle | graphe de tâches | push `develop` / `main`, **seulement si** le secret `GRADLE_ENCRYPTION_KEY` existe | tous les runs |

**Étape facultative pour le porteur** (gain ~20-40 s par run) : créer le secret de dépôt `GRADLE_ENCRYPTION_KEY` (Settings > Secrets and variables > Actions), valeur générée localement par `openssl rand -base64 16`. Sans ce secret, tout fonctionne, seul le cache de configuration n'est pas conservé.

Fournisseur de cache : `setup-gradle` v6 utilise par défaut le fournisseur « enhanced » (propriétaire, gratuit pour les dépôts publics, « Free Preview » pour les dépôts privés). Si ces conditions changent, passer `cache-provider: basic` (open source, entrées plus grosses, sans nettoyage).

### Artefacts : durée de conservation et quota (ticket 108)
Le stockage des artefacts du dépôt est plafonné (quota du compte GitHub). Sans réglage, GitHub garde chaque artefact 90 jours : le 07/12/2026, 464 artefacts (≈ 3,6 Go) avaient atteint le quota et la CI de la PR #141 a échoué à l'envoi des artefacts (*Artifact storage quota has been hit*).

| Artefact | Workflow | Conservation | Usage |
|---|---|---|---|
| `app-debug-apk` (seulement sur lancement à la demande, ticket 118) | `ci.yml` | **3 jours** | installer une branche sur un téléphone sans Android Studio |
| `rapports` (lint, tests ; seulement si échec, ticket 118) | `ci.yml` | **7 jours** | lire un échec pendant la revue |
| `rapports-r8` (rapport BUG-195, mapping ; seulement si échec) | `ci.yml` | **7 jours** | diagnostiquer une release minifiée en échec |
| `kerozen-X.Y.Z-N-aab` | `release.yml` | **30 jours** | envoi dans la Play Console (archivé par le porteur) |
| `kerozen-X.Y.Z-N-mapping` | `release.yml` | **90 jours** | lire une trace de plantage (archivé par le porteur avec l'AAB) |
| `rapports-release` (seulement si échec) | `release.yml` | **14 jours** | diagnostiquer un run Release raté |

**Si le quota est de nouveau atteint** (étapes « Publier … » en échec avec *Artifact storage quota has been hit*) :
1. Lister les artefacts : `gh api --paginate repos/hzecreation-ai/fuel-app/actions/artifacts --jq '.artifacts[] | [.id, .name, .size_in_bytes, .created_at, .workflow_run.head_branch] | @tsv'`.
2. Supprimer ceux des PR déjà fusionnées (APK debug, rapports), un par un : `gh api -X DELETE repos/hzecreation-ai/fuel-app/actions/artifacts/<id>` (API `DELETE /repos/{owner}/{repo}/actions/artifacts/{id}`). Garder les AAB et mappings non encore archivés. Action destructive : avec l'accord du porteur.
3. Relancer la CI de la PR (*Re-run failed jobs*). GitHub ne recalcule le quota que toutes les **6 à 12 h** : une relance immédiate peut encore échouer ; attendre et relancer.

Depuis le 07/12/2026 (décision du porteur), les deux étapes « Publier … » de `ci.yml` ont `continue-on-error: true` : un envoi refusé n’empêche plus une CI verte (les vérifications, les tests et la release minifiée restent bloquants). Dans ce cas, l’étape apparaît en orange dans le détail du job et l’APK n’est pas téléchargeable : le reconstruire en local si besoin.

### Réglages Gradle (`gradle.properties`, modules)
- `org.gradle.parallel`, `org.gradle.caching`, `org.gradle.configuration-cache` : activés.
- Démon Gradle `-Xmx4g -XX:+UseParallelGC` (lint s'exécute dans le démon) ; démon Kotlin plafonné à `-Xmx2g` (sinon il hérite des 4 Go du démon Gradle, soit 8 Go cumulés sur un runner de 7 à 16 Go).
- `:app` : tests Robolectric répartis sur `cœurs / 2` JVM (entre 1 et 4). Sur un runner 2 cœurs, 1 seule JVM (inchangé) ; en local (24 cœurs) `:app:testDebugUnitTest` passe de 46 s à 34 s. Non appliqué à `:data` (aucun gain mesuré : 14 s dans les deux cas).
- L'étape « Ressources du runner » affiche `nproc` et `free -h` pour interpréter les durées.

### Mesures avant optimisation (30/11/2026)
Runs PR de 10 à 15 min : 037 (11 min 14 s), BUG-033 (11 min 15 s), 035 (14 min 52 s), et une PR **docs seules** (tickets 034-035) : 13 min 26 s.

Détail du run 46459330886 (PR 037, 11 min 14 s) :

| Phase | Durée | Remarque |
|---|---|---|
| Mise en place (checkout, JDK, setup-gradle, plateforme 36) | 11 s | négligeable |
| Téléchargement de Gradle + démarrage du démon | 7 s | |
| Configuration (« Calculating task graph ») | **2 min 04 s** | résolution et téléchargement des plugins et dépendances, à froid |
| Spotless | ~20 s | dont téléchargement de ktlint |
| Compilation + lint (entrelacés) | **5 min 15 s** | dont ~3 min 20 s d'analyse lint (9 tâches `lintAnalyze*` : main, unitTest, androidTest × app/data/network) |
| Tests unitaires | **2 min** (app), 1 min (data), 30 s (engine) | en parallèle entre modules ; app 654 tests / 97 s cumulés, engine 316 / 40 s, data 111 / 37 s, network 52 / 1 s ; 1re classe Robolectric : 21 s (app), 28 s (data) = démarrage + téléchargement des jars Android |
| Assemblage APK | **2 min 10 s** | surtout dex/desugaring des bibliothèques externes (`mergeExtDexDebug`, `bundleLibRuntimeToDir*`, `mergeLibDexDebug`) |
| Artefacts | 6 s | |

**Cause principale** : le cache Gradle n'était **jamais écrit**. `setup-gradle` n'écrit que sur la branche par défaut (`main`), et la CI ne tournait sur push que pour `main`, où rien n'a encore été poussé. Résultat dans chaque run : « Gradle User Home cache not found », « 0 restored, 0 saved », 0 cache dans le dépôt. Chaque run repartait à froid : téléchargement de toutes les dépendances, transformations d'AAR recalculées, aucun résultat de tâche réutilisé (le build cache Gradle était activé mais vide), jars Robolectric retéléchargés.

Points vérifiés sans problème : pas de double exécution (`lint` = `lintDebug` seul, `test` = `testDebugUnitTest` seul avec AGP 9, `assembleDebug` réutilise les classes compilées) ; mise en place du runner rapide.

### Changements (branche `ci/acceleration-pipeline`)
1. Push sur `develop` déclenche la CI ; cache écrit sur push `main`/`develop`, lu par les PR (`cache-read-only` explicite).
2. Cache des jars Robolectric (clé = version de Robolectric ; restauré partout, sauvegardé seulement sur push `develop`/`main`).
3. Cache de configuration conservé si le secret `GRADLE_ENCRYPTION_KEY` existe.
4. PR/push « docs seules » ignorés (`paths-ignore`).
5. Annulation des runs obsolètes limitée aux PR (les runs `develop`/`main` vont au bout pour écrire le cache).
6. Démon Kotlin plafonné à 2 Go, ParallelGC ; tests `:app` sur plusieurs JVM selon les cœurs.

Couverture inchangée : toutes les tâches (`spotlessCheck lint test assembleDebug`) restent lancées sur chaque PR de code ; seules les tâches dont les entrées n'ont pas changé sont reprises du cache (même résultat garanti par Gradle).

### Gain attendu (à confirmer sur les prochains runs)
- Premier run après merge de cette branche sur `develop` : toujours à froid (~11 min), il remplit le cache.
- PR suivantes : configuration ~20-40 s au lieu de 2 min ; dex des bibliothèques repris du cache (~1,5 min gagnée) ; modules inchangés (souvent `engine`, `network`, `data`) : compilation, lint et tests repris du build cache ; plus de téléchargement Robolectric. **Estimation : 4 à 6 min** pour une PR qui ne touche que `:app`, 6 à 8 min si `engine` change (tout l'aval est recompilé). PR docs seules : 0 min.
- Coût : un run supplémentaire par merge sur `develop` (~5-7 min de minutes Actions, dépôt privé).

### Pistes non retenues pour l'instant
- **Découper en jobs parallèles** (vérifs statiques / tests / assemblage) — *ticket 118 : seule la release R8 est passée dans un job parallèle, voir ci-dessous* : chaque job repaie la mise en place, la configuration et la compilation de `:app` ; sur un dépôt privé, cela double ou triple les minutes facturées pour un gain de temps réel incertain sur des runners 2 cœurs. À réévaluer une fois le cache en place, si le lint reste le chemin critique.
- **Réduire le lint** (ignorer les sources de test) : écarté, ce serait réduire la couverture.

### Ticket 118 (08/12/2026) : CI plus rapide et plus économe
Contexte : le 08/12/2026, le quota gratuit du mois (minutes Actions et 0,5 Go de stockage) est épuisé ; les runs ne démarrent plus (« recent account payments have failed or your spending limit needs to be increased »), la PR #155 est bloquée. Détail des mesures et des causes : `docs/tickets/118-ci-plus-rapide.md`.

**Où passait le temps** (run 48148417466, PR 084-c, 20 min ; runner privé **2 cœurs, 7,7 Go**) :

| Étape | Durée |
|---|---|
| Mise en place (checkout, JDK, restauration des caches, plateforme 36) | 31 s |
| `spotlessCheck lint test assembleDebug` | **14 min 34 s** |
| — dont démarrage + configuration (pas de cache de configuration) | 25 s |
| — dont compilation du code (engine, network, data, app), Spotless en parallèle | ~3 min 45 s |
| — dont Android Lint (data, network, app ; sources main, test, androidTest) | ~5 min (app seule ~3 min 20 s) |
| — dont compilation des tests app puis tests Robolectric app (1 JVM sur 2 cœurs) | ~1 min + **~4 min 25 s** |
| — dont APK debug (dex, empaquetage) | ~45 s |
| `:app:assembleRelease` (étape lancée **après** la précédente) | **5 min 19 s** (de 4 min 38 s à 8 min 16 s selon les runs) |
| — dont compilation release + lint vital | ~1 min |
| — dont R8 (réduction, optimisation) | **~4 min** |
| Artefacts (APK debug ~50 Mo, rapports) | 5 s |

Depuis le 30/11 (11 min), la durée a doublé : étape R8 ajoutée au ticket 103 (+5 à 8 min), tests et lint de `:app` plus gros. Le cache Gradle marche (écrit sur `develop`, relu par les PR) mais aide peu : presque chaque PR touche `engine` ou `app`, donc compilation, lint et tests de l'aval sont à refaire. Pas de doublon de tâches : `lint` = `lintDebug`, `test` = `testDebugUnitTest` (AGP 9), `assembleRelease` ne relance ni tests ni lint complet.

**Changements** : filtre de chemins par job (`site/` enfin exclu : la PR #154, site seul, avait coûté 24 min) ; release R8 dans un job parallèle ; APK debug publié seulement à la demande ; rapports seulement en cas d'échec ; lancement manuel (`workflow_dispatch`). Aucune tâche Gradle ni aucun test retiré ; `gradle.properties` et `release.yml` inchangés.

**Gain attendu** (à confirmer sur les premiers runs) :
- PR de code : attente de **20-25 min → ~15-16 min** (le job `build` devient le chemin critique ; `release-r8` ~7-9 min à côté). Minutes facturées (dépôt privé) : **+2 à 3 min** par run (mise en place et configuration du second job, job de filtrage arrondi à 1 min) ; sans objet une fois le dépôt public (minutes gratuites sur les runners standard).
- PR « docs » ou « site » seuls : ~15 s au lieu de 0 (docs) ou 24 min (site).
- Stockage d'artefacts : l'APK debug (~50 Mo × chaque run × 7 jours, soit plusieurs Go en continu pour un quota de 0,5 Go) disparaît des runs automatiques ; ne restent que les rapports des runs en échec.
- Dépôt public : runners **4 cœurs / 16 Go** au lieu de 2 / 7 Go ; les tests Robolectric de `:app` passent alors sur 2 JVM (`maxParallelForks` = cœurs / 2). Estimation : job `build` ~9-11 min.

Caches Actions : 10,4 Go au 08/12 (70 entrées, surtout des copies successives des transformations et du build cache de `develop`). Ils ne comptent pas dans les 0,5 Go (allocation séparée de 10 Go par dépôt, entrées les plus anciennes évincées automatiquement) ; le second job ajoute ses propres entrées.

**Non fait (décision à prendre)** :
- Ne plus analyser les sources de test au lint (`ignoreTestSources`) : ~1 à 1,5 min ; réduit le contrôle du code de test.
- Lancer la release R8 seulement sur `develop` et pas sur les PR : ~5 à 8 min de minutes par PR ; contraire au ticket 103 (attraper une règle R8 manquante avant la fusion).
- Retirer `lintVitalRelease` du job R8 : moins d'1 min, hors du chemin critique depuis la mise en parallèle.
- Secret `GRADLE_ENCRYPTION_KEY` (porteur) : toujours absent ; ~20-30 s par job (cache de configuration).
- Découper davantage (lint / tests dans des jobs séparés) : à réévaluer une fois le dépôt public, si `build` reste au-dessus de 10 min.

## Site Kerozen (ticket 122)

Le site statique `site/` (contenu : `docs/site.md`) est en ligne sur **https://kerozen.pages.dev**. La politique de confidentialité déclarée dans la Play Console est https://kerozen.pages.dev/confidentialite (ticket 120) : une modification fusionnée mais non publiée laisserait un texte périmé en ligne.

### Hébergement et publication
- **Cloudflare Pages**, projet `kerozen`, relié au dépôt GitHub par l'**intégration Git** de Cloudflare. Aucun secret Cloudflare côté GitHub, aucun deploy hook, aucun jeton.
- **Pousser sur `develop` un commit qui touche `site/` publie le site** (en pratique : la fusion d'une PR). C'est une action visible de l'extérieur : accord du porteur, comme pour toute fusion.
- Réglages du projet (Cloudflare > Workers & Pages > kerozen > Settings > Build), à ne pas modifier sans raison :

| Réglage | Valeur |
|---|---|
| Branche de production | `develop` |
| Déploiements automatiques | activés |
| Framework preset / commande de build | None / vide |
| Dossier de sortie (Build output directory) | `site` |
| **Build watch paths** | **Include = `site/*`**, Exclude vide (le `*` couvre aussi les sous-dossiers) |
| Previews (branches autres que `develop`) | None |
| Deploy hooks | aucun |

- **Historique** : jusqu'au 10/12/2026, l'Include des build watch paths était **vide**, ce que Cloudflare comprend comme « ne surveiller aucun chemin » : chaque push était « skipped » (journal limité à « Starting build... ») et seul un « Retry deployment » publiait. Le 10/12/2026, avec l'accord du porteur, l'Include a été réglé sur `site/*` (Exclude laissé vide, rien d'autre changé). Analyse complète : ticket 122.
- **Comportement attendu** :
  - push sur `develop` qui touche `site/` : ligne « Production … Success » sans action manuelle ;
  - push qui ne touche pas `site/` : ligne « skipped », c'est **normal** (pas de build inutile) ;
  - exception documentée par Cloudflare : un push de **20 commits ou plus** (ou 0 fichier, ou 3000 fichiers ou plus) est construit malgré le filtre ; sans effet, le contenu est le même.
- Marqueurs à ne jamais mettre dans le message du commit de tête d'un push qui touche `site/` : `[CI Skip]`, `[Skip CI]`, `[CF-Pages-Skip]` (et variantes avec tiret) : Cloudflare sauterait le build.

### Contrôle automatique : workflow « Site publié »
- Fichiers : `.github/workflows/site-verification.yml`, script `scripts/verify-site.sh`.
- Déclenchement : push sur `develop` qui touche `site/**` (ou le script, ou le workflow), et à la demande (Actions > Site publié > *Run workflow*, branche `develop`).
- Ce qu'il fait : pour chaque fichier suivi de `site/`, compare l'empreinte SHA-256 du fichier du commit à celle du fichier servi par kerozen.pages.dev, en suivant les adresses de Pages : `index.html` sur `/`, `x.html` sur `/x` (sans extension), `404.html` sur une adresse inexistante (statut 404 attendu), le reste tel quel. `_headers` et `_redirects` sont exclus (lus par Cloudflare, non servis). Les noms avec espaces ou accents sont encodés dans l'adresse (`%20`, `%C3%A9`…). Un paramètre `?v=<sha>-<n° d'essai>` contourne les caches. Réessaie toutes les 30 s pendant **10 min** au plus, puis échoue en listant les fichiers en écart.
- Sécurité : `permissions: contents: read`, aucun secret, `actions/checkout` épinglé par SHA, ne déploie rien.
- Lancer en local (depuis la racine du dépôt, Git Bash) : `MAX_WAIT_SECONDS=0 scripts/verify-site.sh` (un seul essai) compare le site en ligne à la copie de travail de `site/`.
- Indépendant de la CI : une PR qui ne change que `site/` saute la construction de l'appli dans `ci.yml` (job `changes`) ; le contrôle du site tourne, lui, après la fusion sur `develop`. Une modification du script ou du workflow (sous `scripts/` ou `.github/`) déclenche en revanche la construction complète de l'appli, comme tout fichier hors `docs/` et `site/` (règle du ticket 118, conservée).

### Si l'e-mail d'échec « Site publié » arrive
1. Ouvrir le run en échec (lien de l'e-mail) : le résumé liste les fichiers en écart.
2. Cloudflare > Workers & Pages > **kerozen** > **Deployments** : regarder la ligne du commit indiqué.
   - « skipped » : vérifier Settings > Build > **Build watch paths** (Include doit valoir `site/*`) et l'absence de marqueur `[CI Skip]`/`[CF-Pages-Skip]` dans le message du commit.
   - en échec ou bloqué : lire le journal de la ligne.
3. **Contournement immédiat** : menu « … » de la ligne du commit > **Retry deployment**, attendre « Success ».
4. Relancer le contrôle : GitHub > Actions > Site publié > *Run workflow* (branche `develop`). Il doit passer au vert.
5. Si le problème revient à chaque push malgré `site/*` : prévenir l'équipe ; repli prévu au ticket 122 (option b, deploy hook appelé par GitHub Actions, secret à créer par le porteur).

## Publication (ticket 021)

Principe : le dépôt **prépare** (build signé reproductible, workflow manuel, procédure) ; le **porteur exécute** toutes les étapes sensibles (compte, paiement, clé, secrets, envoi dans la Play Console). Aucun envoi automatique vers le Play Store : un éventuel envoi automatisé (API Play Developer) ne sera ajouté qu'avec l'accord explicite du porteur.

### Fichiers concernés
| Fichier | Rôle |
|---|---|
| `app/build.gradle.kts` | `applicationId = "com.hze.kerozen"` (debug : suffixe `.debug`, nom « Kerozen dev ») ; versions lues dans les propriétés `kerozen.versionCode` / `kerozen.versionName` ; `signingConfigs.release` créé **seulement** si les 4 valeurs de signature sont fournies (erreur claire si une partie seulement l'est) |
| `gradle.properties` | valeurs de version du dépôt (`kerozen.versionCode`, `kerozen.versionName`) |
| `.github/workflows/release.yml` | workflow **manuel** : vérifie, teste, construit l'AAB signé, le publie en artefact du run avec son `mapping.txt` |
| `app/proguard-rules.pro`, `data/consumer-rules.pro`, `network/consumer-rules.pro` | règles R8 de la release (ticket 103, section « R8 ») |
| `.gitignore` | exclut `*.jks`, `*.keystore`, `keystore.properties`, `signing.properties`, `*.p12`, `*.pem`, `.env*`, `*.aab`, `*.apk` |

### Versions
- **`versionName`** : SemVer `MAJEUR.MINEUR.CORRECTIF` (`docs/git-workflow.md`) ; versions de test `0.x.y`, MVP `1.0.0`. Un suffixe `-xxx` est accepté (ex. `0.2.0-rc.1`) mais à éviter sur le Play Store.
- **`versionCode`** : entier qui **augmente de 1 à chaque AAB envoyé à la Play Console**, quelle que soit la piste, et n'est **jamais réutilisé** (la Play Console refuse un code déjà envoyé, même supprimé ou rejeté). Maximum 2 100 000 000. Premier envoi : `1`.
- **Où les changer** : sur la branche `release/X.Y.Z` (ou `hotfix/X.Y.Z`), dans `gradle.properties`, commit « Version X.Y.Z (versionCode N) ». Le tag `vX.Y.Z` désigne donc exactement ce qui a été construit.
- **Surcharge** (exception) : `-Pkerozen.versionCode=N -Pkerozen.versionName=X.Y.Z` en local, ou les entrées `version_code` / `version_name` du workflow (vides = valeurs de `gradle.properties`). Cas d'usage : renvoyer le même code avec un `versionCode` plus grand après un envoi raté. Reporter ensuite la valeur dans `gradle.properties` pour que le suivant parte du bon numéro.
- Valeurs invalides (code non entier ou hors bornes, nom non SemVer) : le build échoue dès la configuration avec un message explicite.
- Release minifiée par R8 (`isMinifyEnabled = true`, `isShrinkResources = true`, ticket 103) : voir « R8 : réduction du code en release ».

### Signature : variables attendues
Le build lit chaque valeur d'abord dans une variable d'environnement, sinon dans une propriété Gradle :

| Variable d'environnement | Propriété Gradle (alternative locale) | Contenu |
|---|---|---|
| `KEROZEN_KEYSTORE_PATH` | `kerozen.signing.storeFile` | chemin du fichier `.jks` (hors dépôt) |
| `KEROZEN_KEYSTORE_PASSWORD` | `kerozen.signing.storePassword` | mot de passe du keystore |
| `KEROZEN_KEY_ALIAS` | `kerozen.signing.keyAlias` | alias de la clé (`kerozen-upload`) |
| `KEROZEN_KEY_PASSWORD` | `kerozen.signing.keyPassword` | mot de passe de la clé (identique à celui du keystore pour un keystore PKCS12) |

- **Aucune** valeur : `bundleRelease` produit un AAB **non signé** (inutilisable sur la Play Console, mais le build local et la CI restent verts).
- **Toutes** les valeurs : AAB signé avec la clé d'upload.
- **Une partie** seulement : échec immédiat, avec la liste des valeurs manquantes.
- En local, ne jamais mettre les mots de passe dans `gradle.properties` du dépôt ni sur la ligne de commande (historique du shell) ; si besoin, `~/.gradle/gradle.properties` (hors dépôt) ou des variables d'environnement de session. Construire alors avec `./gradlew --no-configuration-cache :app:bundleRelease` : sinon le cache de configuration (activé dans le projet) conserve les mots de passe, chiffrés, dans `.gradle/configuration-cache`.
- Vérifié le 04/12/2026 avec une clé jetable (supprimée) : sans clé, `:app:bundleRelease` réussit et produit `app/build/outputs/bundle/release/app-release.aab` **non signé** (`jarsigner -verify` : « jar is unsigned ») ; avec les 4 variables, AAB signé (« jar verified »), `applicationId` `com.hze.kerozen` et `versionName` passé en `-P` présents dans le manifeste ; une seule variable fournie ou une version invalide : échec à la configuration avec le message attendu.

### Secrets GitHub attendus par `release.yml`
Settings > Secrets and variables > Actions > **Repository secrets** :

| Secret | Valeur |
|---|---|
| `KEROZEN_UPLOAD_KEYSTORE_BASE64` | le fichier `kerozen-upload.jks` encodé en base64, sur une seule ligne |
| `KEROZEN_UPLOAD_KEYSTORE_PASSWORD` | mot de passe du keystore |
| `KEROZEN_UPLOAD_KEY_ALIAS` | `kerozen-upload` |
| `KEROZEN_UPLOAD_KEY_PASSWORD` | mot de passe de la clé (= celui du keystore en PKCS12) |
| `INTERVALS_CLIENT_ID` | identifiant client OAuth Intervals.icu de Kerozen (`2181`, ADR 008) : pas un secret au sens strict, mais sans lui le build release échoue (plan B : `-Pintervals.disabled=true`) |

Le workflow échoue avec la liste des secrets manquants s'il en manque un. Le keystore est recréé dans le dossier temporaire du runner, jamais dans le dépôt, et supprimé en fin de job ; le build signé tourne sans cache de configuration Gradle (qui garderait les mots de passe sur le disque du runner) et sans écrire dans les caches partagés.

### Procédure pas à pas
**1. Créer la clé d'upload** (porteur, une seule fois, sur son PC, **hors du dossier du dépôt**). Avec le `keytool` du JDK d'Android Studio, dans Git Bash :
```bash
mkdir -p ~/kerozen-signing && cd ~/kerozen-signing
"/c/Program Files/Android/Android Studio/jbr/bin/keytool" -genkeypair -v \
  -keystore kerozen-upload.jks -storetype PKCS12 \
  -alias kerozen-upload -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Kerozen upload"
```
`keytool` demande le mot de passe (deux fois) : le choisir long, le noter dans un gestionnaire de mots de passe. Garder **deux copies** du `.jks` hors du PC (ex. clé USB + coffre chiffré). Avec Play App Signing, une clé d'upload perdue se remplace (demande au support Play), mais cela prend du temps.

**2. L'encoder en base64** (une ligne, sans retour) :
```bash
base64 -w 0 kerozen-upload.jks > kerozen-upload.jks.b64
```
(PowerShell : `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\kerozen-signing\kerozen-upload.jks")) | Set-Content -NoNewline kerozen-upload.jks.b64`.)

**3. Créer les 4 secrets GitHub** (tableau ci-dessus), par l'interface web (coller le contenu du `.b64`) ou avec `gh` :
```bash
gh secret set KEROZEN_UPLOAD_KEYSTORE_BASE64 --repo hzecreation-ai/fuel-app < kerozen-upload.jks.b64
gh secret set KEROZEN_UPLOAD_KEYSTORE_PASSWORD --repo hzecreation-ai/fuel-app   # saisie masquée
gh secret set KEROZEN_UPLOAD_KEY_ALIAS --repo hzecreation-ai/fuel-app --body kerozen-upload
gh secret set KEROZEN_UPLOAD_KEY_PASSWORD --repo hzecreation-ai/fuel-app        # saisie masquée
```
En PowerShell, la redirection `<` n'existe pas : `gh secret set KEROZEN_UPLOAD_KEYSTORE_BASE64 --repo hzecreation-ai/fuel-app --body (Get-Content -Raw kerozen-upload.jks.b64)` (éviter le tube `|` : PowerShell 5.1 peut y ajouter un retour à la ligne CRLF, que le décodage du workflow refuserait). Si `gh` ne propose pas la saisie masquée dans le terminal, passer par l'interface web.

Puis supprimer `kerozen-upload.jks.b64` (`rm kerozen-upload.jks.b64`, PowerShell : `Remove-Item kerozen-upload.jks.b64`).

**4. Lancer le workflow** : GitHub > Actions > **Release** > *Run workflow* ; choisir la branche `release/X.Y.Z` (ou le tag `vX.Y.Z`) ; laisser les versions vides pour reprendre `gradle.properties`. En ligne de commande : `gh workflow run release.yml --repo hzecreation-ai/fuel-app --ref release/X.Y.Z`. Durée : ~10-15 min (mêmes vérifications que la CI, puis l'AAB).

Le bouton *Run workflow* (et `gh workflow run`) n'existe que lorsque `release.yml` est présent sur la branche par défaut (`main`) : le premier lancement suit donc la première fusion d'une release dans `main` (ordre de la liste « Actions réservées au porteur »).

**5. Récupérer l'AAB** : page du run > *Artifacts* > `kerozen-X.Y.Z-N-aab` (zip contenant `kerozen-X.Y.Z-N.aab`), ou `gh run download <id> --repo hzecreation-ai/fuel-app`. Conservé 30 jours. L'artefact `kerozen-X.Y.Z-N-mapping` (`mapping.txt`, 90 jours) est à **archiver avec l'AAB** (voir « R8 »). Le résumé du run affiche la version, le commit et l'empreinte **SHA-256 du certificat d'upload**.

Vérification locale facultative de la signature : `jarsigner -verify kerozen-X.Y.Z-N.aab` (« jar verified »).

**6. Premier envoi dans la Play Console** (porteur) :
1. Créer l'appli (nom « Kerozen », langue par défaut français, appli gratuite).
2. **Tester et publier > Tests > Test fermé** : créer une piste (ou utiliser « Alpha »), créer une liste de testeurs (adresses Gmail ou Google Groupe), puis *Créer une release* et déposer l'AAB.
3. **Play App Signing** : au premier dépôt, accepter « Signature de l'appli par Google Play » (clé générée et gardée par Google). La clé `kerozen-upload` devient la **clé d'importation** ; vérifier que son empreinte SHA-256 (Intégrité de l'appli > Signature de l'appli) est celle affichée dans le résumé du run.
4. Notes de version (FR), enregistrer, *Examiner la release*, corriger les avertissements, puis l'envoyer en examen. L'identifiant `com.hze.kerozen` est **définitivement figé** à ce premier dépôt.
5. Les testeurs acceptent l'invitation (lien d'adhésion de la piste) puis installent depuis le Play Store.

**7. Envois suivants** : `versionCode` +1 sur la branche `release/…` ou `hotfix/…`, workflow, dépôt de l'AAB dans la même piste.

### Règle des 12 testeurs / 14 jours
Pour un **compte développeur personnel créé récemment** (cas du porteur), l'accès à la production n'est possible qu'après un **test fermé avec au moins 12 testeurs inscrits (opt-in) pendant au moins 14 jours consécutifs**, puis une demande d'accès à la production dans la Play Console (questionnaire sur le test). Les testeurs doivent rester inscrits pendant les 14 jours ; prévoir une marge (15-20 personnes). Règle et seuils à revérifier au moment de la demande : https://support.google.com/googleplay/android-developer/answer/14151465

### Passer de « Fuel » (`app.fuel`) à « Kerozen » (`com.hze.kerozen`) sur le téléphone
Changer l'`applicationId` fait de Kerozen une **autre appli** pour Android : l'ancienne « Fuel » reste installée à côté, et **ses données ne passent pas** toutes seules (base, profil, produits, historique, réglages, autorisations, connexion Intervals.icu). Le chemin de reprise existe (ticket 017, format `app.fuel.backup` inchangé, donc compatible) :

1. Dans **Fuel** : Réglages › Mes données › **Exporter** → enregistrer `fuel-export-AAAAMMJJ.json` dans un dossier accessible (Téléchargements, Drive…). Vérifier qu'aucune séance n'est en cours.
2. Installer **Kerozen** depuis la piste de test du Play Store (ou **Kerozen dev** par `./gradlew :app:installDebug` : même procédure, appli distincte).
3. Dans Kerozen : faire l'accueil (profil minimal, il sera remplacé), puis Réglages › Mes données › **Importer un fichier** → choisir le fichier → confirmer le remplacement. Le message donne le nombre de produits, modèles et séances importés : comparer avec Fuel.
4. Refaire ce qui n'est **jamais exporté** (par conception) : se **reconnecter à Intervals.icu** (Réglages › Intervals.icu › Se connecter, OAuth), redonner les autorisations (notifications, alarmes exactes, optimisation de batterie, position si utilisée).
5. Vérifier une séance de l'historique et la liste des produits, puis désinstaller Fuel.

**Build debug et version Play côte à côte** (décision du porteur, 04/12/2026) : le build debug a l'identifiant `com.hze.kerozen.debug` (`applicationIdSuffix = ".debug"`) et s'affiche « **Kerozen dev** » (`app/src/debug/res/values/strings.xml`). Sur le téléphone, ce sont **deux applis distinctes** : deux icônes, deux jeux de **données séparés** (base, profil, réglages, connexion Intervals.icu, autorisations, rappels), aucune ne met à jour l'autre ; installer l'une ne touche jamais aux données de l'autre. Pour recopier des données de l'une vers l'autre : export / import (procédure ci-dessus). `installDebug` met à jour « Kerozen dev » ; la version Play se met à jour par le Play Store.

Commandes `adb` : utiliser le paquet de l'appli visée (`com.hze.kerozen.debug` ou `com.hze.kerozen`), l'activité restant `app.fuel.MainActivity` (ex. `adb shell am start -n com.hze.kerozen.debug/app.fuel.MainActivity`). `scripts/cold-start.sh` vise `com.hze.kerozen.debug` par défaut ; les protocoles du ticket 020 qui citent `app.fuel` sont à lire avec le nouveau paquet.

### Actions réservées au porteur (dans l'ordre)
Aucun agent ne les fait à sa place : ni compte, ni paiement, ni mot de passe, ni clé, ni envoi.
1. **Compte Play Console** (en cours de création) : compte développeur **personnel**, frais d'inscription uniques (25 USD), **vérification d'identité** (pièce d'identité, adresse), vérification du téléphone et de l'accès à un appareil Android (appli Play Console).
2. **Clé d'upload** : la créer (étape 1), la sauvegarder (deux copies hors PC), noter le mot de passe.
3. **Secrets GitHub** : les 4 secrets de signature (étapes 2-3) et `INTERVALS_CLIENT_ID`, puis supprimer le fichier base64.
4. **Accord de publication** : choisir la version, fusionner `release/X.Y.Z` dans `main` et taguer (tech lead, après accord), lancer le workflow Release (étape 4).
5. **Créer l'appli** dans la Play Console et la **fiche du store** : nom « Kerozen », description courte et longue, icône 512 × 512, image de présentation 1024 × 500, au moins 2 captures d'écran, catégorie (Santé et remise en forme), e-mail de contact.
6. **Politique de confidentialité** : publiée le 04/12/2026 sur https://sites.google.com/view/kerozen-confidentialite (source : `docs/publication/politique-de-confidentialite.md` ; données locales ; seuls appels sortants : Open-Meteo avec position arrondie, Intervals.icu par connexion OAuth en lecture du calendrier ; suppression totale dans Réglages). À renseigner dans la Play Console.
   - *Note du 09/12/2026 (ticket 120, décision du porteur)* : l'adresse de référence est désormais https://kerozen.pages.dev/confidentialite (site Kerozen, Cloudflare Pages), déclarée dans la Play Console et ouverte par l'appli (« À propos »). La page Google Sites reste en ligne comme copie (anciennes versions de l'appli, Intervals.icu) ; toute modification du texte est reportée aux deux endroits le même jour.
7. **Contenu de l'appli** (Règles > Contenu de l'appli) :
   - **Sécurité des données** : position approximative collectée, éphémère, facultative, pour la météo, non partagée (voir la note du ticket 011 dans la fiche 021) ; aucune autre donnée collectée ; chiffrement en transit (HTTPS) ; suppression possible dans l'appli.
   - **Service de premier plan** : déclarer le type `specialUse` (rappels de ravitaillement pendant la séance, chrono et prochaine prise écran éteint), avec une **vidéo** (lien YouTube non répertorié, par ex.) montrant le démarrage d'une séance, la notification persistante et un rappel.
   - **Alarmes exactes** (`SCHEDULE_EXACT_ALARM`) : justifier l'usage (rappels de prise à l'heure prévue, autorisation demandée à l'utilisateur) si la Play Console le demande.
   - **Classification du contenu** (questionnaire IARC).
   - **Public cible** : adultes (18 ans et plus) uniquement ; appli non destinée aux enfants.
   - Annonces : « pas de publicité » ; accès à l'appli : pas de connexion requise (préciser que la connexion Intervals.icu est facultative).
8. **Logo Intervals.icu** : gardé (décision du porteur, 04/12/2026 : intégration autorisée par la connexion OAuth, voir `docs/publication/intervals-icu-marque.md`). **Visibilité publique** de l'appli OAuth Kerozen (client 2181) : inutile pour les utilisateurs. N'importe qui peut se connecter par la page de consentement ; la rendre publique la montre seulement dans la liste des applis d'Intervals.icu (réponse de l'éditeur sur son forum, 14/12/2026). Logo Kerozen ajouté à la fiche OAuth le 14/12/2026.
9. **Test fermé** : liste de testeurs, dépôt de l'AAB (étape 6), acceptation de Play App Signing, envoi en examen.
10. **Production** (plus tard) : après 12 testeurs × 14 jours, demande d'accès à la production, puis release de production, avec l'accord du porteur à chaque étape.

### R8 : réduction du code en release (ticket 103)
Décision du porteur (04/12/2026). En **release seulement** (le debug n'est pas minifié) : R8 retire le code et les ressources inutilisés, optimise, et renomme classes et méthodes.

**Effet mesuré** (04/12/2026, versionCode 1) :

| | Sans R8 | Avec R8 |
|---|---|---|
| APK release (non signé) | 39,6 Mo (4 fichiers dex, 35,7 Mo) | 7,7 Mo (1 dex, 4,8 Mo) |
| AAB release | 15,0 Mo | 9,3 Mo, dont la table de correspondance `proguard.map` (64 Mo décompressée) |

L'AAB embarque la table de correspondance (`BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`) : la Play Console s'en sert seule pour rendre lisibles les plantages. Ce que téléchargent les testeurs suit la taille de l'APK, pas celle de l'AAB.

**Règles** (`app/proguard-rules.pro`, chacune commentée) :
- aucune règle « keep » globale : Room, kotlinx.serialization, Ktor, OkHttp, DataStore, Tink, Navigation et Compose apportent leurs propres règles (liste complète : `app/build/outputs/mapping/release/configuration.txt`) ;
- **enums passés en argument d'une route typée** (`Routes.kt`) : Navigation les retrouve par `Class.forName`, leur nom doit être gardé (`ProductType`, `Sport`). **Toute nouvelle route qui prend un enum doit ajouter son enum ici**, sinon la release plante dès l'accueil (constaté sur émulateur avant la règle). Garde-fou : le test JVM `RouteEnumKeepRulesTest` (`app/src/test/.../navigation/`, lancé par `testDebugUnitTest` et la CI) échoue si un enum des routes n'a pas sa règle ;
- numéros de ligne gardés (traces lisibles une fois retraduites) ;
- `data/consumer-rules.pro`, `network/consumer-rules.pro` : volontairement sans règle (un commentaire dit pourquoi).

**Garde-fou de la saisie de clé API** (ADR 008 § 5, ticket 103 CA4, BUG-195) : la tâche Gradle `:app:checkReleaseApiKeyEntryAbsent` (`app/build.gradle.kts`) lit le `mapping.txt` produit par R8 et **fait échouer la release** s'il contient le moindre cadre de code de `IntervalsSettingsKt.DevKeySection` ou `IntervalsSettingsViewModel.saveAndTest` (méthode gardée, **inlinée** dans une autre méthode, lambda `nom$…` ou classe interne). La section `ComposeStackTrace -> $$compose:` du mapping (table des clés de groupes Compose, sans code, qui cite `DevKeySection` même retirée) est ignorée. Elle tourne avant l'empaquetage : `assembleRelease` (CI) et `bundleRelease` (`release.yml`) la lancent toutes les deux ; compatible avec le cache de configuration et le cache de build. En cas d'échec, la liste des cadres trouvés est dans `app/build/reports/apiKeyEntry/release.txt`. Elle échoue aussi si une méthode visée n'est plus déclarée dans `app/src/main/kotlin` (renommage : mettre à jour la liste dans `app/build.gradle.kts`, sinon le contrôle deviendrait muet). Si la saisie de clé gagne du code dédié (nouvelle méthode), l'ajouter à la liste.
- Pourquoi plus de `-checkdiscard` : R8 ne le vérifie que sur les méthodes qui existent encore **après** optimisation ; une méthode atteignable mais inlinée dans son appelant (cas de `saveAndTest`, appelée par la référence `viewModel::saveAndTest`) compte comme « retirée » alors que son code est livré. Il ne protégeait donc l'écran que par chance (`DevKeySection` n'est pas inlinée aujourd'hui). Le contrôle du mapping couvre tous les cas : le garder en double n'apportait rien qu'une fausse assurance.
- `usage.txt` n'est **pas** une preuve d'absence : une méthode inlinée y figure aussi comme « retirée ».

**Fichiers produits** (`app/build/outputs/mapping/release/`, jamais commités : `build/` est ignoré) : `mapping.txt` (noms d'origine), `usage.txt` (code retiré ou inliné), `seeds.txt` (code gardé par une règle), `configuration.txt` (toutes les règles appliquées), `resources.txt` (ressources retirées).

**Lire une trace de plantage hors Play Console** (trace envoyée par un testeur, logcat) : prendre le `mapping.txt` **de la même version** (artefact `kerozen-X.Y.Z-N-mapping` du run Release, ou `proguard.map` extrait de l'AAB), puis :
```bash
"$LOCALAPPDATA/Android/Sdk/cmdline-tools/latest/bin/retrace.bat" mapping.txt trace.txt   # Windows (Git Bash)
```
(Linux/macOS : `$ANDROID_HOME/cmdline-tools/latest/bin/retrace`.)
L'artefact du run expire après 90 jours : le porteur archive le `mapping.txt` avec l'AAB de chaque version envoyée.

**Essayer la release minifiée sans clé d'upload** (émulateur, Git Bash) :
```bash
INTERVALS_CLIENT_ID=essai ./gradlew :app:assembleRelease
BT="$LOCALAPPDATA/Android/Sdk/build-tools/36.1.0"; OUT=app/build/outputs/apk/release
"$BT/zipalign" -f -p 4 $OUT/app-release-unsigned.apk $OUT/aligned.apk
"$BT/apksigner.bat" sign --ks ~/.android/debug.keystore --ks-pass pass:android --ks-key-alias androiddebugkey \
  --key-pass pass:android --out $OUT/kerozen-release-essai.apk $OUT/aligned.apk
adb install -r $OUT/kerozen-release-essai.apk
```
La clé de debug locale d'Android Studio (mot de passe public `android`) suffit pour un essai. L'APK obtenu a l'identifiant `com.hze.kerozen` : **ne pas l'installer sur un téléphone où la version du Play Store est présente** (signatures différentes : l'installation échoue, et désinstaller la version Play efface ses données). Avec l'identifiant factice, la connexion Intervals.icu échoue dans le navigateur : c'est attendu. Le plan B `-Pintervals.disabled=true` construit aussi, mais R8 y retire tout Intervals.icu : il ne vérifie donc pas le même code que la version publiée.

**CI** : l'étape « Construire la release minifiée (contrôle R8) » de `ci.yml` construit `:app:assembleRelease` sur chaque PR (identifiant factice `ci-r8-check`, pas le plan B, pour que R8 traite le code publié). Elle attrape une erreur de règle à la construction et le retour de la saisie de clé API (`checkReleaseApiKeyEntryAbsent`, voir plus haut), **pas** un plantage à l'exécution (l'enum d'une nouvelle route, par exemple) : celui-ci ne se voit qu'en lançant l'APK. Coût mesuré en local : R8 seul ~38 s sur 24 cœurs ; sur un runner GitHub (2 à 4 cœurs), estimation **+3 à 5 min** par run (compilation release des modules, puis R8), à confirmer sur les premiers runs.

### Points à trancher
- ~~**R8 (`isMinifyEnabled`)**~~ : **tranché** par le porteur le 04/12/2026, activé au ticket 103 (section « R8 »).
- **Coût de la release minifiée en CI** (ticket 103, CA8) : si les +3 à 5 min par PR pèsent sur le quota d'Actions, la limiter aux push sur `develop`/`main` (condition `if: github.event_name == 'push'` sur l'étape).
- ~~`applicationIdSuffix` pour le debug~~ : **tranché** par le porteur le 04/12/2026, appliqué (voir « Build debug et version Play côte à côte »).

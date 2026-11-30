# Build, CI et déploiement

> Document tenu par le devops. Les sections « Build release signé » et « Publication Play Console » seront complétées avec le ticket 021 (test fermé Play Store) ; comptes, clés et mots de passe restent gérés par le porteur uniquement.

## Builder et tester en local

Prérequis : JDK 21 (celui d'Android Studio convient : `export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`), SDK Android avec la plateforme 36 (`local.properties` avec `sdk.dir`, non versionné).

```bash
./gradlew spotlessCheck lint test assembleDebug   # exactement ce que lance la CI
./gradlew spotlessApply                           # corrige la mise en forme
./gradlew :app:installDebug                       # installe l'APK debug sur le téléphone branché (débogage USB)
```

Captures d'écran des tests Robolectric (`*CaptureTest`) : désactivées par défaut, activées en définissant `FUEL_CAPTURES_DIR` (dossier de sortie des PNG).

## Intégration continue (GitHub Actions)

Fichier : `.github/workflows/ci.yml`. Un seul job `build` sur `ubuntu-latest` : `./gradlew spotlessCheck lint test assembleDebug`, puis publication de l'APK debug et des rapports (lint, tests) en artefacts.

### Déclenchement
- **Pull request** : à chaque push, sauf si la PR ne touche que `docs/**` ou des fichiers `*.md`. Un nouveau push annule le run en cours de la même PR.
- **Push sur `develop` et `main`** (en pratique : le merge d'une PR). Ces runs ne sont pas annulés : ce sont eux qui **écrivent le cache** relu par les PR.
- Aucun check n'est obligatoire sur le dépôt aujourd'hui. Si une protection de branche exige un jour le check `build`, une PR « docs seules » resterait bloquée en attente : ajouter alors un workflow léger `ci-docs.yml` (déclenché par `pull_request` avec `paths: [docs/**, "**.md"]`, un job nommé `build` qui ne fait que `echo ok`).

### Caches
| Cache | Contenu | Écrit par | Lu par |
|---|---|---|---|
| `gradle/actions/setup-gradle` | Gradle User Home : distribution Gradle, dépendances, transformations d'AAR (dex, desugaring), build cache local | push `develop` / `main` | tous les runs (une PR lit les caches de sa branche cible et de `main`) |
| `actions/cache/restore` + `save` `robolectric-<version>` | jars Android de Robolectric (`~/.m2/repository/org/robolectric`, ~200 Mo pour l'API 36), téléchargés hors de Gradle ; clé = version de Robolectric du catalogue | push `develop` / `main` | tous les runs |
| Cache de configuration Gradle | graphe de tâches | push `develop` / `main`, **seulement si** le secret `GRADLE_ENCRYPTION_KEY` existe | tous les runs |

**Étape facultative pour le porteur** (gain ~20-40 s par run) : créer le secret de dépôt `GRADLE_ENCRYPTION_KEY` (Settings > Secrets and variables > Actions), valeur générée localement par `openssl rand -base64 16`. Sans ce secret, tout fonctionne, seul le cache de configuration n'est pas conservé.

Fournisseur de cache : `setup-gradle` v6 utilise par défaut le fournisseur « enhanced » (propriétaire, gratuit pour les dépôts publics, « Free Preview » pour les dépôts privés). Si ces conditions changent, passer `cache-provider: basic` (open source, entrées plus grosses, sans nettoyage).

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
- **Découper en jobs parallèles** (vérifs statiques / tests / assemblage) : chaque job repaie la mise en place, la configuration et la compilation de `:app` ; sur un dépôt privé, cela double ou triple les minutes facturées pour un gain de temps réel incertain sur des runners 2 cœurs. À réévaluer une fois le cache en place, si le lint reste le chemin critique.
- **Réduire le lint** (ignorer les sources de test) : écarté, ce serait réduire la couverture.

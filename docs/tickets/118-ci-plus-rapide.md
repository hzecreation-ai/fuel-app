# Ticket 118 — CI plus rapide et plus économe

- **Statut** : en revue (branche `ci/118-ci-plus-rapide`)
- **Taille** : S
- **Agent** : devops
- **Dépendances** : aucune (complète les tickets 103 et 108)

## Contexte
Le 08/12/2026, le quota gratuit GitHub Actions du mois est épuisé (minutes et 0,5 Go de stockage) : depuis 21 h 02, les runs ne démarrent plus (« The job was not started because recent account payments have failed or your spending limit needs to be increased »). La PR #155 (084-d) est bloquée. Une CI de PR prend 20 à 25 minutes. Le porteur va passer le dépôt en public (minutes gratuites sur les runners standard), mais veut savoir pourquoi c'est si long et ce qu'on peut alléger.

## Mesures (runs réussis du 08/12/2026)
Runner du dépôt privé : **2 cœurs, 7,7 Go** (`nproc`, `free -h` dans le log).

| Run | Déclencheur | Total | Mise en place | `spotlessCheck lint test assembleDebug` | `:app:assembleRelease` (R8) |
|---|---|---|---|---|---|
| 48148417466 | PR 084-c | 20 min | 31 s | 14 min 34 s | 5 min 19 s |
| 48155888454 | PR #154 (site seul) | 24 min | 33 s | 15 min 19 s | 8 min 16 s |
| 48155596827 | push develop | 19 min | 1 min 40 s | 12 min 18 s | 4 min 38 s |
| 48136170199 | push develop | 21 min | 44 s | 13 min 29 s | 6 min 46 s |
| 48130849758 | PR 084-b | 20 min | 43 s | 12 min 59 s | 6 min 25 s |

Détail de l'étape Gradle du run 48148417466 (horodatage des tâches dans le log) :

| Phase | Durée |
|---|---|
| Démarrage du démon + configuration (aucun cache de configuration réutilisé) | 25 s |
| Spotless (en parallèle de la compilation) | ~1 min |
| Compilation du code principal (engine, network, data, app) | ~3 min 45 s |
| Android Lint : 9 analyses (main, test, androidTest × app, data, network) | ~5 min (app ~3 min 20 s) |
| Compilation des tests de `:app` | ~1 min |
| Tests Robolectric de `:app` (1 seule JVM sur 2 cœurs) | **~4 min 25 s** |
| Tests engine, data, network | en parallèle des phases ci-dessus |
| APK debug (dex, empaquetage) | ~45 s |
| **Étape suivante** : compilation release + lint vital | ~1 min |
| **R8** (`minifyReleaseWithR8`) | **~4 min** |
| Envoi des artefacts (APK debug ~50 Mo, rapports) | 5 s |

## Causes
1. **Tout est en série sur un petit runner** : vérifications (~14 min), puis release R8 (5 à 8 min) dans le même job. La R8 (ajoutée au ticket 103) attend la fin des tests alors qu'elle n'en dépend pas.
2. **Le code a grossi** : au 30/11 la CI durait 11 min ; tests et lint de `:app` ont environ doublé.
3. **Le cache Gradle marche mais aide peu** : il est bien écrit sur `develop` et relu par les PR (47 à 76 tâches sur 194 reprises du cache), mais presque chaque PR touche `engine` ou `app` : compilation, lint et tests de l'aval sont à refaire. Les gros postes (tests et lint de `:app`, R8) ne sont jamais repris du cache pour une PR de code.
4. **Le filtre de chemins oubliait `site/`** : la PR #154 (site vitrine seul) a lancé toute la CI pour rien, **24 min**.
5. **Artefacts lourds** : l'APK debug (~50 Mo) était envoyé à chaque run et gardé 7 jours, soit plusieurs Go en continu pour un quota de 0,5 Go ; les rapports étaient envoyés même quand tout était vert.
6. Points vérifiés **sans problème** : pas de tâche lancée deux fois (`lint` = `lintDebug`, `test` = `testDebugUnitTest` avec AGP 9, `assembleRelease` ne relance ni tests ni lint complet) ; installation JDK/SDK négligeable (< 10 s) ; restauration des caches 17 s à 1 min 24 s ; annulation des runs obsolètes d'une PR déjà en place ; `org.gradle.parallel`, `caching`, `configuration-cache` déjà activés ; mémoire (démon 4 Go + Kotlin 2 Go) compatible avec 7,7 Go. Le cache de configuration n'est jamais conservé : le secret facultatif `GRADLE_ENCRYPTION_KEY` n'existe pas (gain possible ~20-30 s).

## Propositions et gain estimé
| Proposition | Gain estimé | Qualité des vérifications | Retenue |
|---|---|---|---|
| Filtre de chemins par job (`docs/`, `site/`, `*.md` racine) au lieu de `paths-ignore` ; compatible avec une future protection de branche | PR site seul : 24 min → ~15 s | inchangée | **oui** |
| Release R8 dans un job parallèle | attente PR : 20-25 → ~15-16 min ; +2-3 min facturées en privé | inchangée | **oui** |
| APK debug seulement à la demande (`workflow_dispatch`, 3 jours) ; rapports seulement en cas d'échec | ~50 Mo × chaque run en moins sur le quota de stockage | inchangée (APK toujours construit) | **oui** |
| Dépôt public (décision du porteur) | runners 4 cœurs / 16 Go, minutes gratuites ; `build` estimé ~9-11 min | inchangée | porteur |
| Secret `GRADLE_ENCRYPTION_KEY` | ~20-30 s par job | inchangée | porteur (facultatif) |
| Lint sans les sources de test | ~1-1,5 min | réduite (code de test non analysé) | non |
| R8 seulement sur `develop` | ~5-8 min facturées par PR | réduite (contraire au ticket 103) | non |
| Retirer `lintVitalRelease` du job R8 | < 1 min, hors chemin critique | légèrement réduite | non |
| Lint et tests dans des jobs séparés | quelques minutes d'attente | inchangée, mais minutes doublées | à réévaluer après passage en public |

## Critères d'acceptation
- [x] CA1 : une PR qui ne modifie que `docs/`, `site/` ou des `*.md` à la racine ne lance ni la construction ni les tests de l'appli ; les jobs sautés comptent comme réussis (pas de check « en attente »). Tout autre fichier (code, Gradle, `.editorconfig`, `.github/`, `scripts/`, `*.md` dans un module) lance la CI complète ; en cas de doute, tout est construit ; si le job de filtrage échoue, la CI complète tourne quand même.
- [x] CA2 : la release minifiée R8 (`:app:assembleRelease`, identifiant factice, garde-fou BUG-195) tourne dans un job parallèle à `build`, sur chaque PR de code et chaque push `develop`/`main`.
- [x] CA3 : aucune tâche Gradle ni aucun test retiré : `spotlessCheck lint test assembleDebug` et `:app:assembleRelease` restent lancés.
- [x] CA4 : l'APK debug n'est publié en artefact que sur un lancement à la demande (3 jours) ; les rapports (lint, tests, R8) seulement en cas d'échec.
- [x] CA5 : `release.yml` inchangé (AAB et mapping toujours publiés).
- [x] CA6 : `docs/deploiement.md` décrit les jobs, le filtre, les artefacts, les mesures et les pistes non retenues.
- [ ] CA7 (après la PR, quand le quota le permet) : CI de la PR verte ; durée constatée de `build` et `Release minifiée (R8)` notée ici ; une PR « docs » ou « site » seule montre les deux jobs sautés.

## Réalisation
- `.github/workflows/ci.yml` : job `changes` (liste des fichiers par l'API GitHub, `gh api`, sans checkout) ; `build` et `release-r8` dépendent de lui (`if: !cancelled() && needs.changes.outputs.app != 'false'` : ils tournent aussi si le filtre échoue) ; `workflow_dispatch` ajouté ; APK debug et rapports conditionnés.
- `docs/deploiement.md` : sections « Intégration continue » et « Ticket 118 ».
- Vérifications locales : les deux workflows relus par un parseur YAML (SnakeYAML) ; script du filtre exécuté contre le vrai dépôt : PR #154 (site) et #151 (docs) → sautés, PR #153 (code) → construction complète, push docs `0d4835c...b08e166` → sauté, push code `9e3f748...0d4835c` → complet, nouvelle branche, `workflow_dispatch` et PR inconnue (erreur d'API) → complet. Aucun réglage Gradle modifié.

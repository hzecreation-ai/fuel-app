# BUG-195 — Garde-fou `-checkdiscard` de la saisie de clé API aveugle à l'inlining de R8

- **Statut** : corrigé — fusionné dans develop (PR #137, 04/12/2026) — statut précédent : en revue (ouvert le 04/12/2026 par la revue et la QA du ticket 103 ; corrigé le 04/12/2026, branche `build/195-garde-fou-cle-api`)
- **Gravité** : mineure. Aucune fuite aujourd'hui : la saisie de clé API est bien absente de la release (vérifié dans `mapping.txt`, voir `docs/tests.md` § 103). Mais le garde-fou permanent du CA4 du 103 ne protège pas comme annoncé, et `usage.txt` n'est pas une preuve fiable. À corriger avant la publication ou à accepter explicitement.
- **Lié à** : 103 (CA4), 054, ADR 008 § 5, `app/proguard-rules.pro`

## Étapes
1. Sur `build/103-r8` (43c3a29), passer temporairement `INTERVALS_API_KEY_ENTRY` à `"true"` dans le bloc `release` de `app/build.gradle.kts` (simule une évolution qui rendrait la saisie de clé atteignable en release).
2. Ne laisser dans `app/proguard-rules.pro` que le `-checkdiscard` sur `IntervalsSettingsViewModel.saveAndTest(...)`.
3. `INTERVALS_CLIENT_ID=fake-qa103 ./gradlew :app:minifyReleaseWithR8`.

Contre-épreuve plus simple, sans toucher au drapeau : ajouter `-checkdiscard class app.fuel.feature.settings.IntervalsSettingsViewModel { void testSaved(...); }` (bouton « Tester la connexion », utilisé en release) : le build passe aussi.

## Attendu
`minifyReleaseWithR8` échoue (« Discard checks failed ») : la méthode est atteignable, son code est livré.

## Obtenu
BUILD SUCCESSFUL. R8 a **inliné** `saveAndTest` dans l'appelant (référence `viewModel::saveAndTest`) : la méthode d'origine n'existe plus, donc `-checkdiscard` la compte comme retirée et `usage.txt` la liste comme « retirée », alors que son code est bien dans le dex (cadres inline dans `app/build/intermediates/mapping/release/minifyReleaseWithR8/mapping.txt` :
`319:322:void app.fuel.feature.settings.IntervalsSettingsViewModel.saveAndTest(java.lang.String,java.lang.String):208:208 -> e`). Idem pour `testSaved`.

Aujourd'hui, avec le drapeau à `true`, le `-checkdiscard` sur `DevKeySection` échoue bien (la fonction n'est pas inlinée) : le garde-fou tient **par chance** pour l'écran, pas pour `saveAndTest`, et tomberait si R8 se mettait à inliner `DevKeySection` (refonte de l'écran, appel unique).

## Pistes (correction laissée au développeur)
- `-keepclassmembers,allowshrinking,allowobfuscation` sur les deux méthodes (interdit l'inlining sans rien garder) : marche pour `DevKeySection` (drapeau `true` → échec attendu ; drapeau `false` → vert), mais **faux positif** sur `saveAndTest` avec le drapeau `false` (« was not discarded ») : la référence `viewModel::saveAndTest` passée à `IntervalsSettingsContent` la rend atteignable au premier passage de R8, avant que l'optimisation ne retire la branche morte.
- Contrôle Gradle après `minifyReleaseWithR8` qui échoue si `mapping.txt` contient un cadre (même inline) de `IntervalsSettingsKt.DevKeySection(` ou `IntervalsSettingsViewModel.saveAndTest(` **hors** de la section synthétique `ComposeStackTrace -> $$compose:` (table des clés de groupes Compose, ajoutée par `mergeReleaseComposeMapping`, qui cite `DevKeySection` sans code associé). Robuste à l'inlining ; c'est la vérification faite à la main par la QA.
- Ou ne plus passer `viewModel::saveAndTest` à l'écran en release (paramètre construit seulement si `BuildConfig.INTERVALS_API_KEY_ENTRY`), puis la règle `allowshrinking` ci-dessus sur les deux méthodes (non essayée).

Corriger aussi la phrase de la fiche 103 / `docs/deploiement.md` (« `-checkdiscard` rend cette preuve permanente », « usage.txt contient … = retirées »).

## Réalisation (devops, 04/12/2026)
Piste retenue : **contrôle Gradle du `mapping.txt`** (la 2e piste). `-checkdiscard` est **retiré**.

- `app/build.gradle.kts` : tâche `:app:checkReleaseApiKeyEntryAbsent` (classe `CheckApiKeyEntryAbsentTask`, enregistrée par `androidComponents.onVariants` pour le type `release`). Entrée : le mapping final de la variante (`SingleArtifact.OBFUSCATION_MAPPING_FILE`, celui qui contient aussi la table Compose). Elle échoue si une ligne du mapping est un cadre de `IntervalsSettingsKt.DevKeySection` ou `IntervalsSettingsViewModel.saveAndTest` : méthode gardée dans sa classe (nom court sous l'en-tête de la classe), **inlinée** ailleurs (nom qualifié), lambda `nom$…` ou classe interne `Propriétaire$nom$…`. La section `ComposeStackTrace -> $$compose:` est ignorée. Rapport : `app/build/reports/apiKeyEntry/release.txt`. Elle échoue aussi si une méthode visée n'est plus déclarée (`fun nom(`) dans `app/src/main/kotlin`, pour qu'un renommage ne rende pas le contrôle muet.
- Branchement : `packageRelease` et `packageReleaseBundle` en dépendent, donc `assembleRelease` (étape « contrôle R8 » de `ci.yml`) et `bundleRelease` (`release.yml`) la lancent, avant de produire l'APK/AAB. Aucune étape de workflow ajoutée (commentaires mis à jour) ; en CI le rapport part avec l'artefact `rapports` (`**/build/reports/`).
- Cache de configuration : tâche typée sans référence au projet (propriétés Gradle uniquement) ; « Configuration cache entry stored » puis « reused », tâche `UP-TO-DATE` au 2e lancement. `@CacheableTask` : `FROM-CACHE` quand le mapping n'a pas changé.
- `-checkdiscard` retiré de `app/proguard-rules.pro` (commentaire renvoyant à la tâche) : il ne voit que les méthodes encore présentes après optimisation, donc rien d'inliné ; le contrôle du mapping couvre aussi ce qu'il voyait. Le garder ne faisait qu'une deuxième protection partielle et trompeuse.
- Docs : `docs/deploiement.md` § « R8 » (garde-fou, pourquoi plus de `-checkdiscard`, `usage.txt` n'est pas une preuve), fiche 103 (phrase « rend cette preuve permanente » et commande `usage.txt` corrigées).

### Preuves (local, `INTERVALS_CLIENT_ID=fake-195`)
| Cas | Résultat |
|---|---|
| Drapeau release `false` (état commité), `:app:assembleRelease` et `:app:bundleRelease` | BUILD SUCCESSFUL, rapport « OK : aucun cadre » |
| Drapeau release passé à `true` (non commité), `:app:assembleRelease` | **échec** : 133 cadres, dont 14 de `saveAndTest` **inlinée** dans `e` (ex. `319:322:void app.fuel.feature.settings.IntervalsSettingsViewModel.saveAndTest(java.lang.String,java.lang.String):208:208 -> e`) et les lambdas de `DevKeySection` ; les 3 lignes de la table Compose ne comptent pas (136 occurrences − 3) |
| Idem, `:app:bundleRelease` | **échec** (même message) |
| Contre-épreuve de la fiche : `testSaved` (utilisée en release, inlinée) ajoutée temporairement à la liste, drapeau `false` | **échec** : 2 cadres inline `IntervalsSettingsViewModel.testSaved():220 -> b` (là où `-checkdiscard` passait) |
| Nom inexistant dans la liste (`saveAndTestX`, simulation d'un renommage) | **échec** « méthode(s) introuvable(s) dans src/main/kotlin » |
| Plan B `-Pintervals.disabled=true` | BUILD SUCCESSFUL (tout Intervals.icu retiré) |

Vérifications finales : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; release (`assembleRelease`, `bundleRelease`) verte.

### Limites
- La liste des méthodes visées est tenue à la main (`app/build.gradle.kts`) : du code de saisie de clé ajouté ailleurs n'est pas couvert tant qu'il n'y est pas ajouté.
- Le contrôle repose sur le format du `mapping.txt` de R8 (version 2.2, R8 9.5) ; un changement de format rendrait plutôt le contrôle trop sévère ou muet sur l'inlining : à revérifier (cas `true` ci-dessus) lors d'une montée majeure d'AGP.

## Revue et QA (04/12/2026, branche `integration/vague5`)
Verdict : **validé**, avec une correction de revue (commit bd3369f). Détail : `docs/tests.md` § 106.

- Épreuve refaite (`INTERVALS_CLIENT_ID=fake-qa5 ./gradlew :app:assembleRelease --configuration-cache`) :
  - état commité : BUILD SUCCESSFUL, rapport « OK : aucun cadre » ; les 3 citations de `DevKeySection` du mapping sont bien dans la section `ComposeStackTrace -> $$compose:` (ignorée) ;
  - drapeau release basculé à `true` (non commité) : **échec**, 133 cadres dont 14 de `saveAndTest` inlinée ; l'APK n'est pas produit (`packageRelease` dépend de la tâche) ;
  - `bundleRelease --dry-run` : `checkReleaseApiKeyEntryAbsent` est bien dans le graphe avant `packageReleaseBundle`.
- Cache de configuration : « entry stored » puis « reused », tâche `UP-TO-DATE` au 2e lancement, `FROM-CACHE` après un changement sans effet sur le mapping.
- Méthode renommée (`saveAndTest` → `saveAndCheck` dans `src/main`, non commité) : **échec** « méthode(s) introuvable(s) ».
- **Défaut corrigé en revue (bd3369f)** : le contrôle « méthode encore déclarée » ne cherchait que `fun nom(` dans tout `src/main/kotlin`, sans regarder le propriétaire. Épreuve : `IntervalsSettings.kt` renommé (propriétaire `IntervalsSettingsKt` → `IntervalsScreenXKt`), drapeau `true` : les 122 cadres de `DevKeySection` n'étaient plus vus (seuls les 14 de `saveAndTest` faisaient encore échouer le build ; même trou pour `saveAndTest` si la classe du ViewModel était renommée). Désormais la méthode doit être déclarée chez son propriétaire : fichier `paquet/Xxx.kt` pour `XxxKt`, sinon `class Xxx` dans un fichier du paquet. Après correction : fichier renommé ⇒ échec « introuvable(s) chez leur propriétaire » ; classe du ViewModel renommée ⇒ idem ; état commité ⇒ vert ; drapeau `true` ⇒ échec (133 cadres).
- Limites restantes (acceptées, déjà notées) : liste tenue à la main ; `@file:JvmName` changerait le propriétaire sans changer le nom du fichier (non utilisé aujourd'hui) ; dépendance au format du mapping R8.

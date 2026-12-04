# BUG-195 — Garde-fou `-checkdiscard` de la saisie de clé API aveugle à l'inlining de R8

- **Statut** : ouvert le 04/12/2026 (revue et QA du ticket 103, branche `build/103-r8`)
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

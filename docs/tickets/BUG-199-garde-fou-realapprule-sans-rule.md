# BUG-199 — Garde-fou `RealAppRuleGuardTest` : une `RealAppRule` qui n'est pas une règle JUnit passe

- **Statut** : corrigé, validé en revue et QA (07/12/2026, `integration/vague7`), à fusionner — statut précédent : en revue (07/12/2026) — ouvert le 07/12/2026 (revue et QA de la vague 6), corrigé sur `fix/199-garde-fou-realapprule`
- **Gravité** : mineure (tests seulement). Gêne : un test de l'appli réelle peut perdre la protection de BUG-197 sans que le garde-fou ni le contrôle d'ordre ne le voient.
- **Lié à** : BUG-197, [ADR 012](../decisions/012-fabrique-viewmodels-et-tests-appli-reelle.md), `docs/tests.md` § 110 (Q-197-7)

## Étapes (essai temporaire, non commité)
1. Créer `app/src/test/kotlin/app/fuel/navigation/QaProbeGuardTest.kt` : classe Robolectric avec `private val realApp = RealAppRule()` **sans** `@get:Rule`, `@get:Rule val composeRule = createComposeRule()`, et un test `composeRule.setContent { MainScaffold() }`.
2. `./gradlew :app:testDebugUnitTest --tests "*.QaProbeGuardTest" --tests "*.RealAppRuleGuardTest"`.

## Attendu
`RealAppRuleGuardTest` échoue en nommant le fichier : la règle doit être déclarée `@get:Rule(order = 0)`.

## Obtenu
Les deux classes sont vertes (5/5). Le garde-fou cherche seulement le texte `RealAppRule(` ; la règle n'étant pas appliquée, le contrôle d'ordre à l'exécution ne tourne pas non plus.

## Piste
Dans `RealAppRules.testViolations`, exiger `@get:Rule(order = 0)` suivi de `val … = RealAppRule(` (expression régulière sur le code sans commentaires ni chaînes) et ajouter l'exemple fautif ci-dessus aux exemples de `faulty samples are caught`. Taille : XS.

## Avis de l'architecte (07/12/2026)

### 1. La regex suffit
- Les 16 classes « appli réelle » déclarent toutes la règle de la même façon (`@get:Rule(order = 0)` puis `val realApp = RealAppRule(…)`, relu le 07/12) : une forme unique, facile à exiger. Imposer cette forme exacte est voulu (ADR 012 : une seule façon de poser la règle).
- Le contrôle ne s'applique, comme aujourd'hui, **qu'aux fichiers qui composent l'appli réelle** (`composesRealApp`). `RealAppRuleTest`, qui construit des `RealAppRule()` à la main pour éprouver le mécanisme, ne compose pas l'appli réelle et reste donc hors champ : ne pas étendre la règle à tous les fichiers.
- Règle à coder : dans un fichier qui compose l'appli réelle, **chaque** occurrence de `RealAppRule(` doit être la valeur d'une déclaration immédiatement précédée de `@get:Rule(order = 0)` (espaces libres, type explicite `: RealAppRule` accepté) ; et il en faut au moins une. Message pour une occurrence fautive : « RealAppRule sans @get:Rule(order = 0) ». Ne pas accepter `private` dans la forme valide (JUnit refuse de toute façon une règle dont l'accesseur n'est pas public : autant que le garde-fou le dise au même endroit). `@Rule` + `@JvmField`, `RuleChain` ou `order = 1` sont refusés par la même règle (forme unique).
- Ce qui reste hors de portée de la regex — la règle annotée mais placée en mauvais ordre par rapport à la règle Compose — est **déjà** couvert à l'exécution par le contrôle d'ordre de `RealAppRule` (ADR 012, « contrôle d'ordre doublé »), qui ne tourne justement que si la règle est appliquée : c'est ce que la regex garantit désormais.

### 2. Drapeau à l'exécution : **non** (pas maintenant)
- Il faudrait soit toucher la fabrique de production `screenViewModelFactory` (un deuxième crochet de test dans la racine de composition, que l'ADR 012 a déjà accepté une fois à contrecœur), soit installer côté test un crochet par défaut dans `StrictFuelApplication` qui échoue quand un ViewModel est créé sans règle active. Cette seconde forme ne touche pas la production, mais **élargit le champ de l'ADR 012** : tout test d'écran « route » qui crée ses ViewModels par la fabrique de l'appli devrait alors poser `RealAppRule`, ce qui n'a pas été recensé ni mesuré.
- Le trou constaté (règle construite mais jamais appliquée) est entièrement fermé par la regex, dans le seul fichier où la règle est définie. Coût du drapeau > bénéfice. À rouvrir seulement si une instabilité « Dispatchers.Main is used concurrently » réapparaît dans un test qui n'est pas « appli réelle » au sens de la regex `composesRealApp` ; ce serait alors une révision de l'ADR 012, pas un correctif de ce bug.

### 3. Critères d'acceptation — taille **XS**
1. [x] `RealAppRules.testViolations` signale chaque `RealAppRule(` non précédé de `@get:Rule(order = 0)` dans un fichier qui compose l'appli réelle, avec chemin et ligne ; un fichier qui compose l'appli réelle sans aucune `RealAppRule(` reste signalé comme aujourd'hui.
2. [x] `faulty samples are caught` : ajout de l'exemple du bug (`private val realApp = RealAppRule()` sans annotation, avec `MainScaffold()`), d'un exemple `@get:Rule val realApp = RealAppRule()` (sans `order = 0`) et d'un exemple `@get:Rule(order = 1)` ; chacun donne exactement 1 violation.
3. [x] `valid samples are accepted` : ajout d'une variante avec type explicite (`val realApp: RealAppRule = RealAppRule(UnconfinedTestDispatcher())`) et d'une variante sur plusieurs lignes / espaces libres (`@get:Rule( order = 0 )`) ; aucune violation.
4. [x] **Contre-épreuve** : l'essai `QaProbeGuardTest` des « Étapes » ⇒ `RealAppRuleGuardTest` rouge en nommant le fichier ; essai retiré ensuite (non commité).
5. [x] `real app tests use RealAppRule` vert sur la suite actuelle (aucune des 16 classes existantes n'est signalée) ; `:app:testDebugUnitTest` vert.
6. [x] Docstring de `RealAppRuleGuardTest` (point 1) et ADR 012 § « Garde-fou de source » complétés d'une phrase : la règle doit être **déclarée** `@get:Rule(order = 0)`, pas seulement construite. Aucun code de `app/src/main` modifié.

## Réalisation (07/12/2026)
- `app/src/test/kotlin/app/fuel/testing/RealAppRuleGuardTest.kt` : nouvelle expression `declaredRule` (`@get:Rule(order = 0)` puis `val nom [: RealAppRule] = RealAppRule(`, espaces et retours à la ligne libres, sur le code sans commentaires ni chaînes). Dans un fichier qui compose l'appli réelle, chaque `RealAppRule(` qui n'est pas la fin d'une telle déclaration donne « `chemin:ligne : RealAppRule sans @get:Rule(order = 0)` ». `private`, `@Rule` + `@JvmField`, `RuleChain`, `@get:Rule` sans ordre ou `order = 1` sont donc refusés (forme unique). La violation « sans RealAppRule » (aucune occurrence) est inchangée ; `RealAppRuleTest` reste hors champ (ne compose pas l'appli réelle).
- Exemples fautifs ajoutés (1 violation chacun) : exemple du bug (`private val realApp = RealAppRule()` sans annotation, message exact vérifié avec chemin et ligne), `@get:Rule` sans `order`, `@get:Rule(order = 1)`. Exemples valides ajoutés : type explicite `val realApp: RealAppRule = RealAppRule(UnconfinedTestDispatcher())`, et `@get:Rule( order = 0 )` sur plusieurs lignes avec ligne vide.
- Docstring du garde-fou (point 1) et ADR 012 § « Garde-fou de source » : la règle doit être **déclarée** `@get:Rule(order = 0)`, pas seulement construite. Aucun code de `app/src/main` modifié ; `docs/tests.md` non modifié (l'avis ne le demande pas).
- Pas de drapeau à l'exécution (avis de l'architecte, § 2).

### Contre-épreuve (CA 4)
Essai temporaire `app/src/test/kotlin/app/fuel/navigation/QaProbeGuardTest.kt` des « Étapes » (`private val realApp = RealAppRule()`, `@get:Rule val composeRule`, `setContent { MainScaffold() }`), puis `./gradlew :app:testDebugUnitTest --tests "*.QaProbeGuardTest" --tests "*.RealAppRuleGuardTest"` : 5 tests, 1 échec — `real app tests use RealAppRule` rouge avec `app/src/test/kotlin/app/fuel/navigation/QaProbeGuardTest.kt:14 : RealAppRule sans @get:Rule(order = 0)`. Essai supprimé ensuite (non commité).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*.RealAppRuleGuardTest"` : 4/4 verts (les 16 classes existantes ne sont pas signalées).
- Refaire la contre-épreuve ci-dessus : le garde-fou doit nommer le fichier et la ligne de la règle non déclarée.
- Suite complète `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL (app 2252, data 190, engine 494, network 143 tests, 0 échec).

## Revue et QA (07/12/2026, branche `integration/vague7`)
Verdict : **validé**. Détail : `docs/tests.md` § 113. Aucune correction.
- Expression `declaredRule` relue : forme unique `@get:Rule(order = 0) val nom [: RealAppRule] = RealAppRule(` sur le code sans commentaires ni chaînes ; chaque `RealAppRule(` qui n'en est pas la fin est signalé avec chemin et ligne ; `private`, `@Rule` + `@JvmField`, sans ordre et `order = 1` refusés ; `RealAppRuleTest` hors champ (ne compose pas l'appli réelle). CA1 à CA3 et CA6 conformes ; ADR 012 complétée d'une phrase.
- **Contre-épreuve rejouée (CA4)** : `app/src/test/kotlin/app/fuel/navigation/QaProbeGuardTest.kt` temporaire (`private val realApp = RealAppRule()`, `@get:Rule val composeRule`, `setContent { MainScaffold() }`) ⇒ `real app tests use RealAppRule` rouge : « `app/src/test/kotlin/app/fuel/navigation/QaProbeGuardTest.kt:15 : RealAppRule sans @get:Rule(order = 0)` ». Sonde retirée.
- CA5 : garde-fou vert sur la suite (aucune des classes existantes signalée) ; suite complète verte (§ 113).

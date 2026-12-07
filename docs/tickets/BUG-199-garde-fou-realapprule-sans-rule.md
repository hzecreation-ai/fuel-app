# BUG-199 — Garde-fou `RealAppRuleGuardTest` : une `RealAppRule` qui n'est pas une règle JUnit passe

- **Statut** : ouvert (07/12/2026, revue et QA de la vague 6) — non corrigé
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
1. `RealAppRules.testViolations` signale chaque `RealAppRule(` non précédé de `@get:Rule(order = 0)` dans un fichier qui compose l'appli réelle, avec chemin et ligne ; un fichier qui compose l'appli réelle sans aucune `RealAppRule(` reste signalé comme aujourd'hui.
2. `faulty samples are caught` : ajout de l'exemple du bug (`private val realApp = RealAppRule()` sans annotation, avec `MainScaffold()`), d'un exemple `@get:Rule val realApp = RealAppRule()` (sans `order = 0`) et d'un exemple `@get:Rule(order = 1)` ; chacun donne exactement 1 violation.
3. `valid samples are accepted` : ajout d'une variante avec type explicite (`val realApp: RealAppRule = RealAppRule(UnconfinedTestDispatcher())`) et d'une variante sur plusieurs lignes / espaces libres (`@get:Rule( order = 0 )`) ; aucune violation.
4. **Contre-épreuve** : l'essai `QaProbeGuardTest` des « Étapes » ⇒ `RealAppRuleGuardTest` rouge en nommant le fichier ; essai retiré ensuite (non commité).
5. `real app tests use RealAppRule` vert sur la suite actuelle (aucune des 16 classes existantes n'est signalée) ; `:app:testDebugUnitTest` vert.
6. Docstring de `RealAppRuleGuardTest` (point 1) et ADR 012 § « Garde-fou de source » complétés d'une phrase : la règle doit être **déclarée** `@get:Rule(order = 0)`, pas seulement construite. Aucun code de `app/src/main` modifié.

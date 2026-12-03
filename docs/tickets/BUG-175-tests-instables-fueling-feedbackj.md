# BUG-175 — Tests instables à la suite complète : `FuelingScreenTest` (deux produits de même nom) et `FeedbackJScreenTest`

- **Statut** : `FuelingScreenTest` corrigé (cause trouvée) ; `FeedbackJScreenTest` non reproduit, à surveiller — revue + QA du ticket 099 (PR #127, 02/12/2026)
- **Gravité** : mineure (tests seulement ; aucun effet sur l'appli, mais une CI rouge au hasard fait perdre du temps et des minutes GitHub Actions)
- **Lié à** : 027 (CA1, deux produits de même nom), 072 / BUG-112 (`FeedbackJScreenTest`), `docs/tests.md` §84

## Constat
Le développeur du 099 a vu échouer, une fois chacun, au lancement de toute la suite `:app:testDebugUnitTest` :
- `FuelingScreenTest` « two products with the same name are told apart by their values (ticket 027 CA1) » ;
- un test de `FeedbackJScreenTest` (lequel n'a pas été noté).

Aucun des deux n'échoue lancé seul.

## Cause (`FuelingScreenTest`)
Le test attendait seulement que la **bibliothèque** contienne les deux « Gel », puis appelait `addProduct`. Or `FuelingViewModel` lit la bibliothèque et la séance dans deux coroutines indépendantes (`init`) : quand la bibliothèque arrive la première (machine chargée), les ajouts tombent avant la fin de `load()`, qui écrit ensuite `lines = restored ?: savedLines` (le plan enregistré, vide) et efface les deux lignes. Les assertions ne trouvent alors pas les lignes du plan.

Pas de défaut dans l'appli : l'écran du ravito n'offre pas l'ajout de produits avant la fin du chargement (`loading`).

## Correction
Le test attend aussi la fin du chargement (`state.evaluation != null`, posé par `evaluate()` à la fin de `load()`), comme le fait déjà le test voisin « saving a plan above a limit… ».

## `FeedbackJScreenTest`
Non reproduit : suite complète verte trois fois de suite (`spotlessCheck … :app:assembleDebug`, puis deux fois `:app:testDebugUnitTest --rerun`). Le fichier utilise une horloge fixe (`Clock.fixed`) et attend par `waitUntil(5_000)` ; aucune attente par horloge réelle ni `Thread.sleep` repérée. Sans la sortie de l'échec, la cause n'est pas identifiée. **Si l'échec revient**, noter le nom du test et la trace dans cette fiche.

## Comment tester
`./gradlew :app:testDebugUnitTest --rerun` à plusieurs reprises ; `FuelingScreenTest` et `FeedbackJScreenTest` doivent rester verts.

## Suite (ticket 090, 03/12/2026)
- **Cause non prouvée**, toujours sans trace d'échec. Relecture de `FeedbackJScreenTest` et de `FeedbackViewModel` : pas de course du type de `FuelingScreenTest` (le pré-remplissage et l'état combiné sont deux coroutines, mais seul le test « system back on an edited feedback » dépend du pré-remplissage, et il l'attend déjà : `form.effort == 2`). Horloge fixe, aucune attente par horloge réelle.
- Hypothèse la plus probable restante : les délais de 5 s des `composeRule.waitUntil(5_000)` (chargement Room de la fiche, puis enregistrement), courts quand la suite tourne sur plusieurs JVM sur une machine chargée. Le ticket 090 les remplace par l'aide commune `composeRule.waitFor` (délai commun 10 s, `app/src/test/kotlin/app/fuel/testing/Waits.kt`) : **si c'était la cause, elle est traitée** ; sinon, la fiche reste à surveiller (noter le nom du test et la trace).
- Suite complète verte 4 fois de suite sur la branche du 090 (mesures avant / après de la fiche 090).

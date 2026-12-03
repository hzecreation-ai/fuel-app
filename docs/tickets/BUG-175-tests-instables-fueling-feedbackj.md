# BUG-175 — Tests instables à la suite complète : `FuelingScreenTest` (deux produits de même nom) et `FeedbackJScreenTest`

- **Statut** : en revue — clôture proposée : `FuelingScreenTest` corrigé (cause trouvée, 099) ; `FeedbackJScreenTest` non reproduit après le 090 ni pendant la surveillance du 03/12/2026 (voir « Clôture »), branche `fix/BUG-126-175-tests-instables`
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

## Clôture (développeur, 03/12/2026, avec BUG-126 et BUG-183)
- **Surveillance** : `FeedbackJScreenTest` (8 tests) lancé dans la suite complète `:app:testDebugUnitTest` (1 993 tests, dont 150 ignorés) à chaque passage de cette branche : **9 suites complètes**, entre 13 h 50 et 14 h 20 (heure de Paris) : une avant toute correction (1 échec, `FuelAppTest`), deux validations complètes (`spotlessCheck … :app:assembleDebug`, la seconde avec `--rerun-tasks`) et sept `--rerun` (dont la première, et un autre échec, `OfflineJourneyTest`, avant la correction de BUG-183) ; les **5 dernières suites sont entièrement vertes** (un `--rerun`, la validation complète, puis trois `--rerun` de suite ; la dernière retouche de BUG-183, sans effet sur le résultat, précède les quatre dernières). **Aucun échec de `FeedbackJScreenTest`** (durée de la classe : 2 à 3 s, loin du délai de 10 s).
- **Recherche active de la course** (expérience jetable, non gardée) : une coroutine de fond réécrit la séance en boucle pendant que le test appuie 200 fois de suite sur les choix d'effort, pour forcer Room à réémettre pendant les appuis (soupçon : avec `UnconfinedTestDispatcher`, l'état combiné peut être calculé sur un fil de Room et ne pas suivre l'appui tout de suite). Résultat : **0 appui sur 200** non reflété immédiatement. La course supposée n'existe pas en pratique.
- **Conclusion** : non reproduit ; la seule cause plausible restante (délais de 5 s trop courts sur machine chargée) est traitée par le 090 (délai commun de 10 s). **Bug fermé** pour `FeedbackJScreenTest`. S'il revient : rouvrir avec le nom du test et la trace.
- Les échecs vus pendant ces essais venaient d'**autres** tests, traités sur la même branche : `FuelAppTest` (« + » de Produits appuyé avant le chargement, voir BUG-126) et `OfflineJourneyTest` (rouge chaque jour après 14 h, BUG-183).
- Aucun fichier de test de `FeedbackJScreenTest` modifié.

## Revue + QA (03/12/2026)
**Verdict : clôture acceptable.** `FeedbackJScreenTest` 8/8 dans chaque suite `:app` complète de cette QA ; aucune trace d'échec depuis le 090 (délai commun de 10 s) ; l'expérience jetable du développeur (200 appuis pendant des réémissions de Room) ne montre pas de course. Rouvrir avec la trace si l'échec revient. Détails : `docs/tests.md` §93.

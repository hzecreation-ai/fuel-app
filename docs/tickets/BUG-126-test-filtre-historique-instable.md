# BUG-126 — Test instable : QA-NS04 « filtre de l'Historique gardé » échoue parfois dans la suite complète

- **Statut** : en revue — corrigé dans les tests seulement (aucun défaut de l'appli), 03/12/2026, branche `fix/BUG-126-175-tests-instables`
- **Gravité** : mineure (test, pas l'appli ; mais un rouge aléatoire en CI bloque les PR)
- **Lié à** : ticket 062 (QA-NS04, `docs/tests.md` §54) ; sans lien avec le 073 (l'échec est avant tout passage par Produits) ; BUG-175 et BUG-183 (même branche)

## Étapes
1. Tête `feature/073-produits-liste` + tests QA du 073.
2. `./gradlew :app:testDebugUnitTest` (suite complète), deux fois.

## Attendu
`NavigationShellQaTest.history filter is kept when leaving for another tab and coming back` vert à chaque fois.

## Obtenu
1er passage : 1 269 tests, **1 échec** ; 2e passage : 0 échec. La classe seule : verte deux fois sur deux.

```
java.lang.AssertionError: Failed: assertExists.
Reason: Expected exactly '1' node but could not find any node that satisfies:
((ContentDescription = 'Période : 1 an' (ignoreCase: false)) && (Selected = 'true'))
	at app.fuel.ui.NavigationShellQaTest.history filter is kept when leaving for another tab and coming back(NavigationShellQaTest.kt:161)
```

La ligne 161 est l'assertion juste après l'appui sur « 1 an », **avant** le changement d'onglet : le choix n'est pas (encore) sélectionné. Hypothèse : l'historique finit de se charger (Room, asynchrone) après l'appui et l'état du filtre est réinitialisé ou recomposé plus tard ; à vérifier aussi dans l'appli (un appui très tôt sur un filtre perdu ?).

## Piste
Attendre la fin du chargement de l'Historique (`waitUntil` sur un contenu chargé) avant l'appui ; si le filtre choisi pendant le chargement est réellement perdu, c'est un bug de l'écran (ticket à part).

## Réalisation (développeur, 03/12/2026)

### Cause
- **Le filtre n'est pas réinitialisé : il est affiché en retard.** `HistoryViewModel` range le choix tout de suite (`filters`, `MutableStateFlow`, et `SavedStateHandle`) ; mais l'état affiché (`state.filters`) ne change qu'à la réponse de la requête Room relancée par `flatMapLatest`, sur un exécuteur de Room que `waitForIdle` de Compose n'attend pas. Dans la version qui a échoué (branche du 073), l'assertion suivait l'appui **sans attente** : sur une machine chargée, la requête n'avait pas encore répondu. C'est la ligne 161 de la trace.
- **Déjà corrigé sur `develop`** : la QA du 066 (`aa97e04`) a ajouté l'attente de la sélection après l'appui (`waitUntil`, devenue `waitFor` au 090) ; le 073 avait été testé sans elle, en parallèle. Le BUG-126 n'avait pas été refermé.
- **Fragilité restante, traitée** : les filtres sont affichés dès l'ouverture, avant la réponse de la base, et le test appuyait dès qu'ils étaient là. À la réponse, la ligne « N séances en tout » apparaît sous le titre et **décale les filtres** d'une ligne de texte. Un appui calculé avant ce décalage et injecté après vise un point déplacé (même mécanisme, prouvé, que le second test instable ci-dessous).

### L'appli a-t-elle le défaut (un appui très tôt sur un filtre perdu) ?
**Non.** Vérifié par un nouveau test du ViewModel (`HistoryViewModelTest`, « a period chosen before the history has loaded is kept ») : période choisie pendant que la première requête est en cours (vérifié : `loading = true` au moment du choix sur 3 passages), la liste suit le choix, le filtre reste « 7 jours » et **aucun état émis ensuite ne revient à « Tout »** ; une liste chargée n'est jamais montrée avec un autre filtre que le sien. Côté écran, le décalage d'une ligne de texte (20 dp environ) reste inférieur à la demi-hauteur d'une option (cible ≥ 48 dp) : un vrai doigt qui appuie à ce moment touche encore la bonne option, et la base répond en quelques millisecondes. **Aucun changement du code de production.**

### Corrections (tests seulement)
- `NavigationShellQaTest` (QA-NS04) : attente de la liste chargée (base neuve : message « Pas encore de séance… », `history_j_empty`) avant l'appui sur « 1 an », au lieu de la seule présence des filtres ; KDoc complétée. L'attente de la sélection après l'appui (QA du 066) est gardée.
- `HistoryViewModelTest` : nouveau test ci-dessus.
- **Second test instable trouvé pendant les essais** (même famille, hors fiche, signalé) : `FuelAppTest.plusOnProductsOpensTheTypeChoiceThenTheEditor` a échoué une fois en suite complète (premier passage, avant correction : `ComposeTimeoutException` à l'attente de l'éditeur, ligne 108). Cause **prouvée** par une expérience jetable (non gardée) : le « + » de Produits était appuyé dès la phrase d'aide affichée, avant la réponse de la base ; le choix du type s'ouvrait sans modèles, puis les modèles arrivaient et ajoutaient une ligne « Modèle : … » sous chaque type, ce qui poussait « Autre » (dernier) hors de la zone visible entre `performScrollTo` et l'appui : l'appui tombait à côté. Expérience : mêmes étapes avec les modèles arrivés **entre** le défilement et l'appui ⇒ aucun type choisi ; modèles arrivés **avant** ⇒ « Autre » choisi. Correction : attendre la liste chargée (ligne « Crée ton premier produit », `products_empty_own`) avant le « + ». Les autres tests qui ouvrent ce choix depuis la coque (`NavigationShellTest`, `AccessibilityAuditTest`) déclenchent l'action de clic sémantique, insensible au décalage. Côté appli : un humain ne peut pas ouvrir le choix, défiler et appuyer avant la réponse de la base ; **point à trancher** si l'on veut tout de même n'ouvrir le choix qu'une fois les modèles chargés (changement visible minime, non fait ici).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.history.HistoryViewModelTest' --tests 'app.fuel.ui.NavigationShellQaTest' --tests 'app.fuel.ui.FuelAppTest'`
- `./gradlew :app:testDebugUnitTest --rerun` plusieurs fois : tout vert (mesures dans BUG-175, même branche).

### Tests modifiés
`app/src/test/kotlin/app/fuel/ui/NavigationShellQaTest.kt`, `app/src/test/kotlin/app/fuel/ui/FuelAppTest.kt`, `app/src/test/kotlin/app/fuel/feature/history/HistoryViewModelTest.kt` (test ajouté). Aucun test retiré.

## Revue + QA (03/12/2026)
**Verdict : favorable.** Détails : `docs/tests.md` §93.
- Corrections justes : `NavigationShellQaTest` et `FuelAppTest` attendent un texte affiché seulement une fois la base lue (`history_j_empty`, `products_empty_own`) ; aucun délai ajouté, aucune assertion retirée, l'attente après l'appui (QA 066) est gardée.
- Test ajouté par le développeur (« a period chosen before the history has loaded is kept ») : vert mais **peu sensible**. Au moment du choix, le collecteur n'est en général pas encore abonné : avec `WhileSubscribed`, aucune requête n'est lancée, et `loading = true` n'est que la valeur initiale (la vérification « `loading = true` sur 3 passages » ne prouve donc pas qu'une requête était en cours). Mutation `flatMapLatest` → `flatMapMerge` : le test reste vert. **Complété en QA** par `HistoryFilterLoadingQaTest` (requête « Tout » retenue par une barrière sur la lecture du profil, choix fait pendant qu'elle est en cours) : vert, et rouge 3 fois sur 3 avec la mutation. La conclusion tient : l'appli ne perd pas le choix.
- Point à trancher (choix du type de produit avant le chargement des modèles) : avis QA, **ne pas changer l'écran** ; si un jour on le traite, faire attendre l'ouverture du choix sur `state.loaded` (invisible) plutôt qu'afficher un chargement.
- **Statut proposé** : terminé.

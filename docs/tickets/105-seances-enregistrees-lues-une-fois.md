# Ticket 105 — Accueil : séances enregistrées lues une seule fois (partage du flux)

- **Statut** : terminé — fusionné dans develop (PR #137, 04/12/2026) — statut précédent : en revue (développeur, 04/12/2026) — avis de l'architecte rendu (04/12/2026), priorité basse
- **Taille** : XS (une ligne de production, un test, aucun changement visible)
- **Dépendances** : BUG-194

## Contexte
Revue de BUG-194 : sur l'accueil, `savedByExternalId` est un `Flow` Room froid collecté deux fois (vignette, et entrée des passes de pré-calcul de `SessionPrecalculator`) : deux requêtes Room par écriture, et un décalage entre ce que montre la vignette et ce que voit le pré-calcul (cause de l'instabilité du test). Piste : partager le flux (`shareIn`/`stateIn` dans la bonne portée) ou faire dériver l'un de l'autre.

## À trancher par l'architecte
Portée du partage (ViewModel, repository, application), politique de démarrage/arrêt, effet sur la mort du processus et les tests existants, cohérence avec l'ADR 011 et l'horloge commune.

## Avis de l'architecte (04/12/2026)

### Constat précisé
`savedByExternalId` (`HomeViewModel`, l. 146) n'est pas collecté deux fois mais **trois** :
1. `upcoming` (vignettes « Prochaines séances »), via `UpcomingWorkoutsRepository.ui(...)`, en `WhileSubscribed(5 s)` ;
2. `agenda` (« Mes séances », ticket 082), dans le `combine` d'`agendaFlow()`, en `WhileSubscribed(5 s)` ;
3. l'entrée des passes de pré-calcul (bloc `init`), collectée **en permanence** dans `viewModelScope` tant que le ViewModel vit (accueil en arrière-plan compris).

Chaque abonnement relance sa propre requête Room `observeSessions(null, débutDuJour, MAX)` à chaque écriture des tables suivies. Pour situer le gain : l'accueil observe déjà la table des séances par `planned`, `active` et `agendaSessions` ; on passe d'environ 6 requêtes par écriture à 4, sur une table de quelques dizaines de lignes. Le gain de performance est **négligeable** ; l'intérêt est la cohérence (une seule source de valeurs pour les trois consommateurs) et la suppression d'un écart de lecture entre eux.

### Option retenue : `shareIn` dans le ViewModel, sans valeur initiale
```kotlin
private val savedByExternalId: Flow<Map<String, SavedIntervalsSession>> =
    sessionRepository.savedIntervalsSessions(clock)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), replay = 1)
```
- **Portée : `viewModelScope` de `HomeViewModel`.** Les trois consommateurs sont dans ce ViewModel ; c'est la plus petite portée qui les couvre. La déclaration reste avant `upcoming`, `agenda` et le bloc `init` (ordre d'initialisation Kotlin : elle l'est déjà, l. 146).
- **`shareIn(replay = 1)`, pas `stateIn`.** `stateIn` impose une valeur initiale (`emptyMap()`) : la vignette afficherait un instant « non enregistrée » pour une séance enregistrée (scintillement), et surtout la première passe de pré-calcul partirait avec `savedIds = ∅`, calculerait les séances déjà enregistrées (positions et prévisions en trop, contraire au ticket 020 et à BUG-075), puis serait annulée par `collectLatest`. Avec `shareIn` sans valeur initiale, chaque consommateur attend la première vraie lecture Room, comme aujourd'hui. `replay = 1` donne la dernière valeur aux abonnés tardifs (vignette revenue au premier plan) sans nouvelle requête.
- **`SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS)`** (convention du fichier). En production, le collecteur permanent du pré-calcul garde le partage actif tant que le ViewModel vit : le comportement est alors celui de `Lazily`. Mais quand `upcomingRepository` ou `precalculator` est absent (tests, configuration sans Intervals.icu), il n'y a pas d'abonné permanent : `WhileSubscribed` garde le recalcul du jour à chaque réabonnement (revue M9) pour la vignette et l'agenda. `Eagerly` et `Lazily` sont écartés pour cette raison.
- Le reste du code est inchangé : `upcoming`, `agenda` et l'entrée des passes lisent `savedByExternalId` comme avant.

### Options écartées
- **Partage dans le repository ou à l'échelle de l'application** (`SessionRepository`, `AppContainer`) : il faudrait une portée applicative (ADR 011 : la racine de composition n'en fournit pas pour les flux Room), l'observateur Room vivrait autant que le processus, et le jour de début serait figé pour toute la vie du processus (M9). `NewSessionViewModel` lit aussi `savedIntervalsSessions(clock)`, mais dans un autre écran et un autre ViewModel : un abonnement de plus quand cet écran est ouvert ne mérite pas un état global.
- **Faire dériver le pré-calcul de l'état de la vignette** (`upcoming`) : le pré-calcul dépendrait d'un modèle d'affichage (`UpcomingUi`) et l'abonnerait en permanence (le `combine` de la vignette, profil compris, tournerait en arrière-plan) ; couplage inverse de ce qu'on veut. Écarté.

### Effets
- **Décalage vignette / pré-calcul** : réduit, **pas supprimé**. Les trois consommateurs reçoivent la même suite de valeurs, issue d'une seule requête ; mais chacun la traite dans sa propre coroutine (`combine` puis `collectLatest` pour les passes). Voir la vignette changer ne garantit toujours pas que la passe a vu le changement, ni qu'elle est finie. **Le helper `afterPrecalcPass` de BUG-194 reste nécessaire et valable** ; il ne doit pas être retiré ni assoupli.
- **Mort du processus** : aucun effet. Rien n'est sauvegardé (`SavedStateHandle` non utilisé ici) ; le ViewModel recréé relit Room à son premier abonné, comme aujourd'hui.
- **Changement de configuration** : le ViewModel survit, le partage aussi : la vignette recomposée reçoit la dernière valeur sans requête.
- **Accueil en arrière-plan** (autre écran par-dessus, appli en arrière-plan) : aujourd'hui, l'abonnement du pré-calcul tient déjà un observateur Room en vie tant que le ViewModel existe ; après le changement, c'est le même et le seul. `upcoming` et `agenda` s'arrêtent après 5 s comme avant ; à leur retour, ils reçoivent la valeur rejouée immédiatement.
- **Jour de début (M9) — seul changement de comportement interne.** En production, l'abonné permanent empêche le partage de redémarrer : le jour de début de `savedByExternalId` est figé à l'ouverture du ViewModel pour la vignette et l'agenda aussi (il l'était déjà pour le pré-calcul). Après minuit, la table contient en plus les séances de la veille : c'est un **sur-ensemble**. Sans effet visible : la vignette ne montre que les événements d'aujourd'hui à J+6, et l'agenda relie déjà les séances des jours affichés par `agendaSessions`. Le KDoc de `savedByExternalId` doit le dire.
- **Horloge commune (ticket 100)** : inchangée ; la même `clock` injectée sert au calcul du jour, aucune heure système ajoutée.
- **ADR 007** : `viewModelScope` est hors de son périmètre. Une exception de Room dans le partage remonte comme aujourd'hui dans l'abonnement du pré-calcul (même portée) : pas de nouveau chemin d'erreur.
- **Autres écrans** : aucun. `NewSessionViewModel` (liste « Choisir une séance Intervals.icu ») garde son propre abonnement.
- **Tests existants** : `PrecalculationAfterDeleteTest` (huit scénarios, `afterPrecalcPass`, `openedHome`), `CommonClockQaTest` et les tests de l'accueil ne devraient pas changer. Si l'un d'eux échoue, **ne pas ajuster le test pour le faire passer** : le signaler (voir « Gain et risque »).

### Gain et risque
Gain faible (cohérence, deux requêtes de moins par écriture sur l'accueil), risque faible si les deux pièges sont évités : la valeur initiale (`stateIn`) et le retrait de `afterPrecalcPass`. Je recommande de **faire** le ticket, en priorité basse, parce qu'il tient en une ligne et qu'il clarifie le modèle (une source, trois lecteurs). **Règle d'arrêt** : si la suite complète n'est pas verte sans toucher aux assertions existantes, ou si la stabilité de `PrecalculationAfterDeleteTest` (30 exécutions) se dégrade, on abandonne le changement et on **ferme le ticket** sans suite : il n'y a pas de défaut visible à corriger.

### Règle générale ?
Pas d'ADR. Une règle de conception pourrait en sortir plus tard (« dans un ViewModel, un flux Room lu par plusieurs consommateurs est partagé par `shareIn(viewModelScope, WhileSubscribed, replay = 1)`, sans valeur initiale quand une valeur vide aurait un sens métier »), mais un seul cas ne la justifie pas. À reconsidérer si un deuxième écran présente le même motif.

## Critères d'acceptation
- [x] **CA1** — Dans `HomeViewModel`, `savedByExternalId` est partagé par `shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), replay = 1)` ; **pas** de `stateIn` ni de valeur initiale. `upcoming`, `agenda` et l'entrée des passes de pré-calcul lisent ce flux partagé ; aucun autre appel à `savedIntervalsSessions(clock)` dans `HomeViewModel` (vérifié en revue).
- [x] **CA2** — KDoc de `savedByExternalId` mis à jour : un seul abonnement Room pour les trois lecteurs ; jour de début fixé au premier abonnement et gardé tant qu'un lecteur reste abonné (le pré-calcul l'est en permanence), ce qui donne un sur-ensemble après minuit, sans effet visible. Le commentaire de l'entrée des passes (`init`) et le KDoc de `PassDispatcher` dans `PrecalculationAfterDeleteTest` sont corrigés : « un seul abonnement partagé, traité dans des coroutines distinctes » au lieu de « deux abonnements Room distincts ».
- [x] **CA3** — Nouveau test JVM (ex. dans `app/src/test/kotlin/app/fuel/feature/home/`, Room en mémoire, mêmes faux que `PrecalculationAfterDeleteTest`) : une séance Intervals.icu est **déjà enregistrée** avant l'ouverture de l'accueil ; à l'ouverture, (a) la vignette ne passe jamais par l'état « non enregistrée » pour cet événement (toutes les valeurs de `upcoming` collectées le relient à la séance dès qu'il apparaît), (b) la première passe ne calcule pas cette séance (aucune position ni prévision demandée pour elle). Ce test échoue si l'on remplace `shareIn` par `stateIn(…, emptyMap())`.
- [x] **CA4** — Aucun changement visible : vignettes, « Mes séances », badge « Terminée », pré-calcul (ticket 025, 020, BUG-075) identiques.
- [x] **CA5** — `PrecalculationAfterDeleteTest` inchangé dans ses assertions et son helper `afterPrecalcPass` (seul le KDoc évolue, CA2) ; `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest' --rerun` × 30 de suite : 30/30 verts (noter la commande et le résultat dans la fiche).
- [x] **CA6** — Aucune heure réelle ni attente (`TestClockGuardTest` vert) ; `./gradlew spotlessApply` puis `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : BUILD SUCCESSFUL, sans modification d'assertion d'un test existant.
- [ ] **CA7 (règle d'arrêt)** — Si CA5 ou CA6 ne peut être tenu sans modifier une assertion existante, le développeur ne force pas : il le note dans la fiche et le ticket est fermé sans changement de production.

## Réalisation (développeur, 04/12/2026)
Branche `feature/105-seances-enregistrees-partagees` (depuis `integration/021-kerozen` @ 34d7239). Avis de l'architecte suivi à la lettre ; règle d'arrêt (CA7) **non déclenchée** : aucune assertion existante modifiée.

### Production (une ligne)
`HomeViewModel.savedByExternalId` : `sessionRepository.savedIntervalsSessions(clock).shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), replay = 1)`. Pas de `stateIn`, pas de valeur initiale. `upcoming`, `agenda` et l'entrée des passes de pré-calcul lisent ce flux ; aucun autre appel à `savedIntervalsSessions(clock)` dans `HomeViewModel` (CA1).

### Commentaires (CA2)
- KDoc de `savedByExternalId` : un seul abonnement Room pour les trois lecteurs, pourquoi pas de valeur initiale, `replay = 1`, jour de début fixé au premier abonnement et gardé tant qu'un lecteur reste abonné (pré-calcul en permanence), sur-ensemble après minuit sans effet visible.
- Commentaire de l'entrée des passes (`init`) : même abonnement partagé que les vignettes, traité dans une coroutine distincte.
- KDoc de `PassDispatcher` (`PrecalculationAfterDeleteTest`) : « un seul abonnement partagé, traité dans des coroutines distinctes » au lieu de « deux abonnements Room distincts ». Aucune autre ligne de ce test modifiée (`afterPrecalcPass` et assertions inchangés, CA5).

### Nouveau test (CA3)
`app/src/test/kotlin/app/fuel/feature/home/SavedSessionsSharedAtOpeningTest.kt` (Robolectric, Room en mémoire, `MockIntervals`, mêmes faux que `PrecalculationAfterDeleteTest`, horloge `Clock.fixed`). Semaine Intervals.icu chargée et séance 92000003 enregistrée **avant** l'ouverture ; à l'ouverture :
- (a) toutes les valeurs de `upcoming` collectées où l'événement apparaît le relient à la séance ;
- (b) la première passe ne le calcule pas : aucun pré-calcul pour lui, aucune prévision à son départ, une seule prévision (92000001), une seule position, une seule passe.

**Contre-épreuve** (modification temporaire, non commitée) : `shareIn` remplacé par `stateIn(…, emptyMap())` → le test échoue 5/5 sur (a) (`vignette affichée un instant sans sa séance enregistrée : [null, 1]`) ; avec (a) neutralisée, il échoue 3/3 sur (b) (pré-calcul présent pour 92000003). Avec `shareIn` : 8/8 verts avec `--rerun`.

### Preuves
- CA5 : `./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest' --rerun` × 30 de suite : **30/30 verts** (8 tests par exécution, 0 échec).
- CA6 : `./gradlew spotlessApply` puis `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` : **BUILD SUCCESSFUL** (app 2216, data 188, engine 494, network 143 tests, 0 échec ; `TestClockGuardTest` vert). Aucune attente ni heure réelle ajoutée.
- CA4 : aucun changement visible (aucun écran, texte ni ressource touché ; tests de l'accueil, 025, 020, BUG-075 verts sans modification).

### Comment tester
`./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.SavedSessionsSharedAtOpeningTest' --tests 'app.fuel.feature.home.PrecalculationAfterDeleteTest' --rerun`. Sur téléphone : accueil avec une séance Intervals.icu déjà enregistrée, la vignette affiche « Enregistrée » dès son apparition (comportement identique à avant).

### Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/home/HomeViewModel.kt`
- `app/src/test/kotlin/app/fuel/feature/home/PrecalculationAfterDeleteTest.kt` (KDoc seulement)
- `app/src/test/kotlin/app/fuel/feature/home/SavedSessionsSharedAtOpeningTest.kt` (nouveau)
- `docs/tickets/105-seances-enregistrees-lues-une-fois.md`

## Revue et QA (04/12/2026, branche `integration/vague5`)
Verdict : **validé**, sans correction. CA7 (règle d'arrêt) non déclenché. Détail : `docs/tests.md` § 108.
- CA1 : `shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), replay = 1)`, pas de `stateIn` ni de valeur initiale ; un seul appel à `savedIntervalsSessions(clock)` dans `HomeViewModel` (l. 159), lu par `upcoming` (l. 164), `agenda` (l. 206) et l'entrée des passes (l. 248).
- CA2 : KDoc et commentaires conformes à l'avis de l'architecte.
- CA3 : contre-épreuve refaite (`stateIn(…, emptyMap())`, non commitée) : `SavedSessionsSharedAtOpeningTest` échoue (`AssertionError`, l. 203) ; avec `shareIn` il passe.
- CA5 : diff de `PrecalculationAfterDeleteTest` limité au KDoc de `PassDispatcher` (6 lignes de commentaire) ; `PrecalculationAfterDeleteTest` + `SavedSessionsSharedAtOpeningTest` avec `--rerun` × 30 de suite : **30/30 verts** (8 + 1 tests par exécution).
- CA4, CA6 : aucun écran ni texte touché ; passage complet vert (voir § 108).
- Remarque mineure non corrigée : la ligne du KDoc de `PassDispatcher` réécrite dépasse 120 colonnes (commentaire, sans effet ; spotless ne la signale pas).

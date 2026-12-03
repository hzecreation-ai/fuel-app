# BUG-183 — `OfflineJourneyTest` échoue chaque jour à partir de 14 h (horloge réelle de la météo)

- **Statut** : en revue — corrigé dans le test, 03/12/2026, branche `fix/BUG-126-175-tests-instables` (avec BUG-126 et BUG-175)
- **Gravité** : mineure pour l'appli (aucun effet), **bloquante pour la CI l'après-midi** : rouge chaque jour à partir de 14 h (heure du fuseau de la machine ; 14 h UTC en CI)
- **Lié à** : ticket 090 (horloge `TestClocks.noonToday()`), ticket 020 (parcours hors ligne), BUG-022 (départ passé)

## Constat
`OfflineJourneyTest` « full journey works offline with clear messages for weather and Intervals » s'arrête ligne 209 : le message « réseau indisponible » de la météo n'apparaît pas en 10 s (`ComposeTimeoutException`). Vu par le développeur du 098 (y compris sur `develop`, alors que la CI de `develop` était verte) et dans cette branche : vert à 13 h 59 (heure de Paris), rouge à 14 h 02 en suite complète, puis rouge **3 fois sur 3** lancé seul vers 14 h 05.

## Cause (prouvée)
**Ni la charge de la machine ni l'ordre des tests : l'heure de passage.** Depuis le 090, le formulaire de Nouvelle séance du test utilise une horloge arrêtée à **midi du jour** (`TestClocks.noonToday()`) : le départ proposé est midi. Mais le client météo du test était construit sans horloge (`OpenMeteoClient(HttpClientFactory.create(offlineEngine))`), donc avec l'**horloge réelle** (`Clock.systemUTC()` par défaut). Avant toute requête, `OpenMeteoClient.coverage` compare le départ à l'heure courante : un départ à plus d'une heure dans le passé (`PAST_HOURS = 1`) donne `PAST` et le message « départ passé » (BUG-022), pas l'erreur réseau. D'où :
- avant 14 h : départ de midi à moins d'une heure de l'heure ronde courante ⇒ requête tentée ⇒ erreur réseau ⇒ vert ;
- à partir de 14 h : départ « passé » ⇒ autre message ⇒ échec à coup sûr.

La CI de `develop` était verte parce qu'elle avait tourné le matin (UTC).

## Correction (test seulement)
Le client météo reçoit la même horloge que le formulaire : `OpenMeteoClient(HttpClientFactory.create(offlineEngine), clock)` (commentaire dans le test). C'était le seul `OpenMeteoClient` des tests de l'appli construit sans horloge. Aucun changement du code de production : dans l'appli, formulaire et client lisent la même heure réelle.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.OfflineJourneyTest' --rerun` **l'après-midi** (après 14 h) : vert (2 fois sur 2 à 14 h 10, rouge 3 fois sur 3 avant la correction).
- Suite complète `./gradlew :app:testDebugUnitTest --rerun` : voir les mesures de BUG-175.

## Tests modifiés
`app/src/test/kotlin/app/fuel/OfflineJourneyTest.kt` (horloge du test passée au client météo et au dépôt des séances à venir, avec un commentaire). Aucun test retiré.

## Piste du dépôt des séances à venir (indice du 091)
Le développeur du 091 a vu l'arrêt ligne 210 (`upcoming_offline_empty`) dans sa version du fichier (numéros de ligne décalés par ses changements) et soupçonnait `UpcomingWorkoutsRepository`, réglé sur l'heure système. Vérifié : ce dépôt ne lit l'heure que pour espacer les requêtes (`minIntervalMillis = 0` dans ce test) et dater la réponse ; il ne compare rien à l'heure du formulaire, il n'explique donc pas l'échec de l'après-midi. Il reçoit tout de même l'horloge du test (`nowMillis = clock::millis`) par cohérence. L'échec reproduit ici (14 h 02 et 14 h 05) est bien celui de la météo, et la correction ci-dessus le fait disparaître (vert après 14 h, en suite complète comprise). Aucun changement du code de production (l'horloge commune de l'appli est le ticket 100).

## Autres parcours vérifiés (même défaut possible l'après-midi ?)
Revue des tests qui fixent l'heure par `TestClocks.noonToday()` / `AppContainer.useClock` (`HomeStartFlowQaTest`, `LiveReadyQaTest`, `AccessibilityAuditTest`, `CloseFlowNavTest`, `HomeRecordNavQaTest`, `NavigationShellTest`, `NavigationShellCaptureTest`, `TabStackQaTest`, `ThemeColorsCaptureTest`) : aucun ne construit de client météo ni ne déclenche de récupération météo ; `HomeRecordNavQaTest` et `TabStackQaTest` remplacent le dépôt des séances à venir par une source factice (heure utilisée seulement pour l'espacement des requêtes). Pas d'autre comparaison « départ de midi / heure réelle » repérée. La suite complète passe après 14 h (mesures dans BUG-175).

## Revue + QA (03/12/2026)
**Verdict : favorable pour la correction ; une réserve sur « Autres parcours vérifiés ».** Détails : `docs/tests.md` §93.
- Cause confirmée : `OfflineJourneyTest` de `develop` rouge ligne 209 avec un JVM à 14 h 2x locale (`Africa/Casablanca`), et en simulant 22 h (fuseau `Asia/Tokyo`).
- Correction vérifiée : vert à 14 h 2x locale et dans 5 fuseaux (heures locales de 2 h à 22 h). Le test ne dépend plus de l'heure réelle pour la météo ; horloge passée aussi au dépôt des séances à venir (cohérence). Garde-fou `TestClockGuardTest` vert.
- **Réserve** : la revue par lecture des autres parcours (« pas d'autre comparaison ») est démentie à l'exécution : en simulant l'après-midi par le fuseau, `CloseFlowNavTest` est rouge dès 15 h 41 locale et 5 classes `MainScaffold` vers 17 h 30 à 22 h 30, aussi sur `develop`. Fiche **BUG-186** (cause dans le code de production : heure réelle encore lue, ticket 100). Hors du périmètre de cette branche.
- **Statut proposé** : terminé.

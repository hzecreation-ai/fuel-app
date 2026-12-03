# BUG-190 — L'horloge commune garde le fuseau du démarrage de l'appli : « aujourd'hui » décalé après un changement de fuseau

- **Statut** : en revue — constaté en revue + QA du ticket 100 (03/12/2026), corrigé le 03/12 (branche `fix/BUG-190-191-fuseau`)
- **Gravité** : mineure (cas du voyage, appli restée en mémoire ; jour décalé de ±1 pendant quelques heures au plus, aucune donnée modifiée)
- **Lié à** : ticket 100 (horloge commune), BUG-191 (même racine dans les tests : fuseau de l'horloge ≠ fuseau de l'affichage)

## Contexte
`AppContainer.clock` vaut `Clock.systemDefaultZone()`, créé **une fois par processus** (`by lazy`). La doc Java le dit : le fuseau est figé à la création de l'horloge. Or Android change le fuseau par défaut du processus quand le téléphone change de fuseau (voyage, `ACTION_TIMEZONE_CHANGED`), et l'affichage (`ZoneId.systemDefault()` : `HeroBlock.heroDate`, `startText` du résultat, `SessionFormat`, liste de l'accueil…) suit, lui, le nouveau fuseau.

Avant le ticket 100, l'accueil (`HomeScreen` : `today = LocalDate.now()`, `clock = Clock.systemDefaultZone()` par défaut, relus à chaque recomposition), le bandeau « Aujourd'hui / Demain » du résultat (`LocalDate.now(zone)`) et les ViewModels (historique, nouvelle séance, replanification : horloge créée à l'ouverture de l'écran) prenaient le fuseau courant. Depuis le ticket 100, tous prennent le fuseau du démarrage du processus. Seul `HomeViewModel` le faisait déjà.

## Étapes
1. Appli ouverte à Paris (processus vivant : séance en cours, ou simplement en arrière-plan).
2. Voyage vers un fuseau éloigné (par exemple Tokyo, +8 h) ; le téléphone passe à l'heure locale.
3. Revenir dans l'appli sans qu'Android ait tué le processus, entre minuit heure de Tokyo et minuit heure de Paris (8 h par jour).

Preuve (test Robolectric temporaire, non gardé) : `TimeZone.setDefault(Europe/Paris)`, lecture de `container.clock.zone`, puis `TimeZone.setDefault(Asia/Tokyo)` :
`clock.zone avant=Europe/Paris après=Europe/Paris systemDefault=Asia/Tokyo`.

## Attendu
Comme avant le ticket 100 : « aujourd'hui » (bande de la semaine, jour choisi de l'accueil, « Aujourd'hui / Demain », date passée refusée au formulaire, historique) suit le fuseau du téléphone, le même que celui de l'affichage des heures.

## Obtenu
Le jour courant est calculé dans le fuseau du démarrage, les dates des séances dans le nouveau fuseau : la bande de la semaine marque « aujourd'hui » la veille (ou le lendemain) de la date affichée sur les séances, une séance du jour peut être dite « Demain », jusqu'à ce qu'Android tue le processus.

## Proposition (décision de l'architecte)
- Horloge commune qui suit le fuseau du système, par exemple une petite classe `Clock` dont `getZone()` rend `ZoneId.systemDefault()` et `instant()` l'instant système (seule lecture permise, toujours dans `AppContainer.kt`) ; les tests continuent de la remplacer par `TestClocks.fixed()`.
- Ou, plus large : afficher partout dans le fuseau de l'horloge commune (`clock.zone`) au lieu de `ZoneId.systemDefault()`, ce qui réglerait aussi BUG-191.
- À vérifier sur le S25 : changer le fuseau dans Paramètres > Date et heure avec l'appli ouverte.

## Réalisation (developpeur, 03/12/2026)

Branche `fix/BUG-190-191-fuseau`, partie de `integration/vague3` (e30412c). Première option de la proposition (la plus simple) : l'affichage reste au fuseau du système, l'horloge commune le suit.

### Fait
- **`SystemZoneClock`** (objet `internal`, en bas de `AppContainer.kt`) : `Clock` dont `getZone()` relit `ZoneId.systemDefault()` à chaque appel ; `instant()` / `millis()` délèguent à un `Clock.systemDefaultZone()` interne (seule lecture de l'heure système, déjà l'exception justifiée de `AppContainer.kt` dans `ProductionClockGuardTest` : garde-fou inchangé) ; `withZone(zone)` rend une horloge système au fuseau fixe `zone`, comme `Clock.systemDefaultZone().withZone(zone)`.
- **`AppContainer.clock`** vaut `SystemZoneClock` (KDoc complétée). Toujours remplaçable par `TestClocks.fixed()` / `useClock()` dans les tests.
- Vérifié : les lecteurs du fuseau (`HomeScreen`, `HomeViewModel`, `ReplanViewModel`, `HistoryModel`, `SessionPrecalculator`, `SessionReplanner`, `SavedIntervalsSessions`…) lisent `clock.zone` ou `LocalDate.now(clock)` au moment du calcul, pas une seule fois par processus : ils suivent le nouveau fuseau. Les ViewModels qui figent un jour à leur ouverture se comportent comme avant le ticket 100 (horloge créée à l'ouverture de l'écran).

### Tests
- Nouveau `app/src/test/kotlin/app/fuel/SystemZoneClockTest.kt` (Robolectric ; fuseau du JVM réglé sur Paris avant chaque test, restauré après) : `container.clock.zone` passe de Paris à Tokyo après `TimeZone.setDefault` (même instance de conteneur) ; `SystemZoneClock.zone` suit Paris → Tokyo → UTC ; `withZone(Tokyo)` reste à Tokyo quand le système passe à New York. Aucune lecture de l'heure (seul le fuseau est vérifié).
- Aucun test modifié ni retiré pour ce bug.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests 'app.fuel.SystemZoneClockTest' --tests 'app.fuel.ProductionClockGuardTest'` : verts (aussi avec `JAVA_TOOL_OPTIONS=-Duser.timezone=Asia/Tokyo`, `UTC`, `Pacific/Kiritimati`, `America/Los_Angeles`).
- Sur le S25 (non fait, à faire en recette) : appli ouverte, Paramètres > Date et heure > fuseau manuel vers Tokyo, à une heure où les deux fuseaux ne sont pas le même jour (par exemple entre 16 h et minuit heure de Paris) ; revenir dans l'appli sans la fermer : la bande de la semaine marque « aujourd'hui » le jour de Tokyo, comme les dates des séances.

### Hypothèses
- L'option « afficher partout au fuseau de `clock.zone` » n'est pas retenue : plus large (tous les formateurs), et inutile une fois l'horloge alignée sur le système.

# ADR 011 — Coque de navigation hors de `ui/` et racine de composition de `:app`

- **Statut** : **accepté (04/12/2026, chef de projet, revue + QA du 101 favorables)** — proposé le 04/12/2026 par l'architecte, mis en œuvre par le ticket 101.
- **Origine** : dette laissée par le ticket 094 (hypothèses et « Avis sur les hypothèses » de sa revue + QA), revue de conception du 02/12/2026 (`docs/revues/2026-12-02-revue-conception.md`, recommandations 9 et 11).
- **Liens** : ADR 001 (DI manuelle, `AppContainer`), ADR 009 (interface remplaçable : kit `ui/components`, thème `ui/theme`), `docs/architecture.md` §4, tickets 092 (découpage de la navigation), 094 (package domaine), 101.
- **Numérotation** : 008 reste réservé à l'OAuth Intervals.icu (ticket 054).

## Contexte
Le 092 a découpé la navigation et l'a rangée dans `ui/` : `ui/FuelApp.kt` (`FuelApp`, `FuelRoot`, `MainScaffold`, `appViewModelFactory`) et `ui/navigation/` (routes typées, un graphe par fonctionnalité, `StartSessionViewModel`, `appContainer()`, `openTab`, `closeFlow`…). Ces fichiers **assemblent les écrans** : ils importent tous les `feature/*`.

Le 094 a posé la règle « `ui/` n'importe aucun `feature/` » et l'a vérifiée par `PackageDependencyGuardTest`, mais avec une exemption nommée pour ces deux emplacements (`COMPOSITION_ROOT`). `ui/` mélange donc deux natures :
- le **kit graphique** (thème J, composants, `SportUi`, `HeadlineVerb`), socle que toutes les fonctionnalités lisent et qui ne doit dépendre d'aucune ;
- la **coque**, qui dépend de toutes les fonctionnalités.

Constat dans le code (develop @ dc3e857, 100 et 094 fusionnés) :
- aucun fichier de `feature/`, `domain/`, `repository/`, `reminders/` ou `location/` n'importe `app.fuel.ui.navigation` ni `FuelApp`/`MainScaffold` : seule `MainActivity` (racine) importe la coque. Déplacer la coque ne crée donc aucun cycle ;
- les routes portent toutes un `@SerialName` (chemins des anciennes routes en chaînes) : leur chemin ne dépend pas du package Kotlin. Aucun lien profond, aucune règle R8/ProGuard, aucun filtre de CI ne cite le package.

## Options
1. **Garder la coque dans `ui/` avec l'exemption** (état du 094). Écartée : la règle « `ui/` = socle » a une exception par chemin de fichier ; un nouvel écran assemblé ailleurs dans `ui/` serait accepté par erreur si le chemin est proche, et le kit graphique n'est pas isolable (ADR 009).
2. **`FuelApp.kt` à la racine `app.fuel`, à côté de `MainActivity`**, graphes dans `app.fuel.navigation`. Écartée : la racine contient aujourd'hui la DI et le cycle de vie Android (`AppContainer`, `FuelApplication`, `MainActivity`, `BackgroundErrors`, `SuspendCatching`) sans Compose ; y ajouter la coque Compose mélange deux rôles, et la coque serait coupée en deux packages.
3. **Un package `app.fuel.shell`.** Écartée pour le nom seulement : « navigation » est le terme de la revue, du 092 et d'`architecture.md`, et décrit ce que contient le package (NavHost, routes, graphes, barre d'onglets).
4. **Un seul package `app.fuel.navigation`** qui reçoit `FuelApp.kt` et tout `ui/navigation/` (fusion des deux packages actuels). **Retenue.**

## Décision
- **Package `app.fuel.navigation`**, dossier `app/src/main/kotlin/app/fuel/navigation/` : `FuelApp.kt` et les 10 fichiers de `ui/navigation/` (`Routes.kt`, `NavigationActions.kt`, `StartSession.kt`, `HomeGraph.kt`, `HistoryGraph.kt`, `ProductsGraph.kt`, `SettingsGraph.kt`, `SessionGraph.kt`, `FuelingGraph.kt`, `LiveGraph.kt`), noms de fichiers et de déclarations inchangés. Pas de sous-package : la coque et ses graphes forment une seule unité (fonctions `internal` partagées).
- **Racine de composition de `:app`** = les fichiers de la racine `app.fuel` (`AppContainer.kt`, `FuelApplication.kt`, `MainActivity.kt`) **et** `navigation/`. Ce sont les **seuls** endroits du code livré qui peuvent importer `feature/*`.
- **Règles de dépendance après le 101** (vérifiées par `PackageDependencyGuardTest`, **sans aucune exemption par chemin**) :
  | Package | N'importe pas |
  |---|---|
  | `ui/` (kit, thème, `SportUi`, `HeadlineVerb`) | `feature/`, `navigation/` |
  | `domain/` | `feature/`, `navigation/`, `ui/`, Compose, `app.fuel.R` |
  | `repository/` | `feature/`, `navigation/`, `ui/`, Compose, `app.fuel.R` |
  | `feature/x` | `navigation/` ; un autre `feature/y` hors `SHARED_DISPLAY` (inchangé) |
  | `reminders/`, `location/` | `navigation/` (le reste non contrôlé, comme aujourd'hui) |
  | `navigation/`, racine `app.fuel` | non contrôlés (racine de composition) |
- **`domain/` et `repository/` sans ressources** : un service ou un dépôt renvoie des valeurs et des codes (énumérations), jamais un identifiant de ressource ; la traduction en texte se fait dans l'écran (`ReplanIssue` traduit dans `ReplanPanel`, comme `ReplanFailure.messageRes()`). Même principe que le moteur (ADR 006).
- **Implémentations de dépôt dans `repository/`** : `IntervalsPlannedWorkoutSource` rejoint son interface `PlannedWorkoutSource` (`repository/IntervalsPlannedWorkoutSource.kt`). `IntervalsError` et `MissingField.labelRes()` (textes) restent dans `feature/session/IntervalsPick.kt`.

## Conséquences
- **+** `ui/` redevient un socle sans dépendance vers les écrans : le kit peut être remplacé ou extrait sans toucher à la coque (ADR 009).
- **+** La règle du garde-fou se lit sans liste d'exceptions ; un import d'écran dans `ui/` ou un import de la coque depuis un écran est signalé quel que soit le nom du fichier.
- **+** `domain/` ne lit plus `R` : il se teste et se relit comme du code métier, sans ressources Android.
- **−** Déplacement de 11 fichiers de production et d'une vingtaine de fichiers de tests (imports, `package`) : conflits probables avec toute branche ouverte qui touche la navigation ; à faire quand aucune n'est en cours.
- **−** Le nom de classe complet de `StartSessionViewModel` change, donc la clé par défaut de son `ViewModelStore`. Sans effet en usage normal (même build). Si un état sauvegardé par la version précédente était restauré après la mise à jour, l'ancienne clé serait ignorée et le ViewModel recréé vide (pas de plantage ; au pire un événement de démarrage en attente perdu, cas pratiquement impossible).
- Hors de cette décision : le modèle d'affichage des séances à venir partagé par `feature/home` et `feature/session` (`UpcomingUi`, `ui()`, `target()`) reste dans `SHARED_DISPLAY` ; un package d'affichage commun sera décidé si un troisième écran en a besoin.

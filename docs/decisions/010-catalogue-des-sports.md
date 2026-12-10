# ADR 010 — Catalogue des sports dans le moteur

- **Statut** : **accepté (03/12/2026, architecte)** — décision mise en œuvre par le ticket 083 (revue + QA favorables) ; à entériner par le porteur avec la recette du 083.
- **Origine** : revue de conception du 02/12/2026 (`docs/revues/2026-12-02-revue-conception.md`, §1, recommandations 1 à 3), ticket 083.
- **Liens** : ADR 006 (moteur isolé), ADR 007 (règle de code vérifiée par un garde-fou), ADR 009 (interface remplaçable), `docs/architecture.md` §4. Tickets qui s'appuient dessus : 084 (natation), 085 (triathlon).
- **Numérotation** : 008 reste réservé à l'OAuth Intervals.icu (ticket 054).

## Contexte
Avant le 083, `Sport { CYCLING, RUNNING, TRAIL }` était rangé dans `:data`, doublé d'`EnduranceSport` dans `:engine` (correspondance manuelle dans `SessionCalculator`). Les règles propres à chaque sport étaient implicites : 26 tests `== Sport.X` dans 10 fichiers, dont une dizaine non vérifiés par le compilateur. Un nouveau sport serait tombé en silence dans la branche « par défaut » (« flasque » pour un nageur, pas de mode puissance…). L'icône était écrite en 3 copies, les libellés en 2. `:network` dépendait de `:data` pour le sport et les identifiants Intervals.icu.

L'ajout de la natation (084) et du triathlon (085) est prévu : il faut qu'ajouter un sport soit guidé par le compilateur et non par une recherche dans le code.

## Options
1. **Garder `Sport` dans `:data`** et ajouter des fonctions d'extension par règle. Écartée : le moteur ne voit toujours pas le sport (double énumération), `:network` reste lié à `:data`.
2. **Un module ou un package de modèle du domaine séparé** (ex. `:domain`, ou `app.fuel.engine.model`). Écartée : un module Gradle de plus pour une énumération et deux ou trois types ; le moteur porte déjà les autres types partagés du domaine à sa racine (`SweatProfile`, `IntensityLevel` depuis le 086). Un sous-package `model/` n'existe pas dans le code ; le créer pour un seul fichier n'apporte rien.
3. **`Sport` à la racine de `:engine`, avec des caractéristiques déclaratives**, sans règle de comparaison ailleurs. Retenue.

Sur le contenu du catalogue, la revue proposait aussi une caractéristique **`perceivedProfile`** (table d'effort perçu par sport). **Non retenue** : le moteur sans capteur utilise aujourd'hui la même table pour tous les sports ; la caractéristique n'aurait eu qu'une valeur et aucun lecteur, et ses valeurs pour la natation relèvent d'un choix métier du PO (084). Elle sera ajoutée par le ticket qui en aura besoin.

## Décision
- `app.fuel.engine.Sport` (`:engine`, Kotlin pur) est **le seul endroit** qui dit ce que chaque sport permet : `supportsPower`, `supportsCourseEstimate`, `container` (`DrinkContainer.BOTTLE` / `FLASK`), `canFuelDuringEffort`. `EnduranceSport` disparaît.
- **Règle de code** : hors de `Sport.kt`, aucun sport n'est comparé à une constante (`==`, `!=`, `equals`, `in setOf(…)`, table `mapOf(Sport.X to …)`, `when` avec `else`). Une règle passe par une caractéristique, ou par un `when` **exhaustif sans `else`** quand c'est un choix propre à un endroit (texte, table de types). Vérifié par `SportCatalogGuardTest` (`:app`, parcourt les quatre modules).
- **Une caractéristique n'entre au catalogue que si une règle la lit** (ou va la lire dans un ticket planifié). Exception actuelle : `canFuelDuringEffort`, demandé par le 083 et vrai pour les trois sports, prévu pour 084 ; si 084 ne s'en sert pas, la retirer.
- Correspondances hors du moteur, une seule chacune : `app.fuel.ui.SportUi` (libellé, icône, verbe du titre, mots du contenant) et `IntervalsSportTypes` dans `:network` (types Intervals.icu ↔ `Sport`), toutes deux en `when` exhaustif.
- **Dépendances** : `:network → :engine` seulement ; `:network` ne dépend plus de `:data` (identifiants Intervals.icu passés en paramètres ; règles de validité dans `IntervalsClient`).
- **Stockage** : le sport est stocké par son **nom** (Room, DataStore, export). Ne jamais renommer une constante ; l'ordre des constantes sert au tri de l'export.

## Conséquences
- **+** Ajouter un sport = une constante dans `Sport`, puis ce que le compilateur réclame (`SportUi`, `IntervalsSportTypes`, textes en `when` exhaustif), chaînes et icône. Aucune migration Room.
- **+** Le moteur reçoit le sport tel quel ; plus de double énumération ni de conversion par `valueOf`.
- **+** `:network` se teste sans `:data`.
- **−** Le garde-fou est textuel : il ne voit pas une comparaison par le nom ou l'ordinal, ni des parenthèses imbriquées sur plus d'un niveau. La revue de code reste nécessaire.
- **−** Des règles d'un sport nouveau qui ne sont pas encore exprimées (rien à boire dans l'eau, sudation en eau froide) ne seront pas détectées par le compilateur : elles demandent une caractéristique nouvelle, décidée avec le PO dans le ticket du sport (084).
- **−** Le triathlon (085) ne se résout pas par le catalogue : une séance multi-sports demande des segments (modèle de données, échéancier), à traiter par son propre ADR si besoin.
- Remarque : `ui/SportUi.kt` lit `HeadlineVerb` de `feature/home` (socle qui dépend d'une fonctionnalité). Sans gravité ; à déplacer dans `ui/` si un deuxième écran l'utilise.

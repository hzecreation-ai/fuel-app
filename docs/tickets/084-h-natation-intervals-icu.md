# Ticket 084-h — Natation : import Intervals.icu (`Swim`, `OpenWaterSwim`)

- **Statut** : à faire
- **Taille** : S
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-e
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — CA17 ; décision D1

## Objectif
Pré-remplir une séance de natation depuis une séance planifiée Intervals.icu, avec la bonne variante.

## Vérification de l'API (architecte, 08/12/2026)
La documentation officielle de l'API (`https://intervals.icu/api/v1/docs`, schéma OpenAPI) liste les types `Swim` et `OpenWaterSwim` dans l'énumération des types d'activité. Leur présence dans le champ `type` d'un **événement planifié** (`/athlete/{id}/events`) est à constater sur une vraie séance planifiée du porteur au début du ticket (réponse notée ici), comme pour les autres types de l'ADR 004.

## Critères d'acceptation
- [ ] CA1 — `IntervalsSportTypes.typesOf(SWIMMING) = { "Swim", "OpenWaterSwim" }` ; nouvelle correspondance unique type → variante (`when` exhaustif sur `WaterVenue` : `POOL` ↔ `Swim`, `OPEN_WATER` ↔ `OpenWaterSwim`), dans `:network`, sans comparaison de sport.
- [ ] CA2 — `PlannedWorkoutMapper` : `Swim` ⇒ natation piscine ; `OpenWaterSwim` ⇒ natation eau libre **sans ravitaillement** (`feedSupport = false`) ; durée reprise ; aucune puissance ni FTP ; pas de température de l'eau (défaut du moteur). Le formulaire pré-rempli (084-e) montre la variante.
- [ ] CA3 — Type inconnu : comportement actuel inchangé (champ « Sport » à compléter). Types des autres sports inchangés.
- [ ] CA4 — Masquage (D6) : aujourd'hui ces séances s'affichent déjà dans l'accueil comme un sport inconnu ; dès ce ticket, elles ouvriraient le formulaire de natation. Ce ticket est donc **fusionné après 084-g et juste avant 084-j**, sans version installée sur le S25 ni publiée entre les deux (noté dans la PR).
- [ ] CA5 — Tests `MockEngine` (`:network`) : un événement de chaque type, un type inconnu ; test de l'appli (pré-remplissage). ADR 004 : table des types complétée (ligne natation).
- [ ] CA6 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Fichiers concernés
`network/.../intervals/IntervalsSportTypes.kt`, `PlannedWorkoutMapper.kt`, `app/.../domain/PlannedWorkoutRules.kt`, `feature/session/IntervalsSection.kt` ; tests `:network` et `:app` ; `docs/decisions/004-integration-intervals-icu.md` (table des types).

## Hors périmètre
Regroupement des séances d'un triathlon (085-g). Ravitaillement déduit d'Intervals.icu (aucun champ prévu).

## Notes reportées par la revue + QA du 084-e (08/12/2026)
- **Pré-remplissage du lieu** : `SessionPrefill` n'a pas de champ d'eau au 084-e. Pour que « le formulaire pré-rempli montre la variante » (CA2), ajouter le lieu (`waterVenue`) à `SessionPrefill` et l'appliquer dans `SessionForm.prefilled` **après** `withSport` (qui remet le lieu à sa valeur par défaut, piscine). Ravitaillement toujours à faux, température de l'eau vide (défaut du moteur).
- **Bandeau météo du résultat** (`ResultSource`) : voir la note reportée au 084-f ; à traiter avant que ces séances n'arrivent dans l'appli.
- `pickWorkout` appelle `weather.fetch()` : sans effet pour un sport d'eau (garde de `SessionWeatherController.startFetch`, test du 084-e « fetching the weather on a swimming session asks neither position nor forecast »).

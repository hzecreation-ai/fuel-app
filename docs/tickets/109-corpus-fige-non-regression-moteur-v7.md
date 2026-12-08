# Ticket 109 — Corpus figé de non-régression du calcul de séance (moteur v7)

- **Statut** : à faire — découpage de l'ADR 013 validé par le porteur (08/12/2026)
- **Taille** : S (passe à M si la partie composition / échéancier, CA4, se révèle longue : le signaler avant de la réduire)
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : aucune. **Doit être fusionné avant** 110, 111 et 112 (il les protège).

## Besoin
[ADR 013](../decisions/013-regles-par-sport-et-calcul-de-seance.md) § 3 « Garanties » : avant de déplacer l'aiguillage du calcul de séance dans `:engine` (110), d'y ajouter les règles par sport (111) et de brancher l'échéancier par sport (112), **figer le comportement actuel** (moteur `ENGINE_VERSION = 7`) sur quelques milliers de cas, pour prouver que ces trois tickets ne changent **aucun chiffre, aucun avertissement, aucune erreur, aucun horaire**.

Ce ticket **ne modifie aucun code de production** : il ajoute un générateur, un fichier de référence et un test de comparaison.

## Constitution du jeu de cas

### Surface exercée
Les appels **de l'appli**, dont la signature ne change pas pendant 110 à 112 :
- `SessionCalculator(parameters).calculate(SessionRequest)` → `SessionOutcome` (succès ou erreurs) ;
- `SessionTargets.of(SessionEntity)` → `CompositionTargets` et `TargetsSource` (séance construite comme à l'enregistrement : `SaveSessionCalculation` ou l'équivalent des fixtures existantes) ;
- `PlanComposer(parameters.composition).proposePlan(…)` sur un **catalogue de produits fixe** du test (gel, barre, boisson glucidique, boisson électrolytes, eau plate, pastille de sel ; valeurs écrites dans le générateur, pas lues de la base) ;
- `IntakeScheduler(parameters.schedule).schedule(…)`, `HydrationRhythm(parameters.schedule).plan(…)`, `ReminderPlanner(parameters.schedule).plan(…)` sur le plan proposé, avec les mêmes entrées que `ScheduleViewModel` et `reminders/LiveReminders.kt` (intervalle par défaut, puis préférence du profil 15 et 30 min ; rappels « gorgées » activés et désactivés).

Le test vit dans `app/src/test/kotlin/app/fuel/domain/golden/` en **JUnit pur** (pas de Robolectric, pas d'Android) : il doit tourner en quelques secondes.

### Couverture exigée (familles de cas)
Chaque cas porte un identifiant stable et une **famille** (champ `family`) parmi :

| Famille | Contenu minimal |
|---|---|
| `grid-cycling-power` | vélo, modes `IF` (0,50 / 0,70 / 0,85 / 1,00 / bornes de la table) et `POWER_VI` (Pmoy + VI absent / 1,00 / 1,05 / 1,15), FTP 150 / 210 / 320 W, avec et sans travail prévu (`plannedWorkJoules`), intestin entraîné oui / non |
| `grid-cycling-perceived` | vélo sans capteur : `RPE` 1 à 10 et les 5 niveaux |
| `grid-running` | course : `RPE` 1 à 10 et les 5 niveaux ; un cas `IF` sur la course (doit partir en ressenti, `usesPower` faux) |
| `grid-trail` | trail : `RPE` et niveaux ; avec parcours (distance + D+, D+ absent) **sans durée** (durée estimée) et avec durée ; parcours très court / très long |
| `durations` | pour chaque sport et une intensité moyenne : 1, 30, 45, 75, 90, 150 min, 6 h, 24 h, 48 h, plus les bornes exactes des tables (paliers du plafond vélo selon la durée, sortie < 60 min de `HydrationRhythm`) |
| `weather` | température et humidité absentes (défaut moteur), froid (−5 °C, 5 °C), tempéré, chaud (30 °C / 70 %), très chaud (38 °C / 40 %) ; **pic** de température / humidité (BUG-033) présent / absent, pic plus chaud que la moyenne |
| `profiles` | 3 profils de sudation × poids absent / léger (50 kg) / lourd (95 kg) × intestin entraîné ; salinité jamais fournie (comportement actuel) |
| `reference` | cas de référence nommés : CAL-1 CA2 (FTP 210 W, 1 h 25, IF 0,70 ⇒ 35 g/h), cas des BUG-001, 003, 013, 033, 172 et de `TrainedGutTest` (relever les entrées dans leurs tests et y renvoyer dans `note`) |
| `invalid` | saisies erronées, **une famille entière** : IF 0 / négatif / au-delà du maximum, Pmoy 0, VI < 1, FTP absent en mode puissance, durée absente hors trail, durée 0 / négative / au-delà du maximum, `RPE` 0 et 11, `RPE` absent en mode `RPE`, humidité > 100 %, température hors bornes, poids 0 / négatif, trail sans durée ni parcours, distance sans D+, erreurs **cumulées** glucides + eau/sodium (BUG-013), mode `POWER_VI` invalide (intensité neutre de `fallbackIntensity`) |
| `params-v1`…`params-v7` | une sélection de 20 à 50 cas de la grille recalculés avec les **paramètres enregistrés des versions 1 à 7** (voir « Paramètres anciens ») |
| `random` | tirage pseudo-aléatoire à **graine fixe** (écrite dans le générateur) dans les domaines valides et aux bords, pour atteindre au total **2 000 à 5 000 cas** |

Pour chaque cas valide, les parties composition et échéancier (CA4) sont calculées sur **un sous-ensemble** (au moins 300 cas, dont tous les `reference`, toutes les durées de `durations` et au moins 50 `random`), pour garder le test rapide.

### Paramètres anciens
Jeux `EngineParameters` **tels qu'enregistrés** par les versions 1 à 7 du moteur, pris dans l'historique Git (sérialisation de `EngineParameters.DEFAULT` au commit qui a fixé chaque `ENGINE_VERSION`, avec `PersistenceJson`), copiés une fois dans `app/src/test/resources/golden/engine-v7/parameters-vN.json`. Les commits sources sont notés dans la « Réalisation ». Ceux que les tests de sérialisation reconstruisent déjà (v1 avec `homemadeGel`, v6 sans tables de plafond) sont repris de l'historique, pas reconstruits.

### Format
- Fichiers dans `app/src/test/resources/golden/engine-v7/` : `cases.jsonl` (une ligne JSON par cas, lisible en diff), `parameters-v1.json` … `parameters-v7.json`, `README.md` (origine, commit de génération, règle « jamais régénéré »).
- Une ligne = `{ "id", "family", "note", "parameters": "DEFAULT" | "v1"…"v7", "request": <SessionRequest sérialisée par PersistenceJson>, "expected": { … } }`.
- `expected` est un instantané **propre au test** (classes `Golden…` du test, pas les classes de production), pour que le format du fichier ne bouge pas quand le code est réorganisé :
  - `outcome` : `SUCCESS` ou `INVALID` ;
  - si `INVALID` : liste **ordonnée** des codes `InputError` ;
  - si `SUCCESS` : `durationMinutes` ; glucides (`targetGramsPerHour`, `totalGrams` et autres champs de `CarbValues`), étapes (liste ordonnée `id` + `value`), avertissements, hypothèses (listes ordonnées de codes), récupération ; eau et sodium (toutes les valeurs de `HydrationResult.values`, avertissements, hypothèses) ; `engineVersion` ;
  - `targets` : `CompositionTargets` de `SessionTargets.of` et `TargetsSource` ;
  - `schedule` : `ScheduleParameters` effectifs (aujourd'hui `parameters.schedule`, sérialisés) ;
  - pour le sous-ensemble : `proposal` (lignes du plan proposé : produit, quantité ; totaux ; état des jauges), `intakes` (minute et portions de chaque prise), `hydration` (piste continue, repères, contenants « finis vers… »), `reminders` (minute, type).
- Nombres écrits avec `Double.toString` (aller-retour exact).

### Comparaison
- Codes (erreurs, avertissements, hypothèses, étapes, types de rappel) : **égalité exacte des listes, ordre compris**.
- Nombres : `|a − b| ≤ 1e-9 × max(1, |b|)`.
- Le nombre de cas lus est égal au nombre attendu (constante du test) ; aucun cas ignoré en silence.
- Le message d'échec donne l'`id` du cas, le champ et les deux valeurs, et **liste tous les écarts** (pas seulement le premier), plafonnés à 50 lignes avec le total.

### Génération
- Générateur = test **désactivé par défaut** (`@Ignore` ou propriété système `fuel.golden.generate=true`), dans le même package, qui écrit les fichiers. Lancé **une seule fois** sur `develop` non modifié ; le commit est noté dans la « Réalisation » et le `README.md`.
- Le fichier n'est **jamais régénéré** pour faire passer un test. Une régénération exige une décision écrite (fiche de ticket + ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 8`).
- Garde : le test de comparaison vérifie l'empreinte SHA-256 de `cases.jsonl` contre une constante du test ; changer le fichier oblige donc à changer aussi cette constante, ce qui se voit en revue.

## Critères d'acceptation
- [ ] CA1 : le générateur, le fichier `cases.jsonl`, les 7 jeux de paramètres et le test de comparaison existent au format décrit ci-dessus ; le `README.md` du dossier donne le commit de `develop` utilisé et la règle « jamais régénéré ».
- [ ] CA2 : **couverture** — le test vérifie (et échoue sinon) que le fichier contient au moins un cas de chaque famille, chaque sport du catalogue × chaque mode d'intensité applicable, **chaque valeur** de `InputError`, `WarningCode`, `AssumptionCode` et `StepId` que les calculs de séance peuvent produire (liste d'exceptions **nommées et justifiées** dans le test pour les codes impossibles par cette surface), chaque `TargetsSource` atteignable, et au moins un cas de chaque famille `params-v1` à `params-v7`. Le total est entre 2 000 et 5 000 cas.
- [ ] CA3 : **saisies erronées** — au moins 40 cas `invalid`, dont au moins 5 où erreurs glucides et eau/sodium sont cumulées (BUG-013) ; la liste ordonnée des erreurs est figée.
- [ ] CA4 : **composition et échéancier** — pour le sous-ensemble défini plus haut (≥ 300 cas), `proposal`, `intakes`, `hydration` et `reminders` sont figés, avec l'intervalle par défaut et les préférences 15 et 30 min, rappels « gorgées » activés et désactivés ; au moins un cas < 60 min (pas de plan de boisson imposé).
- [ ] CA5 : `ScheduleParameters` effectifs figés pour chaque cas (ils serviront à prouver `scheduleFor(sport) == schedule` au 112).
- [ ] CA6 : le test de comparaison est **vert** sur le code actuel, en JUnit pur, et dure **moins de 30 s** sur le poste de développement (durée relevée dans la fiche).
- [ ] CA7 : **contre-épreuves** (voir ci-dessous) faites, consignées dans la fiche avec le message d'échec obtenu, puis mutations retirées.
- [ ] CA8 : **aucun changement visible pour l'utilisateur** : aucun fichier de `app/src/main`, `engine/src/main`, `data/src/main`, `network/src/main` modifié ; `ENGINE_VERSION` reste 7 ; `SessionRequest.FORMAT_VERSION` reste 1 ; schémas Room inchangés.
- [ ] CA9 : `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; taille du dossier `golden/engine-v7/` relevée dans la fiche (attendu : quelques centaines de Ko à quelques Mo).

## Contre-épreuves attendues (le corpus doit détecter un écart)
Chaque mutation est **temporaire** (jamais commitée) ; pour chacune, le test de comparaison doit être **rouge** et nommer au moins un cas de la famille visée :
1. Plafond du ressenti `PerceivedEffortParameters` 90 → 89 g/h ⇒ cas course / trail / vélo sans capteur.
2. Une valeur de la table de sudation (`HydrationParameters`) +1 % ⇒ cas `weather` / `profiles`.
3. `SessionCalculator` : ne plus fusionner les erreurs eau/sodium dans le cas `Invalid` (BUG-013) ⇒ cas `invalid` cumulés.
4. `fallbackIntensity` : `NEUTRAL_RPE` 5 → 11 ⇒ au moins un cas `invalid` (erreur d'intensité inventée).
5. Hydratation en mode `POWER_VI` : prendre `request.intensityFactor` au lieu de l'étape `INTENSITY_FACTOR` ⇒ cas `grid-cycling-power`.
6. Durée estimée du trail : un coefficient du parcours modifié ⇒ cas `grid-trail` sans durée.
7. `trainedGut` ignoré (toujours faux) ⇒ cas avec intestin entraîné.
8. Pic de température ignoré ⇒ cas `weather` avec pic (avertissement chaleur).
9. `ScheduleParameters.defaultIntervalMinutes` 20 → 25 ⇒ `schedule` et `intakes`.
10. `CompositionParameters.inRangeTolerance` modifiée ⇒ `proposal`.
11. Dans le test, utiliser `EngineParameters.DEFAULT` à la place de `parameters-v6.json` ⇒ cas `params-v6` (le bloc v6 n'a pas de plafond selon la durée : les cas vélo avec puissance choisis pour cela doivent différer). Si aucun cas ne rougit, la sélection `params-v6` est insuffisante : la compléter.
12. **Tolérance** : ajouter `1e-6` à `targetGramsPerHour` dans l'adaptateur du test ⇒ rouge ; ajouter `1e-13` ⇒ vert (la tolérance est bien relative et très serrée).
13. **Intégrité** : supprimer une ligne de `cases.jsonl` ⇒ rouge (empreinte et nombre de cas) ; modifier une valeur attendue sans changer l'empreinte ⇒ rouge.

## Fichiers concernés
- Nouveaux : `app/src/test/kotlin/app/fuel/domain/golden/` (générateur, instantanés `Golden…`, test de comparaison, catalogue de produits fixe) ; `app/src/test/resources/golden/engine-v7/` (`cases.jsonl`, `parameters-v1.json` … `parameters-v7.json`, `README.md`).
- Lus seulement : `domain/SessionCalculator.kt`, `feature/fueling/SessionTargets.kt`, `engine/…/composition/PlanComposer.kt`, `engine/…/schedule/*`, tests existants des cas de référence.
- `docs/tests.md` : un paragraphe « Corpus figé v7 » (règle « jamais régénéré », comment lire un échec), rédigé avec la QA.

## Hors périmètre
- Toute modification du code de production (c'est le rôle de 110 à 112).
- Les sports à venir (natation, triathlon) : leur ajout changera le calcul et passera par un nouveau corpus ou une extension décidée par écrit.
- L'exposition de la salinité (`sweatSaltiness`) : différée (fiche 113 non ouverte) ; le corpus fige le comportement actuel, salinité jamais fournie.
- Les écrans : pas de test d'interface ni de capture.

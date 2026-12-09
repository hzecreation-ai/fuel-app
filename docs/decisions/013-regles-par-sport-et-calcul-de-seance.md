# ADR 013 — Règles par sport dans le moteur et porte d'entrée unique « séance → cibles »

- **Statut** : **acceptée — validée par le porteur le 08/12/2026** (ADR et découpage en tickets 109 à 112). Le ticket 113 (salinité de la sueur) est **différé** : fiche à ouvrir plus tard, sur décision du porteur. — statut précédent : proposée (08/12/2026, architecte).
- **Tickets** : [109](../tickets/109-corpus-fige-non-regression-moteur-v7.md), [110](../tickets/110-porte-d-entree-session-engine.md), [111](../tickets/111-regles-par-sport-sport-rules.md), [112](../tickets/112-echeancier-par-sport-appelants.md) ; 113 différé.
- **Origine** : analyse du tech lead du 08/12/2026 (moteur prêt pour la natation et le triathlon ?), vérifiée dans le code de `develop` le 08/12/2026 ; besoins de la natation (ticket 084, critères définitifs du PO du 07/12/2026) et du triathlon (ticket 085).
- **Liens** : [ADR 006](006-moteur-de-calcul-isole.md) (moteur isolé, paramétré, versionné), [ADR 010](010-catalogue-des-sports.md) (catalogue des sports, garde-fou), `docs/architecture.md` §4 et §6, tickets [084](../tickets/084-regles-metier-par-sport-natation.md) et [085](../tickets/085-triathlon-seance-multisport.md).
- **Numérotation** : l'ADR « Séance multisport à segments », rédigée le 07/12/2026 sur la branche des sports sous le numéro 012, **devra devenir l'ADR 014** : le numéro 012 est pris par l'ADR « fabrique unique des ViewModels » (acceptée le 07/12/2026). Elle s'appuiera sur la porte d'entrée décrite ici (§ 2).

## Contexte
Constats vérifiés dans le code (08/12/2026) :
- `:engine` est isolé (Kotlin pur), versionné (`ENGINE_VERSION = 7`, `EngineInfo.kt`), réglé par `EngineParameters` (blocs `cycling`, `perceivedEffort`, `recovery`, `hydration`, `composition`, `schedule`), sérialisés avec la séance (`encodeDefaults = true`) pour la recalculer à l'identique (`SessionTargets.of`, tolérance 0,5 g/h, 1 mL/h, 1 mg/h).
- Le catalogue `Sport` (ADR 010) porte 4 caractéristiques. Trois sont lues ; **`canFuelDuringEffort` n'est lue par aucun code** (seul `SportTest` vérifie qu'elle vaut vrai partout).
- Les règles « métier » sont **les mêmes pour tous les sports** : plafond 90 g/h et grille du ressenti (`PerceivedEffortParameters`), sudation à partir de l'air seulement (`HydrationInput` ne connaît pas le sport), échéancier 20 min / rien les 10 premières / rien les 15 dernières minutes (`ScheduleParameters`). Seul le vélo avec puissance a son plafond selon la durée (bloc `cycling`, v7).
- **L'aiguillage est dans l'appli** : `app/.../domain/SessionCalculator.kt` choisit la méthode (puissance ou ressenti), enchaîne glucides → eau/sodium, fusionne les erreurs (BUG-013), choisit l'intensité de l'hydratation. Il est appelé par `NewSessionViewModel`, `SessionPrecalculator`, `SessionReplanner` et `SessionTargets`. La composition (`PlanComposer`) est appelée par `FuelingViewModel`, l'échéancier (`IntakeScheduler`, `HydrationRhythm`, `ReminderPlanner`) par `ScheduleViewModel` et `reminders/LiveReminders.kt`, chacun avec `parameters.schedule` commun.
- `HydrationInput.sweatSaltiness` existe, est testé, mais **l'appli ne le fournit jamais** : la salinité par défaut (moyenne) s'applique toujours, avec l'hypothèse `DEFAULT_SWEAT_SALTINESS`.

La natation (084) demande des règles qui n'existent pas : pas de prise pendant (ou seulement avec ravitaillement, au-delà de 1 h 30), plafond 60 g/h (90 si intestin entraîné), prises toutes les 30 min avec une première prise entre 45 et 60 min, sudation selon la température de l'eau et la combinaison, eau ≤ 400 mL/h, aucune notification pendant. Le triathlon (085) appellera le calcul **par segment**. Sans changement, ces règles seraient écrites en `if` dans les ViewModels, contraire à l'ADR 006 (calcul dans le moteur) et à l'ADR 010 (pas de « si sport = »).

## Options
### Forme des règles par sport
1. **Ajouter des caractéristiques au catalogue `Sport`** (plafond, rythme, plafond d'eau…). Écartée : le catalogue n'est **pas enregistré avec la séance** ; changer une valeur changerait en silence le recalcul des séances passées (PRO-3 CA2). Les nombres du calcul doivent vivre dans `EngineParameters`.
2. **Un profil de règles nommé référencé par le catalogue** (`Sport.SWIMMING(rules = WATER)`), les valeurs dans `EngineParameters`. Écartée : un niveau d'indirection de plus pour un seul sport particulier ; le compilateur peut déjà imposer le choix par un `when` exhaustif.
3. **Un bloc `sportRules` dans `EngineParameters`, une entrée `SportRules` par sport, dont la valeur par défaut est choisie par un `when` exhaustif sur `Sport`.** **Retenue.**
4. **Un bloc complet de paramètres par sport** (une copie de `perceivedEffort`, `hydration`, `schedule` par sport). Écartée : multiplie par quatre les paramètres sérialisés et les tests, et dupliquerait les tables validées par le porteur (D1).

### Porte d'entrée
1. **Garder `SessionCalculator` dans l'appli** et y ajouter les règles. Écartée : la logique de sport resterait hors du moteur, hors de sa couverture à 90 % et de ses tests en millisecondes.
2. **Tout mettre dans une seule fonction du moteur** (calcul, composition, échéancier, rappels). Écartée : la composition et l'échéancier sont **interactifs** (jauges en direct, déplacer / ajouter une prise) et dépendent des produits et du stock de l'utilisateur ; les appeler une seule fois n'a pas de sens.
3. **Une porte d'entrée « séance → cibles » dans le moteur, qui renvoie aussi les réglages effectifs du sport ; composition et échéancier restent appelés à part, avec ces réglages.** **Retenue.**

## Décision
### 1. Règles par sport (`SportRules`, `:engine`)
**Principe de partage** :
- ce que **le moteur lit pour calculer** est un paramètre versionné, donc dans `EngineParameters.sportRules` (enregistré avec la séance) ;
- ce que **seule l'appli lit** (libellé, icône, champs du formulaire, contenant affiché, notifications) reste une caractéristique du catalogue `Sport` (non versionnée, ADR 010).

**Forme** (noms fixés par le ticket 111) :
- **Noms définitifs (ticket 111)** : ceux du tableau ci-dessous ; énumérations `DuringEffortPolicy { ALWAYS, NEVER, WITH_FEED_SUPPORT }` et `SweatSource { AIR, WATER }` (`engine/SportRules.kt`), `SportRules.COMMON` (= `SportRules()`, repli de `rulesFor`), `SportRules.carbSoftCapFor(trainedGut)`. Validation : valeurs finies, positives (fenêtres ≥ 0), plafond « intestin entraîné » ≥ plafond du sport ; dans `EngineParameters`, intervalle du sport dans les bornes de `schedule` et fenêtres (du sport, à défaut de `schedule`) plus courtes ensemble que la durée maximale. `sweatSource = WATER` est **refusée à la construction** (`IllegalArgumentException`, message « ticket 084 ») tant que la table de sudation dans l'eau n'existe pas. `continuousHydration` n'a pas de champ dans `ScheduleParameters` (l'ajouter aurait changé le bloc `schedule` figé par le corpus v7) : elle se lit dans `rulesFor(sport)`.
- `@Serializable data class SportRules`, dans `engine/SportRules.kt`, dont **chaque champ a pour valeur par défaut le comportement commun de la v7** : `SportRules()` = « règles communes » = exactement le calcul actuel.

| Champ | Rôle | Valeur commune (v7) | Natation (084, pour information) |
|---|---|---|---|
| `duringEffort` | politique de prise pendant : `ALWAYS`, `NEVER`, `WITH_FEED_SUPPORT` (seulement si un ravitaillement est déclaré dans l'entrée) | `ALWAYS` | `WITH_FEED_SUPPORT` |
| `minDurationForIntakesMinutes` | en dessous, aucune prise pendant (report avant / après) | `0` | `90` |
| `carbSoftCapGramsPerHour` / `trainedGutCarbSoftCapGramsPerHour` | plafond propre au sport, **en plus** des plafonds des méthodes (min des deux) ; `null` = pas de plafond propre | `null` / `null` | `60` / `90` |
| `intakeIntervalMinutes` | intervalle par défaut des prises ; `null` = `schedule.defaultIntervalMinutes` (et préférence du profil) | `null` | `30` |
| `noCarbFirstMinutes` / `noCarbLastMinutes` | fenêtre sans prise au début / à la fin ; `null` = valeurs de `schedule` | `null` / `null` | `45` / à fixer par le PO |
| `continuousHydration` | piste « boire en continu » (ticket 028) proposée | `true` | `false` (on boit aux prises) |
| `sweatSource` | `AIR` (table actuelle : température et humidité de l'air) ou `WATER` (température de l'eau + combinaison) | `AIR` | `WATER` |
| `maxWaterMlPerHour` | plafond d'eau propre au sport, en plus des garde-fous existants (1 200 mL/h, 80 % de la perte) ; `null` = aucun | `null` | `400` |

- **Contenu des règles natation** : donné ici pour montrer que la forme suffit ; les valeurs exactes sont fixées par le ticket de réalisation de la natation (084) et ses sources (`engine/SOURCES.md`). La table de sudation dans l'eau est un nouveau tableau du bloc `hydration`, lu seulement quand `sweatSource = WATER`.
- **Valeurs par défaut** : `SportRules.defaultFor(sport: Sport): SportRules` = `when (sport)` **exhaustif sans `else`** (autorisé par l'ADR 010) ; ajouter un sport oblige à choisir ses règles. `EngineParameters.DEFAULT.sportRules = Sport.entries.associateWith(SportRules::defaultFor)` (pas de `mapOf(Sport.X to …)`, interdit par le garde-fou).
- **Lecture** : `EngineParameters.rulesFor(sport) = sportRules[sport] ?: SportRules()`. Le constructeur d'`EngineParameters` a `sportRules = emptyMap()` : un bloc enregistré en v7 ou avant (sans `sportRules`) se relit avec les **règles communes**, donc à l'identique (même mécanisme que `CyclingParameters.softCapByDurationHours`, v7). **Règle** : les valeurs par défaut du constructeur de `SportRules` sont figées sur la v7 et ne changent jamais ; une nouvelle règle passe par `defaultFor` et une nouvelle `ENGINE_VERSION`.
- **Piscine / eau libre** : pour le moteur, la différence est « ravitaillement possible ou non ». Une seule entrée `SWIMMING` suffit (`WITH_FEED_SUPPORT`) ; la piscine n'offre pas le champ « ravitaillement » (formulaire). La façon de stocker la variante (affichage, import `Swim` / `OpenWaterSwim`) relève du ticket 084, pas de cet ADR.
- **Catalogue `Sport`** :
  - `canFuelDuringEffort` est **retirée** (remplacée par `SportRules.duringEffort`, plus précise : elle dépend du ravitaillement et de la durée). C'est la clause prévue par l'ADR 010 (« si 084 ne s'en sert pas, la retirer »).
  - `container` reste au catalogue (affichage). La natation demandera un contenant « aucun » ou des contenants propres (084).
  - Une caractéristique `remindersDuringEffort` (vrai pour vélo, course, trail) sera **ajoutée par le ticket natation**, qui en est le premier lecteur (règle de l'ADR 010 : pas de caractéristique sans lecteur). Elle est au catalogue et non dans `SportRules` car elle ne change aucun chiffre (rien à rendre reproductible) ; le triathlon la lira par segment.
- **Version** : la mise en place (tickets 110 à 112) **ne change aucun résultat** : `ENGINE_VERSION` **reste 7** (précédents : ajouts sans changement de valeur, versions 1 à 6). **`ENGINE_VERSION = 8`** arrive avec la première règle non commune, c'est-à-dire les règles de la natation (084). Le triathlon (future ADR 014) prendra alors la version **9** (son texte prévoyait 7 → 8).

Plafond par prise (ticket 119, v9) : une règle de sport peut borner chaque prise (`maxCarbsPerIntakeGrams`, `maxWaterPerIntakeMl`). Le calcul de la séance en déduit la cible, à l'intervalle du sport, et l'échéancier avertit au-delà de la tolérance des jauges. L'intervalle choisi sur l'écran Horaires reste hors du calcul.

### 2. Porte d'entrée unique « séance → cibles » (`:engine`, package `session`)
- **`SessionEngine(parameters).calculate(input: SessionInput): EngineResult<SessionResult>`**, fonction pure. Elle reprend **tel quel** l'aiguillage de `SessionCalculator` (choix puissance / ressenti, durée estimée du trail, intensité de l'hydratation, fusion des erreurs glucides + eau/sodium de BUG-013, valeur neutre de `fallbackIntensity`), puis applique les règles du sport.
- **Entrée `SessionInput`** (types du moteur seulement) : sport ; durée (facultative si parcours) ; intensité (`Power` : IF ou Pmoy + VI, FTP, travail prévu ; `Perceived` : RPE ou niveau) ; parcours ; conditions (air : température, humidité, pic ; eau : température, combinaison, ajoutés par 084) ; athlète (profil de sudation, salinité, poids, intestin entraîné) ; ravitaillement déclaré (ajouté par 084).
- **Sortie `SessionResult`** : durée retenue ; partie glucides (valeurs, étapes, avertissements, hypothèses, récupération) ; résultat eau/sodium ; **`rules`** (les `SportRules` appliquées) ; **décision « prises pendant »** (`ALLOWED`, ou `NONE` avec sa raison : sport, durée, pas de ravitaillement) — en cas de `NONE`, cibles pendant à 0 et perte sudorale gardée pour les conseils d'après ; `engineVersion` et `parameters`.
- **Précisions du ticket 111** : `SessionResult(durationMinutes, carbs, hydration, carbMethod, rules, intakesDuring, engineVersion, parameters)`, `carbMethod`, `rules` et `intakesDuring` **sans valeur par défaut**. **Méthode retenue** (décision D2 de l'architecte) : `enum class CarbMethod { POWER, PERCEIVED }` et `SessionEngine.carbMethod(input)`, membre du moteur, **seule** source de la règle « `Sport.supportsPower` et intensité puissance », appelée par `calculate` et recopiée dans le résultat ; l'appli la lit dans `SessionCalculation.carbMethod` (enregistrement `intensityValue2`, texte « plafonné », détail du calcul) ; `SessionRequest.usesPower` est supprimée (un délégué sans paramètres aurait donné la méthode d'aujourd'hui à une séance enregistrée avec d'autres paramètres). Décision « prises pendant » : `IntakesDuringEffort.Allowed` ou `None(NoIntakeReason.SPORT | DURATION | NO_FEED_SUPPORT)`, la politique du sport primant sur la durée ; en cas de `None`, glucides, eau et sodium (par heure et totaux, valeurs et étapes) à 0, perte sudorale gardée, perte de poids attendue recalculée sans eau bue ; avertissements inchangés (leur affichage relève du 084). Le ravitaillement déclaré n'existe pas encore dans `SessionInput` : `WITH_FEED_SUPPORT` donne `None(NO_FEED_SUPPORT)` jusqu'au 084. Les plafonds du sport sont appliqués dans les calculateurs (`sportSoftCapGramsPerHour` des entrées glucides, `sportMaxWaterMlPerHour` de l'entrée eau), ce qui garde étapes, avertissements et sodium cohérents.
- **Fonctions dérivées du moteur**, pour que les appelants n'aient aucune règle à écrire :
  - `SessionResult.compositionTargets(): CompositionTargets` (durée, cible glucides, eau/sodium, plafond de séance) — remplace la construction faite dans `SessionTargets.of` ;
  - `EngineParameters.scheduleFor(sport): ScheduleParameters` = `schedule` avec les surcharges du sport (intervalle, fenêtres, piste continue). Pour les règles communes, renvoie **exactement** `schedule`.
- **Ce qui reste dans l'appli** :
  - `SessionRequest` (format d'enregistrement `inputsJson`, `formatVersion = 1`, avec `IntensityMode` de `:data`) **ne change pas** ; `SessionCalculator` devient un **adaptateur sans règle** : `SessionRequest` → `SessionInput`, appel du moteur, résultat → `SessionCalculation`. Ses appelants (`NewSessionViewModel`, `SessionPrecalculator`, `SessionReplanner`, `SessionTargets`) ne changent pas de signature.
  - Les produits (`ProductSnapshot` → `FuelItem`), favoris et stock ; la présentation (textes, unités).
- **Ce qui reste appelé à part** (interactif ou lié aux produits) : `PlanComposer` (avec `compositionTargets()`), `IntakeScheduler` et `HydrationRhythm` (avec `scheduleFor(sport)`), `ReminderPlanner` et l'ordonnancement des alarmes (avec `scheduleFor(sport)`, et `remindersDuringEffort` du catalogue quand il existera). `FuelingViewModel`, `ScheduleViewModel` et `LiveReminders` remplacent `parameters.schedule` par `parameters.scheduleFor(sport)` ; aucune comparaison de sport.
- **Triathlon** : `SessionInput` décrit **un segment d'un seul sport** ; un calcul multisport appelle `SessionEngine` une fois par segment, puis agrège (report natation → vélo, plafonds par segment et total) dans le moteur. Rien dans cette porte ne suppose une séance d'un seul tenant. La future ADR 014 remplacera « `MultisportCalculator` (`:app/domain`) appelle `SessionCalculator` » par « le moteur appelle `SessionEngine` par segment ».

### 3. Garanties
- **Corpus figé v7 (« golden master »)** — ticket 109, **avant toute modification** :
  - entrées : grille déterministe couvrant les 3 sports × modes (IF, Pmoy + VI, RPE 1–10, 5 niveaux) × durées (dont 1 min, 30, 45, 75, 90, 150 min, 6 h, 24 h, 48 h) × température / humidité (absentes, froid, chaud, pic) × profils de sudation × poids (absent, léger, lourd) × intestin entraîné × parcours trail ; plus les cas de référence (CAL-1 CA2, cas des BUG-001, 003, 013, 033, 172) et **des entrées invalides** (liste d'erreurs attendue). Quelques milliers de cas, générés par un tirage à graine fixe en plus de la grille de bornes ;
  - sorties figées : valeurs, étapes, avertissements, hypothèses, récupération, eau/sodium, erreurs ; plus `CompositionTargets` et `ScheduleParameters` effectifs ;
  - stockage : fichier JSON de ressources de test, produit une fois par un générateur sur `develop` non modifié (commit noté dans le ticket), **jamais régénéré** sans décision écrite ;
  - comparaison : égalité exacte des listes de codes ; nombres à 1e-9 près (même ordre d'opérations attendu).
- **Paramètres anciens** : jeux `EngineParameters` sérialisés figés des versions 1 à 7 (déjà partiellement présents dans les tests de sérialisation) relus avec `rulesFor(CYCLING | RUNNING | TRAIL) == SportRules()` et recalcul identique.
- **Équivalence de l'échéancier** : `scheduleFor(sport) == schedule` pour les 3 sports actuels, avec `DEFAULT` et avec des paramètres v1 à v7.
- **Garde-fous** (source, modèle de `SportCatalogGuardTest`) :
  - le garde-fou existant reste (aucun sport comparé à une constante hors `Sport.kt`) ; `SportRules.kt` n'y reçoit **pas** d'exception (le `when` y est exhaustif) ;
  - nouveau : hors de `:engine`, aucun appel direct à `CyclingCarbCalculator`, `PerceivedEffortCarbCalculator` ou `HydrationCalculator` (tout passe par `SessionEngine`) ; hors de `:engine`, aucune lecture de `parameters.schedule` (on passe par `scheduleFor`) ;
  - nouveau : aucune construction `SportRules(` hors de `SportRules.kt` dans le code livré.
- **Calculateurs `internal`** (ticket 111, décision D1 de l'architecte) : `CyclingCarbCalculator`, `PerceivedEffortCarbCalculator` et `HydrationCalculator` sont `internal` à `:engine` (leurs entrées et résultats restent publics). Le compilateur refuse tout contournement de la porte d'entrée, y compris un `typealias` public déclaré dans `:engine` (« 'public' typealias exposes 'internal' in expanded type »), que le garde-fou textuel laissait passer. `EngineEntryGuardTest` devient une **seconde barrière** : il garde son contrôle textuel et vérifie que les trois classes restent déclarées `internal class`. Les tests de `:app` qui appelaient un calculateur passent par `SessionEngine` avec une entrée écrite en clair ; l'égalité « `SessionEngine` = calculateur direct » est vérifiée dans `SessionEngineTest` (`:engine`).
- **Couverture** : seuil JaCoCo de `:engine` inchangé (90 % d'instructions) ; `SessionEngine` et `SportRules` à 100 % des branches de règles (une règle commune et une règle non commune de test pour chaque champ, en attendant la natation).

### 4. `sweatSaltiness`
**Garder** dans le moteur (calcul testé et sourcé), et le faire passer par `SessionInput.athlete` (toujours `null` depuis l'appli pour l'instant : résultat identique). **Ne pas l'exposer** dans le cadre de cet ADR : c'est un choix produit (un champ de profil de plus, un sportif connaît rarement sa salinité sans test de sueur), à instruire par le PO (fiche 113). Le retirer ne simplifierait presque rien et ferait perdre une capacité prête.

## Découpage en tickets
| Ticket | Contenu | Taille | Dépend de |
|---|---|---|---|
| 109 | Corpus figé de non-régression v7 (générateur, fichier figé, test de comparaison, jeux de paramètres v1–v7) — sur le code actuel, aucune modification de production | S | — |
| 110 | Porte d'entrée `SessionEngine` dans `:engine` (`SessionInput`, `SessionResult`, `compositionTargets()`) ; `SessionCalculator` réduit à un adaptateur ; `SessionTargets.of` utilise `compositionTargets()` ; garde-fou « pas d'appel direct aux calculateurs » ; corpus 109 vert | M | 109 |
| 111 | `SportRules`, `EngineParameters.sportRules` (`emptyMap()` au constructeur, `defaultFor` exhaustif dans `DEFAULT`), `rulesFor`, `scheduleFor`, application des règles dans `SessionEngine` (politique pendant, plafond glucides, plafond d'eau ; source de sudation `AIR` seule, `WATER` refusée tant que 084 n'apporte pas sa table) ; retrait de `canFuelDuringEffort` ; tests de règles non communes ; `ENGINE_VERSION` reste 7 ; corpus 109 vert | M | 110 |
| 112 | Branchement des appelants : `FuelingViewModel`, `ScheduleViewModel`, `LiveReminders` sur `scheduleFor(sport)` ; garde-fou « pas de `parameters.schedule` hors du moteur » ; corpus 109 vert ; mise à jour de `docs/architecture.md` §4 et §6 | S | 111 |
| 113 | Fiche d'étude PO : exposer ou non la salinité de la sueur (`sweatSaltiness`) dans le profil — sans code. **Différé** (porteur, 08/12/2026) : fiche non ouverte, à ouvrir plus tard | XS | — |

Ensuite (hors de cet ADR) : le ticket de réalisation de la natation (084) se réduit à **déclarer** `Sport.SWIMMING`, ses règles dans `defaultFor`, la table de sudation dans l'eau, les nouvelles entrées (température de l'eau, combinaison, ravitaillement), `remindersDuringEffort`, les écrans, et `ENGINE_VERSION = 8`. Le triathlon (085, future ADR 014) vient après.

**Ce qui ne change pas pour l'utilisateur** (tickets 109 à 112) : rien de visible. Mêmes chiffres pour le vélo, la course et le trail (prouvé par le corpus figé), mêmes écrans, mêmes horaires et rappels ; les séances enregistrées se recalculent à l'identique ; aucun format d'enregistrement ni d'export ne change ; aucune migration de base.

## Conséquences
- **+** Ajouter un sport = une constante au catalogue + ses règles (le compilateur réclame les deux) ; aucune règle de sport dans les ViewModels.
- **+** Le calcul complet d'une séance est testé dans `:engine`, en millisecondes, avec la couverture du moteur ; l'appli ne fait plus que convertir.
- **+** Les règles d'un sport sont enregistrées avec la séance : une séance de natation de la v8 se recalculera à l'identique même si ses règles évoluent.
- **+** Le triathlon s'appuie sur un appel par segment déjà prêt.
- **−** Deux endroits pour « ce qu'un sport fait » : le catalogue (affichage, notifications) et `SportRules` (calcul). La règle de partage ci-dessus doit être respectée en revue.
- **−** Un bloc de plus dans les paramètres sérialisés ; règle à connaître : ne jamais changer les valeurs du constructeur de `SportRules`.
- **−** Le corpus figé est un fichier volumineux (quelques centaines de Ko à quelques Mo) ; il ne doit pas être régénéré pour « faire passer » un test.

## Risques
- **Changement de comportement caché pendant le déplacement** (110) : cas d'erreur (BUG-013), intensité neutre, durée estimée du trail. Parade : corpus figé incluant les entrées invalides, produit avant le déplacement.
- **Écarts d'arrondi** si l'ordre des calculs change : tolérance 1e-9 dans le corpus, très en dessous des tolérances de `SessionTargets` (0,5 g/h, 1 mL/h, 1 mg/h).
- **Préférence d'intervalle du profil** face à un intervalle imposé par un sport (30 min en natation) : laquelle gagne ? À trancher par le PO dans le ticket natation (proposition : la règle du sport gagne quand elle est définie).
- **Double plafond** (méthode + sport) mal compris dans le détail du calcul : l'étape « Plafond » doit afficher le plafond retenu et son origine (ticket natation).
- **Numérotation** : l'ADR « séance multisport à segments » de l'étude des sports (worktree `fuel-v12-sports`, numéro 012) doit devenir l'**ADR 014** avant fusion et viser **`ENGINE_VERSION = 9`** (8 étant réservée aux règles de la natation, 084). Rappel repris dans la fiche du ticket 111.

## Précisions de découpage (architecte, 08/12/2026, à l'ouverture des fiches)
Constatées dans le code en rédigeant les fiches, sans changer la décision :
- `feature/settings/MethodFacts.kt` (page « méthode ») appelle directement `CyclingCarbCalculator` (exemple de la page) et lit `parameters.schedule` : le ticket 110 fait passer l'exemple par `SessionEngine` ; le ticket 112 lui donne une **exception nommée** dans le garde-fou « pas de `parameters.schedule` » (page générale, sans sport : elle décrit les règles communes ; sa déclinaison par sport relève du 084).
- `feature/fueling/ScheduleScreens.kt` (`IntervalSteps.bounds`) lit `parameters.schedule` : branché par le 112 sur les paramètres effectifs du sport.
- Le corpus figé (109) est exercé **par l'API de l'appli** (`SessionCalculator.calculate(SessionRequest)`, `SessionTargets.of`), seule surface qui ne change pas de signature pendant 110 à 112 ; il vit donc dans les tests de `:app` (JUnit pur, sans Robolectric).

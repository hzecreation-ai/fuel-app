# ADR 014 — Séance multisport à segments (triathlon)

- **Statut** : **acceptée (09/12/2026, validée par le porteur)** — statut précédent : proposée (rédigée le 07/12/2026 ; réécrite le 09/12/2026 sur l'état de `develop` après la natation 084 et le moteur v9 du ticket 119, puis complétée des valeurs du PO et des décisions du porteur du 09/12/2026, architecte).
- **Origine** : revue de conception du 02/12/2026 (§1, recommandation 2) ; étude du ticket 085 ; décisions du porteur des 07 et 09/12/2026 ; valeurs du PO du 09/12/2026 (fiche 085-a) ; ADR 013.
- **Liens** : [ADR 006](006-moteur-de-calcul-isole.md) (moteur isolé, versionné), [ADR 010](010-catalogue-des-sports.md) (catalogue des sports), [ADR 013](013-regles-par-sport-et-calcul-de-seance.md) (`SportRules`, `SessionEngine`), ADR 004 et 008 (Intervals.icu) ; tickets [084](../tickets/084-regles-metier-par-sport-natation.md), [119](../tickets/119-moteur-v9-plafond-par-prise-natation.md), [085](../tickets/085-triathlon-seance-multisport.md) et 085-a à 085-g.

## Contexte
Une séance porte un seul sport, une durée et une intensité. Le triathlon enchaîne natation, T1, vélo, T2, course, avec des règles propres (apport du PO du 07/12, valeurs du PO du 09/12, fiche 085-a).

État du code vérifié le 09/12/2026 :
- `ENGINE_VERSION = 9` (`engine/EngineInfo.kt`) ; corpus figés `golden/engine-v7`, `engine-v8` (rejoué avec `parameters-v8.json`) et `engine-v9`.
- Porte d'entrée `SessionEngine(parameters).calculate(SessionInput)` (ADR 013) : `SessionInput` décrit **un segment d'un seul sport**, avec `water` (`WaterConditions` : `venue`, exigé pour la natation ; `temperatureCelsius` ; `wetsuit`) et `feedSupport`.
- Natation (`SportRules.defaultFor(SWIMMING)`) : prises seulement au-delà de 90 min **et** avec ravitaillement déclaré ; plafond par prise 60 g / 300 mL (v9, `StopLimits`) ; conseils avant / après ; avertissement « prévois un accompagnateur » au-delà de 120 min en eau libre sans ravitaillement.
- Échéancier : `scheduleFor(CYCLING)` et `scheduleFor(RUNNING)` = valeurs communes, aucun glucide les 10 premières et les 15 dernières minutes (l'eau de la piste « boire en continu » n'est pas bloquée).
- Catalogue : `Sport.remindersDuringEffort` (faux en natation), lu par l'écran Horaires, la séance en cours, le service et l'historique **via `session.sport`**.
- Base Room **version 9** (migrations automatiques 1 → 9) ; `session_item` et `scheduled_intake` (offset `plannedOffsetSec`) sont rattachés à la séance.
- Export : `BACKUP_FORMAT_VERSION = 2` ; un fichier dont `formatVersion` ou `schemaVersion` dépasse ce que l'appli connaît est refusé (`FUTURE_VERSION`). Les champs de natation ont été ajoutés sans changer le format (084-d, comme 049 et 097).
- Intervals.icu : toujours aucun type d'événement multisport (forum officiel, « Triathlon/duathlon race type », revérifié le 09/12/2026).

Décisions du porteur :
- **07/12/2026** : triathlon seul, ordre fixe N → T1 → V → T2 → C ; passage de segment automatique + bouton ; d'abord sans Intervals.icu ; conception de l'architecte retenue.
- **09/12/2026** : natation en **eau libre imposée**, sans ravitaillement (aucun choix piscine : en piscine rien de plus ne serait calculé) ; **formats préremplis** Sprint, M, 70.3, Ironman, tout modifiable ; « Triathlon » comme sport principal du profil **plus tard** ; export en **format 2** avec champs facultatifs (remplace le « format 3 » du 07/12) ; rattrapage de la natation **réparti sur tout le vélo, glucides seulement, jamais l'eau** ; format court = durée totale **≤ 150 min**, natation et transitions comprises.

## Options
1. **`Sport.TRIATHLON` au catalogue.** Écartée : calcul « moyen » faux (pas de prise dans l'eau, contenants différents), contraire aux ADR 010 et 013.
2. **Trois séances liées par un identifiant de groupe.** Écartée : rattrapage natation → vélo, échéancier continu et transitions mal exprimés ; historique éclaté.
3. **Segments en JSON dans `session`.** Écartée : illisible en requête ; export, historique et séance en cours devraient décoder du JSON.
4. **Table `session_segment` rattachée à la séance, calcul par segment dans `:engine`.** **Retenue.**

## Décision

### 1. Données (base 9 → 10)
- **`session_segment`** : `sessionId` (clé étrangère `ON DELETE CASCADE`, indexée), `position` (0 à 4, unique par séance), `kind` (`SPORT` / `TRANSITION`, stocké par nom), `sport` (nul en transition), `durationMin`, `distanceKm?`, `elevationGainM?`, intensité comme `session` (`intensityMode`, `intensityValue1/2?`, `intensityLevel?`), `startedAt?` (heure réelle, posée par le bouton). **Aucune colonne d'eau** (§ 3).
- **Intensité d'une transition (architecte, 09/12/2026, revue du 085-b)** : `intensityMode` est **nullable** dans `session_segment` (colonne créée ainsi par la migration 9 → 10, pas de 10 → 11). Invariant : `kind = TRANSITION` ⇔ `sport`, `intensityMode`, `intensityValue1/2` et `intensityLevel` **tous nuls** ; `kind = SPORT` ⇒ `sport` et `intensityMode` non nuls. Vérifié par `require` dans le dépôt à l'écriture des segments (et à l'import, 085-f, refus du fichier sinon). Raison : une valeur conventionnelle (`RPE` sans valeur) serait un faux sens lu par le moteur (085-c), la saisie (085-d) et l'export (085-f) ; `null` dit « sans objet », et T1/T2 n'ont aucune prise (§ 2, règle 6).
- **`session.format`** : `SINGLE` (défaut) / `MULTISPORT`. Pour un triathlon, `session.sport` = **sport du segment vélo** (segment principal du ravitaillement, fixe) ; `durationMin` et cibles = **totaux**. Une séance simple n'a aucune ligne de segment.
- **`session_item.segmentPosition?`** et **`scheduled_intake.segmentPosition?`** : segment du produit emporté (bidon vélo, flasque course) et de la prise ; nuls pour une séance simple. `plannedOffsetSec` reste sur l'axe de temps global.
- **Migration Room 9 → 10** : automatique (nouvelle table, colonnes facultatives, `format TEXT NOT NULL DEFAULT 'SINGLE'`), sans recopie, testée sur le schéma exporté `9.json`.
- **Reproductibilité** : `inputsJson` d'une séance multisport = **`MultisportRequest`** (`:app/domain`, son propre `formatVersion`) : une `SessionRequest` par segment sportif, durées de T1 / T2, format prérempli choisi (`SPRINT`, `STANDARD`, `HALF`, `FULL` ou aucun : affichage seulement), conditions communes (air, poids, sudation, intestin entraîné). `SessionRequest` est inchangée. Les lecteurs d'`inputsJson` (`StoredCalculation`, `SessionSnapshot`, `SessionCalculator`) passent par **un seul décodeur** qui choisit selon `session.format`.
- **Formats préremplis** : distances et durées types de la fiche 085-a (valeurs du PO), dans l'appli (préremplissage du formulaire, jamais lu par le calcul) ; tout reste modifiable.

### 2. Moteur (`:engine`, `ENGINE_VERSION` 9 → 10)
- **`MultisportEngine(parameters).calculate(MultisportInput): EngineResult<MultisportResult>`**, package `multisport`, fonction pure. Elle appelle **`SessionEngine` une fois par segment sportif** (ADR 013 § 2) avec les règles de `rulesFor(sport)` et la **durée du segment** (aucun changement de `SessionInput`), puis agrège. L'appli n'a qu'un adaptateur sans règle (`MultisportRequest` → `MultisportInput`). Plus de `MultisportCalculator` dans `:app`.
- **Agrégation** (nouveau bloc `EngineParameters.multisport`, valeurs du PO du 09/12/2026) :
  1. **natation** : aucune prise. Son déficit = besoin théorique de glucides de la nage (règles et matrice de la natation, plafond 60 g/h), **avant mise à zéro** : `SessionEngine` l'expose dans son résultat (valeur ajoutée, aucune sortie des séances simples ne change) ;
  2. **rattrapage** : ce déficit est **réparti uniformément sur tout le vélo**, glucides seulement ; la cible horaire du vélo après rattrapage reste ≤ son plafond ; le surplus est abandonné, avec un nouvel avertissement s'il dépasse 10 g. **Eau et sodium jamais reportés** ;
  3. **course** : pas de rattrapage du vélo, ses propres plafonds ;
  4. **plafond total** : glucides totaux ≤ plafond horaire × durée totale (transitions comprises), plafond lu dans la table selon la durée du vélo (`softCapByDurationHours`, ou celle de l'intestin entraîné) **sur la durée totale**, 60 g/h en format court ; eau : plafonds par segment seulement ;
  5. **format court** (durée totale ≤ 150 min, inclus) : vélo et course entre 30 et 60 g/h (30 imposé seulement si la durée totale dépasse 75 min) ; durée totale ≤ 75 min : aucun glucide pendant ; segment vélo ou course ≤ 30 min : aucun glucide sur ce segment ;
  6. **T1 et T2** : aucune prise ;
  7. **avant / après** : une seule fois pour la séance, sur la durée totale (conseils de la natation repris, collation au plus tard 15 min avant le départ ; récupération CAL-3 sur la durée totale). Les conseils et l'avertissement « accompagnateur » du segment natation **ne sont pas repris**.
- **Fenêtres sans glucides** (point technique signalé par le PO). Aujourd'hui `scheduleFor(CYCLING)` donne 10 min au début et 15 min à la fin. En triathlon il faut : vélo **15 min au début, rien à la fin** ; course **10 min au début, 15 min à la fin** (valeurs communes). Le moteur v10 le porte ainsi :
  - `MultisportParameters` porte `bikeNoCarbFirstMinutes = 15` et `bikeNoCarbLastMinutes = 0` ; la course garde `scheduleFor(RUNNING)` ;
  - `MultisportEngine` rend, **pour chaque segment**, ses `ScheduleParameters` effectifs = `scheduleFor(sport)` dont seules les deux fenêtres sont remplacées ;
  - l'écran Horaires, la séance en cours et les rappels d'un triathlon lisent ces réglages du segment, **jamais** `scheduleFor(session.sport)` ;
  - `scheduleFor(sport)` n'est pas modifié : les séances simples gardent 10 / 15 (corpus v9 inchangé). Les fenêtres ne bloquent que les glucides : l'eau du vélo reste possible dès le départ (piste « boire en continu »).
- **Résultat** : par segment sportif, un `SessionResult` (cibles après rattrapage et plafonds) et ses réglages d'échéancier ; les totaux, le rattrapage effectué, les avertissements et les conseils de la séance.
- **Composition** : `PlanComposer` appelé **par segment** avec `compositionTargets()` du segment, logique inchangée. Les plafonds par prise (`StopLimits`, v9) restent nuls en triathlon (natation sans prise).
- **Version** : `ENGINE_VERSION = 10`. Séances simples **identiques à la v9**. Nouveau corpus figé `golden/engine-v10` = cas du v9 à l'identique + familles multisport ; corpus v7, v8, v9 figés et verts (v9 rejoué avec un `parameters-v9.json` figé et la seule exception `engineVersion`, comme le v8 au ticket 119).
- **Relecture** : `EngineParameters.multisport` a une valeur par défaut au constructeur ; il n'est lu que pour une séance `MULTISPORT`, qui n'existe pas avant la v10.

### 3. Natation du triathlon
- **Eau libre imposée, sans ravitaillement** (porteur, 09/12) : l'adaptateur passe `WaterConditions(OPEN_WATER)` et `feedSupport = false` ; aucun champ lieu ni ravitaillement.
- **Température de l'eau et combinaison : non saisies.** Elles ne servent qu'à estimer la sueur perdue pendant la nage ; en triathlon cette estimation ne change aucune consigne (rien à boire en nageant, eau jamais reportée sur le vélo, « après » = boire selon sa soif, sans volume). Le moteur reçoit la température par défaut ; l'hypothèse correspondante et le détail de la sueur de la nage ne sont pas affichés. D'où l'absence de colonnes d'eau dans `session_segment`.
- Pas de message ni de carte accompagnateur, pas de plan par arrêts pour ce segment.

### 4. Écrans, séance en cours, rappels
- **Formulaire** : choix « Triathlon », puis format **S, M, L, XXL (et Libre)** qui préremplit distances, durées, transitions et intensités (décisions du porteur du 10/12/2026, remplacent « Sprint, M, 70.3, Ironman » du 09/12) ; « Ironman » et « 70.3 » (marques déposées) ne s'affichent nulle part dans l'appli. Identifiants inchangés (`TriathlonPreset` `SPRINT`, `STANDARD`, `HALF`, `FULL`, neutres) : correspondance d'affichage dans l'appli seulement. Segments en ordre fixe.
- **Écran Horaires commun**, à sections par segment (« Natation · rien pendant », « T1 », « Vélo · toutes les N min », « T2 », « Course · toutes les N min »), chaque section avec ses réglages d'échéancier. On lit les **propriétés du sport du segment**, jamais son nom. Maquette `designer-ux` validée avant le code.
- **Séance en cours** : horaires sur l'axe global ; `remindersDuringEffort` lu **par segment** (aucun rappel ni vibration en natation, T1, T2). Les lecteurs actuels de `session.sport.remindersDuringEffort` restent justes pour un triathlon (vélo : vrai).
- **Passage de segment** : automatique à la durée prévue ; le bouton **nomme le segment qu'il démarre** (« Je pars en vélo ») et confirme le premier segment non confirmé : il pose son `startedAt` et décale les prises restantes de l'écart entre heure réelle et heure prévue (même principe que `pausedTotalMs`). Pas de détection par capteur. L'appli prescrit, ne demande pas de confirmer les prises.
- **Profil** : pas de « Triathlon » comme sport principal pour l'instant (porteur, 09/12).

### 5. Export
`BACKUP_FORMAT_VERSION` **reste 2** (porteur, 09/12 ; remplace le format 3 du 07/12) : `format`, `segments` et `segmentPosition` sont des ajouts facultatifs, jamais écrits pour une séance simple (absents = `SINGLE`, aucun segment). Une version antérieure refuse déjà le fichier par son `schemaVersion` 10 (`FUTURE_VERSION`) : elle ne peut pas importer un triathlon en perdant ses segments.

### 6. Intervals.icu
Pas de type d'événement triathlon : regroupement manuel de séances du même jour, plus tard (085-g), après nouvelle vérification de la doc et du forum officiels.

## Conséquences
- Séances simples : calcul, échéancier, base, export et écrans inchangés (corpus v9, tests de migration et d'import).
- Duathlon ou aquathlon plus tard : un autre ordre de segments, pas un nouveau modèle.
- Coût : une table et trois colonnes (migration automatique), un moteur multisport, une version de moteur et un corpus ; pas de nouvelle version d'export.
- Valeurs [P] du PO à relire par le diététicien avant publication (fiche 085-a).
- Risques : lisibilité du formulaire et de l'écran à segments (maquette requise) ; oubli d'un lecteur d'`inputsJson` ou d'un appel à `scheduleFor(session.sport)` pour un triathlon (parades : décodeur unique ; réglages d'échéancier pris dans le résultat du segment, testés).

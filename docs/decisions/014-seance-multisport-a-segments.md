# ADR 014 — Séance multisport à segments (triathlon)

- **Statut** : **acceptée (09/12/2026, validée par le porteur)**, **amendée le 11/12/2026** (§ 4 : décisions du porteur du 11/12 sur la séance en cours, réalisées par le ticket 085-e et BUG-215 ; bilan BUG-216 ; voir « Amendement du 11/12/2026 » en fin de document) — statut précédent : proposée (rédigée le 07/12/2026 ; réécrite le 09/12/2026 sur l'état de `develop` après la natation 084 et le moteur v9 du ticket 119, puis complétée des valeurs du PO et des décisions du porteur du 09/12/2026, architecte).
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
- **`session_segment`** : `sessionId` (clé étrangère `ON DELETE CASCADE`, indexée), `position` (0 à 4, unique par séance), `kind` (`SPORT` / `TRANSITION`, stocké par nom), `sport` (nul en transition), `durationMin`, `distanceKm?`, `elevationGainM?`, intensité comme `session` (`intensityMode`, `intensityValue1/2?`, `intensityLevel?`), `startedAt?` (début d'un **sport** confirmé ; convention précisée par l'amendement du 11/12/2026 : ce n'est pas une heure murale après une pause). **Aucune colonne d'eau** (§ 3). Base 11 (ticket 085-d3, migration automatique 10 → 11) : `intakeIntervalMin?` et `hydrationRhythmMin?` du segment (réglages de l'écran Horaires, figés au démarrage par 085-e).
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
- **Passage de segment** : ~~automatique à la durée prévue ; le bouton nomme le segment qu'il démarre (« Je pars en vélo ») et confirme le premier segment non confirmé~~ **remplacé le 11/12/2026** (décisions du porteur, voir l'amendement en fin de document) : **un appui par sport** (« Je pars à vélo » pendant la natation ou T1, « Je pars courir » pendant le vélo ou T2), transitions toujours automatiques, sport démarré par l'athlète gardé jusqu'à + 50 % de sa durée prévue. L'appui pose le `startedAt` du sport et décale à la lecture les prises restantes de l'écart réel / prévu. Pas de détection par capteur. L'appli prescrit, ne demande pas de confirmer les prises.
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

---

## Amendement du 11/12/2026 — séance en cours d'un triathlon (ticket 085-e, BUG-215, BUG-216)

- **Origine** : décisions du porteur du 11/12/2026 (fiche 085-e, « Décisions du porteur »), avis du PO `docs/revues/2026-12-11-085e-po.md`, revues + QA 1re et 2e passes du 085-e, BUG-215, BUG-216. Fusionné dans `develop` (PR #182, `71d95e7`). Architecte, 11/12/2026.
- **Remplace** dans le § 4 la règle « passage automatique à la durée prévue ; le bouton confirme le premier segment non confirmé ». Le reste de l'ADR est inchangé. Ni moteur, ni schéma de base, ni format d'export touchés.

### A. Axe de temps (`app.fuel.reminders.SegmentTimeline`, pur, testé en JVM)
Tous les temps sont **en temps de séance** (ms depuis le départ, hors pauses), comme `scheduled_intake.plannedOffsetSec`. Début prévu d'un segment = somme des durées prévues des précédents, transitions comprises.
1. **Un appui par sport.** Le bouton nomme le prochain sport (`next(elapsedMs)`) : « Je pars à vélo » pendant la natation ou T1, « Je pars courir » pendant le vélo ou T2, aucun pendant la course. L'appui pose le `startedAt` de ce sport ; il termine du même coup le sport précédent et la transition qui les sépare (durée nulle si l'appui tombe avant elle). Plus de « Je sors de l'eau » ni de « Je pose le vélo ».
2. **Transitions sans appui** : elles suivent la fin effective du sport précédent à leur durée prévue, closes au plus tard par l'appui du sport suivant. **Aucun `startedAt` n'est posé sur T1 / T2** ; une valeur présente (fichier ancien ou retouché) n'est pas lue.
3. **Sport démarré par l'athlète** (`LiveSegment.held` : la natation par « Démarrer la séance », le vélo et la course par leur bouton) : il ne passe pas seul au suivant à sa durée prévue, mais à `début + durée × (1 + SPORT_OVERRUN_LIMIT)` (`SPORT_OVERRUN_LIMIT = 0.5`, constante unique). Un sport **passé seul** (sans appui) passe au suivant à sa durée prévue, sans marge (sinon un athlète qui n'appuie jamais verrait la course reculer de deux marges). La course, dernier sport, n'a pas de marge.
4. **Anti double appui (BUG-215)** : `startable(elapsedMs)` = `next` sauf pendant les `MIN_SPORT_BEFORE_NEXT_MS` (60 000 ms de séance) qui suivent le début d'un sport `held`. Le contrôleur (`LiveSessionController.startNextSegment`) lit `startable` (un appui trop tôt rend `false`, sans écriture ni alarme) ; l'écran grise le bouton (`TriathlonLiveState.nextEnabled`) en gardant son libellé. Pas de délai pendant une transition ni sur un sport passé seul ; en pause, le délai est figé avec le temps de séance.
5. **Décalage à la lecture** : les prises d'un segment sont décalées de l'écart début effectif − début prévu (`effective`) ; `plannedOffsetSec` enregistré ne change jamais (l'historique garde le plan ; « Annuler la séance » n'a qu'à effacer les `startedAt`). `prescribed` retire les prises **en attente** tombées après la fin effective de leur segment (vélo écourté par « Je pars courir » : ses rappels s'arrêtent, jamais reportés sur la course). Sans appui, l'axe place le sport suivant **après la limite** : aucun rappel du vélo ne sonne pendant une natation plus longue que prévu.
6. **Fin affichée** : `projectedEndMs` = fin sans la marge non consommée du sport en cours (on annonce la fin prévue, pas la limite).

### B. Convention de `session_segment.startedAt`
- Valeur écrite : `SegmentTimeline.startedAtFor(session, now)` = `session.startedAt + pausedTotalMs + temps de séance au moment de l'appui` (en pause : début de la pause). C'est l'heure murale réelle **tant qu'aucune pause ne suit** ; à chaque reprise, et à l'arrêt d'une séance en pause (défaut D1 corrigé), les `startedAt` posés sont décalés de la pause (`shiftSegmentStarts`). Le **temps de séance** du début d'un sport est donc invariant ; son heure murale ne l'est pas.
- **Règle de lecture** : aucun code ne lit `startedAt` comme une heure murale. Tout lecteur passe par `SegmentTimeline.elapsedAt(session, startedAt)` (temps de séance) ou par l'axe `SegmentTimeline.of(session, segments)`.
- Natation : son `startedAt` = `session.startedAt` (posé au démarrage) ; vélo et course : par leur bouton ; transitions : jamais.

### C. Écritures atomiques (défaut D2 de la QA)
- Reprise d'un triathlon : `SessionDao.resumeTriathlon(session, pauseMs)` (séance reprise + décalage des débuts), `@Transaction`.
- Fin d'un triathlon : `SessionDao.finishTriathlon(session, finalPauseMs, missedIntakeIds)` (décalage de la pause finale + prises « Non confirmé » + séance terminée), `@Transaction`. « Non confirmé » seulement pour les prises encore prescrites des segments avec rappels pendant l'effort (vélo, course) : une prise en natation, en transition ou retirée par « Je pars courir » reste « prévue » (défaut D3, comme BUG-208).
- Démarrage : `freezeSegmentSchedules` (intervalle et rythme effectifs de chaque segment figés, comme I1), puis `setSegmentStartedAt` de la natation ; échec du démarrage (BUG-065) ou annulation : `clearSegmentStarts` et réglages remis.

### D. Rappels et bilan : une seule source par segment
- `LiveReminders.triathlonSettings(session)` : réglages d'échéancier de chaque segment rendus par le moteur (`MultisportResult`), jamais `scheduleFor(session.sport)`.
- `LiveReminders.triathlonHydrationOf(details, segments, profile)` : piste « boire en continu » de chaque segment sportif avec rappels pendant l'effort (boissons du segment, durée et rythme du segment). **Source unique** des rappels (`buildTriathlon`) et du bilan (BUG-216). Les lecteurs « séance simple » (`LiveReminders.build(details…)`, `hydrationOf`) ne rendent rien pour un triathlon.
- **Bilan d'un triathlon** (`HistoryModel.triathlonRecordOf(details, hydrationByLeg)`, choisi par `recordOf(details, profile)` selon `session.format`) : même cœur que la séance simple ; prévu = prises + boisson de chaque segment ; réalisé = prises « Pris » + boisson de chaque segment estimée au rythme prévu **du segment** sur le temps réellement passé dedans (axe `SegmentTimeline`), bornée à sa durée prévue. Les prises retirées par « Je pars courir » restent dans le prévu et dans « n sur N » (comme une séance simple arrêtée tôt ; point du PO ouvert).
- `SessionDetails` (`:data`) porte la relation `segments` (`@Relation` sur `session_segment`, vide pour une séance simple, ordre non garanti) : liste, fiche et écran de fin ont les débuts de segment sans requête par séance. Aucun changement de schéma.

### E. Point tranché : pas de colonne d'heure murale (pas de migration 11 → 12)
- **Question** (développeur et QA du 085-e) : faut-il, pour l'export, une colonne d'heure murale réelle (ou de temps de séance) du début d'un segment ?
- **Constat** : l'export 085-f est une **sauvegarde** (aller-retour dans l'appli), déjà livrée (10/12/2026) ; il copie `startedAt` tel quel avec `pausedTotalMs` de la séance, donc l'aller-retour garde exactement les temps de séance — la seule grandeur lue (axe, rappels, bilan). Aucun lecteur actuel ou prévu n'a besoin de l'heure murale : l'historique affiche des durées, 085-g (Intervals.icu) ne crée que des événements planifiés, aucun envoi d'activité réalisée vers un service tiers n'est prévu.
- **Décision** : **pas de nouvelle colonne, pas de migration 11 → 12.** `startedAt` garde la convention B ; la règle de lecture (passer par `elapsedAt`) est la parade, à rappeler dans la doc de `SessionSegmentEntity` et dans `docs/architecture.md` § 5.2 / 5.4.
- **Si un jour** un lecteur a besoin de l'heure murale réelle (export vers un service tiers, analyse « heure de sortie de l'eau ») : ajouter alors, dans le ticket qui porte ce lecteur, une colonne facultative **`startedAtWall`** (heure de l'appui, jamais décalée), par migration automatique, sans toucher `startedAt` ; elle sera nulle pour les séances antérieures (l'heure murale exacte n'est pas reconstructible après une pause : seul le total des pauses est gardé). Champ d'export facultatif, même format 2.

### Conséquences
- Un athlète qui appuie « Je pars à vélo » mais jamais « Je pars courir » reçoit les rappels de la course après la limite du vélo (+ 37,5 min en M) : conséquence assumée, à relire par le PO.
- Après la limite de la natation, le vélo passe seul ; un athlète encore dans l'eau ne peut plus recaler le départ du vélo (le bouton propose « Je pars courir »).
- Pas de message « Course démarrée · Annuler » après un appui (ticket de suite proposé par le PO, non fait).
- Séance simple et natation seule : inchangées (tests de non-régression).

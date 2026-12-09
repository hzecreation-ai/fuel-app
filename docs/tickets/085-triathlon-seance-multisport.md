# Ticket 085 — Triathlon : séance à plusieurs sports (segments) — étude architecte

- **Statut** : en cours — ADR 014 acceptée par le porteur le 09/12/2026 ; 085-a terminé (PR #162 fusionnée) ; **085-b** (données, base 9 → 10) revue + QA vertes, prêt pour PR
- **Taille** : XL (sous-fiches 085-a à 085-g)
- **Dépendances** : 083 (catalogue des sports), 084 (natation), 119 (moteur v9) — tous fusionnés

> L'étude du 07/12/2026 ci-dessous est gardée telle quelle pour l'historique ; là où elle diffère, la **mise à jour du 09/12/2026** (fin de fiche) et l'ADR 014 font foi.

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 et recommandation 2.
Une séance porte aujourd'hui un seul sport, une seule durée et une seule intensité (`SessionEntity`, `SessionRequest`). Un triathlon demande de découper la séance.

## À instruire (architecte, ADR)
- Modèle à segments : table `session_segment` et migration Room.
- Calcul par segment puis cumul ; échéancier tenant compte des transitions et de la natation.
- Formulaire multi-segments ; séances multi-sports d'Intervals.icu ; nouvelle version du format d'export (017).

## Étude de l'architecte (07/12/2026)

Décision du porteur (07/12/2026) : natation (084) et triathlon ; pas de ski de fond. Rien n'est codé avant validation. Les règles métier sont celles de l'« Apport du PO » ci-dessous ; cette étude dit comment les porter.

### 1. Modèle : la séance garde un sport et reçoit des segments
- **Pas de `Sport.TRIATHLON` au catalogue** (ADR 010) : ce n'est pas une discipline mais un enchaînement. La séance reçoit une **liste ordonnée de segments** : `SWIM`, `T1`, `BIKE`, `T2`, `RUN` (une transition = segment sans sport, durée seule).
- **Nouvelle table `session_segment`** : `sessionId` (clé étrangère `ON DELETE CASCADE`, index), `position`, `kind` (`SPORT` / `TRANSITION`, stocké par nom), `sport` (nul en transition), `durationMin`, `distanceKm?`, `elevationGainM?`, `intensityMode`, `intensityValue1/2?`, `intensityLevel?`, `startedAt?` (heure réelle de début, séance en cours). Mêmes conventions d'intensité que `SessionEntity`.
- **Table `session`** : colonne `format` (`SINGLE` par défaut / `MULTISPORT`). `sport` reste renseigné (segment sportif le plus long : index, filtre, icône d'historique) ; `durationMin` et les cibles deviennent **totaux**. Une séance simple **n'a aucune ligne de segment** : l'existant est inchangé.
- **Migration Room `N → N+1`** : `CREATE TABLE session_segment` + `ALTER TABLE session ADD COLUMN format TEXT NOT NULL DEFAULT 'SINGLE'`. Aucune recopie ; test de migration sur le schéma exporté.
- **Reproductibilité** : `inputsJson` d'une séance multisport stocke une `MultisportRequest` (une `SessionRequest` par segment sportif + transitions + conditions communes : météo, poids, sudation, intestin entraîné), avec son propre `formatVersion`. `SessionRequest` n'est pas modifiée.
- **Export `app.fuel.backup`** : `BACKUP_FORMAT_VERSION` 2 → 3 ; chaque séance gagne `format` et `segments` (liste vide par défaut). Fichiers v1/v2 relus via `upgradeToCurrentFormat` (`segments = []`, `format = SINGLE`). Un fichier v3 est refusé proprement par une version antérieure (comportement actuel). Compatibilité ascendante assurée.

### 2. Moteur : calcul par segment, puis plan global
- Pont `MultisportCalculator` (`:app/domain`) : appelle `SessionCalculator` **par segment sportif** (vélo puissance ou effort perçu ; natation selon 084 ; course), puis confie l'agrégation à une fonction pure de `:engine`, **`MultisportPlanner`** :
  1. besoins glucides / eau / sodium par segment ; transitions comptées dans la durée totale, sans prise en T1, prise facultative en T2 (apport PO) ;
  2. **natation : aucune prise** (`canFuelDuringEffort = false`) ; son déficit est **reporté au début du vélo**, borné par le plafond horaire du vélo (90 g/h, 120 si intestin entraîné ; plafond d'eau ; 1 500 mg/h sodium) ; le surplus non reportable est abandonné et signalé par un avertissement, jamais forcé ;
  3. **course** : pas de rattrapage du vélo ; ses propres plafonds ;
  4. plafonds vérifiés **par segment et sur la durée totale** ; format court (< 2 h 30) : 30–60 g/h sur vélo et course ;
  5. avant / récupération : calculés une fois sur la séance entière.
- Résultat : cibles **par segment** (affichage, échéancier, ravito) + **total** (historique). `PlanComposer` est appelé **par segment** avec ses cibles et son contenant (bidon vélo, flasque course, aucun en natation) : sa logique ne change pas.
- **`ENGINE_VERSION` 7 → 8**, avec test de non-régression : séances simples identiques à la version 7.
- Valeurs réglables (délai des premières prises après T1 : 10–15 min, seuil « format court », durées par défaut des transitions) dans `EngineParameters.multisport`, fixées par le PO.

### 3. Séance en cours (015), rappels, notification
- Horaires des prises calculés sur **l'axe de temps global** à partir des durées prévues : rien pendant natation et T1, premières prises 10–15 min après le début du vélo, puis rythme habituel, puis rythme course.
- **Passage de segment : automatique à la durée prévue + bouton « Segment suivant »** qui recale les rappels restants sur l'heure réelle (`session_segment.startedAt`), même principe que la pause (`pausedTotalMs`). Pas de détection par capteur/GPS (fragile, permissions, contraire à « prescrire, pas contrôler »).
- **Notification persistante** : segment courant et temps écoulé ; aucun rappel ni vibration en natation ; gorgées seulement sur les segments où l'on boit.

### 4. Intervals.icu
- Intervals.icu **n'a pas de type d'événement triathlon** : un entraînement planifié est mono-sport, et un fichier multisport est découpé en une activité par sport (réponse du développeur sur le forum officiel ; un type « course multisport » y était évoqué pour plus tard — à revérifier au moment du ticket).
- Proposition : **regroupement manuel** — dans la liste des séances planifiées, « Créer un triathlon » à partir de plusieurs événements **du même jour** (`Swim`/`OpenWaterSwim`, `Ride`, `Run`), ordre = heure de début, transitions à saisir. Pas d'assemblage automatique (faux positifs : natation du matin + vélo du soir).
- `IntervalsSportTypes` reçoit les types natation (084). Rien de propre au triathlon dans `:network`.

### 5. Dépendance et découpage proposé
Prérequis : **084 livré** (sport `SWIMMING`, pas de prise dans l'eau, aucun contenant, sudation propre).

| # | Ticket | Taille | Dépend de |
|---|---|---|---|
| 085-a | ADR 014 validée par le porteur ; règles du PO reportées dans `besoins.md` | S | 084 (règles) |
| 085-b | Données : `session_segment`, colonne `format`, migration Room + test, DAO, dépôt | M | 085-a |
| 085-c | Moteur : `MultisportPlanner` (report natation → vélo, plafonds par segment et total, format court, avertissements), `ENGINE_VERSION` 8, non-régression | M | 085-a, 084 |
| 085-d | Saisie et résultat : formulaire multi-segments, cibles par segment + total, ravito par segment (maquette `designer-ux` validée avant) | L | 085-b, 085-c |
| 085-e | Séance en cours : échéancier global, passage automatique + « Segment suivant », notification du segment | M | 085-d |
| 085-f | Export/import format 3 (lecture v1/v2), historique multisport | S | 085-b |
| 085-g | Intervals.icu : regroupement manuel des séances du jour | M | 085-d |

**Taille totale : XL**, environ 3 à 4 semaines (dev + revue/QA), hors 084. Incréments : b + c + f (invisibles), puis d (triathlon saisi à la main), puis e, puis g.

### 6. Options écartées
- **`Sport.TRIATHLON` au catalogue** : un calcul « moyen » sur trois disciplines est faux (pas de prise dans l'eau, contenants différents) et contraire à l'ADR 010.
- **Trois séances liées par un identifiant de groupe** : simple en données, mais report natation → vélo, échéancier continu et transitions mal exprimés ; historique éclaté.
- **Segments en JSON dans `session`** : évite une table, mais illisible en requête, export et historique devraient décoder du JSON ; la table coûte à peine plus.
- **Détection du changement de segment par capteur** et **assemblage automatique Intervals.icu** : fragiles.

### 7. Risques
- Lisibilité du formulaire et de l'écran « séance en cours » à phases : dépend de la maquette.
- Migration Room et export : un oubli casse la restauration ; tests de migration et d'import v1/v2/v3 obligatoires.
- Début de vélo chargé : risque de surprescription, borné par les plafonds (règle R5 du `PlanComposer`).
- Intervals.icu peut ajouter un type multisport : l'approche manuelle restera valable.

### 8. ADR proposée (non rédigée)
**ADR 014 — Séance multisport à segments** : table `session_segment`, séance simple inchangée, calcul par segment + `MultisportPlanner`, `ENGINE_VERSION` 8, export format 3, passage de segment automatique avec recalage manuel, regroupement manuel Intervals.icu.

### 9. Questions au porteur
1. **Périmètre** : triathlon seul (natation → vélo → course, ordre fixe), ou aussi duathlon/aquathlon et enchaînements libres ? L'ordre fixe simplifie le formulaire.
2. **Passage de segment** : automatique à la durée prévue avec bouton « Segment suivant » pour recaler (proposé), ou uniquement manuel ?
3. **Intervals.icu** : peut-on livrer d'abord sans (085-g plus tard), avec le regroupement manuel ensuite ?
4. **Ordre** : d'accord pour livrer 084 (natation seule) avant de commencer le triathlon ?

Source vérifiée : forum officiel Intervals.icu, « Triathlon/duathlon race type » (https://forum.intervals.icu/t/triathlon-duathlon-race-type/59772).

## Sous-fiches
ADR : `docs/decisions/014-seance-multisport-a-segments.md` (proposée).
- `085-a-triathlon-adr-et-regles.md`
- `085-b-triathlon-donnees-segments.md`
- `085-c-triathlon-moteur-multisport.md`
- `085-d-triathlon-saisie-et-resultat.md`
- `085-e-triathlon-seance-en-cours.md`
- `085-f-triathlon-export-et-historique.md`
- `085-g-triathlon-regroupement-intervals.md` (plus tard)

## Critères d'acceptation (à préciser)
- [ ] ADR rédigée et validée par le porteur avant tout code.
- [ ] Découpage en tickets.

## Apport du PO (07/12/2026) — nutrition propre au triathlon
- **Natation** : 0 prise pendant (règles 084) ; le déficit se rattrape **au début du vélo**, pas pendant la nage.
- **Vélo** : segment principal de ravitaillement ; premières prises 10–15 min après T1 (le temps de se stabiliser), puis rythme habituel. Pour les formats longs, c'est là que se prennent la majorité des glucides (usage [P], cohérent avec Jeukendrup 2014).
- **Course** : glucides du même ordre si tolérés, mais intestin plus sollicité ; ne pas exiger un « rattrapage » du vélo [P].
- **Cumul** : le plafond horaire (glucides ≤ 90 g/h par défaut, 120 si intestin entraîné ; eau ≤ plafond existant) s'applique **par segment et sur la durée totale** ; jamais de compensation qui dépasserait le plafond sur le segment suivant.
- **Transitions** : pas de prise prescrite en T1 ; T2 possible (gel) mais facultative.
- **Format court (sprint/M < 2 h 30)** : pendant = 30–60 g/h sur vélo et course seulement [F] (Thomas 2016).
- **Eau** : hyponatrémie documentée en Ironman (Speedy 1999 ; Hew-Butler 2015) : plafond d'eau maintenu par segment, l'eau avalée en nageant ne compte pas comme apport mais justifie de ne rien prescrire avant le vélo.

## Décisions du porteur (07/12/2026)
1. Triathlon seul, ordre fixe natation, T1, vélo, T2, course (pas de duathlon, aquathlon ni enchaînement libre pour l'instant).
2. Passage de segment automatique à la durée prévue, avec un bouton « Segment suivant » pour recaler.
3. Livraison d'abord sans Intervals.icu ; le regroupement des séances (085-g) vient plus tard.
4. La natation (084) est livrée avant de commencer le triathlon.
5. Conception de l'architecte retenue (segments, `session_segment`, `MultisportPlanner`, moteur v8, export format 3).

## Mise à jour du 09/12/2026 (architecte)
ADR 014 réécrite sur l'état de `develop` (natation 084 fusionnée, moteur v9 du ticket 119, ADR 013 acceptée). Ce qui change par rapport à l'étude du 07/12 :
- **Moteur** : plus de `MultisportCalculator` dans `:app` ni de `MultisportPlanner` appelé par l'appli ; `MultisportEngine` dans `:engine` appelle `SessionEngine` une fois par segment (ADR 013 § 2), l'appli n'a qu'un adaptateur. La natation reçoit ses règles de `rulesFor(SWIMMING)`, ses conditions d'eau et `feedSupport = false`.
- **Version** : `ENGINE_VERSION` **9 → 10** (et non 7 → 8) ; nouveau corpus `golden/engine-v10` ; v7, v8, v9 figés (v9 rejoué avec un `parameters-v9.json` figé).
- **Base** : migration **9 → 10** (automatique) ; `session_segment` **sans colonne d'eau** (voir natation) ; `segmentPosition` ajouté à `session_item` et `scheduled_intake` (ravito et prises par segment, oubliés le 07/12).
- **`session.sport`** d'un triathlon = sport du segment vélo (fixe), au lieu du « segment le plus long ».
- **Natation du triathlon** : **eau libre imposée, sans ravitaillement** (porteur, 09/12) ; température de l'eau et combinaison non saisies (elles ne changent aucune consigne en triathlon) ; sans message ni carte accompagnateur, conseils du segment non repris.
- **Règles** (valeurs du PO et décisions du porteur du 09/12, fiche 085-a) : rattrapage de la natation **sur tout le vélo** (et non « au début »), glucides seulement, jamais l'eau ; format court = durée totale ≤ 150 min, natation et transitions comprises ; T2 sans prise ; premiers glucides 15 min après le début du vélo.
- **Fenêtres sans glucides** : le moteur v10 rend les réglages d'échéancier de chaque segment (vélo 15 min au début, rien à la fin ; course 10 / 15) au lieu de `scheduleFor(CYCLING)` (10 / 15), qui reste inchangé pour les séances simples.
- **Formats préremplis** Sprint, M, 70.3, Ironman, tout modifiable ; « Triathlon » comme sport principal du profil plus tard (porteur, 09/12).
- **Rappels** : `Sport.remindersDuringEffort` lu par segment ; plus de règle écrite « aucun rappel en natation ».
- **Écran Horaires commun** à sections par segment (décision du porteur du 09/12/2026, avis du designer `docs/revues/2026-12-09-ecran-plan-triathlon-designer.md`), réalisé au 085-d.
- **Bouton « Segment suivant »** : nomme le segment qu'il démarre et confirme le premier segment non confirmé (sinon, après un passage automatique en avance, il sauterait un segment).
- **Export** : `BACKUP_FORMAT_VERSION` **reste 2** (ajouts facultatifs, comme la natation au 084-d ; décision du porteur du 09/12, remplace le format 3) ; une version antérieure refuse déjà le fichier par son `schemaVersion` 10.
- **Paramètres relus** : `sportRules` ignore déjà les sports inconnus (084-b) ; `EngineParameters.multisport` a une valeur par défaut au constructeur.
- **Intervals.icu** : revérifié le 09/12/2026, toujours aucun type multisport.

| # | Ticket | Taille | Dépend de |
|---|---|---|---|
| 085-a | ADR 014 acceptée (09/12) ; valeurs du PO ; besoins CAL-4 ; architecture 0.32 — terminé, en attente de PR | S | 084, 119 (fusionnés) |
| 085-b | Données : `session_segment`, `session.format`, `segmentPosition`, migration 9 → 10, DAO, dépôt | M | 085-a |
| 085-c | Moteur `MultisportEngine`, `ENGINE_VERSION` 10, corpus v10, gel des paramètres v9 | L | 085-a |
| 085-d | Saisie, résultat, ravito par segment, Horaires à segments (maquette validée avant) | L | 085-b, 085-c |
| 085-e | Séance en cours à segments, passage automatique + bouton | M | 085-d |
| 085-f | Export (format 2, schéma 10, ajouts facultatifs), historique | S | 085-b |
| 085-g | Intervals.icu : regroupement manuel (plus tard) | M | 085-d |

Incréments : b + c + f (invisibles, en parallèle après 085-a), puis d (triathlon saisi à la main), puis e, puis g. Taille totale inchangée : XL, environ 3 à 4 semaines.

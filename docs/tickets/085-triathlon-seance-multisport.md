# Ticket 085 — Triathlon : séance à plusieurs sports (segments) — étude architecte

- **Statut** : à faire plus tard — décision du porteur nécessaire
- **Taille** : L (plus d'une semaine)
- **Dépendances** : 083 (catalogue des sports), 084 (règles de la natation)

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
| 085-a | ADR 012 validée par le porteur ; règles du PO reportées dans `besoins.md` | S | 084 (règles) |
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
**ADR 012 — Séance multisport à segments** : table `session_segment`, séance simple inchangée, calcul par segment + `MultisportPlanner`, `ENGINE_VERSION` 8, export format 3, passage de segment automatique avec recalage manuel, regroupement manuel Intervals.icu.

### 9. Questions au porteur
1. **Périmètre** : triathlon seul (natation → vélo → course, ordre fixe), ou aussi duathlon/aquathlon et enchaînements libres ? L'ordre fixe simplifie le formulaire.
2. **Passage de segment** : automatique à la durée prévue avec bouton « Segment suivant » pour recaler (proposé), ou uniquement manuel ?
3. **Intervals.icu** : peut-on livrer d'abord sans (085-g plus tard), avec le regroupement manuel ensuite ?
4. **Ordre** : d'accord pour livrer 084 (natation seule) avant de commencer le triathlon ?

Source vérifiée : forum officiel Intervals.icu, « Triathlon/duathlon race type » (https://forum.intervals.icu/t/triathlon-duathlon-race-type/59772).

## Sous-fiches
ADR : `docs/decisions/012-seance-multisport-a-segments.md` (proposée).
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

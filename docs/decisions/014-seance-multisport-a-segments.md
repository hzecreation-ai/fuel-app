# ADR 014 — Séance multisport à segments

> **Note du 09/12/2026 (ticket 119, développeur, texte de la fiche)** : La version du moteur du multisport est la version **suivante** au moment de sa réalisation : 10 si le ticket 119 (v9, plafond par prise en natation) passe avant.

> **À revoir au regard de l'ADR 013 (acceptée le 08/12/2026) et du découpage de la natation (084-a à 084-j), avant validation — note de l'architecte du 08/12/2026, sans réécriture :**
> 1. **Moteur** : `MultisportCalculator` (`:app/domain`) qui appelle `SessionCalculator` est remplacé par un calcul **dans `:engine`** qui appelle `SessionEngine` une fois par segment (ADR 013 § 2) ; le segment natation reçoit ses règles de `rulesFor(SWIMMING)` (aucune prise sans ravitaillement), ses conditions d'eau (`SessionInput.water`) et `feedSupport`.
> 2. **Version** : **`ENGINE_VERSION` 8 → 9** (8 = règles de la natation, ticket 084-c), et non 7 → 8.
> 3. **Rappels** : « aucun rappel en natation » se lit dans la caractéristique `Sport.remindersDuringEffort` (ajoutée par 084-c), par segment ; plus de règle écrite pour la natation.
> 4. **Base** : la natation prend la migration Room **8 → 9** (084-d, colonnes d'eau) ; la table `session_segment` passera donc en **9 → 10**. Les colonnes d'eau (`waterVenue`, `waterTempC`, `wetsuit`, `feedSupport`) sont à reprendre dans `session_segment` pour le segment natation.
> 5. **Relecture des paramètres** : `sportRules` se relit en ignorant les clés de sport inconnues depuis 084-b (décision de la fiche 084) ; rien à prévoir de plus pour les segments.

- **Statut** : **proposée (07/12/2026, architecte)** — à valider par le porteur (ticket 085-a) avant tout code.
- **Origine** : revue de conception du 02/12/2026 (`docs/revues/2026-12-02-revue-conception.md`, §1, recommandation 2), étude du ticket 085, décisions du porteur du 07/12/2026.
- **Liens** : ADR 006 (moteur isolé), ADR 004 et 008 (Intervals.icu), ADR 010 (catalogue des sports), ticket 084 (natation), tickets 085-a à 085-g.

## Contexte
Une séance porte un seul sport, une durée et une intensité (`SessionEntity`, `SessionRequest`). Le triathlon enchaîne natation, transition 1, vélo, transition 2, course, avec des règles propres (apport du PO, ticket 085) : aucune prise en natation, déficit reporté au début du vélo dans la limite des plafonds, plafonds vérifiés par segment et sur le total, format court à 30–60 g/h.

Décisions du porteur (07/12/2026) : triathlon seul, ordre fixe N → T1 → V → T2 → C ; passage de segment automatique avec bouton « Segment suivant » ; Intervals.icu plus tard ; 084 livré avant.

## Options
1. **`Sport.TRIATHLON` au catalogue**. Écartée : calcul « moyen » faux (pas de prise dans l'eau, contenants différents), contraire à l'ADR 010.
2. **Trois séances liées par un identifiant de groupe**. Écartée : report natation → vélo, échéancier continu et transitions mal exprimés ; historique éclaté.
3. **Segments en JSON dans `session`**. Écartée : illisible en requête ; export et historique devraient décoder du JSON.
4. **Table `session_segment` rattachée à la séance**. Retenue.

## Décision
- **Données** : nouvelle table `session_segment` (`sessionId` clé étrangère `ON DELETE CASCADE` indexée, `position`, `kind` `SPORT`/`TRANSITION` stocké par nom, `sport` nul en transition, `durationMin`, `distanceKm?`, `elevationGainM?`, champs d'intensité identiques à `SessionEntity`, `startedAt?`). `session` reçoit `format` (`SINGLE` par défaut / `MULTISPORT`) ; `sport` = segment sportif le plus long ; durée et cibles = totaux. Une séance simple n'a aucune ligne de segment.
- **Migration Room N → N+1** : création de table + `ADD COLUMN format TEXT NOT NULL DEFAULT 'SINGLE'`, sans recopie, testée sur le schéma exporté.
- **Reproductibilité** : `inputsJson` d'une séance multisport = `MultisportRequest` versionnée (une `SessionRequest` par segment sportif, transitions, conditions communes). `SessionRequest` inchangée.
- **Moteur** : `MultisportCalculator` (`:app/domain`) appelle `SessionCalculator` par segment sportif ; `MultisportPlanner` (`:engine`, fonction pure) agrège : report natation → vélo borné, surplus abandonné avec avertissement, pas de rattrapage en course, plafonds par segment et total, format court, avant/récupération sur la séance entière. `PlanComposer` appelé par segment, inchangé. Paramètres dans `EngineParameters.multisport` (fixés par le PO). **`ENGINE_VERSION` 7 → 8**, séances simples identiques à la v7.
- **Séance en cours** : horaires sur l'axe de temps global ; aucun rappel en natation ni en T1 ; passage automatique à la durée prévue + « Segment suivant » qui recale les rappels sur l'heure réelle (`startedAt`). Pas de détection par capteur.
- **Export** : `BACKUP_FORMAT_VERSION` 2 → 3 (`format`, `segments`) ; v1/v2 relus avec `segments = []`, `format = SINGLE`.
- **Intervals.icu** : pas de type d'événement triathlon (forum officiel, « Triathlon/duathlon race type ») ; regroupement manuel des séances du même jour, livré plus tard (085-g).

## Conséquences
- Les séances simples, leur calcul et leur export ne changent pas (tests de non-régression).
- Ajouter duathlon ou aquathlon plus tard ne demandera qu'un autre ordre de segments, pas un nouveau modèle.
- Coût : une table, une migration, une version de moteur et de format d'export ; tests de migration et d'import v1/v2/v3 obligatoires.
- Risques : lisibilité du formulaire et de l'écran à phases (maquette `designer-ux` requise) ; surprescription en début de vélo, bornée par les plafonds.

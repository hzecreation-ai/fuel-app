# Ticket 085-c — Triathlon : moteur `MultisportEngine`, moteur v10

- **Statut** : À faire
- **Taille** : L (moteur, nouveau corpus figé, gel des paramètres v9)
- **Dépendances** : 085-a (ADR acceptée ; valeurs du PO du 09/12/2026)
- **Parent** : 085 (ADR 014 § 2 et § 3)

## Objectif
Calculer un triathlon dans `:engine` : `MultisportEngine` appelle `SessionEngine` une fois par segment sportif, puis agrège. L'appli n'a qu'un adaptateur sans règle (`MultisportRequest` → `MultisportInput`).

## Critères d'acceptation
- [ ] `MultisportEngine(parameters).calculate(MultisportInput): EngineResult<MultisportResult>`, package `multisport`, fonction pure ; aucun appel direct aux calculateurs (garde-fou `EngineEntryGuardTest` vert).
- [ ] `MultisportRequest` (`:app/domain`) versionnée : une `SessionRequest` par segment sportif, durées de T1 / T2, format prérempli choisi, conditions communes ; `SessionRequest` inchangée ; décodeur unique d'`inputsJson` selon `session.format`, testé sur les deux formats.
- [ ] Natation : l'adaptateur impose `WaterConditions(OPEN_WATER)` (température par défaut, sans combinaison) et `feedSupport = false` ; aucune prise ; conseils, avertissement accompagnateur, hypothèse de température de l'eau et détail de la sueur de la nage non repris.
- [ ] `SessionEngine` expose le besoin théorique de glucides avant mise à zéro (« prises pendant » refusées) ; aucune sortie des séances simples ne change (corpus v9 vert).
- [ ] Rattrapage : déficit de la natation réparti uniformément sur tout le vélo, glucides seulement, cible du vélo ≤ son plafond ; surplus abandonné, nouvel avertissement au-delà de 10 g ; eau et sodium jamais reportés.
- [ ] Course : pas de rattrapage du vélo, ses propres plafonds. T1 et T2 : aucune prise.
- [ ] Plafond total : glucides totaux ≤ plafond (table selon la durée lue sur la durée totale, intestin entraîné compris ; 60 g/h en format court) × durée totale, transitions comprises ; eau plafonnée par segment (tests aux bornes).
- [ ] Format court (durée totale ≤ 150 min, inclus, natation et transitions comprises) : 30–60 g/h sur vélo et course, 30 imposé au-delà de 75 min ; ≤ 75 min : aucun glucide pendant ; segment vélo ou course ≤ 30 min : aucun glucide sur ce segment (tests à 75, 76, 150, 151 min et 30, 31 min).
- [ ] Fenêtres : réglages d'échéancier rendus par segment = `scheduleFor(sport)` avec, au vélo, 15 min au début et 0 à la fin, et à la course 10 / 15 ; `scheduleFor` inchangé.
- [ ] Avant / après une seule fois pour la séance, sur la durée totale (conseils de la natation, collation au plus tard 15 min avant) ; récupération CAL-3 sur la durée totale.
- [ ] Tables dépendant de la durée lues sur la durée du segment (sauf seuil du format court et plafond total).
- [ ] Résultat : `SessionResult` et réglages d'échéancier par segment, totaux, rattrapage, avertissements, conseils ; `compositionTargets()` par segment (`StopLimits` nul).
- [ ] `EngineParameters.multisport` (valeurs du 085-a, sources dans `engine/SOURCES.md`), valeur par défaut au constructeur.
- [ ] `ENGINE_VERSION` 9 → 10 ; `parameters-v9.json` figé ; corpus v7, v8, v9 verts (v9 rejoué avec ses paramètres, seule exception `engineVersion`) ; nouveau corpus `golden/engine-v10` (cas v9 identiques + familles multisport : quatre formats préremplis, saisie libre, rattrapage borné, surplus, format court aux bornes, segments courts), généré une fois, commit noté.
- [ ] Couverture de `:engine` ≥ 90 % ; règles multisport à 100 % des branches.

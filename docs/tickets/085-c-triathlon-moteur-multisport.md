# Ticket 085-c — Triathlon : moteur `MultisportPlanner`, moteur v8

- **Statut** : À faire
- **Taille** : M
- **Dépendances** : 085-a, 084
- **Parent** : 085 (ADR 012)

## Objectif
Calculer une séance triathlon par segment puis agréger dans `MultisportPlanner` (`:engine`, fonction pure), appelé par `MultisportCalculator` (`:app/domain`).

## Critères d'acceptation
- [ ] `MultisportRequest` versionnée (une `SessionRequest` par segment sportif, transitions, conditions communes) ; `SessionRequest` inchangée.
- [ ] Natation : aucune prise prescrite ; son déficit est reporté au début du vélo dans la limite du plafond horaire du vélo (90 g/h, 120 si intestin entraîné ; plafond d'eau ; 1 500 mg/h de sodium).
- [ ] Surplus non reportable abandonné et signalé par un avertissement, jamais forcé.
- [ ] Course : pas de rattrapage du vélo, ses propres plafonds.
- [ ] Plafonds respectés par segment et sur la durée totale (tests aux bornes).
- [ ] Format court (< 2 h 30, seuil réglable) : 30–60 g/h sur vélo et course.
- [ ] T1 sans prise ; T2 prise facultative ; transitions comptées dans la durée totale.
- [ ] Avant et récupération calculés une fois sur la séance entière.
- [ ] Résultat : cibles par segment et total ; `PlanComposer` appelé par segment avec son contenant (bidon vélo, flasque course, aucun en natation), sans modification de sa logique.
- [ ] Paramètres dans `EngineParameters.multisport` (valeurs du 085-a).
- [ ] `ENGINE_VERSION` 7 → 8 ; test de non-régression : séances simples identiques à la version 7.

# Ticket 094 — Rassembler les services d'application dans un package « domaine »

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : M
- **Priorité** : 4
- **Dépendances** : après 087, 091 et 092 (pour éviter les conflits)

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 point 6 et recommandation 11.
`SessionCalculator`, `SessionReplanner`, `SessionPrecalculator`, `SessionEditing` et `FuelingPlanOps` sont des services purs rangés dans des packages d'écran (`feature/session`, `feature/fueling`) ; les autres fonctionnalités vont les y chercher.

## Critères d'acceptation
- [ ] CA1 : ces services sont dans `app.fuel.domain` (ou `usecase`) ; aucun package `feature/*` n'importe un autre package `feature/*` pour de la logique métier.
- [ ] CA2 : un test d'architecture vérifie cette règle.
- [ ] CA3 : déplacement seul, aucun changement de comportement ; `docs/architecture.md` mis à jour.
- [ ] CA4 (ajout QA 093, 03/12/2026) : `PlannedWorkoutSource` sort de `feature/session/IntervalsPick.kt` ; le package `app.fuel.repository` (ticket 093) n'importe plus aucun package `feature/*`, et le test du CA2 le vérifie aussi.
- [ ] CA5 (ajout QA 083, 03/12/2026) : `HeadlineVerb` sort de `feature/home` (aujourd'hui `ui/SportUi.kt` en dépend) ; `ui/` n'importe aucun package `feature/*`.

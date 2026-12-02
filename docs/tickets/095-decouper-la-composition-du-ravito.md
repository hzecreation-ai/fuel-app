# Ticket 095 — Découper la composition automatique du ravito (PlanComposer.plan)

- **Statut** : à faire plus tard — seulement si la proposition automatique doit encore évoluer
- **Taille** : M
- **Priorité** : 5

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 point 4 et recommandation 12.
`PlanComposer.plan` (`engine/.../composition/PlanComposer.kt:253-579`) fait environ 325 lignes en une seule fonction. Bien testé, mais c'est le point le plus risqué à modifier.

## Critères d'acceptation
- [ ] CA1 : la fonction est découpée en étapes nommées, chacune testable.
- [ ] CA2 : aucun changement de comportement : tous les tests moteur et cas de référence passent sans modification ; seuil JaCoCo 90 % tenu.
- [ ] CA3 (facultatif) : detekt ajouté avec des règles de complexité, en signalement seulement (sans bloquer la CI).

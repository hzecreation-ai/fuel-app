# Ticket 089 — Ménage du code mort

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §4 et recommandations 6 et 13. La liste détaillée (fichier:ligne) est dans la revue.

## Critères d'acceptation
- [ ] CA1 : supprimés (aucun usage) : `SectionTitle`, `IntensityLevel.shortLabelRes()`, `Attributions.MATERIAL_ICONS_LICENSE`.
- [ ] CA2 : supprimés avec leurs tests (utilisés seulement par les tests) : `SessionItemEntity.productSnapshot()`, `object EngineInfo` (garder `ENGINE_VERSION`), `ProposalIssue.isPlainWaterAdvice`, `PlanPreviews.preview`, `HomeWeekModel.firstRowOf`, `ChoiceRow`, `FeedbackViewModel.currentForm` (tests lisant `ui` à la place) ; chaînes `upcoming_title` et `result_carbs`.
- [ ] CA3 : « réalisé » : une seule source. `SessionRepository.realizedTotals` / `SessionDao.observeTakenTotals` / `IntakeTotals` supprimés si l'historique couvre HIS-1 CA2 (à confirmer en revue) ; `addManualIntake` supprimé (aucun écran ne l'utilise).
- [ ] CA4 : `FuelDatabase.createInMemory` déplacé vers `testFixtures` du module `:data`.
- [ ] CA5 : dépendances `compose-ui-tooling-preview` et `androidx-test-espresso-core` (androidTest) retirées si le build et les tests passent sans.
- [ ] CA6 : conservés (vérifié non mort) : convertisseurs Room, `ProductType.FOOD`/`HOMEMADE_GEL`, `ProductAccent.LEGACY_NAMES`, `Units.METRIC`, `digestiveComfortLegacy`, `IntakeKind`, jetons `FuelDimens.intakeActionMin` et `FuelMotion.STATE_CHANGE_MS` (documentation de la spec J).
- [ ] CA7 : suite complète verte, aucun test utile perdu (chaque test retiré justifié dans la fiche).

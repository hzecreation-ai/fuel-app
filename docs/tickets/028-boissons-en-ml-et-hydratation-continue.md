# Ticket 028 — Boissons en mL (pas de 250 mL) et hydratation en rythme continu

- **Statut** : en revue — branche `feature/028-boissons-hydratation` (29/11/2026) ; décisions du porteur (28/11/2026), après avis du Product Owner
- **Taille** : M
- **Dépendances** : 006/BUG-030 (½ bidons), 007 (échéancier), 013 (composition), 014 (horaires), 015 (rappels)
- **Réf.** : RAV-2, RAV-4, RAP-1/RAP-2, HYD-1, R5

## Décisions validées
1. **Boissons en mL** : dans la composition, une boisson s'ajoute/retire par **pas de 250 mL** et s'affiche en volume (« 750 mL »), jamais « ×0,5 / ×1,5 ». Les autres produits sont inchangés.
2. **Hydratation en rythme continu** : l'eau n'est plus une « prise » ponctuelle sur les créneaux de 20 min. Affichage : « Boire ~X mL toutes les N min (2 à 4 gorgées) », N **réglable 10 / 15 / 20 min, 10 par défaut** ; repère « Bidon 1 (500 mL) fini vers 1:00 » (course à pied : « flasque finie vers… ») ; mention « la soif reste le guide ». Sortie < 60–75 min : pas de plan de boisson imposé (boire selon la soif).
3. **Rappels montre/Edge** (notifications relayées par Garmin Connect) : par défaut, rappel boisson **intégré aux rappels de prise** (« Gel + boire ») + rappel « **bidon à finir** » ; **option « gorgées » toutes les N min, désactivée par défaut** ; un rappel gorgées à ±3 min d'un rappel de prise est fusionné avec lui.
4. **Plafond d'eau inchangé** (1 200 mL/h, ≤ 0,8 × perte estimée, validé D1) ; le PO suggère ~800 mL/h hors chaleur : à faire relire par un diététicien / médecin du sport avant publication (R5/Q12).

## Critères d'acceptation
- [x] CA1 : composition : +/− d'une boisson = 250 mL ; affichage en mL partout (lignes du plan, horaires) ; proposition automatique exprimée en mL.
- [x] CA2 : horaires : la boisson sort des créneaux de prise ; piste « hydratation » séparée (débit, rythme N, repères bidon/flasque) ; les solides gardent leurs créneaux.
- [x] CA3 : réglage du rythme (10/15/20, défaut 10) dans le profil et par séance ; le total horaire ne change pas.
- [x] CA4 : textes de rappels : « Gel + boire », « Bidon 1 à finir » (≤ 40 caractères) ; option « gorgées » (désactivée par défaut) avec fusion ±3 min ; préparé pour le ticket 015 (qui envoie les notifications).
- [x] CA5 : sortie courte (< 60–75 min) : pas de plan de boisson imposé, message « boire selon la soif ».
- [x] Tests (conversion mL, découpage du rythme, fusion des rappels, sortie courte) ; aucun plafond de sécurité dépassé.

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **CA1 — boissons en mL** : +/− d'une boisson = 250 mL (`PlanItem.step` = 250 / volume du contenant) ; un volume hors grille (ex. ancien ½ bidon de 750 = 375 mL) retombe sur le multiple de 250 mL suivant / précédent ; quantités de boisson arrondies au mL (plus au centième). Lignes du plan affichées « 750 mL » ; libellés des horaires déjà en mL (moteur). Proposition automatique par pas de 250 mL (`CompositionParameters.drinkStepMl`, remplace le ½ bidon de BUG-030).
- **CA2 — piste hydratation** : les boissons sortent des créneaux de prise (l'échéancier ne reçoit plus que solides et pastilles ; une boisson ne s'ajoute plus à une prise). Nouveau `HydrationRhythm` (moteur) : débit = volume ÷ durée, « Boire ~X mL toutes les N min (2 à 4 gorgées) », repères « Bidon n (V mL) fini vers h:mm » (course / trail : « Flasque … finie vers… »), « la soif reste le guide ». Section « Hydratation » de l'écran Horaires ; les totaux comparés au plan comptent prises + piste.
- **CA3 — rythme** : 10 / 15 / 20 min, 10 par défaut ; réglage du profil (Réglages > Profil, section « Hydratation pendant l'effort ») et par séance (écran Horaires, enregistré dans `session.hydrationRhythmMin`, base v4, migration automatique 3 → 4 testée), avec « Boire toutes les N min pour mes prochaines séances ». Le débit horaire et le total ne changent pas (test).
- **CA4 — rappels (pour le 015)** : `ReminderPlanner` (moteur) produit les rappels — prise « + boire » si un plan de boisson est actif, « Bidon n à finir » à l'heure où il devrait être fini (sauf le dernier, fini à l'arrivée), option « gorgées » toutes les N min (profil, **désactivée par défaut**) ; un rappel de boisson à ± 3 min d'une prise est fusionné avec elle (« Gel + bidon 1 à finir »). `ReminderTexts` (appli) : « Gel + boire », « Bidon 1 à finir », « Boire ~83 mL (2 à 4 gorgées) », ≤ 40 caractères (le libellé de la prise est raccourci, jamais la consigne). Exposés par `ScheduleUiState.reminders` ; l'envoi reste au ticket 015.
- **CA5 — sortie courte** (< 60 min) : la proposition n'ajoute plus de boisson pour l'eau ; message « Sortie courte : pas de plan de boisson imposé, buvez selon la soif » dans la composition et les horaires ; aucun rappel de boisson.
- **Plafonds inchangés** (1 200 mL/h sans estimation, ≤ 0,8 × perte et plafond conseillé avec estimation) ; tests de propriétés du moteur verts.
- **`ENGINE_VERSION` = 3** : nouveaux paramètres sérialisés (`composition.drinkStepMl`, `composition.minDrinkPlanMinutes`, `schedule.hydrationRhythmChoicesMinutes`, `defaultHydrationRhythmMinutes`, `minHydrationPlanMinutes`, `reminderMergeWindowMinutes`) ; paramètres v1/v2 relisibles (valeurs par défaut).

### Écarts et points à valider (PO / porteur)
- **Seuil de sortie courte = 60 min** (borne basse de « 60–75 min ») ; paramètre moteur, facile à passer à 75.
- **Boissons sucrées bues dès le départ** sur la piste continue : la règle « pas de glucides avant 10 min / dans les 15 dernières » ne s'applique plus qu'aux solides.
- **Sortie courte** : la proposition saute l'eau mais pas le sodium ; sans boisson, « sodium non atteint » peut apparaître plus souvent.
- **Historique (HIS-1)** : l'eau n'est plus dans les prises enregistrées ; l'eau « réalisée » devra venir de la piste (plan + rythme de la séance) — à traiter avec le 015 / l'historique.
- Un échéancier enregistré **avant** ce ticket garde ses prises de boisson : l'écran signale alors « plus que le plan » ; « Recalculer » corrige.
- Plafond 1 200 mL/h : relecture diététicien / médecin du sport toujours à prévoir (décision 4).

### Comment tester
- `./gradlew spotlessCheck :engine:check :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :app:assembleDebug` (vert le 29/11/2026 : moteur 316 tests, appli 375, données 55).
- Tests ciblés : `HydrationRhythmTest` (rythme, repères, sortie courte, rappels, fusion ± 3 min, proposition par 250 mL), `DrinkMlTest`, `ReminderTextsTest`, `ScheduleViewModelTest` (rythme par séance, rappels, sortie courte), `SchemaTest` (v3 → v4), `ProfileRepositoryTest`, `ProfileFormTest`.
- Manuel (non fait, pas d'émulateur) : composer un plan avec un bidon de 750 mL (+/− par 250 mL, « 750 mL ») ; Horaires d'une sortie de 2 h : gels seuls dans les prises, section Hydratation (rythme 10/15/20, « Bidon 1 … fini vers ») ; sortie de 45 min : « buvez selon la soif ».

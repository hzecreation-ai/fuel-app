# Ticket 015 — Séance en cours : rappels téléphone et relais montre/compteur

- **Statut** : à faire
- **Taille** : L
- **Dépendances** : 002 (variante retenue), 014
- **Réf.** : ADR 003, architecture §8.3 et §9 ; ENF-7, ENF-8, ENF-10

## Objectif
Industrialiser la variante retenue au PoC dans le vrai écran « Séance en cours ».

## User stories couvertes
RAP-1 (CA1 à CA5), RAP-2 (CA1 à CA3).

## Critères d'acceptation
- [ ] RAP-1 CA1 : « Démarrer » lance l'échéancier ; chaque prise déclenche une notification (produit + quantité).
- [ ] RAP-1 CA2 : rappels écran verrouillé, appli en arrière-plan, dérive ≤ 1 min sur 6 h — protocole du ticket 002 rejoué sur S25 Ultra + émulateurs API 29, 33 et dernière.
- [ ] RAP-1 CA3 : pause / reprise (rappels suivants décalés) / arrêt.
- [ ] RAP-1 CA4 : actions « Pris » / « Sauté » depuis la notification, enregistrées dans l'historique.
- [ ] RAP-1 CA5 : fonctionne en mode avion.
- [ ] Survie au redémarrage du téléphone et à la mise à jour de l'appli (alarmes reprogrammées).
- [ ] Écran « Rappels & batterie » : diagnostic des autorisations, liens système, guide Samsung, « Tester un rappel dans 1 min » ; mode dégradé signalé.
- [ ] RAP-2 CA1 : relais vérifié sur Forerunner 265S et Edge 1030 ; RAP-2 CA2 : textes ≤ 40 caractères ; RAP-2 CA3 : page d'aide « Voir les rappels sur ma montre / mon compteur » (réglage du relais des notifications, étapes validées au PoC ; aucune intégration).
- [ ] ENF-8 : ≤ 5 % de batterie sur 6 h (mesure jointe).
- [ ] À l'arrêt : séance `DONE` et ouverture du formulaire de ressenti (ticket 016).

## Notes héritées du ticket 002 (PoC, 25/11/2026)
- Réutiliser `app/src/main/kotlin/app/fuel/reminders/` (variante A `setExactAndAllowWhileIdle` + FGS `specialUse`, ADR 003 « accepté (provisoire) »).
- **Migrer la persistance** : `SessionStore` (SharedPreferences `reminder_poc.xml`) → Room (`ScheduledIntake`, ticket 008) ; le plan de prises vient de l'échéancier de `:engine` au lieu de `ReminderPlan` (N prises régulières).
- Retirer l'écran de debug `reminders/debug/ReminderPocScreen.kt` et sa route (aujourd'hui limités à `BuildConfig.DEBUG`), ainsi que le journal CSV du PoC (ou le garder en option de diagnostic) ; mettre à jour les exclusions de `res/xml/data_extraction_rules.xml` / `backup_rules.xml` en conséquence.
- Plan en heure murale : un changement manuel d'heure en cours de séance décale les rappels ; envisager `elapsedRealtime` + compteur de démarrages.
- Le système regroupe les notifications « Prises » à partir de 4 : vérifier l'effet sur le relais Garmin ; sinon annuler la notification précédente à chaque nouvelle prise.
- **Risque R4 ouvert** : la validation sur S25 Ultra / Forerunner 265S / Edge 1030 (protocole du ticket 002) n'a pas été faite ; elle conditionne le ticket 021.

## Notes héritées du ticket 008 (persistance, revue du 25/11/2026)
> Points M5/M9 de la revue : intitulé exact non transmis au développeur ; notes rédigées d'après les points d'attention du ticket 008, à confirmer par le chef de projet.
- Persistance : `SessionRepository` (`create`, `intakes`, `markIntakeFired`, `setIntakeStatus`, `markMissed`, `activeSession`) remplace `SessionStore` / `reminder_poc`. Les accès Room sont `suspend` : dans `AlarmReceiver` / `NotificationActionReceiver` / `BootReceiver`, utiliser `goAsync()` + coroutine (et terminer le `PendingResult`) au lieu du `commit` synchrone actuel.
- Transitions déjà idempotentes côté données : `markIntakeFired` n'agit que sur `PENDING` ; `setIntakeStatus` ignore une action répétée ; à l'arrêt, `markMissed(sessionId)` passe `PENDING`/`FIRED` en `MISSED`.
- Pause : `SessionEntity.pausedAt` (début de la pause en cours) + `pausedTotalMs` (cumul) ; statut `PAUSED`.
- Recomposition en direct (RAV-4 CA3) : `SessionRepository.replacePlan` ne remplace que les prises `PENDING` (les autres et les ajouts manuels sont gardés) ; reprogrammer les alarmes des nouvelles prises.

### Note héritée de la revue du ticket 008 (M5)
- Sauvegarde/restauration sur un autre appareil : une séance `RUNNING` ou `PAUSED` restaurée (avec des `firedAtElapsed` sans signification sur ce téléphone) ne doit pas être reprise telle quelle par `activeSession()`. Au démarrage, si aucune alarme de cette séance n'existe sur l'appareil, la passer à `ABANDONED` (ou proposer de la reprendre en recalculant les heures).

## Note héritée du ticket 007 (developpeur, 25/11/2026)
- Android limite le nombre d'alarmes en attente par appli (≈ 500). Un échéancier peut compter jusqu'à 600 prises
  (`ScheduleParameters.maxIntakes`, 48 h toutes les 5 min). Ne programmer que les **≈ 50 prochaines** alarmes et
  reprogrammer la suivante à chaque déclenchement (et après redémarrage).
- Les prises ne sont plus à intervalle fixe : stocker la liste des `ScheduledIntake.atMinutes` (voir ticket 007,
  « Compatibilité avec le PoC des rappels »).

## Note héritée de la revue du ticket 013 (M8, 28/11/2026)
Recomposer le ravito **pendant** une séance (écran « Composer le ravito » ouvert sur une séance `RUNNING` ou `PAUSED`) pose aujourd'hui un problème de quantités :
- `SessionDao.replacePlan` garde les éléments référencés par des prises non `PENDING` (`FIRED`, `TAKEN`, `SKIPPED`, `MISSED`) et **ajoute** les nouveaux ;
- `FuelingPlanOps.fromSession` additionne ensuite les éléments par clé produit : au rechargement, les quantités sont **doublées**.

Ce cas est inaccessible au ticket 013, qui ne propose que les séances `PLANNED`.

Avant d'ouvrir cet écran pendant une séance, il faut, au choix :
- composer seulement ce qui reste à prendre, avec les éléments déjà consommés affichés à part et non modifiables ;
- ou faire dédoublonner par `replacePlan` les éléments du même produit en ne gardant qu'une ligne ajustée.

Ajouter un test : recomposer après une prise `TAKEN` ne change pas le total au rechargement.

## Notes héritées du ticket 014 (horaires des prises, revue du 28/11/2026)
- Une ligne `ScheduledIntakeEntity` = une prise = un rappel : `getDetails(id).orderedIntakes()`, statut `PENDING`,
  `plannedOffsetSec`, `label` ≤ 40 caractères. L'intervalle choisi est dans `SessionEntity.intakeIntervalMin`.
- **Réalisé (HIS-1 CA2)** : le calculer sur les totaux **de chaque ligne** (`carbsG`, `waterMl`, `sodiumMg` des prises
  `TAKEN`), jamais via `sessionItemId`, qui ne désigne que le produit principal d'une prise mixte.
- **Horaires modifiés en cours de séance** : `replacePlan` / `replaceSchedule` garde les éléments référencés par les
  prises déjà traitées et ajoute ceux qu'on lui passe ; passer **uniquement le reste à prendre** (sinon les quantités
  sont doublées, note M8 du 013). L'écran des horaires est aujourd'hui en lecture seule hors `PLANNED`.
- « Démarrer la séance » : passer `onStart` à `ScheduleRoute` dans `ui/FuelApp.kt` (bouton inactif sinon).
- **API moteur souhaitable** (non faite, `engine/` non modifié) : `IntakeScheduler.rebuild(schedule)` publique pour
  recalculer fusion, libellés, totaux et avertissements d'un échéancier relu. L'appli contourne aujourd'hui en
  « déplaçant » la première prise à sa propre heure (`ScheduleViewModel.load`), et `ITEMS_NOT_SCHEDULED` est perdu à
  la relecture (seul l'écart de totaux est signalé).

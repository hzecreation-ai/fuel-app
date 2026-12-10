# Ticket 015 — Séance en cours : rappels téléphone et relais montre/compteur

- **Statut** : terminé — essais du porteur sur appareil réel faits, rien à signaler (07/12/2026) — statut précédent : fusionné dans develop (PR #21, 29/11/2026) — essais du porteur sur appareil réel en attente (RAP-1 CA2 et CA5, RAP-2 CA1, ENF-8 ; protocole ci-dessous)
- **Taille** : L
- **Dépendances** : 002 (variante retenue), 014
- **Réf.** : ADR 003, architecture §8.3 et §9 ; ENF-7, ENF-8, ENF-10

## Objectif
Industrialiser la variante retenue au PoC dans le vrai écran « Séance en cours ».

## User stories couvertes
RAP-1 (CA1 à CA5), RAP-2 (CA1 à CA3).

## Critères d'acceptation
- [x] RAP-1 CA1 : « Démarrer » lance l'échéancier ; chaque prise déclenche une notification (produit + quantité).
- [ ] RAP-1 CA2 : rappels écran verrouillé, appli en arrière-plan, dérive ≤ 1 min sur 6 h — protocole du ticket 002 rejoué sur S25 Ultra + émulateurs API 29, 33 et dernière.
- [x] RAP-1 CA3 : pause / reprise (rappels suivants décalés) / arrêt.
- [x] RAP-1 CA4 : actions « Pris » / « Sauté » depuis la notification, enregistrées dans l'historique.
- [ ] RAP-1 CA5 : fonctionne en mode avion.
- [x] Survie au redémarrage du téléphone et à la mise à jour de l'appli (alarmes reprogrammées).
- [x] Écran « Rappels & batterie » : diagnostic des autorisations, liens système, guide Samsung, « Tester un rappel dans 1 min » ; mode dégradé signalé.
- [ ] RAP-2 CA1 : relais vérifié sur Forerunner 265S et Edge 1030 ; RAP-2 CA2 : textes ≤ 40 caractères ; RAP-2 CA3 : page d'aide « Voir les rappels sur ma montre / mon compteur » (réglage du relais des notifications, étapes validées au PoC ; aucune intégration).
- [ ] ENF-8 : ≤ 5 % de batterie sur 6 h (mesure jointe).
- [x] À l'arrêt : séance `DONE` et ouverture du formulaire de ressenti (ticket 016). — emplacement provisoire « Séance terminée » (route `home/session/{id}/done`, marqué TODO 016).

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

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **Écran « Séance en cours »** (`feature/live/`) selon la maquette 015 : fond noir forcé (palette `LiveSessionPalette`, SEC-1), pastille EN COURS / EN PAUSE · durée, chrono 72 sp tabulaire, « sur 2 h 30 · fin prévue 12:15 », carte ambre « Prochaine prise dans » (compte à rebours 64 sp, « MAINTENANT » quand échue, libellé 24 sp + **icône du produit** `ProductIconBadge` teintée pour la carte, 032 CA3), apports, « N prise(s) sans réponse », **Pris / Sauté ≥ 72 dp** (76 dp) avec haptique et message « Annuler » 5 s (remet la prise `PENDING`/`FIRED`), cumuls glucides / eau / sodium avec état écrit (OK / En retard / En avance), Pause ↔ Reprendre (plein en pause), « Prises » (horaires en lecture seule), **« Terminer » par appui long 1 s** avec anneau (appui court = « Maintenez pour terminer la séance » ; action d'appui long sémantique). Bandeau « Rappels peut-être en retard — Vérifier » → Rappels & batterie. Plein écran sans barre d'onglets, icônes de barre d'état claires ; retour = accueil, la séance continue.
- **Démarrer la séance** branché (`onStart` de `ScheduleRoute`) : autorisation des notifications demandée à ce moment (Android 13+, note 009 ; refus = démarrage quand même, bandeau dégradé), puis séance `RUNNING` et ouverture de l'écran ; une autre séance déjà active est ouverte à la place (message).
- **Accueil** : carte « Séance en cours » en tête (031 CA2), « Ouvrir la séance ».
- **Rappels migrés vers Room** (`LiveSessionController`, remplace `ReminderController` + `SessionStore`) : variante A `setExactAndAllowWhileIdle` + FGS `specialUse` inchangés ; plan issu des `ScheduledIntakeEntity` (une prise = un rappel, clé `i<id>`) **plus les rappels de boisson du 028** (`ReminderPlanner` : « Gel + boire », « Bidon 1 à finir », gorgées en option — rappels de boisson seuls recalculés à l'identique, non enregistrés, clé `h<n>`, jamais rattrapés) ; texte « 25 g glucides · prise 4/9 » ; titres et textes ≤ 40 caractères ; **50 prochaines alarmes seulement**, fenêtre glissante à chaque déclenchement ; pause = alarmes annulées + `pausedAt` ; reprise = `pausedTotalMs` cumulé, rappels décalés ; arrêt = alarmes annulées, `markMissed`, `DONE`, `endedAt` (pause en cours comptée), service arrêté, puis écran « Séance terminée » (**TODO 016**). Mutex autour de toutes les transitions ; idempotence (alarme répétée, action montre + téléphone).
- **Récepteurs** : `goAsync()` + coroutine dans la portée de l'appli (`AppContainer.appScope`) ; actions de notification Pris / Sauté / Pause / Reprendre ; action d'une autre séance ignorée.
- **Reprogrammation** au démarrage du téléphone, à la mise à jour, à l'octroi d'« Alarmes et rappels » et à l'ouverture de l'appli : prises échues depuis < 5 min notifiées, plus anciennes `MISSED`, suivantes reprogrammées. **Séance restaurée d'un autre appareil ⇒ `ABANDONED`** : marqueur d'appareil `shared_prefs/live_session.xml` exclu des sauvegardes (revue 008, M5).
- **Notifications** : la notification de prise précédente est annulée à chaque nouvelle (pas de regroupement) ; notification du service : « Prochaine à 12:15 : Gel + boire », glucides pris, chrono système, actions Pris / Sauté / Pause.
- **Rappels & batterie** (Réglages) : état (prêt / fiabilité réduite), notifications, alarmes exactes, optimisation batterie avec « Régler » (écrans système, sans `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), guide Samsung, « Tester un rappel dans 1 min » (même mécanisme qu'un vrai rappel, heure affichée), lien vers l'aide. **Aide « Voir les rappels sur ma montre / mon compteur »** (Réglages et Rappels & batterie) : texte original, étapes génériques Garmin Connect, aucune intégration.
- **PoC retiré** : écran de debug et sa route, `SessionStore`, journal CSV, `FileProvider` + `file_paths.xml`, chaînes `poc_*` ; `backup_rules.xml` / `data_extraction_rules.xml` : exclusions du PoC remplacées par `live_session.xml` ; restes du PoC effacés au lancement (`reminder_poc.xml`, `files/reminders/`).
- **Recomposer pendant la séance (M8 du 013)** : vérifié **et corrigé**. L'accueil n'ouvre « Composer » que pour les séances prévues, mais une séance Intervals.icu déjà enregistrée (tous statuts) s'ouvrait aussi sur la composition, dont `canSave` ne vérifiait pas le statut. `FuelingUiState.canSave` exige maintenant `DRAFT`/`PLANNED` (fichier du 013, 3 lignes) ; test : après une prise `TAKEN`, le total ne change pas au rechargement.
- `FuelAppTest` (Réglages › À propos) : défilement ajouté, la liste des réglages ayant deux entrées de plus.

### Écarts et points à valider
- **Cumuls « réalisé »** : prises `TAKEN` + **piste hydratation comptée au prorata du temps** (les boissons ne sont plus dans les prises depuis le 028) ; cible = débit × temps écoulé ; « OK » à ± une prise (débit × intervalle). À valider par le PO.
- Notification du service : heure de la prochaine prise (« à 12:15 ») au lieu d'un délai « 6 min » qui imposerait une mise à jour chaque minute (batterie).
- Plan toujours en **heure murale** : un changement manuel d'heure pendant la séance décale les rappels (limite connue, note 002).
- Option « Garder l'écran allumé » (design, désactivée par défaut) : non faite.
- Formulaire de ressenti : ticket 016 (écran provisoire « Séance terminée »).
- Étapes Garmin **génériques**, pas encore validées sur appareil (essais réels du PoC non faits).
- Les captures `docs/captures/` sont ignorées par git (`.gitignore`), comme pour les autres tickets.

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` — vert le 29/11/2026 (appli 486 tests, données 63, moteur 316, réseau 52).
- Tests ciblés : `ReminderPlanTest`, `LiveRemindersTest`, `LiveSessionControllerTest` (Robolectric, Room en mémoire, vrai `AlarmManager` : démarrage, 50 alarmes, déclenchement unique, Pris / Sauté idempotents + Annuler, pause / reprise décalée, arrêt, redémarrage, restauration ⇒ `ABANDONED`, mode dégradé, test 1 min), `LiveSessionModelTest`, `LiveSessionScreenTest`, `LiveSessionBackgroundTest` (fond noir), `HomeLiveCardTest`, `RemindersSettingsTest`, `FuelingDuringSessionTest`.
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*LiveSessionCaptureTest"` → `015-en-cours.png`, `015-pause.png`, `015-rappels-batterie.png` (360 dp).

### Protocole d'essai court pour le porteur (S25 Ultra, Forerunner 265S, Edge 1030)
Les cases RAP-1 CA2, CA5, RAP-2 CA1 et ENF-8 restent non cochées jusqu'à ces essais.

Préparation : APK debug installé ; Réglages › Rappels & batterie tout au vert (notifications, Alarmes et rappels, batterie « Non restreinte » + « Applis jamais en veille ») ; Garmin Connect : notifications de l'appli autorisées (page d'aide).
1. **Test 1 min** : « Tester un rappel dans 1 min », écran verrouillé, téléphone posé : sonnerie + vibration, notification sur la montre et sur l'Edge (photo des deux). Noter le retard.
2. **Séance courte (RAP-1 CA1, CA3, CA4, RAP-2)** : séance de 1 h, intervalle 5 min (Horaires des prises), « Démarrer la séance ». Écran verrouillé, appli en arrière-plan. Vérifier : chaque prise notifiée à l'heure (± 1 min), titre lisible sur la montre et l'Edge **pendant une activité enregistrée**, pas de regroupement ; « Pris » depuis le téléphone, « Sauté » depuis la montre si proposé ; Pause 5 min puis Reprendre : prises suivantes 5 min plus tard ; appui long « Terminer » ⇒ « Séance terminée », plus de carte « Séance en cours » sur l'accueil.
3. **Mode avion (RAP-1 CA5)** : rejouer l'étape 2 sur 20 min en mode avion (Bluetooth réactivé pour la montre).
4. **Redémarrage** : séance de 1 h lancée, redémarrer le téléphone avant la 2ᵉ prise sans ouvrir l'appli, puis **le déverrouiller une fois** (Android n'envoie `BOOT_COMPLETED` qu'après le premier déverrouillage ; l'appli n'est pas « direct boot » : limite à connaître aussi en course) : la prise suivante doit arriver à l'heure.
5. **Longue durée (RAP-1 CA2, ENF-8)** : séance de 6 h, intervalle 20 min, écran éteint, téléphone en poche ou sur le cintre ; batterie notée au début et à la fin (Paramètres › Batterie) ; dérive = heure d'arrivée des notifications − heure prévue (écran « Prises » / Horaires des prises). L'export du ticket 017 (`firedAtWall`) n'existe pas encore : noter l'heure d'arrivée de chaque notification (photo de la montre ou historique des notifications du téléphone) et la comparer aux heures de l'écran « Prises ». Attendu : dérive ≤ 1 min, ≤ 5 % de batterie.
6. **Mode dégradé (court)** : séance de 20 min, intervalle 5 min ; pendant la séance, retirer « Alarmes et rappels » (Réglages › Applis › Accès spécial). Vérifier le bandeau « Rappels peut-être en retard » sur l'écran de la séance et des rappels en retard de 10 min au plus ; réactiver l'autorisation ensuite.

Si des retards > 1 min apparaissent : rejouer avec la variante B (`AlarmVariant.ALARM_CLOCK`, ADR 003) et le signaler.

## Recette PO (29/11/2026)
Recette métier des trois décisions du développeur, d'après le code (`feature/live/LiveSessionModel.progress`, `reminders/LiveSessionController.reschedule`). Les essais sur appareil (protocole ci-dessus) restent à faire.

### 1. Cumuls « réalisé » pendant la séance : **à corriger** (deux points bloquants, un point à trancher par le porteur)
Constat dans le code : réalisé = prises `TAKEN` + **toute** la piste hydratation (eau, mais aussi glucides et sodium de la boisson) × fraction du temps écoulé ; cible = débit × temps écoulé ; « OK » à ± débit × intervalle.
- **Bloquant — eau « En retard » quand aucun plan de boisson n'est imposé.** Si la piste n'est pas prévue (sortie < 60–75 min, « buvez selon la soif », ticket 028), l'eau réalisée vaut 0 (les boissons ne sont plus dans les prises) alors que la cible reste `targetWaterMlph` × temps : l'écran affiche « En retard » en continu. C'est contraire au message « la soif reste le guide » et pousse à boire plus que la soif sur une sortie courte : risque d'excès d'eau (R5 ; boire selon la soif est la recommandation de référence quand la perte est modeste — ACSM 2007 et position de consensus hyponatrémie, Hew-Butler 2015). **Correction** : sans piste prévue, ligne Eau sans état « OK / En retard » (texte « À la soif ») ; idem sodium si sa seule source est la boisson. Ajouter un test.
- **Bloquant — la part « boisson » n'est pas réalisée, elle est supposée.** Compter la piste au prorata du temps rend l'eau toujours « OK » par construction, même si le sportif n'a rien bu, et gonfle les glucides et le sodium « réalisés » (sur vélo, la boisson d'effort peut fournir une grande part des glucides). Ce n'est pas faux comme estimation, mais l'afficher comme « réalisé » avec un état « OK » est trompeur. **Correction minimale** : écrire que c'est une estimation (ex. « Eau ~600 mL · au rythme prévu », sans état OK/En retard pour l'eau) ; pour glucides et sodium, l'état doit être calculé sur les **prises confirmées** et la part boisson affichée à part ou marquée « dont boisson estimée ». À la fin de séance, l'historique (HIS-1 CA2) doit garder la même distinction (part boisson = estimation, corrigeable au ressenti 016, ex. « bidons bus : 2 / 3 »).
- **À trancher par le porteur** : à terme, confirmer réellement la boisson (action « Bidon 1 fini ? Oui / Pas fini » sur le rappel « Bidon 1 à finir » du 028) plutôt qu'une estimation. Proposition PO : ticket séparé, après le MVP de 015.
- **Amélioration conseillée (non bloquante)** : une cible linéaire (débit × temps depuis 0) affiche « En retard » avant la 1ʳᵉ prise si celle-ci est tardive (usage courant : pas de gel avant 20–45 min). Cible plus juste et plus compréhensible : **cumul prévu des prises déjà échues**, « En retard » s'il reste au moins une prise échue non prise en plus de la prise courante. La tolérance « une prise » actuelle est acceptable en attendant.
- Pas d'alerte de sécurité « En avance » sur les glucides : acceptable ici (le plan est déjà borné en amont par le moteur) ; « En avance » reste en gris neutre, c'est bien.

### 2. Prise échue depuis plus de 5 min à la reprogrammation ⇒ `MISSED` sans notification : **validé, avec deux compléments**
- Ne pas rattraper les prises en retard est le bon choix de sécurité : notifier d'un coup 2 ou 3 prises après un redémarrage inciterait à enchaîner plusieurs gels, cause classique de troubles digestifs (R5 ; tolérance digestive liée à la quantité ingérée d'un coup, Jeukendrup 2014 / Costa 2017 — fourchette publiée). Seuil de 5 min : choix du projet, raisonnable.
- **Complément 1** : à la réouverture de l'écran, un message court « 2 prises manquées pendant l'interruption — ne pas les rattraper, reprenez au rythme prévu ».
- **Complément 2** : une prise `MISSED` doit rester corrigeable en « Pris » (le sportif a souvent mangé sans le téléphone), au moins depuis la liste « Prises » ou le ressenti 016 / HIS-1 CA3, sinon le réalisé est sous-estimé. Si non fait dans 015, le noter dans 016.

### 3. Notification permanente avec l'heure de la prochaine prise (« à 12:15 ») : **validé**
L'écran « Séance en cours » garde le compte à rebours ; la notification permanente n'est qu'un repère. Une montre Garmin affiche l'heure du jour, donc « à 12:15 » se compare d'un coup d'œil, et c'est la bonne réponse à ENF-8. Les rappels de prise eux-mêmes (qui sont ceux relayés sur la montre) ne sont pas concernés.

### Décision PO
Ticket **non recevable en l'état** sur le point 1 (deux corrections bloquantes, textes et tests associés) ; points 2 et 3 validés (compléments du point 2 : message de reprise souhaité dans 015, correction `MISSED` → « Pris » possible dans 016). À faire relire par un professionnel qualifié avant publication (Q12) : les messages liés à la boisson (« à la soif », estimation). Le porteur tranche la confirmation réelle des bidons et le modèle de cible (linéaire ou par prises échues).

> Chef de projet : le porteur a ensuite tranché (section suivante) — l'appli prescrit, elle ne vérifie pas la consommation ; les points « boisson supposée » et « confirmation du bidon » du PO sont écartés, le cas « sans plan de boisson » est corrigé (« À la soif »).

## Décision du porteur (29/11/2026)
L'appli dit à l'athlète ce qu'il doit faire ; elle ne vérifie pas s'il l'a fait. La cible reste linéaire (débit × temps écoulé). La boisson reste une estimation au rythme prévu (piste hydratation au prorata du temps), sans confirmation « bidon fini ». Sans plan de boisson (sortie courte, « à la soif »), l'eau n'a ni cible ni état : l'écran affiche « À la soif » ; de même pour le sodium quand aucune prise n'en apporte (il ne viendrait que de la boisson).

## Corrections après revue et recette (développeur, 29/11/2026)
- **Eau « à la soif »** : sans plan de boisson, eau et sodium venant seulement de la boisson affichés « À la soif », sans cible, sans état ni barre (`ProgressState.BY_THIRST`).
- **I1** : au démarrage, la séance fige l'intervalle effectif (`intakeIntervalMin`), le rythme d'hydratation (`hydrationRhythmMin`) et l'option « gorgées » (nouvelle colonne `session.sipRemindersEnabled`, **base v6**, migration automatique 5 → 6, schéma `6.json`, test `SchemaTest`) ; les rappels sont reconstruits depuis la séance seule. Test : activer « gorgées » ou changer le rythme pendant la séance ne déplace aucun rappel.
- **I2** : « Démarrer la séance » s'exécute dans `AppContainer.appScope` ; seule la navigation revient sur le thread principal.
- **M1** : marqueur d'appareil écrit avec `edit(commit = true)`.
- **M2** : règle des 5 min appliquée partout (alarme, minuterie du mode dégradé, reprogrammation) : rappel trop tardif non notifié, prise `MISSED` (jamais une prise déjà faite) ; en mode dégradé la limite est de 15 min (fenêtre `setWindow` portée à 10 min + 5).
- **M3** : la tolérance des cumuls utilise le même intervalle que les rappels (`LiveReminders.intervalOf`, figé au démarrage).
- **M4** : « Pause » / « Reprendre » d'une notification n'agissent que si sa séance est la séance active.
- **M6** : code mort retiré (`refresh()`, `ReminderScheduler.isScheduled`).
- **Recette PO, point 2** : après des prises manquées, l'écran affiche « N prises manquées — ne pas rattraper, reprenez au rythme prévu ».
- M5 (dernière action gagnante) : accepté, inchangé.
- Vérifications : `spotlessCheck lint test assembleDebug` vert (appli 503 tests, données 64, moteur 316, réseau 52) ; captures 015 régénérées (eau « À la soif »).

## QA (29/11/2026)
Branche `feature/015-seance-en-cours` (4de34d9). Plan et cas : `docs/tests.md` § 19 (Q-LS01 à Q-LS17).

**Build** : `./gradlew spotlessCheck lint test assembleDebug` vert avec les tests QA (appli 524 tests dont 13 ignorés, données 66 dont 1 ignoré, moteur 316, réseau 52). Au premier passage (6810b87, avant corrections), `SessionEditViewModelTest > edits, step and pending confirmation survive process death` a échoué une fois (`AssertionError` l. 259, ticket 023, sans lien avec 015) ; vert au passage suivant : test instable, signalé, non corrigé.

**Tests ajoutés** : `LiveSessionControllerQaTest` (15 cas, 1 `@Ignore` BUG-037), `ReminderNotificationsQaTest` (3), `LiveSessionUndoQaTest` (2), `HomeLiveCardQaTest` (1), `:data` `LiveSessionMigrationQaTest` (2).

### Critères d'acceptation
| Critère | Verdict QA | Preuve |
|---|---|---|
| RAP-1 CA1 (démarrer, notification produit + quantité) | **passe** | Q-LS01, Q-LS02 (600 prises ⇒ 50 alarmes, fenêtre glissante), Q-LS13 |
| RAP-1 CA2 (verrouillé, arrière-plan, dérive ≤ 1 min / 6 h) | **non vérifiable ici** | essai porteur (étape 5) |
| RAP-1 CA3 (pause / reprise décalée / arrêt) | **passe** | Q-LS03 (10 min ⇒ + 10 min exactement), Q-LS04, Q-LS07 |
| RAP-1 CA4 (Pris / Sauté depuis la notification) | **passe, avec BUG-037 (mineur)** | Q-LS05 (séquence répétée ⇒ statut final unique), Q-LS05 bis (concurrence), Q-LS06, Q-LS15 (Annuler 5 s) |
| RAP-1 CA5 (mode avion) | **non vérifiable ici** | aucun appel réseau dans le chemin des rappels (relu) ; essai porteur (étape 3) |
| Redémarrage / mise à jour | **passe** | Q-LS02, Q-LS07, Q-LS07 bis, Q-LS17 (v5 → v6) ; dev `LiveSessionControllerTest` |
| Rappels & batterie, mode dégradé | **passe** | Q-LS09, Q-LS14 ; dev `RemindersSettingsTest`, bandeau `LiveSessionScreenTest` |
| RAP-2 CA2 (≤ 40 caractères) | **passe** | Q-LS10 (noms longs, émojis, 600 prises), Q-LS13 (notification publiée) |
| RAP-2 CA1 / CA3 (relais, page d'aide) | CA3 **passe** (dev `RemindersSettingsTest`) ; CA1 **non vérifiable ici** | essai porteur |
| ENF-8 (batterie) | **non vérifiable ici** | essai porteur (étape 5) |
| Arrêt ⇒ `DONE` + écran de fin | **passe** | Q-LS04 ; dev `LiveSessionScreenTest` |
| Restauration sans marqueur ⇒ `ABANDONED` | **passe** | Q-LS08 (séance en pause) ; exclusions `live_session.xml` relues dans `backup_rules.xml` et `data_extraction_rules.xml` |
| Prise échue > 5 min ⇒ `MISSED` | **passe** | Q-LS11 (bornes 5 min / 5 min + 1 s, alarme et reprogrammation), Q-LS09 (15 min en dégradé) |
| Profil modifié pendant la séance | **passe** | Q-LS12 (intervalle, rythme, gorgées : aucun rappel déplacé) |
| « Composer » hors `PLANNED` | **passe** | dev `FuelingDuringSessionTest` ; `ABANDONED` exclu par `EDITABLE_SESSION_STATUSES` |
| Carte séance en cours + bouton « + » (033) | **passe** | Q-LS16 (360 dp, sans chevauchement, ≥ 48 dp) |

Accessibilité (niveau minimal) : libellés de la carte, du « + », de Pris / Sauté et de « Terminer » présents ; cibles ≥ 48 dp (≥ 72 dp pour Pris / Sauté) vérifiées par les tests.

### Bugs
- **BUG-037** (mineure) : « Annuler » après l'heure de la prise la remet `PENDING` sans alarme ni notification (`undo` ne reprogramme que le futur).

### Protocole porteur : clair et exécutable, trois précisions à apporter
1. Étape 5 : la dérive s'appuie sur `firedAtWall` « via l'export du ticket 017 », qui est **à faire**. En attendant : noter l'heure d'arrivée de chaque notification (photo de la montre ou historique des notifications) et la comparer aux heures de l'écran « Prises ».
2. Étape 4 : après le redémarrage, **déverrouiller une fois** le téléphone (Android n'envoie `BOOT_COMPLETED` qu'après le premier déverrouillage ; l'appli n'est pas « direct boot ») ; c'est aussi une limite à connaître en course.
3. Ajouter un essai court du mode dégradé (retirer « Alarmes et rappels » pendant une séance de 20 min : bandeau « Rappels peut-être en retard », rappels en retard de 10 min au plus).

### Non vérifié
Essais sur appareil réel (dérive 6 h, mode avion, relais Garmin, batterie, redémarrage réel) ; chemin `PendingIntent` → récepteurs (`goAsync`) de bout en bout ; changement d'heure manuel (limite connue).

**Verdict QA** : recevable pour la partie automatisable, sous réserve de BUG-037 (mineur, non bloquant) ; cases RAP-1 CA2, CA5, RAP-2 CA1 et ENF-8 à cocher après les essais du porteur.

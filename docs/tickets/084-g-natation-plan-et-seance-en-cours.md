# Ticket 084-g — Natation : plan d'eau libre, séance en cours sans rappel, carte accompagnateur

- **Statut** : prêt pour PR (09/12/2026, corrections après revue faites ; branche `feature/084-g-natation-plan`, depuis la branche du 084-f)
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-f ; maquettes 084-a (« carte accompagnateur », « séance en cours ») validées ; **réponses du PO** aux questions 1, 13 et 14 — **répondues le 08/12/2026** ; restent validée par le porteur le 08/12 : bornes 20–45 min de l'intervalle (Q1) et démarrage (Q14)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décisions D5, D8

## Objectif
Pour une séance d'eau libre avec ravitaillement : composer le plan, placer les prises au rythme de la natation, et le présenter en une carte lisible par l'accompagnateur, sans aucune notification. Pour une séance sans prise : aucun plan, aucun rappel.

## Critères d'acceptation
- [x] CA1 — **Séance sans prise** (`intakesDuring = None`) : la carte de séance (accueil, historique) n'offre ni « Ravito » ni « Horaires » ; démarrer la séance ne programme aucune alarme.
- [x] CA2 — **Intervalle** : l'intervalle par défaut d'une séance de natation vient de `scheduleFor(sport).defaultIntervalMinutes` (règle du sport, 30 min), **qui prime sur la préférence du profil** (décision PO 08/12, Q1). Compteur de l'écran des horaires : **modifiable entre 20 et 45 min** pour la natation (recommandation PO, **validé par le porteur le 08/12** ; à défaut, intervalle fixé à 30 min, compteur masqué). Lecture **sans comparaison de sport** (la règle se lit dans les paramètres enregistrés). La contre-épreuve 2 du 112 (`intakeIntervalMinutes = 30` sur un sport ⇒ horaires toutes les 30 min dans `ScheduleViewModel` et `LiveReminders`) est rejouée telle qu'écrite et doit rougir.
- [x] CA3 — **Boissons en prises** : quand `rulesFor(sport).continuousHydration` est faux, pas de piste « boire en continu » ni de mots de contenant ; les boissons du plan sont placées aux prises par `IntakeScheduler`. Eau libre 3 h : prises toutes les 30 min, première à 60 min — **eau plate et sel compris** (aucun arrêt à 30 min, CA3 bis du 084-c) —, aucune dans les 15 dernières minutes (décision PO 08/12, Q2 : fenêtre commune) (CA8, CA9 du 084).
- [x] CA4 — **Composition** : `PlanComposer` avec `compositionTargets()` (cibles du moteur, plafond 60 / 90 g/h et 400 mL/h compris) ; **décision PO 08/12, Q13 : pas de règle de composition propre à l'eau libre**, la proposition actuelle s'applique telle quelle aux produits choisis par le sportif ; l'écran du plan d'eau libre affiche l'aide « Au ravitaillement, privilégie une boisson glucidique et des gels ; évite ce qui se mâche. » (CA22 du 084). Point de recette PO : eau libre 3 h avec des produits courants, aucune prise unique au-delà d'environ 60 g de glucides ni 300 mL ; sinon, fiche de suivi.
- [x] CA5 — **Aucune notification** pendant une séance de natation (CA16 du 084) : `LiveReminders` / `ReminderScheduler` lisent `Sport.remindersDuringEffort` (premier lecteur) : aucune alarme exacte, aucune notification de prise ni de boisson ; le démarrage ne demande ni l'autorisation des alarmes exactes ni celle des notifications pour ce sport. Le service de premier plan n'est lancé que s'il a quelque chose à rappeler (à vérifier dans `LiveSessionService`). Vélo, course et trail : rappels identiques (tests existants verts sans changement de valeur attendue).
- [x] CA5 bis — **Démarrage** (Q14, recommandation PO **validé par le porteur le 08/12**) : « Démarrer » proposé **seulement en eau libre avec ravitaillement** (chrono, heure réelle de la prochaine prise, carte de toutes les prises, sans notification ni son, rien à cocher) ; en piscine ou sans ravitaillement, pas de « Démarrer », la fiche affiche les conseils avant / après. Alternative si le porteur la préfère : jamais de « Démarrer », heures prévues à partir de l'heure de départ saisie.
- [x] CA6 — **Carte accompagnateur** (maquette 084-a) : heure de chaque prise (à partir de l'heure de départ prévue, ou réelle selon Q14) et quantité (produit, g de glucides, mL), mots « gel dans la combinaison » / « boisson tendue par l'accompagnateur » selon le type de produit ; lisible en plein soleil (contraste AA), cibles ≥ 48 dp, libellés sur les icônes. L'appli prescrit : pas de suivi de ce qui est pris par le nageur.
- [x] CA7 — Tests : `ScheduleViewModel` et `LiveReminders` avec une séance d'eau libre (horaires, aucun rappel), une séance de piscine (aucun plan) ; composition eau libre 3 h ; capture de la carte accompagnateur ; garde-fous `SportCatalogGuardTest` et `ScheduleParametersGuardTest` verts.
- [x] CA9 — Choix du designer validés par le porteur le 08/12/2026 (`docs/design/084-natation.md`, points 5 à 9) : la prochaine prise avance seule 5 min après son heure ; arrêts passés marqués « heure passée », jamais « pris » ; écran maintenu allumé pendant une séance de natation démarrée et sur la carte accompagnateur ; historique sans « Marquer pris » ni jauges réalisé / prévu, fin de séance directement vers le ressenti ; pas de « Démarrer » sans arrêt prévu (eau libre ≤ 1 h 30) ; accueil d'une séance sans prise : pastille « Rien à prendre pendant », heures des conseils, bouton « Voir les conseils ».
- [ ] CA8 (suite Gradle et release vertes le 09/12 ; CI et essai S25 à faire) — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte ; essai sur le S25 (aucune notification pendant une séance de natation démarrée).

## Fichiers concernés
`app/.../feature/fueling/ScheduleViewModel.kt`, `ScheduleScreens.kt`, `ScheduleTimelineView.kt`, `FuelingViewModel.kt`, `reminders/LiveReminders.kt`, `reminders/ReminderScheduler.kt`, `reminders/LiveSessionService.kt`, `feature/live/LiveSessionScreen.kt`, démarrage de séance (`navigation/` StartSession), cartes de séance de l'accueil et de l'historique ; éventuellement `:engine` `CompositionParameters` (Q13) ; tests.

## Hors périmètre
Import Intervals.icu (084-h) ; segments du triathlon (085-e).

## Notes reportées par la revue + QA du 084-c (08/12/2026)
- **[BUG-201](BUG-201-composition-seance-sans-prise-plante.md)** : `PlanComposer.evaluate` (plan vide) et `proposePlan` plantent sur une séance sans prise pendant (`requireNotNull` de `WATER_CEILING`). À corriger ici, avant le 084-j, avec un garde-fou dans le moteur et un test.
- **Éditions de l'échéancier** : `IntakeScheduler.schedule` place l'eau plate et le sel dans la fenêtre des glucides quand `windowsApplyToAllIntakes` (CA3 bis du 084-c), mais `move` / `add` ne signalent (`INTAKE_IN_NO_CARB_WINDOW`) que les prises **glucidiques** déplacées ou ajoutées dans une fenêtre interdite. À décider ici (PO) : signaler aussi l'eau plate et le sel déplacés avant 45 min en natation, ou non.

## Notes reportées par la revue + QA du 084-f (09/12/2026)
- **Bloc « À l'arrêt, toutes les 30 min »** du résultat d'eau libre avec ravitaillement (maquette 084-a § 3 : « 4 prises, de 1 h à 2 h 30 de nage ; rien dans les 15 dernières minutes. », chiffres lus dans l'échéancier) : **non fait au 084-f**, il dépend de l'échéancier. À ajouter ici sur l'écran de résultat (`ResultContent`), à la place de « À savoir », avec le critère de la maquette : nombre de prises et bornes égaux à ceux du plan et de la carte accompagnateur.
- **Carte de l'accueil d'une séance sans prise** : au 084-f, seule la pastille « Rien à prendre pendant » remplace les besoins ; les actions (« Composer le ravito », pastilles d'étape) restent celles d'une séance avec prises, et « Composer le ravito » mène à BUG-201. CA1 et CA9 de ce ticket (« Voir les conseils », ni « Ravito » ni « Horaires ») les remplacent.

## Réalisation (développeur, 09/12/2026)
Branche `feature/084-g-natation-plan` (depuis la branche du 084-f, PR #158). Natation toujours masquée (D6) : tout est vérifié par des tests qui fixent le sport. Aucune comparaison à une constante de sport dans les écrans : lecture de `Sport.remindersDuringEffort`, `Sport.waterVenues`, `SportRules.continuousHydration` / `intakeIntervalMinutes` et `intakesDuring` (garde-fous `SportCatalogGuardTest`, `ScheduleParametersGuardTest` verts).

### Moteur
- **BUG-201** (voir sa fiche) : garde-fou neutre `HydrationResult.waterCeilingMlPerHour()` (0 sans étape `WATER_CEILING`) lu par `PlanComposer` et `HydrationPlanChecker` ; test `NoIntakeCompositionTest`.
- `IntakeScheduler.carbSlots(durée, intervalle)` : créneaux de la fenêtre des glucides (même calcul que `schedule`, extrait dans `slotsOf`), pour le bloc « À l'arrêt » du résultat ; test `IntakeSchedulerCarbSlotsTest`.

### Appli
- **Horaires (CA2, CA3, CA4)** : `ScheduleViewModel` prend l'intervalle par défaut dans `intervalFor(sport, profil)` (30 min en natation, prime sur le profil) ; bornes 20–45 de `scheduleFor(sport)` ; sans piste continue, les boissons sont des lignes à placer (`addableLines`) et aucune piste hydratation n'est calculée. Écran : aide « Au ravitaillement… » (aussi sur « Composer le ravito », `WaterFeedHint`) pour un sport d'eau ; « De 20 à 45 min en natation. » à la place de « Utiliser N min par défaut » ; « Carte accompagnateur » (tonal) au-dessus de « Démarrer » pour un sport sans rappel.
- **Aucune notification (CA5)** : `LiveReminders.build` vide si `!remindersDuringEffort`, `hydrationOf` nul sans piste continue, `intervalOf` lit `intervalFor` ; `LiveSessionService.needed` (le service de premier plan ne démarre pas) ; `rememberStartSession(remindersDuringEffort)` ne demande pas l'autorisation des notifications (l'autorisation des alarmes exactes n'est jamais demandée au démarrage).
- **Séance en cours sans rappel (CA5 bis, CA9)** : `SilentLiveContent` (chrono, frise d'après l'heure, carte ambre « Prochaine prise à HH:mm » / « dans N min », « Maintenant » / « depuis N min » pendant 5 min puis arrêt suivant seul, « Plus de prise prévue » / « Fin prévue dans … », « Toutes les prises » avec « Aucun rappel », « heure passée » / « prochaine », Pause + Terminer, menu « ⋮ » « Carte accompagnateur », écran maintenu allumé) ; modèle pur `CompanionPlanModel`.
- **Carte accompagnateur (CA6)** : `CompanionCardScreen` / `CompanionCardViewModel`, route `Routes.CompanionCard` ; thème clair forcé, écran allumé, titre, « Départ · N arrêts · fin vers », légende des modes, une ligne par arrêt (heure 36 sp, « après 1 h 00 », mL / gels / autres produits par leur nom, g de glucides), totaux, heures prévues ou réelles, « Fais une capture d'écran… ». Ligne empilée à grande police.
- **Accueil d'une séance sans prise (CA1, CA9)** : `HeroStep.NOTHING_DURING` : pastille, conseils « avant » à l'heure d'horloge (`HomeAdviceModel`, codes du moteur relus par `SavedSessionIntakes.outlook`), « Modifier » + « Voir les conseils » (ouvre le résultat : `Routes.EditSession(showResult = true)`) ; ni ravito, ni horaires, ni « Démarrer » (`PlannedSessionStart`, `PlannedSessionSteps.scheduleEnabled`) ; ligne de « Mes séances » : « Rien pendant », l'appui ouvre les conseils.
- **Historique et fin de séance (CA9)** : `SessionRecord.tracksIntakes` / `intakesCorrectable`, `RecordComparison.plannedOnly` : ni « Marquer pris », ni jauges réalisé / prévu, ni prises comptées ; « Prévu : X g » ou « Rien pendant ».
- **Résultat** (note du 084-f) : bloc « À l'arrêt, toutes les 30 min » — « 4 prises, de 1 h 00 à 2 h 30 de nage ; rien dans les 15 dernières minutes. » à la place de « À savoir » (`ResultScreenModel.waterStops`, lu par `carbSlots`), lien vers le détail gardé.

### Tests ajoutés
`engine` : `NoIntakeCompositionTest`, `IntakeSchedulerCarbSlotsTest`. `app` : `fueling/ScheduleSwimmingTest` (eau libre 3 h : 30 min, 60 à 150, boisson en prises ; piscine sans plan ; trail à 20 min), `reminders/SwimmingRemindersTest` (intervalle, aucun rappel ni piste, démarrage sans alarme ni notification ni service), `live/CompanionPlanModelTest`, `home/HomeNothingDuringStepsTest`, `session/ResultWaterStopsTest`, `history/SwimmingRecordTest`, captures `live/SwimmingPlanCaptureTest`. Aucun test existant modifié ; corpus `golden/engine-v7` et `engine-v8` intacts.

Contre-épreuves (retirées ensuite) : `LiveReminders.build` sans la condition du sport ⇒ 2 tests rouges ; `heroStep` sans `nothingDuring` ⇒ 1 rouge ; **contre-épreuve 2 du 112** (`defaultFor(TRAIL)` avec `intakeIntervalMinutes = 30`) ⇒ 2 rouges (`SwimmingRemindersTest`, `ScheduleSwimmingTest`).

### Gradle (09/12/2026)
Suite complète verte : app 2 444 tests (185 ignorés, dont les captures), data 204 (1 ignoré), engine 620, network 143, 0 échec ; lint, spotless, `assembleDebug` verts ; release (`INTERVALS_CLIENT_ID=fake-xxx`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent`) verte.

### Captures (relues)
`docs/captures/084-g-*.png` (non versionnées, `FUEL_CAPTURES_DIR`) : horaires d'eau libre, carte accompagnateur (prévue / réelle), séance en cours (prochaine, maintenant, fin), accueil sans prise, résultat « À l'arrêt » ; clair, sombre, 200 %.

### Textes à faire relire par le PO
`res/values/strings_swimming_session.xml` (tous nouveaux) : « Voir les conseils », « Rien pendant », « Avant %s », « %s – %s » ; « De %d à %d min en %s. » ; « À l'arrêt, toutes les %d min » et « N prises, de X à Y de nage ; rien dans les N dernières minutes. » (« N prise, à X de nage ; … » au singulier) ; « Aucun arrêt prévu : compose d'abord le ravito. » ; « Départ … · N arrêts · fin vers … », « après … », « Total : … g de glucides · … mL », « Heures calculées depuis le départ prévu. », « Heures réelles depuis le départ à … », « Fais une capture d'écran pour l'envoyer. » ; « Prochaine prise à », « Maintenant », « dans … », « depuis … », « Plus de prise prévue », « Fin prévue dans … », « Toutes les prises », « Aucun rappel », « heure passée », « prochaine », « … mL de boisson », « tendue par l'accompagnateur », « dans la combinaison », « Plus d'actions » (libellé du menu) ; « Prévu : … g ». Les textes de la maquette sont repris mot pour mot.

### Points ouverts
- **Heures des conseils à l'accueil** : « 2 à 3 h avant » et « au moins 2 h avant » sont des moments écrits dans les chaînes ; leur mise en heures (3 h → 2 h, 2 h) est une constante d'affichage par code de conseil (`HomeAdviceModel`) ; la collation lit sa fenêtre dans le moteur. Un champ du moteur serait plus propre (architecte).
- **Écran 1 de la maquette (« Plan de la séance »)** : approché par l'écran Horaires adapté (aide, intervalle, « Carte accompagnateur » + « Démarrer ») ; pas de nouvel écran « plan » dédié.
- Frise de la séance en cours : un arrêt passé est dessiné comme une perle « sautée » (creuse grise barrée) et non « gris plein » ; liste des prises de la fiche de l'historique : statut d'origine (« en attente ») affiché, sans « Marquer pris ».
- Ligne de l'historique d'une natation sans plan : « Rien pendant » (pas de recalcul dans la liste).
- Éditions de l'échéancier (note du 084-c, eau plate et sel déplacés avant 45 min) : non traité, décision PO attendue.
- CA8 : essai sur le S25 et CI à faire.

### Comment tester
`./gradlew :engine:test :app:testDebugUnitTest` ; captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.live.SwimmingPlanCaptureTest"`. Sur téléphone, seulement après le 084-j (natation visible).

## Revue + QA (09/12/2026, tête `1e2d864`)
**Verdict : vert avec réserves.** Tous les CA 1 à 7 et 9 vérifiés (tests, code, captures) ; CA8 : suite Gradle et release vertes, CI et essai S25 restent à faire. Trois défauts mineurs, tous latents (natation masquée), reportés au 084-j : [BUG-206](BUG-206-carte-accompagnateur-total-different-de-la-somme-des-lignes.md), [BUG-207](BUG-207-natation-frise-arret-passe-dessine-saute.md), [BUG-208](BUG-208-historique-natation-statuts-de-controle.md).

### Critères d'acceptation
| CA | Preuve | Résultat |
|---|---|---|
| CA1 | `PlannedSessionSteps.scheduleEnabled` et `PlannedSessionStart` excluent `nothingDuring` ; `HomeNothingDuringStepsTest` ; `ScheduleSwimmingTest` « pool - no plan » ; capture `084-g-accueil-sans-prise-*` (ni ravito, ni horaires, ni « Démarrer ») | OK |
| CA2 | `LiveReminders.intervalOf` et `ScheduleViewModel` lisent `intervalFor(sport, profil)` (règle du sport puis profil, sans comparaison de sport) ; bornes 20–45 testées ; contre-épreuve 2 du 112 rejouée par le développeur (2 rouges) | OK |
| CA3 | `hydrationOf` nul sans piste continue ; prises 60/90/120/150, rien après 165 min, boisson placée aux prises (`ScheduleSwimmingTest`) | OK |
| CA4 | BUG-201 corrigé (voir sa fiche) ; aide « Au ravitaillement… » sur Horaires et Composer (capture horaires) | OK ; recette PO (prise unique ≤ 60 g / 300 mL) non rejouée ici |
| CA5 | `LiveReminders.build` vide si `!remindersDuringEffort` ; `LiveSessionService.needed` ; `syncService` ; aucune alarme ni notification (`SwimmingRemindersTest`, Robolectric `scheduledAlarms` vide) ; vélo : 4 rappels, service utile ; aucun test existant modifié. Autorisation des notifications non demandée : **relu dans le code** (`rememberStartSession`, horaires et mode « prête »), sans test auto | OK (permission : non testé automatiquement) |
| CA5 bis | `SilentLiveContent` : chrono, heure réelle, « Maintenant » 5 min puis arrêt suivant seul, pas de case ; « Démarrer » absent sans arrêt (`PlannedSessionStart`) | OK |
| CA6 | `CompanionCardScreen` thème clair forcé, `KeepScreenOn`, légende, heures prévues / réelles, aucun « pris » ; captures relues (clair, 200 %) | OK ; total incohérent avec les lignes arrondies → BUG-206 |
| CA7 | 7 fichiers de tests app + 2 engine ; garde-fous verts | OK |
| CA9 | Points 5 à 9 : OK sauf perle « sautée » (BUG-207) et historique « Non confirmé » / « Pas démarrée » / conseils « Après » (BUG-208) | OK avec réserves |
| CA8 | Suite complète et release vertes (voir `docs/tests.md` § 130.3) ; CI et S25 à faire | partiel |

### Contre-épreuves de la QA (annulées, `git diff` vide ensuite)
- `LiveSessionService.needed` ⇒ `true` : `SwimmingRemindersTest` « starting a swimming session … no foreground service » **rouge**.
- `SessionRecord.tracksIntakes` ⇒ `true` : `SwimmingRecordTest` « a finished swimming session shows the plan only … » **rouge**.

### Points de revue
- **Fichiers hors liste** : `KeepScreenOn` (point 6 du designer, restaure l'état précédent à la sortie : correct) ; `SessionGraph` / `Routes.EditSession(showResult)` / `NewSessionViewModel.editOpensResult` (« Voir les conseils », réutilise `openedOnResult` du ticket 022 ; paramètre optionnel, routes existantes inchangées) ; `FeedbackScreen` (fin de séance sans jauges, CA9). Justifiés.
- **Aucune règle de sport dans les écrans** : lectures de `Sport.remindersDuringEffort`, `waterVenues`, `SportRules.continuousHydration`, `intervalFor`, `intakesDuring` ; aucune nouvelle comparaison à `Sport.SWIMMING` dans `app/src/main` (les seules existantes, `EngineTexts` et `SportUi`, sont des correspondances de textes et d'icônes antérieures).
- **`tracksIntakes`** : `session.sport.remindersDuringEffort`, vrai pour vélo, course, trail ⇒ `intakesCorrectable == correctable`, `showsGauges` inchangé pour eux ; tests d'historique existants verts sans changement.
- **Reports au 084-j** (notés dans sa fiche) : écran « Plan de la séance » approché par Horaires (à faire valider par le designer / porteur), « Voir les conseils » recalculé avec le profil actuel, constantes d'heures de `HomeAdviceModel` (question architecte, non bloquante), BUG-206 à 208.

## Corrections après revue (développeur, 09/12/2026, sur `11cd4f8`)
Relecture PO des textes (`docs/revues/2026-12-09-084g-textes-po.md`, ajoutée au dépôt), BUG-206, BUG-207, BUG-208 corrigés ici (natation encore masquée).

### Textes du PO
- **Autres produits** : « 1 Compote pomme » pour une unité ou moins, « 2 × Compote pomme » au-delà (`companion_other_many` « %1$s × %2$s ») ; le nom du sportif n'est jamais mis au pluriel (`CompanionTexts.other`, carte, séance en cours).
- **Total sans boisson** : « Total : 90 g de glucides », sans « · 0 mL » (`companion_total_no_drink`).
- **Décompte en heures** : « dans 1 h 20 », « depuis 2 min », « Fin prévue dans 1 h » à partir de 60 min (`CompanionTexts.countdown` ; `live_silent_minutes` retirée).
- **« À l'arrêt »** : « 4 prises, de 1 h à 2 h 30 de nage » (`SessionFormat.duration(…, wholeHours = true)`, nouvelle chaîne `duration_h` « %1$s h » ; par défaut « 1 h 00 » inchangé partout ailleurs, dont « après 1 h 00 » sur la carte, comme le PO l'accepte). Jamais de bloc à 0 prise : `waterStops` est nul sans arrêt (déjà testé ; KDoc précisée).

### BUG-206 — total = somme des lignes
Lignes de glucides à une décimale quand la valeur n'est pas entière (« 32,5 g », `CompanionPlanModel.shownCarbs`), boisson en mL entiers (`shownDrink`) ; le total additionne ces valeurs affichées (`totals`). Même affichage sur la carte « Prochaine prise » et « Toutes les prises ». Une carte avec des glucides décimaux passe en disposition empilée (heure + glucides, contenu dessous, comme à 200 %) : sinon « 125 mL » se coupait en « 125 m / L » à 360 dp (`hasDecimalCarbs`).

### BUG-207 — frise et liste de la séance en cours
- `PearlKind.PASSED` : perle grise pleine sans coche ni trait (trait gris court en plan serré) ; `WavyTimelineModel.silent` ne produit plus de `SKIPPED`.
- Description de la frise passée en paramètre de `WavyTimeline` pour la natation : « 4 arrêts, prochain à 09:34 » (heure d'horloge), « 4 arrêts » après le dernier ; vélo, course, trail : description inchangée.
- Liste « Toutes les prises » : plus de « prochaine » sur l'arrêt « Maintenant » (déjà sur la carte ambre ; aucun nouveau texte).

### BUG-208 — l'appli prescrit, elle ne contrôle pas
- `LiveSessionController.finish` n'appelle `markMissed` que pour un sport avec rappels pendant l'effort (`Sport.remindersDuringEffort`) : une natation terminée garde ses arrêts prévus.
- Fiche de l'historique : arrêts sans statut de suivi quand les prises ne sont pas suivies (`tracksIntakes` faux) ; section « Après » (mêmes textes que le résultat : « Dès la fin », « Dans les 15 min » / « 24 à 30 g de glucides » lus dans le calcul refait, « Ensuite ») d'après `SavedSessionIntakes.outlook` (qui rend aussi la récupération CAL-3) ; rien si le moteur ne rend pas de conseil « après » (vélo, course, trail).
- Séance prévue passée d'un sport sans rappel (piscine, eau libre jamais démarrée) : `HistoryModel.kindOf` la classe « Terminée » (ni « Pas démarrée », ni « Enregistre-la, puis coche les prises faites ») ; même pastille « Terminée » sur une ligne passée de « Mes séances » (`UpcomingTiles`). Vélo, course, trail : inchangés (`NOT_STARTED`).

### Signal « prise hors de la fenêtre des arrêts » (Q2 du PO)
**Non fait ici** : pas peu coûteux (règle du moteur `IntakeScheduler` à étendre à toute prise quand `windowsApplyToAllIntakes`, puis variantes de texte choisies d'après les paramètres du sport dans `EngineTexts` et `ScheduleMapping`, qui ne connaissent que le code). Noté en suivi dans la fiche [084-j](084-j-natation-catalogue-visible.md) avec les textes exacts du PO, ainsi que « grosse prise d'un coup », le champ du moteur pour les heures des conseils, l'écran « Plan de la séance » et la relecture par un diététicien (CA20).

### Nouveaux textes (à relire par le PO, repris de ses propositions sauf le dernier)
`companion_other_many` « %1$s × %2$s », `companion_total_no_drink` « Total : %1$s g de glucides », `duration_h` « %1$s h », `live_silent_timeline_next` « %1$s, prochain à %2$s » (description de la frise, exemple de la fiche BUG-207).

### Tests
- `live/CompanionPlanModelTest` : BUG-206 (4 × 32,5 = 130 ; 3 × 10,04 g affichés 10 g ⇒ total 30 g et non 30,1 ; disposition empilée), BUG-207 (aucune perle `SKIPPED` ni `DONE`, `PASSED` puis `CURRENT`).
- `live/CompanionTextsTest` (nouveau, Robolectric) : autres produits, total sans boisson, décompte 17 min / 1 h / 1 h 20, « de 1 h à 2 h 30 ».
- `history/SwimmingRecordTest` : piscine passée « Terminée », vélo et course « Pas démarrée » ; lignes « Après » dans l'ordre du résultat ; fiche d'une piscine enregistrée avec ses conseils « Après » et la récupération du moteur.
- `reminders/SwimmingRemindersTest` : fin d'une natation sans aucun arrêt `MISSED` (vélo : `LiveSessionControllerQaTest` existant, inchangé et vert).
- Contre-épreuves (annulées depuis des copies) : `markMissed` sans condition, `kindOf` sans condition, total sur les valeurs exactes, `PASSED` ⇒ `SKIPPED` : **5 rouges**.
- Aucun test existant de vélo, course ou trail modifié ; corpus `golden/engine-v7` et `engine-v8` intacts ; moteur non modifié.

### Captures (relues, `docs/captures/`, clair, sombre, 200 %)
`084-g-carte-accompagnateur-reelle-*` (32,5 g par ligne, total 130 g, lignes empilées), `084-g-seance-en-cours-maintenant-*` (perle grise pleine, pas de « prochaine » sur 09:34), `084-g-historique-natation-terminee-*` (prises sans statut, « Après »), `084-g-historique-piscine-passee-*` (« Terminée », « Rien à prendre pendant », « Après »), `084-g-resultat-eau-libre-arrets-*-bas` (« de 1 h à 2 h 30 »).
Remarque hors périmètre : le libellé des prises dans la fiche reprend le nom du produit intégré « Bidon 500 mL boisson … » (catalogue), alors que les textes de la natation évitent « bidon ».

### Gradle (corrections, 09/12/2026)
Suite CA8 + release : app 2 456 tests (187 ignorés, dont les captures), engine 620, network 143, 0 échec ; spotless, lint, `assembleDebug`, `assembleRelease`, `checkReleaseApiKeyEntryAbsent` verts. **`:data:testDebugUnitTest` : 19 échecs d'environnement** (`SecretStoreTest`, `SecretStoreQaTest`, `IntervalsAccountOAuthTest` : `SecurityException: Framework jar verification can not be initialized` dans le JCE du JDK 23, même avec `--no-daemon`) ; `data` et `engine` ne sont pas modifiés par ces corrections et étaient verts (204) plus tôt le même jour : à relancer par la QA / la CI.

### Comment tester (corrections)
`./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.live.CompanionPlanModelTest' --tests 'app.fuel.feature.live.CompanionTextsTest' --tests 'app.fuel.feature.history.SwimmingRecordTest' --tests 'app.fuel.reminders.SwimmingRemindersTest'` ; captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.live.SwimmingPlanCaptureTest'`.

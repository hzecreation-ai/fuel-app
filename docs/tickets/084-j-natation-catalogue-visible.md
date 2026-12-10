# Ticket 084-j — Natation visible : onboarding, profil, historique, accueil, icône

- **Statut** : en revue (09/12/2026, branche `feature/084-j-natation-visible`)
- **Taille** : S
- **Agent** : developpeur, puis revue + QA, puis recette PO
- **Dépendances** : 084-a à 084-i ; **119** (moteur v9, plafond par prise : décision du porteur du 09/12/2026, le 084-j et le 084-h attendent, non fusionnés)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — CA2 ; décision D6

## Objectif
Rendre la natation choisissable partout, avec son icône originale, et clore le 084.

## Critères d'acceptation
- [x] CA1 — La natation apparaît dans l'onboarding, le profil (sports pratiqués, sport principal), le choix du sport du formulaire et le filtre de l'historique, avec son libellé et l'**icône originale** de la maquette 084-a (CA2 du 084) ; l'historique et les cartes indiquent la variante (piscine / eau libre) selon la maquette ; titre de l'accueil « tu nages ».
- [x] CA2 — Le champ provisoire `SportUi.offered` (D6) est **supprimé** avec ses lecteurs (tous les sports sont proposés) ; aucune liste n'a de cas particulier pour la natation.
- [x] CA3 — Les séances `Swim` / `OpenWaterSwim` d'Intervals.icu apparaissent dans l'accueil et Nouvelle séance (084-h).
- [x] CA4 — Parcours complets testés (tests de l'appli réelle, `RealAppRule`) : onboarding avec la natation ; séance de piscine 60 min (rien pendant, conseils) ; séance d'eau libre 3 h avec ravitaillement (plan, carte accompagnateur, aucune notification) ; export puis import.
- [x] CA5 — Accessibilité minimale : libellé de l'icône natation, cibles ≥ 48 dp, contrastes AA.
- [ ] CA6 — **Recette PO** sur les CA1 à CA19 du 084, ainsi que CA21 et CA22 (ajouts PO 08/12) ; CA13 retiré (décision PO 08/12, Q7) (notée dans la fiche 084) ; rappel au porteur de la relecture par un diététicien du sport avant publication (CA20), en particulier la table de sudation, le plafond de 400 mL/h et les seuils « eau chaude ».
- [ ] CA7 — `docs/architecture.md` § 1 (ligne « Sports »), § 4 et § 5.1 (`mainSport` : natation) à jour, ligne d'historique ; `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte ; installation sur le S25.

## Fichiers concernés
`app/.../ui/SportUi.kt`, `res/drawable/ic_sport_swimming.xml` (nom indicatif), `feature/onboarding/`, `feature/profile/ProfileFormFields.kt`, `feature/history/HistoryScreens.kt`, `feature/home/`, formulaire de séance ; tests.

## Hors périmètre
Triathlon (085).

## Notes reportées par la revue + QA du 084-e (08/12/2026)
- **`SessionFormLayout.sportChoices`** (ajoute le sport de la saisie s'il n'est pas offert) : à supprimer avec `SportUi.offered` (CA2), le choix du sport lisant alors tous les sports.
- **Tuiles de sport** : au 084-e, la tuile « Natation » passe sur une 2e rangée pleine largeur ; la maquette 084-a § 1 demande 4 tuiles connectées sur une rangée (« Course à pied » sur 2 lignes), 2 rangées de 2 à 200 %. À vérifier par capture.
- **Icône** : `ic_sport_other` provisoire sur la tuile ; icône originale (CA1). Marques « bassin » / « bouée » des options Piscine / Eau libre non dessinées au 084-e (maquette § 1) ; coche dans le curseur des interrupteurs non reprise (même interrupteur que les Réglages).

## Notes reportées par la revue + QA du 084-f (09/12/2026)
- **Icône** : le bloc « Rien à prendre » du résultat (084-f) porte l'icône du sport, encore `ic_sport_other` (ressemble à un haltère) : l'icône originale (CA1) doit y apparaître aussi ; à vérifier sur les captures `084-f-*`.
- **[BUG-205](BUG-205-natation-hypotheses-du-detail-sans-prise-inexactes.md)** : « Hypothèses retenues » d'une séance sans prise (« la cible est une estimation… », « perte d'eau tolérée ») — à corriger avant ce ticket.
- **Récupération en double** : dans le résultat de la natation, la récupération CAL-3 est dans la liste « Après » (« Dans les 15 min — 24 à 30 g de glucides », puis « Ton repas habituel ») et reste en tête du détail (« Après l'effort … puis un vrai repas »). Pas faux, mais deux formulations du même conseil (« repas habituel » / « vrai repas ») : à trancher avec le PO et le designer (garder, ou retirer le bloc du détail quand le résultat montre la liste « Après »).
- **En-tête** : la maquette § 2 écrit « Natation · Piscine · durée · intensité » ; l'écran montre « Piscine · 1 h 00 » sans l'intensité (comme les autres sports). Écart mineur, à confirmer par le designer.
- **Aide « intestin entraîné » du profil** (`profile_trained_gut_help`, `res/values/strings_trained_gut.xml`) : elle ne parle que du vélo avec capteur de puissance, alors que « intestin entraîné » relève aussi le plafond de la natation en eau libre (90 g/h au-delà de 2 h 30, transmis par `SessionForm` depuis le 084-f). À mettre à jour avant que la natation soit visible ; proposition du PO (relecture du 084-f, Q1) : « … À vélo avec capteur de puissance, ta cible peut alors monter jusqu'à %2$s g/h à partir de %3$s h %4$s, au lieu de %1$s g/h ; en natation en eau libre, jusqu'à 90 g/h au-delà de 2 h 30. » (valeurs de la natation passées en arguments, lues dans les règles du sport).

## Notes reportées par la revue + QA du 084-g (09/12/2026)
À régler avant de rendre la natation visible (tous latents tant qu'elle est masquée) :
- ~~**[BUG-206](BUG-206-carte-accompagnateur-total-different-de-la-somme-des-lignes.md)**~~ : corrigé dans le 084-g (corrections après revue du 09/12) : lignes à une décimale si besoin, total = somme des lignes affichées.
- ~~**[BUG-207](BUG-207-natation-frise-arret-passe-dessine-saute.md)**~~ : corrigé dans le 084-g (perle `PASSED` grise pleine, description « N arrêts, prochain à HH:MM », pas de « prochaine » sur « Maintenant »).
- ~~**[BUG-208](BUG-208-historique-natation-statuts-de-controle.md)**~~ : corrigé dans le 084-g (pas de `markMissed` sans rappel, natation passée « Terminée », arrêts sans statut, conseils « Après » dans la fiche).
- **« Voir les conseils »** (accueil d'une séance sans prise) rouvre le résultat **recalculé avec le profil actuel** (`Routes.EditSession(showResult = true)`) : si le profil a changé depuis l'enregistrement, les conseils peuvent différer de ceux de la séance enregistrée, et « Enregistrer » mettrait la séance à jour. Acceptable aujourd'hui (même comportement que « Modifier »), à revoir avec le PO : lecture seule des conseils enregistrés, ou avertissement.
- **Écran « Plan de la séance »** (écran 1 de la maquette 084-a § 5) : approché par l'écran Horaires (aide, intervalle, « Carte accompagnateur » + « Démarrer ») ; la liste « heure, temps de nage, contenu, apports » et la ligne « Conseils avant et après » de la maquette manquent. À faire valider par le designer / porteur avant le 084-j (accepté tel quel ou nouvel écran).
- **Heures des conseils de l'accueil** (`HomeAdviceModel`, « 2 à 3 h avant » → 3 h / 2 h, « au moins 2 h » → 2 h) : constantes d'affichage alignées sur les chaînes du résultat ; un champ du moteur (fenêtre de chaque `BeforeAdvice`, comme `CarbSnackAdvice.withinMinutesBefore`) serait plus sûr — question à l'architecte, non bloquante.
- **Demande d'autorisation des notifications** non demandée pour un sport sans rappel : relue dans le code (`rememberStartSession(remindersDuringEffort)`, horaires et mode « prête ») mais sans test automatique ; à vérifier sur le S25 avec la natation visible.

## Suivis de la relecture PO des textes du 084-g (09/12/2026, `docs/revues/2026-12-09-084g-textes-po.md`)
À traiter avant de rendre la natation visible :
- **Prise hors de la fenêtre des arrêts** (Q2 du PO) : non fait dans le 084-g (pas peu coûteux : règle du moteur `IntakeScheduler` — `INTAKE_IN_NO_CARB_WINDOW` sur **toute** prise quand `windowsApplyToAllIntakes` est vrai —, puis variantes de texte choisies d'après les paramètres du sport dans `EngineTexts` et `ScheduleMapping.inNoCarbWindow`, qui ne connaissent aujourd'hui que le code d'avertissement). Vélo, course, trail inchangés. Textes exacts du PO :
  - ligne de l'échéancier (variante de `schedule_intake_no_carb_window`) : « Prise hors de la fenêtre des arrêts (avant %1$s min ou dans les %2$s dernières minutes) : modification manuelle. »
  - avertissement (variante de `engine_warning_intake_in_no_carb_window`) : « Une prise tombe avant %1$s min de nage ou dans les %2$s dernières minutes : ces arrêts ne sont pas prévus en natation. »
- **Grosse prise d'un coup** (Q3 du PO) : avertissement quand une prise dépasse 60 g de glucides ou 300 mL [P] (intestin entraîné à 90 g/h avec un intervalle de 35 à 45 min ⇒ 90 g d'un coup). Texte du PO : « Grosse prise d'un coup (%1$s g de glucides) : raccourcis l'intervalle pour la répartir sur plus d'arrêts. » Seuils à porter par le moteur (paramètres), pas par l'écran.
- **Première prise à 70 ou 80 min** (intervalles 35 et 40, hors « entre 45 et 60 min » du CA9 du 084) : sans danger d'après le PO, à présenter au porteur (garder, ou pas du compteur limité à 20, 25, 30, 45).
- **Champ du moteur pour les heures des conseils de l'accueil** : voir la note ci-dessus (`HomeAdviceModel`) ; le PO appuie un début / fin du moment en minutes avant le départ, arbitrage de l'architecte. Sans heure de départ connue, l'accueil reprend les moments relatifs du résultat (à vérifier par la QA).
- **Écran « Plan de la séance »** : à valider par le designer puis le porteur (voir la note ci-dessus).
- **Relecture par un diététicien (CA20 du 084)** : ajouter à la liste le seuil « 60 g ou 300 mL par prise » et les bornes de l'intervalle 20–45 min [P].

### Note du chef de projet (09/12/2026, capture 084-g-historique-natation-terminee)
- Fiche de l'historique d'une natation : la ligne d'une prise coupe « 125 mL » entre le nombre et l'unité (« 125 / mL ») et reprend le nom du catalogue « Bidon 500 mL boisson … », alors que les textes de la natation évitent « bidon ». À reprendre (libellé propre à l'arrêt : « 125 mL de boisson + 1 gel », sans coupure nombre/unité).

## Notes reportées par la revue + QA du 084-i (09/12/2026)
- **`MethodScreen(showSwimming = Sport.SWIMMING.ui.offered)`** (page « Comment c'est calculé ») : nouveau lecteur de `SportUi.offered`, à supprimer avec lui (CA2) ; la section « Natation » et ses sources (`method_swimming_sources`) sont alors toujours affichées. Adapter `MethodSwimmingTest` (« the swimming section stays hidden while swimming is not offered (D6) » devient « la section est toujours là ») et `MethodSwimmingCaptureTest` (paramètre `showSwimming = true` à retirer).
- **Bloc de statut de la section « Natation »** (`method_swimming_status`) : il cite toujours « le plafond d'eau » et « la collation avant », même si ces règles devenaient absentes des paramètres (`maxWaterMlPerHour` ou `beforeCarbSnack` à `null`). Sans effet avec les règles v8 ; à revoir si une version du moteur retire l'une d'elles.
- **Sections communes de la page « Comment c'est calculé »** (relecture PO du 084-i, `docs/revues/2026-12-09-084i-textes-po.md`, question 5), à faire quand la natation devient visible : ajouter « À terre, » en tête de `method_hydration_sweat` et de `method_schedule_drinks` ; terminer `method_perceived_examples` par « Le plafond est de %4$s g/h (la natation a le sien : voir la section « Natation »). ». `method_hydration_water`, `method_hydration_sodium`, `method_proposal_caps` et `method_recovery_text` restent justes (rien à changer).

## Inventaire des points de la fiche (développeur, 09/12/2026)
Classement : **A** fait dans ce ticket ; **B** décision du porteur, du designer, du PO ou de l'architecte (rien d'inventé : le comportement actuel, le plus prudent, est gardé) ; **C** reporté, avec sa raison.

| # | Point (origine) | Classe | Suite |
|---|---|---|---|
| 1 | CA1, CA2 : natation proposée partout, `SportUi.offered`, `OFFERED_SPORTS`, `SessionFormLayout.sportChoices` supprimés | A | fait |
| 2 | Icône originale (084-a § 6), y compris le bloc « Rien à prendre » du résultat (revue 084-f) | A | `ic_sport_swimming.xml`, lue par `iconRes()` partout |
| 3 | 4 tuiles de sport sur une rangée, 2 × 2 à 200 % (revue 084-e) | A | `ChoiceGroupLayout.Tiles` (formulaire et profil / onboarding) |
| 4 | Marques « bassin » / « bouée » des options Piscine / Eau libre (revue 084-e) | A | `ChoiceOption.mark`, `ic_venue_pool`, `ic_venue_open_water` |
| 5 | Coche dans le curseur des interrupteurs (revue 084-e) | C | même interrupteur que les Réglages (composant commun) : à traiter pour toute l'appli, hors natation |
| 6 | BUG-205 (revue 084-f) | A | commit à part, voir la fiche du bug |
| 7 | Récupération en double, résultat / détail (revue 084-f) | C | déjà tranché par le PO (relecture du 084-f, Q4 : doublon acceptable) ; rien à faire |
| 8 | Intensité dans l'en-tête du résultat (revue 084-f) | B | designer : écart mineur, gardé comme les autres sports |
| 9 | Aide « intestin entraîné » du profil (revue 084-f, PO Q1) | A | `profile_trained_gut_help_swimming`, valeurs lues dans `rulesFor(SWIMMING)` |
| 10 | « Voir les conseils » recalculé avec le profil actuel (revue 084-g) | B | PO : gardé (même comportement que « Modifier ») |
| 11 | Écran « Plan de la séance » (revue 084-g, maquette 084-a § 5) | B | designer puis porteur : gardé tel quel (écran Horaires) |
| 12 | Heures des conseils de l'accueil : champ du moteur (revue 084-g, PO) | B | architecte : constantes d'affichage gardées ; changer le moteur demanderait une version 9 |
| 13 | Autorisation des notifications non demandée sans rappel (revue 084-g) | C (partiel) | test ajouté : démarrage d'une eau libre sans alarme, sans notification, sans service ; vérification sur le S25 par le porteur |
| 14 | Prise hors de la fenêtre des arrêts (PO 084-g, Q2) | A | règle unique dans le moteur `IntakeSchedule.outsideIntakeWindow`, textes du PO |
| 15 | Grosse prise d'un coup, 60 g ou 300 mL (PO 084-g, Q3) | B | architecte : seuils = nouveaux paramètres du moteur ⇒ `ENGINE_VERSION` 9 et corpus v9 (réservés au multisport, ADR 014) ; non fait |
| 16 | Première prise à 70 ou 80 min (PO 084-g) | B | porteur : gardé (sans danger d'après le PO) |
| 17 | CA20 du 084 : ajouter « 60 g ou 300 mL par prise » et l'intervalle 20–45 min à la relecture du diététicien | A | ajouté à la fiche 084 |
| 18 | Fiche de l'historique : « 125 mL de boisson + 1 gel » sans coupure (note du chef de projet) | A | `CompanionTexts.content` dans la fiche |
| 19 | `MethodScreen(showSwimming)` (revue 084-i) | A | paramètre retiré, section toujours affichée |
| 20 | `method_swimming_status` si une règle devient nulle (revue 084-i) | C | sans effet avec les règles v8 ; à revoir avec une version du moteur qui retire l'une d'elles |
| 21 | Sections communes de la méthode « À terre, » et renvoi à la natation (PO 084-i, Q5) | A | fait |
| 22 | Variante « Natation · Piscine » dans l'accueil et l'historique (CA1, maquette § 5) | A | `sportWithVenue`, `SessionEntity.sportLabel()` |
| 23 | CA3 Intervals.icu | A | déjà couvert par `SwimmingIntervalsFlowTest` (084-h) ; plus aucun masquage en aval |
| 24 | CA4 parcours `RealAppRule` | A | `SwimmingVisibleJourneyTest` |
| 25 | CA6 recette PO, CA7 CI et S25 | C | hors du périmètre du développeur |
| 26 | Tri des hypothèses dans le moteur (`withoutIntakes`) à la v9 (BUG-205) | B | architecte |

## Réalisation (développeur, 09/12/2026)
- **BUG-205** (commit à part) : voir la fiche du bug.
- **Fenêtre des arrêts** (PO 084-g, Q2) : `IntakeSchedule.outsideIntakeWindow(intake)` dans `:engine` (glucides > 0, ou toute prise quand `windowsApplyToAllIntakes`) ; `build()` lève `INTAKE_IN_NO_CARB_WINDOW` sur une eau plate ou du sel déplacé hors de la fenêtre en natation. `ScheduleMapping.inNoCarbWindow` délègue au moteur (plus de recopie de la règle). Textes : `schedule_intake_outside_stops_window`, `engine_warning_intake_outside_stops_window`, choisis par `ScheduleParameters.outsideWindowLineText` / `WarningCode.scheduleWarningText` d'après les réglages, minutes lues dans `noCarbFirstMinutes` / `noCarbLastMinutes`. Aucun chiffre ni sortie figée changés (corpus v7 et v8 verts). Vélo, course, trail : textes et avertissements inchangés (testé).
- **Natation visible** : `SportUi.offered`, `OFFERED_SPORTS`, `sportChoices`, `showSwimming` supprimés ; `SPORTS = Sport.entries`. Icône `ic_sport_swimming` (tracés de 084-a § 6). Tuiles : `ChoiceGroupLayout.Tiles` (nombre de colonnes = plus grand diviseur du nombre d'options où chaque libellé tient, sinon 1 ; jamais 3 + 1), libellé de 14 sp de la maquette, coche à côté de l'icône. Marques bassin / bouée devant « Piscine » / « Eau libre » (`ChoiceOption.mark`, remplacée par la coche une fois choisie).
- **Accueil, historique** : « Natation · Piscine » / « Natation · Eau libre » (`session_sport_venue`) dans le héros, la carte et la ligne de l'historique, l'en-tête de la fiche ; fiche d'une séance sans rappel : chaque prise écrite comme l'arrêt (« 125 mL de boisson + 1 gel », `SessionRecord.stops`), sous-titre « 32,5 g glucides ».
- **Profil** : aide « intestin entraîné » avec le plafond de la natation en eau libre (`TrainedGutFacts.swimmingTrainedCap*`).
- **Méthode** : section « Natation » toujours là ; « À terre, » et renvoi du plafond (PO 084-i, Q5).
- **Tests adaptés** (ils affirmaient le masquage) : `SportUiTest`, `SwimmingSessionFormTest`, `SwimmingFormScreenTest`, `MethodSwimmingTest`, `MethodSwimmingCaptureTest`, `SwimmingSessionFlowTest` (KDoc), `TrainedGutQaTest` (texte exact de l'aide, qui cite désormais la natation). Aucun test du vélo, de la course ou du trail modifié.
- **Paquets** (garde-fou ADR 011) : `CompanionPlanModel` (arrêts, 084-g) déplacé de `feature/live` vers `domain/`, car la fiche de l'historique le lit ; `WaterVenue.labelRes` / `markRes` et `sportWithVenue` / `sportLabel` dans `ui/` ; textes de l'échéancier dans `feature/fueling/ScheduleTexts.kt` ; une entrée ajoutée à `SHARED_DISPLAY` : `live.CompanionTexts` (texte d'un arrêt, affichage seul). Tests touchés pour les imports seulement : `CompanionPlanModelTest`, `CompanionTextsTest`, `SwimmingPlanCaptureTest` ; `PackageDependencyGuardTest` (entrée ajoutée).
- **Tests ajoutés** : `IntakeWindowTest` (moteur), `StopsWindowTextsTest`, `TrainedGutHelpTest`, `ChoiceGroupModelTest` (colonnes), `SwimmingVisibleTextsTest`, `SwimmingVisibleJourneyTest` (CA4, `RealAppRule`), `SwimmingVisibleCaptureTest` (captures `084-j-*`).

## Comment tester
- `./gradlew :engine:test --tests '*IntakeWindowTest' --tests '*NoIntakeAssumptionsTest'`
- `./gradlew :app:testDebugUnitTest --tests '*SwimmingVisible*' --tests '*StopsWindowTextsTest' --tests '*TrainedGut*' --tests '*ChoiceGroup*' --tests '*GoldenCorpus*'`
- Captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests '*SwimmingVisibleCaptureTest' --tests '*SwimmingFormCaptureTest' --tests '*SwimmingResultCaptureTest' --tests '*SwimmingPlanCaptureTest' --tests '*MethodSwimmingCaptureTest'` : `084-j-icone-*`, `084-j-choix-du-sport-*`, `084-j-accueil-*`, `084-j-historique-*`, `084-e-piscine-*` (formulaire, 4 tuiles et marques), `084-f-piscine-detail-*` (BUG-205), `084-g-historique-natation-terminee-*`, `084-i-methode-natation-*`.
- Sur téléphone : onboarding → « Natation » ; Nouvelle séance → Natation, Eau libre, Ravitaillement prévu, 3 h ; Horaires : déplacer une prise à 30 min ⇒ ligne « Prise hors de la fenêtre des arrêts… » et avertissement.

## Revue + QA (09/12/2026)
**Verdict : vert** (aucun défaut bloquant ; aucune fiche de bug ouverte). Revue sur `git diff 140c3e5..HEAD` (5 commits : d72b68e, 228b3d0, aa322d5, c8e2a0f, 9b9b9a0). Détail des cas : `docs/tests.md` § 133.3.

### Critères d'acceptation
| CA | Verdict | Preuve |
|---|---|---|
| CA1 | OK | `SportUiTest`, `SwimmingFormScreenTest` (4 tuiles), `SwimmingVisibleJourneyTest` (onboarding), `SwimmingVisibleTextsTest` ; captures `084-j-choix-du-sport-*` (4 tuiles, 2 × 2 à 200 %), `084-e-piscine-*` (marques bassin / bouée, coche à la place de la marque), `084-j-accueil-*` (« tu nages », « Natation · Piscine »), `084-j-historique-*`, `084-j-icone-*` (16 à 48 dp) ; filtre de l'historique sur `SPORTS` (lu dans le code). |
| CA2 | OK | `grep offered\|OFFERED_SPORTS\|sportChoices\|showSwimming` : plus aucune trace dans le code (seuls des noms de tests sans rapport, « is offered »). `SPORTS = Sport.entries`, aucun cas particulier. |
| CA3 | OK | `SwimmingIntervalsFlowTest` (084-h) vert dans la suite complète ; plus aucun masquage en aval. |
| CA4 | OK (réserve) | `SwimmingVisibleJourneyTest` (`RealAppRule`) : 4 parcours verts. Réserve : la piscine 60 min et l'eau libre 3 h sont **enregistrées directement** en base puis ouvertes depuis l'accueil (pas saisies par le formulaire) ; la saisie elle-même est couverte par `SwimmingSessionFlowTest` / `SwimmingFormScreenTest`. |
| CA5 | OK | Icône de tuile décorative suivie du libellé (sémantique portée par le texte, comme les autres sports) ; tuiles 79 × 76 dp, options 56 dp ; contrastes : jetons existants (clair : encre / citron ; sombre : citron / encre), vérifiés à l'œil sur les captures, non mesurés. |
| CA6 | Non vérifié | Recette PO (hors QA). |
| CA7 | Partiel | `architecture.md` § 1, § 4, § 5.1 à jour (chemin de `SessionSportLabel.kt` corrigé par la QA : `ui/`, pas `feature/session/`) ; suite Gradle complète verte ; **CI et installation sur le S25 non vérifiées**. |

### Points d'attention
1. **Moteur, `ENGINE_VERSION` 8 légitime.** `shownAssumptions` ne touche pas `SessionResult` (filtre à l'affichage) ; `outsideIntakeWindow` ne change rien pour vélo, course, trail (`windowsApplyToAllIntakes` faux ⇒ même règle qu'avant) et, en natation, ne change que l'avertissement d'un échéancier **modifié à la main** : la pose automatique met déjà toute prise dans la fenêtre (`otherSlots = carbSlots`). Aucun fichier de `golden/engine-v7` / `engine-v8` ni de `domain/golden/` modifié ; `GoldenCorpusTest` (7) et `GoldenCorpusV8Test` (8) verts. Aucune séance de natation enregistrée avant le 084-j (masquée), donc pas d'échéancier ancien relu différemment. Remarque (non bloquante, à l'architecte) : `CalcDetailsSnapshot.assumptions` (détail figé dans `calcDetailsJson` et l'export) enregistre désormais la liste **triée** et non celle du moteur ; sans effet visible (champ non relu par un écran), mais l'archive perd les hypothèses « cible » d'une natation sans prise.
2. **Tests modifiés** : chaque modification correspond au masquage levé (`SportUiTest`, `SwimmingSessionFormTest`, `SwimmingFormScreenTest`, `MethodSwimmingTest`, `MethodSwimmingCaptureTest`, KDoc de `SwimmingSessionFlowTest`), au texte d'aide (`TrainedGutQaTest`), à un ajout (`ChoiceGroupModelTest`) ou aux imports (`CompanionPlanModelTest`, `CompanionTextsTest`, `SwimmingPlanCaptureTest`). Aucune valeur attendue du vélo, de la course ou du trail changée. **`SHARED_DISPLAY` + `live.CompanionTexts` : acceptable** — c'est un texte d'affichage (même nature que `session.text`), et le déplacer dans `ui/` obligerait à y déplacer aussi `SessionFormat` (`ui/` ne peut pas importer `feature/`). À reconsidérer si un 3e écran l'utilise (même règle que `UpcomingUi`, ADR 011).
3. **Paquets** conformes à l'ADR 011 : `domain/CompanionPlanModel` n'importe ni `feature/`, ni `ui/`, ni Compose, ni `R` ; `ui/SessionSportLabel.kt` et `WaterVenue.labelRes/markRes` dans `ui/` n'importent pas `feature/` ; `feature/fueling/ScheduleTexts.kt` n'emprunte à `feature/session` que des entrées de `SHARED_DISPLAY`. `PackageDependencyGuardTest` vert.
4. **Tuiles** : `labelLarge` (14 sp) et la coche à côté de l'icône ne valent **que** pour `ChoiceGroupLayout.Tiles` ; les autres `ChoiceGroup` (lieu, départ, filtres) gardent `titleSmall` et la coche devant le libellé (lu dans le code, captures `084-e-*`, `084-j-historique-*`). Les tuiles touchent le sport principal du profil, de l'onboarding et des Réglages (`MainSportSection`) : voulu (maquette 084-a § 1, 4 sports sur une rangée). **Écart à la maquette** : coche à côté de l'icône de la tuile choisie (la maquette ne prévoit que le fond plein) ; elle évite un état signalé par la seule couleur, à faire **valider par le designer**.
5. **Plus aucune trace** de `offered`, `OFFERED_SPORTS`, `sportChoices`, `showSwimming` dans le code (voir CA2) ; `architecture.md` ne les cite plus que dans l'historique des versions.

### Contre-épreuves (rejouées puis annulées, `git diff` du code vide ensuite)
- `outsideIntakeWindow` sans `|| params.windowsApplyToAllIntakes` ⇒ `IntakeWindowTest` échoue (eau plate à 30 / 170 min non signalée).
- `PERCEIVED_EFFORT_ESTIMATE` classée « perte de sueur » au lieu de « cible pendant » ⇒ 3 tests de `NoIntakeAssumptionsTest` échouent.
- Masquage remis (`SPORTS` sans les sports d'eau) ⇒ `SportUiTest`, `SwimmingFormScreenTest`, `SwimmingVisibleJourneyTest` (onboarding) échouent.

### Remarques mineures (non bloquantes)
- À 200 %, la ligne de l'historique coupe « Eau / libre » (capture `084-j-historique-clair-200`) : une espace insécable dans `water_venue_open_water` (« Eau libre ») l'éviterait ; idem « Course à / pied » sur la tuile (maquette : 2 lignes, acceptable). Au designer.
- Charge des arrêts en eau libre (question du chef de projet / PO) : test ajouté `SwimmingStopLoadTableTest` (tableau dans `docs/tests.md` § 133.3) ; confirme un seul arrêt de 1 h 31 à 1 h 44 à 30 min (53 à 90 g d'un coup selon le niveau) et aucun arrêt possible à 1 h 31 – 1 h 34 avec 40 min (tout « non placé »). Matière du point 15 (v9).

### Résultats Gradle (09/12/2026, `--rerun-tasks`)
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` : **BUILD SUCCESSFUL** — app 2 507 tests (194 ignorés), data 204 (1 ignoré), engine 627, network 153, 0 échec. `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent --rerun-tasks` : vert. Après l'ajout de `SwimmingStopLoadTableTest` : spotless, lint, golden, `SwimmingVisible*`, `SportUiTest`, `SwimmingFormScreenTest` verts.

## Décisions du porteur (09/12/2026)
- **Grosses prises (B1, point 15)** : « v9 d'abord ». La natation reste cachée tant que le ticket 119 (moteur v9, plafond par prise) n'est pas fait ; le 084-j et le 084-h attendent, **non fusionnés**. Le 084-j dépend du 119.
- **Coche sur la tuile choisie** : retirée, conforme à la maquette 084-a § 1 (seule la couleur indique le choix). Fait (`ChoiceGroupLayout.Tiles`).
- **Intervalle 20 à 45 min (B7, point 16)** : gardé.
- **Écran « Plan de la séance » (B4, point 11)** : en attente de l'avis du designer, en lien avec le triathlon.
- **B2 (point 26) et B3 (point 12)** : réglés par l'architecte (`docs/revues/2026-12-09-084j-architecte.md`). B2 : `shownAssumptions` gardé, forme définitive (phrase ajoutée dans `docs/architecture.md` § 4). B3 : constantes de `HomeAdviceModel` gardées, test d'accord avec les chaînes `result_advice_carb_meal_moment` et `result_advice_water_glass_moment` ajouté (`home/HomeAdviceMomentsTest`).
- **B5, B6 (points 8 et 10)** : comportement actuel gardé.

### Corrections après revue + QA et décisions (développeur, 09/12/2026)
- Coche des tuiles retirée ; test adapté : `onboarding/OnboardingJScreenTest` (« the chosen one is selected without a check » : la coche n'existe plus sur la tuile choisie, décision du porteur).
- « Eau libre » insécable (`water_venue_open_water`) : ne se coupe plus à 200 %.
- `profile_trained_gut_help_swimming` : « en natation en eau libre **avec ravitaillement**, jusqu'à … » (relecture PO, `docs/revues/2026-12-09-084j-textes-po.md`) ; tests du texte exact adaptés (`TrainedGutHelpTest`, `TrainedGutQaTest`).
- Captures `084-j-choix-du-sport-*` et `084-j-historique-*` refaites.

### Décision du porteur sur B4 (09/12/2026)
Écran « Plan de la séance » : **écran Horaires commun gardé** (avis du designer, `docs/revues/2026-12-09-ecran-plan-triathlon-designer.md` : au triathlon, un seul écran montrera toute la séance par segments ; un écran natation à part ne resservirait pas). Ligne « Conseils avant et après » en bas de l'écran Horaires : reportée (utile aussi au triathlon, 085-d / 085-e).

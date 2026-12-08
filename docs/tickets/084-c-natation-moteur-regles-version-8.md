# Ticket 084-c — Natation, moteur 2 : `Sport.SWIMMING`, règles de la natation, `ENGINE_VERSION = 8`

- **Statut** : à faire
- **Taille** : M
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-b ; **réponses du PO** aux questions 1 à 5, 8, 9 et 11 de la fiche 084 (valeurs des règles)
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décisions D1, D2, D4, D5, D6, D9

## Objectif
Déclarer la natation dans le catalogue et ses règles de calcul, première règle non commune du moteur (ADR 013 § 1 : `ENGINE_VERSION = 8`). La natation reste **invisible** pour l'utilisateur (D6) jusqu'au 084-j.

## Critères d'acceptation
- [ ] CA1 — **Catalogue** (D1, D5) : `Sport.SWIMMING` (dernière constante, l'ordre sert au tri de l'export) : `supportsPower = false`, `supportsCourseEstimate = false`, `container = null` (le champ devient facultatif ; les lecteurs actuels de la piste « boire en continu » le traitent), `waterVenues = { POOL, OPEN_WATER }` ; nouvelle caractéristique `remindersDuringEffort` (vrai pour vélo, course, trail ; faux pour la natation ; premier lecteur au 084-g — ce ticket la déclare et la teste seulement, exception notée à la règle de l'ADR 010 puisque son lecteur est planifié). CA1 du 084 (aucun contenant).
- [ ] CA2 — **Contrôles liés au catalogue** (D2, reportés du 084-b) : conditions d'eau pour un sport sans variante d'eau ⇒ erreur ; sport d'eau sans `water` ou variante absente de `waterVenues` ⇒ erreur ; `feedSupport` en `POOL` ⇒ erreur. Textes tutoyés dans `EngineTexts`.
- [ ] CA3 — **Règles de la natation** dans `SportRules.defaultFor(SWIMMING)` : `duringEffort = WITH_FEED_SUPPORT`, `minDurationForIntakesMinutes = 90` (comparaison aux bornes selon Q3), plafond 60 g/h et 90 g/h « intestin entraîné » (avec la condition de durée de Q4 : si 90 g/h ne vaut qu'au-delà de 2 h 30, nouveau champ de `SportRules` à valeur commune `null`), `intakeIntervalMinutes = 30`, `noCarbFirstMinutes = 45`, `noCarbLastMinutes` (Q2), `continuousHydration = false`, `sweatSource = WATER`, `maxWaterMlPerHour = 400`. Plancher éventuel de 30 g/h selon Q5.
- [ ] CA4 — **Conseils avant / après et message accompagnateur** (D4) : nouveaux champs de `SportRules` (valeur commune `null` = aucun conseil, donc vélo, course et trail inchangés) et codes rendus dans `SessionResult` : avant (repas ou collation riche en glucides 2–3 h avant ; grand verre d'eau au moins 2 h avant ; collation 30–60 g dans l'heure avant selon la durée et le ravitaillement de Q8) ; après (boire selon la soif ; repas habituel ; récupération CAL-3 selon Q9) ; avertissement « séance longue en eau libre sans ravitaillement » au-delà de 2 h (Q3), **en eau libre seulement**. Avertissement de chaleur dans l'eau selon Q11. Textes tutoyés dans `EngineTexts` (texte de CA6 du 084 : « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur »).
- [ ] CA5 — **Tests du moteur** (CA19 du 084), par `SessionEngine` avec `EngineParameters.DEFAULT` : piscine 60 min et 2 h (CA3 à CA5 du 084 : 0 g, 0 mL, 0 mg, aucune étape de cible, conseils avant / après, collation à 2 h) ; eau libre sans ravitaillement 1 h, 2 h, 2 h 01, 4 h (CA6) ; avec ravitaillement 1 h 29, 1 h 30 pile, 1 h 31 (CA7), 2 h, 2 h 30 pile (CA8), 3 h avec et sans intestin entraîné (CA9 : ≤ 60 / ≤ 90 g/h, eau ≤ 400 mL/h et ≤ sudation estimée, sodium = règle existante sur ce volume, sans plancher fixe de 200 mg/h) ; eau < 18 °C, 18–24 °C, > 24 °C, > 28 °C, combinaison en eau ≥ 22 °C, défaut sans température (CA11, CA12). `scheduleFor(SWIMMING)` : intervalle 30, première prise de l'échéancier entre 45 et 60 min (test `IntakeScheduler`).
- [ ] CA6 — **`ENGINE_VERSION = 8`** avec sa ligne d'historique dans `EngineInfo.kt` (règles de la natation ; vélo, course, trail inchangés ; paramètres v1 à v7 relus à l'identique). `EngineVersionTest` mis à jour.
- [ ] CA7 — **Corpus v7 intact** (D9) : `golden/engine-v7/` non modifié (fichier et empreinte) ; son test reçoit **une seule** exception nommée et justifiée dans le code : les clés `engineVersion` (résultat et eau / sodium) attendues à 7 sont comparées à `ENGINE_VERSION` ; tout le reste est identique. Contre-épreuve : la même exception étendue à une autre clé est refusée en revue.
- [ ] CA7 bis — **Saisie enregistrée** (D7, partie appli) : `SessionRequest` gagne `waterVenue: WaterVenue?`, `waterTemperatureCelsius: Double?`, `wetsuit: Boolean = false`, `feedSupport: Boolean = false` (valeurs par défaut = séances existantes ; `FORMAT_VERSION` reste 1 : ajout compatible, relu par `ignoreUnknownKeys`) ; `SessionRequest.toInput()` les recopie dans `SessionInput.water` / `feedSupport` (pure correspondance, aucune règle). Test : une `inputsJson` enregistrée avant ce ticket se relit et se recalcule à l'identique. Le corpus v8 passe par cette API (comme le v7).
- [ ] CA8 — **Nouveau corpus `golden/engine-v8/`** : `GoldenCaseFactory` étendue (sans changer les cas existants) avec des familles natation (piscine / eau libre × ravitaillement × durées 30, 60, 89, 90, 91, 120, 121, 150, 180, 240 min × température de l'eau absente, 15, 18, 21, 22, 24, 26, 28, 30 °C × combinaison × intestin entraîné × niveaux et RPE), plus les entrées invalides du CA2 ; produit **une fois** par `GoldenCorpusGenerator` vers `golden/engine-v8/` (commit noté ici), avec sa propre empreinte et son propre test ; jamais régénéré sans décision écrite.
- [ ] CA9 — **Masquage** (D6) : les branches que le compilateur réclame sont ajoutées sans rendre la natation visible : `ui/SportUi.kt` (libellé « Natation », icône provisoire `ic_sport_other`, verbe du titre « tu nages » dans `HeadlineVerb`, champ provisoire `offered = false`) ; les listes de choix (onboarding, profil, formulaire, filtre de l'historique) n'affichent que les sports `offered` ; `IntervalsSportTypes.typesOf(SWIMMING) = emptySet()`. Test : aucune liste de choix ne propose la natation ; `SportCatalogGuardTest` vert sans exception.
- [ ] CA10 — `engine/SOURCES.md` : toutes les valeurs de la natation avec le statut de la section « Sources vérifiées » du 084 (source publiée ou [CHOIX PROJET]) (CA18 du 084).
- [ ] CA11 — Compatibilité : une séance de vélo écrite par ce ticket (paramètres avec la clé `SWIMMING`) est relue et recalculée à l'identique par le code du 084-b (relecture tolérante) — test sur une copie hors dépôt, comme au 111, résultat noté ici.
- [ ] CA12 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` vert ; release minifiée verte en CI.

## Contre-épreuves attendues
1. `defaultFor(SWIMMING) = SportRules()` ⇒ tests CA5 rouges (prises pendant en piscine).
2. `defaultFor(RUNNING)` reçoit `maxWaterMlPerHour = 400` ⇒ corpus v7 rouge (cas course).
3. Plafond 90 g/h sans « intestin entraîné » ⇒ test 3 h rouge.
4. Message accompagnateur émis en piscine ⇒ test rouge.
Consigner chaque message d'échec, puis retirer la mutation.

## Fichiers concernés
- `:engine` : `Sport.kt`, `SportRules.kt`, `EngineInfo.kt`, `session/SessionEngine.kt`, `session/SessionResult.kt` (conseils), `CalcModel.kt` ; `engine/SOURCES.md` ; tests.
- `:app` : `domain/SessionCalculator.kt` (`SessionRequest`, `toInput`), `ui/SportUi.kt`, `ui/HeadlineVerb.kt`, `feature/session/EngineTexts.kt`, lecteurs de `Sport.container` (`ScheduleScreens.kt`, `ScheduleTimelineView.kt`, `reminders/ReminderTexts.kt`), listes de choix du sport (`feature/profile/ProfileFormFields.kt`, `feature/history/HistoryScreens.kt`, onboarding, formulaire) ; tests `domain/golden/` (exception v7, familles v8), `golden/engine-v8/`.
- `:network` : `intervals/IntervalsSportTypes.kt` (ensemble vide).
- Documentation : `docs/architecture.md` § 4 (catalogue) et § 6 (règles de la natation, v8), ligne d'historique ; `docs/tests.md`.

## Hors périmètre
Colonnes Room et export (084-d) ; écrans (084-e et suivants) ; lecture de `remindersDuringEffort` (084-g) ; import Intervals.icu (084-h).

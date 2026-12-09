# Ticket 119 — Moteur v9 : plafond par prise en natation (grosses prises d'un coup)

- **Statut** : **prêt pour PR** (09/12/2026) — revue + QA verte, CA12 validé par le PO ([relecture](../revues/2026-12-09-119-textes-po.md)) ; BUG-209 corrigé dans ce ticket (limite de composition par arrêt, plafond strict 60 g / 300 mL, décision du PO) ; BUG-210 (carte accompagnateur, « 250 mL » coupé) corrigé dans ce ticket
- **Taille** : L (moteur + corpus v9 + rejeu du v8 + textes de l'appli) ; à livrer en commits séparés (voir « Ordre de réalisation »)
- **Agent** : developpeur, puis revue + QA, puis relecture PO des textes et recette PO
- **Dépendances** : base = pointe de la branche `feature/084-j-natation-visible` (084-j relu vert, non fusionné ; il contient le 084-a à 084-i) ; branche `feature/119-moteur-v9-plafond-par-prise`. Le 084-j et le 084-h **attendent ce ticket** (décision du porteur du 09/12/2026, « v9 d'abord ») ; ordre de fusion décidé par le tech lead (`docs/git-workflow.md`). Valeurs 60 g / 300 mL **[P]** : implémentées maintenant, relues par un diététicien du sport avant toute publication (CA20 du 084) — voir Q1 au porteur.
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — point 15 de l'inventaire du [084-j](084-j-natation-catalogue-visible.md) ; arbitrage B1 de l'architecte (`docs/revues/2026-12-09-084j-architecte.md`) ; recette PO B1 et B7 (`docs/revues/2026-12-09-084j-textes-po.md`) ; mesures de la QA (`docs/tests.md` § 133.3, `SwimmingStopLoadTableTest`)

## Objectif
En natation en eau libre avec ravitaillement, chaque prise est avalée d'un coup, à l'arrêt, en faisant du surplace. Avec les règles v8, le moteur répartit le total de la séance (cible × durée entière) sur les **seuls** arrêts de la fenêtre (45 min → fin − 15 min) : de 1 h 31 à 1 h 44, à l'intervalle par défaut de 30 min, il n'y a qu'**un** arrêt et tout part d'un coup (54 à 90 g de glucides, 364 à 520 mL, mesuré par la QA) ; à 2 h 10, 51 à 65 g par arrêt. Le problème ne dépend pas de « intestin entraîné ».

Ce ticket porte une règle du moteur, versionnée (`ENGINE_VERSION = 9`) : **au plus 60 g de glucides et 300 mL d'eau par arrêt** [P]. La cible de la séance est **réduite** pour que chaque arrêt reste sous ces seuils, et l'échéancier **avertit** quand une prise les dépasse quand même (intervalle allongé à la main, prises déplacées ou fusionnées). Vélo, course et trail ne changent pas.

## Décisions (architecte, avec le PO comme référence métier)

### D1 — Réduire **et** avertir
Recommandation : **les deux**, chacun à sa place.
1. **Réduire, dans le calcul de la séance** (`SessionEngine`), à l'intervalle **du sport** (30 min, `SportRules.intakeIntervalMinutes`, qui prime déjà sur la préférence du profil) :
   `n` = nombre d'arrêts de la fenêtre = `IntakeScheduler(parameters.scheduleFor(sport)).carbSlots(durée, parameters.intervalFor(sport, null)).size` (la règle que le résultat utilise déjà pour son bloc « À l'arrêt », 084-g) ;
   cible glucides retenue (g/h) = min(cible après plafond du sport, `maxCarbsPerIntakeGrams` × n / durée en h) ; total = cible × durée ;
   eau conseillée (mL/h) = min(eau après plafonds existants, `maxWaterPerIntakeMl` × n / durée en h) ; le sodium et la perte de poids attendue suivent cette eau (règles existantes, inchangées).
   C'est la préférence du PO (« réduire plutôt qu'avertir seulement »). Écart assumé à sa formulation (« le surplus non placé est signalé ») : on réduit **la cible**, en amont de la composition, au lieu de laisser des produits « non placés » dans l'échéancier. Raisons : le plan proposé ne contient alors que ce qui sera pris (pas de produit emporté pour rien) ; les jauges, le total « Prévu », la carte accompagnateur et l'échéancier disent la même chose ; le détail du calcul explique la baisse ; et l'appli **prescrit** (elle dit quoi prendre, elle ne propose pas un surplus qu'on ne prendra pas). À confirmer par le PO à la relecture des textes (Q2).
2. **Avertir, dans l'échéancier** (`IntakeScheduler.build`, donc aussi après `move` / `add` / `remove`) : `WarningCode.LARGE_INTAKE` quand une prise dépasse le seuil d'alerte en glucides **ou** en eau ; repère sur la ligne par le prédicat public `IntakeSchedule.largeIntake(intake)` (même modèle que `outsideIntakeWindow`). Cas couverts : intervalle porté à 35, 40 ou 45 min sur l'écran Horaires (la cible a été calculée à 30 min, il y a moins d'arrêts : ex. 3 h « intestin entraîné » ⇒ 3 arrêts d'environ 80 g), prises déplacées ou fusionnées à la main.
3. **Seuil d'alerte = plafond × (1 + `composition.inRangeTolerance`)**, soit **66 g / 330 mL** avec les valeurs par défaut : la proposition vise la cible à ± 10 % près (produits entiers : gels de 25 g, boissons par 250 mL) ; une prise de 65 g proposée par le moteur lui-même pour une cible de 60 g ne doit pas déclencher d'avertissement. Seuils effectifs calculés par `scheduleFor(sport)` et rangés dans `ScheduleParameters` (D3). À confirmer par le PO (Q3).
4. **Pas de recalcul de la cible quand l'intervalle change** sur l'écran Horaires (option écartée : elle ferait de l'intervalle une entrée du calcul, enregistrée avec la séance, pour un gain faible ; raccourcir l'intervalle ne fait que diviser des prises déjà sous le plafond, l'allonger est couvert par l'avertissement).
5. Rappel, inchangé : borner l'intervalle quand « intestin entraîné » s'applique ne suffit pas (cas fréquent 1 h 31–1 h 44 sans intestin entraîné, PO) ; écarté.

### D2 — Séance à 1 arrêt, séance à 0 arrêt
- **1 arrêt** (1 h 31 à 1 h 44 à 30 min) : comportement normal de D1 — la cible pendant est ramenée à 60 g et 300 mL au plus, sur l'arrêt de 1 h 00 ; avertissement du calcul (D4) qui dit pourquoi ; détail du calcul avec les étapes « arrêts possibles », « au plus par arrêt », « plafond dû aux arrêts ». Aucune prise ajoutée hors fenêtre, aucune règle de fenêtre changée. Saut assumé à 1 h 45 (2 arrêts, plafond 120 g) : c'est la logique « un arrêt de plus ».
- **0 arrêt à l'intervalle du sport** : impossible avec les règles v9 (prises seulement au-delà de 90 min ; à 30 min, l'arrêt de 60 min est dans la fenêtre dès 75 min) — invariant testé (CA4). Comportement défini pour des paramètres qui le permettraient : n = 0 ⇒ cibles pendant à 0 avec les avertissements de D4 (rien à prendre puisqu'aucun arrêt n'est possible), sans erreur ni division par zéro.
- **0 arrêt après changement d'intervalle** (1 h 31 à 1 h 34 avec 40 min : 40 < 45 et 80 > fin − 15, mesuré par la QA) : l'échéancier garde son comportement (tout « non placé », `ITEMS_NOT_SCHEDULED`, rien de dangereux selon le PO) mais l'écran Horaires remplace le texte générique par un texte propre aux arrêts, choisi quand `windowsApplyToAllIntakes` est vrai et que `carbSlots(durée, intervalle)` est vide (règle lue dans le moteur, aucun calcul dans l'appli) : voir T6. La carte accompagnateur et « Démarrer » restent accessibles et ne plantent pas (carte sans ligne d'arrêt). Pas de nouveau code d'avertissement (il changerait les sorties figées des séances courtes à terre).

### D3 — Paramètres, version, corpus
- **`SportRules`** : `maxCarbsPerIntakeGrams: Double? = null`, `maxWaterPerIntakeMl: Double? = null` ; valeurs communes `null`, **jamais modifiées** (règle en tête de `SportRules.kt`) ; natation : 60 g et 300 mL dans `SWIMMING_RULES`. Contrôles `init` : positifs finis ; **défini ⇒ `intakeIntervalMinutes` défini** (le plafond ne doit pas dépendre de la préférence du profil).
- **`ScheduleParameters`** : `largeIntakeCarbsGrams: Double? = null`, `largeIntakeWaterMl: Double? = null` (seuils **d'alerte**), `@EncodeDefault(NEVER)` comme `windowsApplyToAllIntakes` ; remplis seulement par `scheduleFor(sport)` = plafond du sport × (1 + `composition.inRangeTolerance`). Le bloc `schedule` enregistré et les réglages effectifs des sports à terre gardent exactement leur JSON.
- **Résultat du calcul** (codes seulement, textes dans `:app`) — noms indicatifs, la structure est imposée :
  - `StepId.INTAKE_STOPS` (nouvelle unité `StepUnit.COUNT`), `MAX_CARBS_PER_INTAKE` (GRAMS), `CARBS_INTAKE_CAP_PER_HOUR` (GRAMS_PER_HOUR), placés entre `SOFT_CAP` et `TARGET_PER_HOUR` ; `MAX_WATER_PER_INTAKE` (MILLILITERS), `WATER_INTAKE_CAP_PER_HOUR` (MILLILITERS_PER_HOUR) entre `WATER_CEILING` et `WATER_TARGET_PER_HOUR` (`INTAKE_STOPS` aussi dans les étapes de l'eau, comme `DURATION`). Étapes présentes **dès que le plafond du sport est défini et que les prises sont permises**, même s'il ne limite pas (transparence) ; absentes sinon (v7, v8, sports à terre, séance sans prise).
  - `WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE`, `WATER_LIMITED_BY_INTAKE_SIZE` (calcul, seulement quand le plafond limite vraiment) ; `WarningCode.LARGE_INTAKE` (échéancier).
  - Tous classés `NoIntakeScope.DURING_TARGET` (le `when` exhaustif l'impose) : retirés d'une séance sans prise.
  - Glucides : appliqués après le calcul de la méthode (indépendants de la méthode), sans toucher `capped` (qui reste « plafond doux ») ; eau : par un champ facultatif de `HydrationInput` (même voie que `sportMaxWaterMlPerHour`) pour que sodium et perte attendue suivent. Le développeur peut choisir une autre implémentation si les sorties sont celles-ci et que les corpus v7 et v8 restent identiques.
- **`ENGINE_VERSION = 9`**, ligne d'historique dans `EngineInfo.kt` (texte en Notes) ; `engine/SOURCES.md` (section Natation : 60 g / 300 mL par prise, seuil d'alerte + 10 %, [CHOIX PROJET], repères publiés exprimés par heure et répartis [F] Jeukendrup 2014, relecture diététicien CA20).
- **Corpus v8 rejoué avec ses paramètres** (décision écrite, exigée par le README du v8) : nouveau fichier `golden/engine-v8/parameters-v8.json` = `EngineParameters.DEFAULT` du moteur v8 sérialisé par `PersistenceJson`, **produit sur la base avant toute modification** (commit noté dans la fiche) ; `GoldenParameters.VERSIONS` = 1 à 8 ; `GoldenCorpusV8Test` rejoue ses cas `DEFAULT` avec `parameters-v8.json`. `cases.jsonl` du v8, son nombre de cas (3 073) et son SHA-256 (`c51f9d36…2ad6aa`) **inchangés**. Une seule exception, celle déjà admise au v7 : les clés `engineVersion` attendues à 8 sont comparées à `ENGINE_VERSION`. README du v8 complété d'une section « Rejeu depuis la v9 ».
- **Corpus v7** : inchangé, rejoué tel quel (aucun cas de natation ; sports à terre identiques).
- **Nouveau corpus `golden/engine-v9/`** : `GoldenCaseFactory.v9()` = les 3 073 cas du v8 **à l'identique** (identifiants, entrées, ordre ; `DEFAULT` = paramètres v9) + famille **`swim-intake-cap`**, tout entière dans le sous-ensemble composition / échéancier : eau libre avec ravitaillement × 91, 94, 95, 100, 104, 105, 120, 130, 150, 151, 180, 240 min × Tempo, Seuil, Course × eau 22 et 30 °C × intestin entraîné oui / non ; plus des cas à intervalle imposé (3 h intestin entraîné Course à 20, 30, 35, 40, 45 min ; 1 h 31 et 1 h 34 Seuil à 40 min). Ajout au format : clé facultative de cas `scheduleIntervalMinutes` (absente = intervalle du sport), écrite seulement pour cette famille. Produit **une fois** par `GoldenCorpusGenerator`, README v9 (familles, commit, taille, SHA-256), `GoldenCorpusV9Test` avec ses constantes. Les éditions à la main (`move`, `add`) restent hors corpus : tests unitaires de `IntakeScheduler`.
- **ADR** : le développeur ajoute, texte fourni en Notes, une note datée en tête de l'ADR 014 (version du multisport = « version suivante », 10 si ce ticket passe avant) et un paragraphe à l'ADR 013 § 1 (plafond par prise, v9).

### D4 — Effets sur l'appli
| Écran | Changement |
|---|---|
| Résultat (eau libre avec ravitaillement) | Avertissements T1 / T2 quand le plafond limite ; bloc « À l'arrêt » inchangé dans sa forme, il ajoute la ligne T3 (« au plus … par arrêt ») ; jauges et « Prévu » sur la cible réduite. |
| Détail du calcul | Libellés T4 des nouvelles étapes, dans l'ordre du moteur. |
| Horaires (échéancier) | Repère de ligne T5a et avertissement T5b (`LARGE_INTAKE`, valeur = plus grosse prise signalée, lue dans l'échéancier) ; texte T6 pour 0 arrêt. Vélo, course, trail : aucun texte changé (seuils nuls). |
| Carte accompagnateur, séance en cours | Aucun texte nouveau ; quantités = celles de l'échéancier (déjà vrai). Pas d'avertissement sur la carte : elle est pour l'accompagnateur. |
| Page « Comment c'est calculé », section Natation | Phrase T7, valeurs lues dans `rulesFor(SWIMMING)` ; `method_swimming_status` cite la nouvelle règle [P]. |
| Historique, export, Room | Rien : les paramètres voyagent déjà dans `paramsJson` ; une séance v8 se relit avec ses paramètres (pas de plafond). |

**Textes proposés (à faire relire par le PO avant fusion, tutoiement, espaces insécables nombre / unité ; chiffres en arguments, jamais en dur)** :
- T1 `engine_warning_carbs_limited_by_intake_size` : « Glucides limités à %1$s g par arrêt (%2$s arrêt(s) possible(s)) : la cible de la séance est ramenée à %3$s g. » (pluriels Android)
- T2 `engine_warning_water_limited_by_intake_size` : « Eau limitée à %1$s mL par arrêt (%2$s arrêt(s) possible(s)) : l'eau de la séance est ramenée à %3$s mL. »
- T3 (bloc « À l'arrêt ») : « Au plus %1$s g de glucides et %2$s mL par arrêt. »
- T4 détail : « Arrêts possibles (toutes les %1$s min, de %2$s min à la fin − %3$s min) » ; « Glucides au plus par arrêt » ; « Plafond dû aux arrêts = par arrêt × arrêts ÷ durée » ; « Eau au plus par arrêt » ; « Plafond d'eau dû aux arrêts = par arrêt × arrêts ÷ durée ».
- T5a ligne : « Grosse prise d'un coup » ; T5b avertissement (texte du PO, Q3 du 084-g, complété pour l'eau et les prises fusionnées) : « Grosse prise d'un coup (%1$s g de glucides) : raccourcis l'intervalle pour la répartir sur plus d'arrêts. » / variante eau « Grosse prise d'un coup (%1$s mL) : raccourcis l'intervalle pour la répartir sur plus d'arrêts. » / variante si l'échéancier a été modifié à la main : « …: raccourcis l'intervalle ou répartis-la sur plusieurs arrêts. »
- T6 : « Aucun arrêt possible avec %1$s min sur cette durée (rien avant %2$s min ni dans les %3$s dernières minutes) : reviens à %4$s min. » (%4 = intervalle du sport)
- T7 méthode : « Chaque arrêt se prend d'un coup : au plus %1$s g de glucides et %2$s mL par arrêt. Quand la séance a peu d'arrêts (un seul de 1 h 31 à 1 h 44), la cible est réduite d'autant. »

## Critères d'acceptation
Valeurs de référence : poids 70 kg, favoris du corpus, eau libre avec ravitaillement, intervalle du sport (30 min) sauf mention ; « avant » = moteur v8 (`docs/tests.md` § 133.3).

- [x] CA1 — **Paramètres** : `SportRules` et `ScheduleParameters` ont les champs de D3 ; `SportRules()` les a à `null` ; `defaultFor(SWIMMING)` = 60 g / 300 mL ; `scheduleFor(SWIMMING)` = 66 g / 330 mL ; `scheduleFor(CYCLING | RUNNING | TRAIL)` **égal** à `schedule` et JSON identique à la v8 ; `init` refuse un plafond ≤ 0, infini, ou défini sans `intakeIntervalMinutes` (tests).
- [x] CA2 — **Réduction, 1 arrêt** (`SessionEngine`, `EngineParameters.DEFAULT`) : 1 h 35 Course 22 °C ⇒ 60 g (au lieu de 75,2 g), 300 mL (au lieu de 380), étapes `INTAKE_STOPS` = 1, `MAX_CARBS_PER_INTAKE` = 60, avertissements `CARBS_LIMITED_BY_INTAKE_SIZE` et `WATER_LIMITED_BY_INTAKE_SIZE` ; 1 h 44 Course 30 °C ⇒ 60 g (au lieu de 90,1), 300 mL (au lieu de 520) ; 1 h 31 Tempo 22 °C ⇒ glucides inchangés (53,6 g, pas d'avertissement glucides), eau 300 mL (au lieu de 364) avec avertissement eau. Le sodium et la perte attendue sont recalculés sur l'eau réduite.
- [x] CA3 — **Réduction, plusieurs arrêts** : 2 h 10 Course 30 °C ⇒ 2 arrêts, 120 g (au lieu de 130), 600 mL (au lieu de 650) ; 2 h 10 Seuil 22 °C ⇒ inchangé (115,6 g, 520 mL), étapes présentes, aucun avertissement ; 1 h 45 ⇒ 2 arrêts ; 3 h Course intestin entraîné ⇒ 4 arrêts, cible ≤ 240 g (= 4 × 60).
- [x] CA4 — **Invariant et 0 arrêt** : pour toute durée de 91 à 2 880 min (pas de 1 min), la natation avec prises a au moins 1 arrêt à l'intervalle du sport ; avec un jeu de paramètres de test qui donne 0 arrêt, cibles pendant à 0, avertissements de D4, aucune exception.
- [x] CA5 — **Échéancier** : `LARGE_INTAKE` levé par `build` (donc `schedule`, `move`, `add`, `remove`) quand une prise dépasse `largeIntakeCarbsGrams` **ou** `largeIntakeWaterMl` ; `IntakeSchedule.largeIntake(intake)` public ; 3 h Course intestin entraîné à 35, 40 et 45 min ⇒ avertissement et au moins une ligne repérée ; à 20 et 30 min ⇒ aucun ; 3 h Course sans intestin entraîné à 45 min ⇒ aucun ; deux prises de 40 g fusionnées par `move` ⇒ avertissement ; seuils `null` ⇒ jamais (tests).
- [x] CA6 — **Plan proposé sans fausse alerte** (reformulé par l'architecte et le PO le 09/12/2026, BUG-209) : `KNOWN_LARGE_INTAKES` supprimé ; `SwimmingStopLoadTableTest` affirme, sur **toutes** les lignes à 30 min, aucune prise du plan proposé au-delà du **plafond strict 60 g / 300 mL** et pas de `LARGE_INTAKE`. 2 h 10 Seuil et Course à 22 °C : plan sous la zone des glucides ou dedans, plus grosse prise ≤ 60 g (57,5 g mesurés).
- [x] CA6 bis — **Invariant** (`StopLimitsTest`, `:engine`) : eau libre avec ravitaillement, 91 à 300 min (pas de 1 min), Tempo, Seuil, Course, 22 et 30 °C, intestin entraîné oui/non ; favoris du corpus et 3 jeux tirés au hasard (graines 1, 2, 3 ; gels 20 à 30 g, barre 30 à 50 g, solide de 70 g, boissons de 500 et 750 mL de 0 à 60 g, stock limité pour 2 jeux) : 10 080 plans, aucune prise > 60 g / 300 mL, aucun `LARGE_INTAKE` à l'intervalle du sport.
- [x] CA6 ter — **Cohérence composition / échéancier** : pour ces 10 080 plans, `StopLoads.max` égale la plus forte prise (glucides, eau) de l'échéancier à l'intervalle du sport.
- [x] CA6 quater — **Neutralité** : `stopLimits = null` à terre, en natation sans prise et sous 90 min ; plan identique à celui des cibles construites sans le nouveau champ (`StopLimitsTest`) ; corpus v7 vert, v8 vert sans régénération, cas à terre du v9 égaux au v8 ; `SportRules.init` refuse un plafond par prise avec la piste « boire en continu » (`SportRulesIntakeCapTest`) et `StopLimitsTest` vérifie `windowsApplyToAllIntakes` pour chaque sport à plafond.
- [x] CA6 quinquies — **Séance relue** (`SessionTargetsStopLimitsTest`) : séance v8 : `stopLimits` nul, cibles = celles du calcul v8 ; séance v9 : limite reprise en `RECALCULATED` et en `SAVED` ; `SAVED_CARBS_ONLY` et paramètres illisibles : nulle.
- [x] CA7 — **0 arrêt après changement d'intervalle** : 1 h 31 et 1 h 34 Seuil à 40 min ⇒ tout non placé (comme en v8) et texte T6 sur l'écran Horaires (test d'écran) ; carte accompagnateur ouverte sans plantage ; vélo, course, trail courts gardent le texte générique de `ITEMS_NOT_SCHEDULED`.
- [x] CA8 — **Rien d'autre ne change** : vélo, course, trail : mêmes sorties (corpus v7 vert, cas à terre des corpus v8 et v9 égaux à ceux du v8) ; natation sans prise (piscine, eau libre sans ravitaillement, ≤ 90 min) : mêmes sorties qu'en v8 ; rapport de la QA : liste des cas du v9 dont la sortie diffère du v8, **tous** de natation avec ravitaillement et prises permises.
- [x] CA9 — **Séance v8 relue** : une séance de natation enregistrée avec `parameters-v8.json` se relit et se recalcule sans plafond, sans nouvelle étape et sans `LARGE_INTAKE` (test `:app`).
- [x] CA10 — **Version et corpus** : `ENGINE_VERSION = 9` (`EngineVersionTest`), historique dans `EngineInfo.kt` ; `parameters-v8.json` produit sur la base (commit noté ici) ; `GoldenCorpusV8Test` vert **sans régénération** (nombre de cas et SHA-256 inchangés) ; `GoldenCorpusTest` (v7) vert ; `golden/engine-v9/` généré une fois (README, commit, taille, SHA-256), `GoldenCorpusV9Test` vert. BUG-209 : corpus v9 **régénéré une fois** sur le commit du correctif (même nombre de cas, 41 sorties changées, voir Réalisation) ; nouveau test : aucun cas sans `scheduleIntervalMinutes` n'a `LARGE_INTAKE` dans son échéancier attendu (7 cas l'avaient dans le corpus de `e39e97f`).
- [x] CA11 — **Appli** : textes T1 à T7 en place, choisis d'après les codes et paramètres du moteur (aucun seuil ni règle recopiés dans `:app`) ; `EngineTexts` couvre les nouveaux codes et étapes (`when` exhaustifs) ; captures `119-*` (résultat 1 h 35 avec avertissements, détail du calcul, Horaires à 45 min avec repère, Horaires 1 h 31 à 40 min, méthode), clair, sombre, 200 %.
- [x] CA12 — **Relecture PO des textes** T1 à T7 (et réponses Q2, Q3) consignée avant fusion ; textes repris mot pour mot. Validé le 09/12/2026 : `docs/revues/2026-12-09-119-textes-po.md` (espace insécable avant « : » gardée dans les nouvelles chaînes).
- [x] CA13 — **Documentation** : `engine/SOURCES.md`, `docs/architecture.md` (§ 6 règles de la natation v9, § 4 si les codes y sont listés, ligne d'historique), ADR 013 et 014 (texte en Notes), README v8 et v9, `docs/tests.md` ; fiche 084 : CA20 mentionne le plafond 60 g / 300 mL et le seuil d'alerte + 10 %.
- [x] CA14 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` vert ; release minifiée verte (`INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent`) ; CI verte.

## Contre-épreuves attendues (rejouées puis annulées, messages d'échec consignés)
1. `maxCarbsPerIntakeGrams = 60` ajouté à `defaultFor(RUNNING)` ⇒ corpus v7 et cas à terre du v9 rouges (et `init` rouge sans `intakeIntervalMinutes`). *(Précision QA : le corpus v8 est rejoué avec `parameters-v8.json`, il est insensible par construction à un changement des valeurs par défaut ; c'est l'égalité « cas à terre v9 = v8 » de `GoldenCorpusV9Test` qui le détecte.)*
2. Plafond retiré de `SWIMMING_RULES` ⇒ CA2, CA3 et corpus v9 rouges.
3. `GoldenCorpusV8Test` rejoué avec le `DEFAULT` v9 au lieu de `parameters-v8.json` ⇒ cas de natation avec ravitaillement du v8 rouges.
4. Seuil d'alerte sans tolérance (60 g / 300 mL) ⇒ CA6 rouge. *(Caduque depuis BUG-209 : la composition reste sous 60 g / 300 mL, un seuil d'alerte à 60 / 300 ne lève plus rien sur le plan proposé.)*
5. `LARGE_INTAKE` calculé dans `schedule()` seulement, pas dans `build()` ⇒ test de fusion par `move` (CA5) rouge.
6. Arrêts comptés avec la préférence du profil (20 min) au lieu de l'intervalle du sport ⇒ CA2 rouge (à 20 min, 1 h 35 a 2 arrêts, 60 et 80 min, donc aucune réduction) — test avec une préférence de profil à 20 min.
7. Nouveaux codes classés hors `DURING_TARGET` ⇒ tests de séance sans prise (`NoIntake*`) rouges.
8. (BUG-209) Contrôle par arrêt retiré de `caps()` ⇒ CA6, CA6 bis et le corpus v9 rouges, avec 2 h 10 Seuil et Course à 22 °C cités.

## Ordre de réalisation (commits)
1. `parameters-v8.json` produit **sur la base**, rejeu du v8 branché (doit être vert avant tout changement du moteur).
2. Moteur : paramètres, calcul, échéancier, codes, `ENGINE_VERSION = 9`, tests `:engine`.
3. Corpus v9 (génération unique).
4. Appli : textes, écrans, captures, tests `:app`.
5. Documentation et ADR.

## Fichiers concernés
- `:engine` : `SportRules.kt`, `ScheduleParameters.kt`, `EngineParameters.kt` (`scheduleFor`), `CalcModel.kt` (étapes, unité, codes), `session/SessionEngine.kt`, `hydration/HydrationInput.kt`, `hydration/HydrationCalculator.kt`, `schedule/IntakeScheduler.kt`, `session/NoIntakeScope.kt`, `EngineInfo.kt`, `engine/SOURCES.md` ; tests.
- `:app` : `feature/session/EngineTexts.kt` et chaînes du résultat / détail, `feature/session/ResultScreenModel.kt` (bloc « À l'arrêt »), `feature/fueling/` (`ScheduleMapping`, `ScheduleTexts.kt`, écran Horaires), `feature/settings/MethodFacts.kt` et `strings_method.xml` ; `domain/golden/` (`GoldenCorpus.kt`, `GoldenCaseFactory`, `GoldenCorpusV8Test`, `GoldenCorpusV9Test`), `feature/session/SwimmingStopLoadTableTest.kt` ; ressources `golden/engine-v8/parameters-v8.json`, `golden/engine-v8/README.md` (section ajoutée), `golden/engine-v9/`.
- Documentation : voir CA13.

## Hors périmètre
- Plafond par prise pour vélo, course, trail (seuils `null`, aucune demande).
- Recalcul de la cible quand l'intervalle change (D1.4) ; interdiction des intervalles sans arrêt dans le sélecteur (le texte T6 suffit, PO B7).
- Phrase fixe « Chaque prise s'avale d'un coup… » du bloc « À savoir » (proposition du PO si la v9 était reportée) : rendue inutile par ce ticket ; la remettre seulement si le PO la redemande à la relecture.
- Hypothèse « Eau et sodium » d'une séance sans prise (remarque PO, suivi v9) : présentation seulement (`shownAssumptions`, forme définitive, arbitrage B2) ; une variante de texte natation peut se faire dans un ticket d'appli sans version du moteur.
- Multisport (ADR 014, version suivante).

## Notes
- **Effet sur « intestin entraîné »** (à signaler au PO) : au-delà de 150 min, le plafond 90 g/h est souvent rattrapé par celui des arrêts (2 h 31 : 3 arrêts ⇒ 180 g au plus, soit ≈ 72 g/h ; 3 h : 4 arrêts ⇒ 80 g/h ; 4 h : 6 arrêts ⇒ 90 g/h). C'est voulu : 60 g toutes les 30 min, sans arrêt dans la première ¾ h ni les 15 dernières minutes.
- **Eau** : réduire l'eau en natation ne crée pas de risque d'hyponatrémie (au contraire) ; la perte de poids attendue augmente légèrement (1 h 35 : environ 0,1 à 0,3 % du poids) et peut, rarement, faire apparaître `EXPECTED_LOSS_ABOVE_TARGET`, déjà traduit.
- **Ligne d'historique de `EngineInfo.kt`** (proposée) : « 9 : plafond par prise en natation (ticket 119 ; recette PO du 084-j, décision du porteur du 09/12/2026) — nouveaux champs de `SportRules` `maxCarbsPerIntakeGrams` / `maxWaterPerIntakeMl` (valeurs communes `null`, natation 60 g / 300 mL [P]) : la cible pendant est ramenée à plafond × arrêts de la fenêtre à l'intervalle du sport ; seuils d'alerte de l'échéancier (`ScheduleParameters.largeIntake*`, + 10 %, avertissement `LARGE_INTAKE`). Vélo, course, trail inchangés (corpus v7 vert) ; corpus v8 rejoué avec `parameters-v8.json`. »
- **Note pour l'ADR 014** (en tête, datée du jour de la réalisation) : « La version du moteur du multisport est la version **suivante** au moment de sa réalisation : 10 si le ticket 119 (v9, plafond par prise en natation) passe avant. »
- **Paragraphe pour l'ADR 013 § 1** : « Plafond par prise (ticket 119, v9) : une règle de sport peut borner chaque prise (`maxCarbsPerIntakeGrams`, `maxWaterPerIntakeMl`). Le calcul de la séance en déduit la cible, à l'intervalle du sport, et l'échéancier avertit au-delà de la tolérance des jauges. L'intervalle choisi sur l'écran Horaires reste hors du calcul. »
- **Questions ouvertes** : au porteur — Q1 (implémenter maintenant avec les valeurs [P], au risque d'une v10 si le diététicien les change) ; au PO, à la relecture des textes — Q2 (réduire la cible plutôt que laisser un surplus « non placé »), Q3 (seuil d'alerte à + 10 % : 66 g / 330 mL).

## Avis du PO (09/12/2026)
Légende : **[C]** consensus, **[F]** fourchette publiée, **[P]** choix du projet [INCERTAIN].

### Q2 — Réduire la cible avant de composer le plan : **accepté**
- C'est plus juste que mon « surplus non placé » : l'appli prescrit ce qui sera pris, et les jauges, « Prévu », la carte accompagnateur et l'échéancier disent la même chose.
- Les effets restent dans les repères. 1 h 35 Course : 75 g → 60 g, soit environ 38 g/h sur la séance. C'est dans la fourchette de 30 à 60 g/h pour 1 à 2 h 30 d'effort [F] (Thomas, Erdman, Burke 2016 ; Jeukendrup 2014). En plus, la collation de 30 à 60 g dans l'heure avant (084) couvre les 45 premières minutes sans arrêt. 2 h 10 Course 30 °C : 130 → 120 g (≈ 55 g/h) : OK.
- Eau : 300 mL par arrêt réduit le risque d'hyponatrémie, il ne l'augmente pas. La perte de poids un peu plus forte (+ 0,1 à 0,3 % du poids) reste sous les 2 % visés [C] (ACSM 2007) sur ces durées. Si elle les dépasse, `EXPECTED_LOSS_ABOVE_TARGET` le dit déjà, et les conseils « après » s'appliquent. Aucune règle de plus.
- À ne jamais faire : arrondir la composition **au-dessus** du plafond. Si un arrêt reçoit moins (par exemple 50 g ou 250 mL à cause des produits entiers), c'est acceptable : c'est le côté prudent.

### Q3 — Seuil d'avertissement à + 10 % (66 g / 330 mL) : **d'accord**
- Ce n'est pas un seuil physiologique. Il sert seulement à éviter les fausses alertes dues aux produits entiers. 60 g est déjà un choix prudent [P]. Une prise de 66 g n'est pas plus risquée qu'une de 60 g, mais 75 g et plus doivent alerter.
- CA6 est le bon garde-fou. Si l'arrondi des produits dépasse 66 g ou 330 mL, on corrige la composition (en restant sous le plafond), **pas** la tolérance.

### Au-delà de 2 h 30, « intestin entraîné » rattrapé par les arrêts : **acceptable, à dire en une phrase**
- C'est acceptable sur le plan métier. 90 g/h demande des mélanges glucose + fructose et un apport **réparti** [F] (Jeukendrup 2014). Avec des prises d'un coup, en faisant du surplace, toutes les 30 min, c'est déjà beaucoup. Viser 72 à 80 g/h en eau libre reste élevé et plus sûr pour l'estomac (R5).
- Il faut quand même le dire. Sinon le sportif qui a coché la case voit « jusqu'à 90 g/h » et une cible plus basse. Deux endroits :
  1. T1 s'affiche déjà quand le plafond limite : c'est suffisant sur l'écran du résultat.
  2. **À corriger** : `profile_trained_gut_help_swimming` promet « jusqu'à %5$s g/h au-delà de %6$s ». Ajouter à la fin de la partie natation, mot pour mot : « …en natation en eau libre avec ravitaillement, jusqu'à %5$s g/h au-delà de %6$s, dans la limite de %7$s g par arrêt. » (%7 = `maxCarbsPerIntakeGrams`, lu dans `rulesFor(SWIMMING)`). C'est une modification de texte de l'appli à inclure dans ce ticket (CA11).
- T7 corrigé ci-dessous (mention « même avec l'intestin entraîné »).

### Textes T1 à T7
Règles pour toutes les chaînes : tutoiement, espace insécable entre le nombre (ou l'argument) et l'unité, et avant « : » (convention des chaînes existantes). Pas de « (s) » : utiliser les pluriels Android (en français, `one` couvre 0 et 1). Pas de chiffre en dur.

| Texte | Verdict | Texte à reprendre mot pour mot |
|---|---|---|
| T1 | Corrigé (pluriels, pas de « (s) ») | `one` : « Glucides limités à %1$s g par arrêt (%2$d arrêt possible) : la cible de la séance est ramenée à %3$s g. » — `other` : « Glucides limités à %1$s g par arrêt (%2$d arrêts possibles) : la cible de la séance est ramenée à %3$s g. » |
| T2 | Corrigé (même règle) | `one` : « Eau limitée à %1$s mL par arrêt (%2$d arrêt possible) : l'eau de la séance est ramenée à %3$s mL. » — `other` : « Eau limitée à %1$s mL par arrêt (%2$d arrêts possibles) : l'eau de la séance est ramenée à %3$s mL. » |
| T3 | Corrigé : « mL » seul est ambigu (eau ou boisson ?) | « Au plus %1$s g de glucides et %2$s mL à boire par arrêt. » |
| T4 | Corrigés : « à la fin − 15 min » est peu lisible ; même forme « Nom (formule) » que les étapes existantes | « Arrêts possibles (toutes les %1$s min, à partir de %2$s min et jusqu'à %3$s min avant la fin) » ; « Glucides au plus par arrêt » ; « Plafond dû aux arrêts (par arrêt × arrêts ÷ durée) » ; « Eau au plus par arrêt » ; « Plafond d'eau dû aux arrêts (par arrêt × arrêts ÷ durée) » |
| T5a | OK | « Grosse prise d'un coup » |
| T5b | OK, et la variante « modifié à la main » est écrite en entier | Glucides : « Grosse prise d'un coup (%1$s g de glucides) : raccourcis l'intervalle pour la répartir sur plus d'arrêts. » — Eau : « Grosse prise d'un coup (%1$s mL) : raccourcis l'intervalle pour la répartir sur plus d'arrêts. » — Échéancier modifié à la main : « Grosse prise d'un coup (%1$s g de glucides) : répartis-la sur plusieurs arrêts ou raccourcis l'intervalle. » et « Grosse prise d'un coup (%1$s mL) : répartis-la sur plusieurs arrêts ou raccourcis l'intervalle. » **Règle de choix** : si les glucides dépassent, on affiche la variante glucides (même si l'eau dépasse aussi) ; sinon, la variante eau. |
| T6 | Corrigé : « reviens à » suppose un retour, on écrit « choisis » ; et on dit ce que ça change | « Aucun arrêt possible toutes les %1$s min sur cette durée (pas de prise avant %2$s min ni dans les %3$s dernières minutes) : choisis %4$s min pour placer tes prises. » |
| T7 | **À corriger** : « un seul de 1 h 31 à 1 h 44 » met des chiffres en dur (règle de la fiche) et « réduite d'autant » est flou | « Chaque arrêt se prend d'un coup, en faisant du surplace : au plus %1$s g de glucides et %2$s mL à boire par arrêt. Quand la séance compte peu d'arrêts, la cible est réduite pour respecter cette limite, même avec l'intestin entraîné. » |

La phrase fixe « Chaque prise s'avale d'un coup… » du bloc « À savoir » (Hors périmètre) n'est plus nécessaire avec T3, T5 et T7. Je ne la redemande pas.

### Cas à 1 arrêt et à 0 arrêt : **comportement juste**
- **1 arrêt (1 h 31 à 1 h 44)** : 60 g et 300 mL sur l'arrêt de 1 h 00, plus la collation avant. C'est suffisant et prudent pour cette durée [F]. Le saut à 1 h 45 (2 arrêts, jusqu'à 120 g) est logique et sans risque. Aucune prise hors fenêtre : d'accord.
- **0 arrêt avec les paramètres du sport** : impossible, l'invariant de CA4 suffit. Cibles à 0 pour des paramètres de test : d'accord.
- **0 arrêt après changement d'intervalle (1 h 31 à 1 h 34 à 40 min)** : tout est « non placé » et T6 s'affiche. Pas de danger : la collation couvre une séance de cette durée. D'accord pour ne pas ajouter de code d'avertissement.

### Rappels santé (R5, CA20)
- 60 g et 300 mL par arrêt, ainsi que le seuil à + 10 %, sont des choix du projet [P]. Les repères publiés sont donnés par heure, pour un apport réparti [F]. À ajouter à la liste de relecture du diététicien du sport **avant toute publication** (CA20 du 084), ce que prévoit CA13.

### Verdict
**Fiche validée avec corrections** : Q2 et Q3 acceptés. Textes à reprendre mot pour mot selon le tableau ci-dessus (T1, T2, T3, T4, T6 et T7 corrigés, variante de T5b écrite en entier, règle de choix ajoutée). Le texte d'aide « intestin entraîné » de la natation est complété par le plafond par arrêt (à inclure dans CA11). Le développement peut commencer ; relecture PO des textes à l'écran (CA12) avant fusion.

## Décisions du porteur (09/12/2026)
- Q1 : développer dès maintenant avec 60 g / 300 mL par arrêt (valeurs [P], relecture du diététicien avant publication ; une v10 si elles changent).
- Avis du PO ci-dessus accepté : réduire la cible avant de composer le plan, avertissement de l'échéancier à + 10 %, textes T1 à T7 corrigés.

## Réalisation (09/12/2026, développeur)
Branche `feature/119-moteur-v9-plafond-prise` (base : pointe du 084-j). Commits, dans l'ordre de la fiche :
1. `a6851de` — `parameters-v8.json` produit **sur la base `93f9664`** (`ENGINE_VERSION = 8`), avant toute modification du moteur (8 124 octets, SHA-256 `4e92827c…cdd6`) ; `GoldenCorpusV8Test` rejoue ses cas `DEFAULT` avec ce fichier. `cases.jsonl` du v8 inchangé (3 073 cas, `c51f9d36…2ad6aa`).
2. `eb535a7` — moteur v9 (paramètres, calcul, échéancier, codes, `ENGINE_VERSION = 9`, `SOURCES.md`) et textes minimaux des nouveaux codes (compilation de `:app`).
3. `e39e97f` — corpus v9 généré une fois sur `eb535a7` : 3 224 cas, 12 680 568 octets, SHA-256 `07335d82b1dedca548f82ca1fb809355af3bd62fdc4710a7a1b717bae57fcdfd`.
4. `4799fce` — appli : textes T1 à T7, écrans, tests, captures.
5. (ce commit) — documentation, épingles de version de deux tests, BUG-209.

### Écarts à la fiche (à relire)
- `GoldenParameters.VERSIONS` reste **1 à 7** (la liste nourrit les familles `params-vN` du corpus v7 figé et `SportRulesCompatibilityTest`) ; la v8 est une clé à part (`GoldenParameters.V8`, `SAVED_VERSIONS = VERSIONS + 8`). Même effet que « 1 à 8 » pour le rejeu, sans toucher au v7.
- Commit 2 contient aussi les chaînes et branches `EngineStrings` des nouveaux codes : sans elles, `:app` ne compile pas (`when` exhaustifs) et le corpus v9 ne peut pas être généré.
- Moteur : prédicats publics `IntakeSchedule.largeCarbsIntake` / `largeWaterIntake` ajoutés au commit 4 (règle de choix de T5b sans seuil recopié dans `:app`) ; aucune sortie changée.
- Espace avant « : » : **insécable** dans les nouvelles chaînes (consigne du PO) ; les chaînes existantes ont en majorité une espace normale. À trancher en relecture (CA12).
- « Modifié à la main » (T5b) : vrai quand l'échéancier recalculé par le moteur, au même intervalle et sur les mêmes produits, n'a pas `LARGE_INTAKE` (`ScheduleUiState.largeIntakeByHand`).
- T3 est ajouté à la fin du texte du bloc « À l'arrêt » (avant « Ce sont des estimations… ») ; T7 est un paragraphe après celui du rythme des prises ; `method_swimming_status` cite « celui de 60 g et 300 mL par arrêt » (variante sans plafond : `method_swimming_status_without_intake_cap`).

### BUG-209 corrigé (CA6)
Premier constat : à 30 min, 2 h 10 Seuil et Course à 22 °C donnaient 3 barres de 40 g et une prise de **80 g** (`LARGE_INTAKE`). Corrigé dans ce ticket selon l'arbitrage de l'architecte et la décision du PO (limite de **composition** = plafond strict 60 g / 300 mL ; 66 / 330 reste le seuil de `LARGE_INTAKE`) : `CompositionTargets.stopLimits`, répartition partagée `StopLoads`, contrôle dans `caps()`, chemin `SAVED` de `SessionTargets`. Commits :
6. `2a872d7` — correctif (moteur, `SessionTargets`, tests, captures 2 h 10).
7. `e6dc709` — corpus v9 régénéré une fois sur `2a872d7` : 3 224 cas, 12 682 417 octets, SHA-256 `5a586c9d9d1815cd0ad54c088f6a51c0a5cfb5ce7bc0d03b418a638a586736b0` ; 41 cas changent (liste dans [BUG-209](BUG-209-natation-plan-propose-grosse-prise-a-2h10.md) et le README v9), tous de natation avec ravitaillement, seulement dans `plan`.
8. (ce commit) — documentation.

Résultat : 2 h 10 Seuil et Course 22 °C ⇒ 4 gels + ½ boisson + ½ eau, 57,5 g par arrêt (favoris du corpus) ; 2 barres + 1 bidon + 2 pastilles, 55 g par arrêt (produits intégrés, captures). Tests ajoutés : `StopLimitsTest` (CA6 bis à quater, 10 080 plans), `SessionTargetsStopLimitsTest` (CA6 quinquies), `GoldenCorpusV9Test` « no large intake at the sport interval » (CA10) ; `SportRulesIntakeCapTest` complété (piste « boire en continu » refusée). Test existant de natation modifié : `SwimmingStopLoadTableTest` (`KNOWN_LARGE_INTAKES` supprimé, 60 / 300 strict). Contre-épreuve 8 rejouée puis annulée (messages dans BUG-209).

### Cas du corpus v8 dont la sortie change en v9 (CA8)
Hors `engineVersion` : **186 cas**, tous de natation en eau libre avec ravitaillement et prises permises — `swim-reference` 9 à 16, 25 à 27 ; `swim-durations` 65 à 78 ; `swim-intensity` 1 à 60 ; `swim-profiles` 1 à 40 ; `swim-water` 53 à 78 ; `swim-random` 3, 18, 20, 22, 26, 32, 33, 49, 50, 54, 55, 68, 70, 71, 81, 87, 92, 93, 100, 107, 120, 123, 125, 126, 127, 137, 140, 144, 147, 148, 151, 161, 162, 166, 191. En plus, 514 cas de natation (avec ou sans prise, invalides compris) ont le bloc `schedule` complété des seuils 66 / 330 (réglages effectifs, pas un résultat) ; aucun cas à terre ne change. Vérifié en permanence par `GoldenCorpusV9Test`.

### Tests existants modifiés (tous natation ou épingle de version)
- `EngineVersionTest` (9), `SportRulesTest` (échéancier natation : seuils 66 / 330), `EngineParametersSerializationTest` (JSON natation : 2 champs ajoutés ; JSON commun inchangé), `SessionEngineNoIntakeTest` (5 étapes de plus retirées sans prise), `LargeIntakeTest` (assertions des nouveaux prédicats).
- `GoldenCorpusTest` / `GoldenCorpusV8Test` : codes v9 déclarés absents (`V9_ONLY_*`) ; `GoldenCorpusV8Test` : rejeu avec `parameters-v8.json`.
- `EngineStringsTest` : libellés lus par `StepId.label` (« Arrêts possibles » a des arguments).
- `ResultWaterStopsTest` (`WaterStops` porte 60 / 300), `TrainedGutHelpTest` et `TrainedGutQaTest` (« dans la limite de 60 g par arrêt »), `MethodSwimmingTest` (T7, statut), `SwimmingStopLoadTableTest` (avant / après, CA6).
- **Épingles de version** : `MethodFactsTest` et `CyclingWithoutFtpLevelTest` affirmaient `ENGINE_VERSION == 8` ; passées à 9. Pour le second (vélo), seule la ligne de version change : niveau et cible vélo (15 g/h) inchangés.

### Nouveaux tests
`:engine` : `SportRulesIntakeCapTest` (CA1), `SessionEngineIntakeCapTest` (CA2, CA3, CA4, CA8, contre-épreuve 6 : préférence de profil à 20 min sans effet), `LargeIntakeTest` (CA5). `:app` : `GoldenCorpusV9Test` (CA8, CA10), `IntakeCapResultTest` (T1 à T4, CA9), `IntakeCapScheduleTest` (T5a, T5b et variantes, T6 à l'écran, carte accompagnateur sans plantage, CA7), `IntakeCapCaptureTest` (captures).

### Contre-épreuves
Non rejouées une par une à la main. Couvertes par des tests permanents : 3 (rejeu v8 avec le `DEFAULT` v9 : mesuré, 186 cas rouges), 5 (fusion par `move` dans `LargeIntakeTest`), 6 (test de préférence 20 min), 7 (`SessionEngineNoIntakeTest`). 1, 2, 4 : à rejouer par la QA.

### Comment tester
- `./gradlew :engine:test :app:testDebugUnitTest --tests 'app.fuel.domain.golden.*' --tests '*IntakeCap*' --tests '*SwimmingStopLoadTableTest' --tests '*StopLimits*'` (et `:engine:test --tests '*StopLimitsTest'`).
- Captures : `FUEL_CAPTURES_DIR=<dossier> ./gradlew :app:testDebugUnitTest --tests app.fuel.feature.session.IntakeCapCaptureTest --rerun` (`119-resultat-1h35-course-*`, `119-detail-1h35-course-*`, `119-horaires-45min-grosse-prise-*`, `119-horaires-1h31-40min-aucun-arret-*`, `119-methode-natation-par-arret-*`, `119-horaires-2h10-seuil-*`, `119-carte-accompagnateur-2h10-seuil-*` ; clair, sombre, 200 %).
- À l'écran : eau libre 1 h 35, Course, eau 22 °C, ravitaillement ⇒ 60 g, 300 mL, deux avertissements ; Horaires d'une 3 h Course intestin entraîné à 45 min ⇒ « Grosse prise d'un coup » ; 1 h 31 Seuil à 40 min ⇒ texte « Aucun arrêt possible… ».

### Résultats (09/12/2026)
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` : **vert** — app 2 536 tests (199 ignorés), data 204 (1), engine 649, network 153, 0 échec. `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` : **vert**. CI : non lancée (rien poussé). CA12 (relecture PO à l'écran) : à faire.

Après BUG-209 (`e6dc709`), même commande : app 2 541 tests (201 ignorés), engine 655, network 153 : 0 échec ; spotless, lint, `assembleDebug` verts ; release minifiée + `checkReleaseApiKeyEntryAbsent` verts. `:data:testDebugUnitTest` : 19 échecs (`SecretStoreTest`, `SecretStoreQaTest`, `IntervalsAccountOAuthTest` : « JarVerifier … DIGEST_AND_KEY_TYPE_NOT_SUPPORTED », vérification JCE de la JDK 23 avec Conscrypt), **reproduits à l'identique sur `e0c8bfb`** dans un worktree temporaire (aucun fichier de `:data` touché) : problème d'environnement du poste, à suivre hors de ce ticket.

## Revue + QA (09/12/2026)
**Verdict : vert** (aucun défaut bloquant dans le diff ; CA12 reste au PO). Revue sur `git diff feature/084-j-natation-visible..HEAD` (8 commits `a6851de` → `98a3101`) ; détail : `docs/tests.md` § 134.3. Défaut hors diff ouvert à part : [BUG-210](BUG-210-carte-accompagnateur-ml-coupe-colonne-etroite.md) (carte accompagnateur, « 250 m / L », mise en page du 084-g).

### Critères d'acceptation
| CA | Verdict | Preuve |
|---|---|---|
| CA1 | OK | `SportRulesIntakeCapTest`, `SportRulesTest`, `EngineParametersSerializationTest` verts ; contre-épreuve 1 : `init` rouge sans intervalle du sport. |
| CA2, CA3 | OK | `SessionEngineIntakeCapTest` ; contre-épreuve 2 (plafond retiré de `SWIMMING_RULES`) : 26 tests `:engine` rouges dont tous ceux de CA2 / CA3, corpus v9 rouge (5 191 écarts, natation seulement). Capture `119-detail-1h35-course-*` : arrêts 1, 60 g, 38 g/h, total 60 g. |
| CA4 | OK | `SessionEngineIntakeCapTest` (91 à 2 880 min ; 0 arrêt sans exception) ; rouge en contre-épreuve 2. |
| CA5 | OK | `LargeIntakeTest` ; capture `119-horaires-45min-grosse-prise-*` (avertissement 85 g, repère sur les 2 lignes concernées). |
| CA6 | OK | `SwimmingStopLoadTableTest` (60 / 300 strict, `KNOWN_LARGE_INTAKES` supprimé) ; contre-épreuve 8 rejouée : rouge, lignes `minutes=130, THRESHOLD/RACE, 22.0 … maxCarbs=80.0, largeIntake=true` citées. |
| CA6 bis, ter | OK | `StopLimitsTest` (10 080 plans) ; contre-épreuve 8 : « 9864 écarts … prise de 62.0 g / 250.0 mL ». |
| CA6 quater | OK | `StopLimitsTest`, `SportRulesIntakeCapTest` ; corpus v7 et v8 verts sans régénération ; script QA v8 ↔ v9 : 0 cas à terre différent (voir point 1). Extraction `StopLoads.assignUnits` lue ligne à ligne : identique à l'ancien `placeUnits`. |
| CA6 quinquies | OK | `SessionTargetsStopLimitsTest` ; code de `SessionTargets.of` (limite reprise si paramètres lisibles). |
| CA7 | OK | `IntakeCapScheduleTest` ; capture `119-horaires-1h31-40min-aucun-arret-*` (T6, « Non placés : Gel 25 g ×2 »). |
| CA8 | OK | Script QA (Node) sur les fichiers : 186 cas v8 changés hors `engineVersion` et seuils du bloc `schedule`, **tous** `SWIMMING` + `OPEN_WATER` + `feedSupport` + > 90 min + `SUCCESS` (ce sont **tous** les cas de ce type) ; 0 vélo / course / trail ; les clés `largeIntake*` n'apparaissent que dans 665 lignes de natation. |
| CA9 | OK | `IntakeCapResultTest`. |
| CA10 | OK | v7 `4417008f…14e6` et v8 `c51f9d36…2ad6aa` identiques à la base (`git diff` vide) ; `parameters-v8.json` (`4e92827c…cdd6`) ajouté par `a6851de`, qui ne touche aucun fichier de `engine/` (moteur modifié à partir de `eb535a7`) ; v9 `5a586c9d…736b0`, 3 224 lignes ; v9 `e39e97f` → `e6dc709` : exactement les 41 cas listés, seulement sous `plan` ; `LARGE_INTAKE` seulement dans `plan.chosenInterval` des cas 147, 148, 149 (35, 40, 45 min). |
| CA11 | OK | Tests de textes verts ; espaces insécables présentes dans toutes les nouvelles chaînes (vérifié octet par octet) ; captures relues (résultat, détail, Horaires 45 min, 40 min, 2 h 10, méthode 200 %). |
| CA12 | Non vérifié | Relecture PO en cours (hors QA). |
| CA13 | OK | `SOURCES.md`, `architecture.md`, ADR 013 / 014, README v8 / v9, `tests.md`, fiche 084 à jour (lus). |
| CA14 | OK (réserve) | Suite complète et release verts avec la JDK 21 (voir point 5) ; **CI non lancée** (rien poussé). |

### Points d'attention
1. **Corpus** : voir CA8 et CA10. Aucun cas vélo / course / trail ne diffère entre v8 et v9 hors `engineVersion` (script QA indépendant du code de test, comparaison numérique à 1e-12).
2. **Vélo, course, trail** : `stopLimits` vient seulement de l'étape `INTAKE_STOPS`, absente hors natation avec prises ; `withinStopLimits` rend `true` immédiatement sans limite ; `assignUnits` reprend `placeUnits` à l'identique (garde « aucun créneau » conservée en amont) ; `carbSolids` = même filtre et même tri (le `sortedBy { id }` préalable est redondant, sans effet).
3. **Tests existants modifiés** : tous légitimes — épingles de version (`EngineVersionTest`, `MethodFactsTest`, `CyclingWithoutFtpLevelTest` : seule la ligne `ENGINE_VERSION` change, cible vélo 15 g/h inchangée), natation (`SportRulesTest`, `EngineParametersSerializationTest`, `ResultWaterStopsTest`, `MethodSwimmingTest`, `SwimmingStopLoadTableTest` renforcé), textes d'aide (`TrainedGutHelpTest`, `TrainedGutQaTest`), étapes retirées sans prise (`SessionEngineNoIntakeTest`), codes v9 déclarés absents des corpus v7 / v8 (`GoldenCorpusTest`, `GoldenCorpusV8Test`). Aucune attente à terre affaiblie.
4. **Contre-épreuves rejouées puis annulées** (`git diff` vide après chacune) : 1 (`init` rouge ; `init` neutralisé : v7 rouge 1 189 écarts, v9 rouge 1 193 écarts dont `grid-running`, v8 vert — normal, voir la précision sous la contre-épreuve 1) ; 2 (voir CA2) ; 4 (seuil sans tolérance) : **caduque confirmée** — `SwimmingStopLoadTableTest` et `StopLimitsTest` restent verts, seuls tombent les tests qui affirment 66 / 330 (`SportRulesIntakeCapTest`, `SportRulesTest`, `LargeIntakeTest`), `IntakeCapResultTest` (texte de repli) et le corpus v9 (bloc `schedule` seulement) ; 8 (voir CA6).
5. **`:data`** : problème d'**environnement**, pas de code. Aucun toolchain ni `gradle-daemon-jvm.properties` : le démon prend `JAVA_HOME`, sinon la `java` du PATH (JDK 23 Oracle sur ce poste). Sans `JAVA_HOME` : « Daemon JVM: C:\Program Files\Java\jdk-23 », 19 échecs sur 204 (`IntervalsAccountOAuthTest` …) ; avec `JAVA_HOME` = JBR d'Android Studio (JDK 21, celle de la CI) : 204 tests, 0 échec. Suggestion au devops (hors ticket) : épingler la JVM du démon (`gradle/gradle-daemon-jvm.properties`, critère 21).
6. **Carte accompagnateur** : pas une affaire d'espace (`companion_drink_ml` a déjà l'espace insécable) ; la colonne du milieu est trop étroite à 100 %, Compose coupe le mot insécable. Correction de mise en page : BUG-210.
7. Remarques mineures (non bloquantes) : `ScheduleUiState.largeIntakeByHand` recalcule un échéancier à chaque lecture (lu une fois par composition de `Problems`, seulement si `LARGE_INTAKE`) ; `WarningCode.textRes()` lève une erreur pour les deux codes au pluriel (tous les appelants passent par `text`, vérifié par recherche).

## BUG-210 corrigé dans ce ticket (09/12/2026, développeur)
Carte accompagnateur : piste 1 de la fiche [BUG-210](BUG-210-carte-accompagnateur-ml-coupe-colonne-etroite.md). Les lignes passent en disposition empilée dès qu'un arrêt tend une boisson (`CompanionPlanModel.hasDrink`, même règle que les glucides décimaux de BUG-206), aucun texte changé. Test `CompanionCardDrinkLineTest` (« 250 mL » sur une ligne, `lineCount == 1`, 100 % et 200 %, 360 dp ; rouge à 100 % sans le correctif) ; `CompanionPlanModelTest` complété. Captures `119-carte-accompagnateur-2h10-seuil-*` refaites et relues (la carte reste en thème clair, voulu au 084-g). Suite complète lancée avec la JDK 21 d'Android Studio (les échecs `:data` venaient de la JDK 23 du poste). Résultat : spotless, lint, `assembleDebug` verts ; app 2 543 tests (201 ignorés), data 204 (1), engine 655, network 153 : 0 échec ; `INTERVALS_CLIENT_ID=fake-xxx :app:assembleRelease :app:checkReleaseApiKeyEntryAbsent` vert.

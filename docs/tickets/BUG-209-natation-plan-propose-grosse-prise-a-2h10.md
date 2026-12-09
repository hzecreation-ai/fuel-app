# BUG-209 — Natation 2 h 10 Seuil / Course à 22 °C : le plan proposé met 80 g sur un arrêt (CA6 du 119)

- **Statut** : **corrigé, vérifié** (09/12/2026 ; développeur du ticket 119, commits `2a872d7` et `e6dc709` ; revue + QA verte) ; arbitrage de l'architecte et décision du PO ci-dessous (limite de composition = plafond strict 60 g / 300 mL)
- **Gravité** : mineure — l'appli **avertit** (`LARGE_INTAKE`, « Grosse prise d'un coup (80 g de glucides) ») ; rien de faux n'est caché, mais la règle du PO « la composition ne doit jamais arrondir au-dessus du plafond » n'est pas tenue sur ces deux cas
- **Lié à** : [119](119-moteur-v9-plafond-par-prise-natation.md) (CA6, avis du PO Q3), `SwimmingStopLoadTableTest` (`KNOWN_LARGE_INTAKES`)

## Constat (mesuré, `SwimmingStopLoadTableTest`, favoris du corpus, 70 kg, intervalle du sport 30 min)
| Séance | Arrêts | Cible v9 | Plan proposé | Prises de l'échéancier |
|---|---|---|---|---|
| Eau libre avec ravitaillement 2 h 10, Seuil, eau 22 °C | 2 | 115,6 g · 520 mL | 3 barres de 40 g + 1 eau 500 mL | 60 min : 40 g · 250 mL ; 90 min : **80 g** · 250 mL |
| Idem, Course | 2 | 120 g · 520 mL | idem | idem |

La cible par arrêt est sous le plafond (57,8 et 60 g). C'est la **composition** (`PlanComposer.proposePlan`, produits entiers) qui choisit 3 barres de 40 g pour 2 arrêts : aucune répartition de 120 g en 2 prises de 66 g au plus n'est possible avec ces produits. Les autres lignes du tableau (1 h 31 à 3 h, 22 et 30 °C) sont sous 66 g / 330 mL.

## Attendu (avis du PO, fiche 119, Q3)
« Si l'arrondi des produits dépasse 66 g ou 330 mL, on corrige la composition (en restant sous le plafond), pas la tolérance. »

## Pourquoi ce n'est pas corrigé dans le 119
La fiche (CA6) demande de s'arrêter et de le signaler à l'architecte : la correction touche `PlanComposer` (qui ne connaît ni les arrêts ni le plafond par prise : il faudrait lui passer `n` arrêts et `maxCarbsPerIntakeGrams`, ou contraindre la proposition par arrêt), donc la composition de **tous** les cas de natation avec prises figés dans le corpus v9 (régénération ou version 10). Décision d'architecture, hors du périmètre écrit du 119.

## Pistes (pour l'architecte)
1. `CompositionTargets` porte le nombre d'arrêts et le plafond par prise (lus dans le résultat de la séance) ; `proposePlan` refuse un ajout qui rendrait une répartition sous le plafond impossible (solides entiers : `ceil(unités / arrêts) × glucides par unité ≤ plafond × (1 + tolérance)`).
2. À défaut, l'échéancier répartit autrement (inchangé : il pose déjà unité par unité au moins chargé ; ici aucune répartition ne tient).
Dans les deux cas : corpus v9 à régénérer ou v10, `KNOWN_LARGE_INTAKES` à vider.

## Arbitrage de l'architecte (09/12/2026)

### Décision
Piste 1, **dans la composition**, et corrigée **dans le ticket 119** (même branche, même `ENGINE_VERSION = 9`). Statut : à corriger par le développeur du 119 ; ce bug est fermé quand CA6 du 119 est coché.

La piste 2 (échéancier) est écartée : le constat le montre, aucune répartition des 3 barres sur 2 arrêts ne tient sous 66 g. C'est le **contenu** du plan qu'il faut changer, pas sa répartition. Changer la répartition laisserait le défaut, et toucherait aussi vélo, course et trail.

La formule fermée de la fiche (`ceil(unités / arrêts) × glucides par unité`) est aussi écartée. Elle est juste pour un seul produit, mais fausse dès que gels et barres se mélangent. La composition doit prévoir la **même** répartition que l'échéancier, avec le **même code**.

### Règle
« Le plan proposé, posé par l'échéancier à l'intervalle du sport, n'a aucune prise au-delà du seuil d'alerte (glucides et eau). » La proposition refuse tout ajout (étape eau, étape glucides, dernier ajout, pastilles, tous les essais BUG-042/082/084, sonde d'eau plate du 055) qui ferait dépasser ce seuil à un arrêt. Faute d'ajout possible, elle s'arrête **en dessous** (« arrondir en dessous est acceptable », PO Q2). La jauge et la raison existante le montrent alors (`CARB_TARGET_NOT_REACHED` : « unités trop grosses, ou plafond atteint »). Aucune nouvelle raison n'est ajoutée dans ce bug. Si le PO en veut une propre aux arrêts, ce sera un ticket d'appli séparé.

**Limite par arrêt = seuil d'alerte (plafond × (1 + `inRangeTolerance`) = 66 g / 330 mL)**, pas 60 g / 300 mL. C'est la lecture de l'avis du PO (Q3 : « une prise de 66 g n'est pas plus risquée qu'une de 60 g » ; tolérance des produits entiers, comme les jauges à ± 10 %). La cible par arrêt reste ≤ 60 g / 300 mL (réduction D1 inchangée). Seul l'arrondi des produits peut monter jusqu'à 66 g / 330 mL. Pour le cas du bug, le plan attendu avec les favoris du corpus est de 2 barres + 2 gels (130 g, soit 65 g par arrêt, dans la zone de 120 g ± 10 %), au lieu de 3 barres. Le développeur confirme ce résultat par le test ; aucune valeur exacte n'est imposée. *Point pour la recette PO* : si le PO veut lire « plafond » au sens strict (60 g), seule la valeur de la limite change (plafond sans tolérance). La structure ci-dessous reste la même, mais les plans de tous les cas de natation avec prises changent.

### Où et comment (moteur, `:engine` seulement ; aucun calcul dans `:app`)
1. **`CompositionTargets`** : nouveau champ facultatif `stopLimits: StopLimits? = null`, avec `data class StopLimits(val stops: Int, val maxCarbsGrams: Double?, val maxWaterMl: Double?)`. `null` signifie aucune contrainte par arrêt (vélo, course, trail, natation sans prise, séances v7/v8).
2. **`SessionResult.compositionTargets()`** est le seul endroit qui le remplit :
   - `stops` = valeur de l'étape `INTAKE_STOPS` (déjà calculée à l'intervalle du sport, D1) ;
   - les deux seuils viennent de la **même fonction** que `scheduleFor(sport)` (à factoriser, par exemple `EngineParameters.largeIntakeThresholds(rules)` : plafond × (1 + tolérance)), sans formule recopiée ;
   - si l'étape `INTAKE_STOPS` est absente, `stopLimits` vaut `null`. Les séances v8 relues avec `parameters-v8.json` restent donc inchangées.
3. **Répartition partagée** : l'algorithme de pose des solides de `IntakeScheduler.placeUnits` (unité par unité, créneau le moins chargé, au plus près de la position régulière, tri par glucides décroissants puis identifiant) devient une fonction `internal` pure, par exemple `assignUnits(lines, slotCount, load): IntArray` (indice de créneau par unité). Elle est placée dans un fichier neutre de `:engine` (par exemple `composition/StopLoads.kt` : `schedule` dépend déjà de `composition`, l'inverse créerait un cycle). `placeUnits` l'appelle **sans changer de comportement** : les corpus v7 et v8 restent verts et le prouvent. `StopLoads.max(lines, stops)` en donne la plus forte charge par arrêt :
   - glucides = solides posés par `assignUnits` + boissons sucrées ÷ `stops` ;
   - eau = eau des boissons ÷ `stops`. En natation, `windowsApplyToAllIntakes` est vrai : eau plate et boissons sucrées vont sur les mêmes créneaux. On garde une contrainte : `stopLimits` défini ⇒ `windowsApplyToAllIntakes` du sport vrai. Elle est vérifiée dans le `init` de `SportRules` ou par un test.
4. **`PlanComposer`** : le prédicat `caps()` de `PlanRun` (commun à `waterStepCaps`, `carbStepCaps` et `sodiumStepCaps`) ajoute un contrôle. Si `targets.stopLimits` est défini, le plan **avec** l'ajout doit vérifier `StopLoads.max(...)` ≤ seuils (+ EPSILON). Si `stopLimits` vaut `null`, le contrôle n'est pas appelé (retour immédiat `true`). Si `stops ≤ 0` (paramètres de test seulement, CA4 du 119), aucun ajout de glucides ni d'eau n'est permis (cibles déjà à 0). `evaluate` ne change pas : un plan édité à la main est signalé par `LARGE_INTAKE` dans l'échéancier, comme aujourd'hui.
5. **`SessionTargets.of` (`:app`)** : le chemin `SAVED` reconstruit `CompositionTargets` à la main. Il reprend `recalculated.stopLimits` avec la même condition que `sessionCap` (paramètres lisibles). Sinon, une séance v9 dont les cibles enregistrées diffèrent perdrait la contrainte. Pour `SAVED_CARBS_ONLY`, `stopLimits` vaut `null`, sans changement.
6. Aucun nouveau champ dans `CompositionParameters` ni dans `ScheduleParameters`. Le JSON des paramètres v9 et `parameters-v8.json` restent inchangés.

### Effet sur vélo, course, trail : **nul, par construction et par test**
`stopLimits` vaut `null` (pas d'étape `INTAKE_STOPS`, plafonds `null` dans les règles communes), donc le contrôle ajouté n'est jamais évalué. La pose des solides de l'échéancier est extraite sans changement. Preuves : corpus v7 vert, `GoldenCorpusV8Test` vert sans régénération, et cas à terre du v9 régénéré égaux à ceux du v8 (CA8 du 119, inchangé).

### Corpus v9 : **régénérer, pas de v10**
Le corpus `golden/engine-v9/` n'existe que sur cette branche locale, et rien n'est publié, poussé ni fusionné. Le corriger reste dans le périmètre de la v9 : la v9 n'a jamais été livrée et aucune séance n'est enregistrée avec elle. ADR 006 incrémente la version pour figer ce qui a pu être enregistré (même raisonnement que « `ENGINE_VERSION` reste 1, aucune séance encore enregistrée »). Aucun nouveau paramètre par défaut n'est ajouté ici. Procédure :
- générer **une fois** sur le commit du correctif, par un nouveau commit sur la branche du 119 (ne pas réécrire `e39e97f`) ;
- mettre à jour le README v9 (commit de génération, nombre de cas, taille, SHA-256) et les constantes de `GoldenCorpusV9Test` ;
- garder le nombre de cas (3 224) : seules des sorties changent, ni les entrées ni les identifiants.
La QA joint au rapport la liste des cas du v9 dont la sortie change entre `e39e97f` et le nouveau corpus. Tous doivent être des cas de natation avec ravitaillement et prises permises (famille `swim-intake-cap` et cas de natation hérités du v8), et seuls le plan proposé, l'évaluation et l'échéancier y changent. Le calcul de la séance et les étapes restent identiques.

### Critères d'acceptation à ajouter au 119 (CA6 reformulé + CA6 bis à CA6 quater)
- **CA6** (inchangé sur le fond) : `KNOWN_LARGE_INTAKES` est **supprimé**. `SwimmingStopLoadTableTest` affirme, sur **toutes** les lignes à 30 min, aucune prise au-delà de 66 g / 330 mL et pas de `LARGE_INTAKE`. 2 h 10 Seuil et Course à 22 °C : plan dans la zone des glucides (ou en dessous) et plus grosse prise ≤ 66 g.
- **CA6 bis — Invariant (test de propriété `:engine`)** : natation en eau libre avec ravitaillement, durées de 91 à 300 min (pas de 1 min), Tempo, Seuil et Course, eau à 22 et 30 °C, intestin entraîné oui/non. Le test utilise les favoris du corpus **et** au moins 3 jeux de favoris tirés au hasard avec une graine fixe : gels de 20 à 30 g, barres de 30 à 50 g, un solide de 70 g (jamais proposé), boissons de 500 et 750 mL de 0 à 60 g, avec et sans limites de stock. Le plan proposé, posé par `IntakeScheduler(scheduleFor(SWIMMING))` à l'intervalle du sport, n'a **aucun** `LARGE_INTAKE`.
- **CA6 ter — Cohérence composition / échéancier** : pour ces mêmes plans, `StopLoads.max` est **égal** à la plus forte prise (glucides, eau) de l'échéancier à l'intervalle du sport. Ce test garantit que les deux utilisent la même répartition.
- **CA6 quater — Neutralité** : avec `stopLimits = null`, `proposePlan` rend exactement le plan d'avant le correctif. On le vérifie par les corpus : v7 vert, v8 vert sans régénération, cas à terre du v9 égaux au v8. On ajoute un test unitaire qui compare, sur un jeu de cibles à terre, le plan avec et sans la nouvelle signature. Test d'`init` (ou test dédié) : `stopLimits` est défini seulement si `windowsApplyToAllIntakes` est vrai.
- **CA6 quinquies — Séance relue** : séance de natation enregistrée en v8 : `stopLimits` vaut `null`, plan proposé inchangé (complète CA9). Séance v9 en chemin `SAVED` : `stopLimits` est repris (test `SessionTargets`).
- **CA10** complété : corpus v9 régénéré une fois sur le commit du correctif (README, taille, SHA-256 mis à jour), `GoldenCorpusV9Test` vert, plus un nouveau test sur le corpus : aucun cas v9 **sans** `scheduleIntervalMinutes` (donc à l'intervalle du sport) n'a `LARGE_INTAKE` dans son échéancier attendu. Les cas à intervalle imposé (35, 40 et 45 min) le gardent, c'est voulu (D1.2).
- **Contre-épreuve 8** : on retire le contrôle par arrêt de `caps()`. Résultat attendu : CA6, CA6 bis et le test du corpus v9 deviennent rouges, avec 2 h 10 Seuil et Course à 22 °C cités.

### Documentation
- `docs/architecture.md` § 6.5 (composition) : une phrase pour la règle « limite par arrêt, natation, même répartition que l'échéancier ».
- `EngineInfo.kt` (ligne v9) : ajouter « la proposition ne dépasse pas le seuil d'alerte par arrêt ».
- `docs/tests.md` § 134 : nouveaux tests, liste des cas changés.
- README v9.
- ADR : aucune nouvelle. Le choix découle de D1 et de l'avis du PO (Q2, Q3) ; il est consigné ici et dans la fiche 119.

## Décision du PO sur la limite de composition (09/12/2026)
**Limite de composition par arrêt = plafond strict : 60 g de glucides et 300 mL** (plafond sans tolérance). Le seuil d'alerte à 66 g / 330 mL reste réservé à l'avertissement `LARGE_INTAKE` de l'échéancier (plan modifié à la main, intervalle imposé). Ma réponse Q3 parlait de ce seuil d'alerte, pas d'une marge accordée à la composition : la règle de l'avis (« ne jamais arrondir au-dessus du plafond ») prime.
1. **Sécurité digestive** : 60 g pris d'un coup, en faisant du surplace, est déjà un choix du projet prudent mais non validé [P] (les repères publiés sont donnés par heure, pour un apport réparti [F], Jeukendrup 2014). L'appli ne doit pas consommer d'elle-même la marge qui sert à absorber les écarts du sportif (R5).
2. **Cohérence avec T3** : le résultat affiche « Au plus 60 g de glucides et 300 mL à boire par arrêt ». Un plan proposé à 65 g par arrêt contredirait ce texte sur l'écran Horaires et ferait perdre confiance dans la consigne.
3. **Perte acceptable** : au pire, un arrêt reçoit une unité de moins (par exemple 2 h 10, 2 arrêts : 50 g par arrêt au lieu de 65 g, soit environ 100 g sur la séance, ≈ 46 g/h). C'est dans la fourchette de 30 à 60 g/h pour 1 à 2 h 30 [F] (Thomas, Erdman, Burke 2016), et la collation d'avant (084) couvre les 45 premières minutes ; `CARB_TARGET_NOT_REACHED` le montre déjà.

Effet sur l'arbitrage : seule la valeur de la limite change (`StopLimits` = plafond, sans `inRangeTolerance`) ; la structure, CA6 ter, CA6 quater et CA6 quinquies restent valables. **CA6 et CA6 bis** se lisent : aucune prise du plan proposé au-delà de 60 g / 300 mL à l'intervalle du sport (donc aucun `LARGE_INTAKE`). Le porteur garde la décision finale.

## Correction (09/12/2026, développeur du 119)
Conforme à l'arbitrage, avec la limite décidée par le PO (plafond strict 60 g / 300 mL, sans tolérance).
- **Moteur** : `CompositionTargets.stopLimits` (`StopLimits(stops, maxCarbsGrams, maxWaterMl)`), rempli seulement par `SessionResult.compositionTargets()` (arrêts = étape `INTAKE_STOPS`, limites = `SportRules.maxCarbsPerIntakeGrams` / `maxWaterPerIntakeMl`, sans formule) ; `composition/StopLoads.kt` (`carbSolids`, `assignUnits`, `max`) : pose des solides extraite de `IntakeScheduler.placeUnits` sans changement (corpus v7 et v8 verts sans régénération) ; contrôle dans `caps()` de `PlanComposer` (`withinStopLimits`, retour immédiat sans limite, pastilles non contrôlées, 0 arrêt ⇒ aucun glucide ni eau). `SportRules.init` : plafond par prise ⇒ `continuousHydration` faux.
- **Appli** : `SessionTargets.of`, chemin `SAVED` : limite du calcul refait reprise si les paramètres enregistrés sont lisibles ; `SAVED_CARBS_ONLY` : nulle.
- **Cas du bug** (favoris du corpus) : 2 h 10 Seuil et Course à 22 °C ⇒ 4 gels + ½ boisson glucidique + ½ eau (115 g, dans la zone), prises de **57,5 g** · 250 mL à 60 et 90 min, plus de `LARGE_INTAKE` (raison `SODIUM_TARGET_NOT_REACHED`, existante). Avec les produits intégrés de l'appli (gel, barre, boisson 500 mL à 60 g/L, sel) : 2 barres + 1 bidon + 2 pastilles, **55 g** par arrêt (captures `119-horaires-2h10-seuil-*`, `119-carte-accompagnateur-2h10-seuil-*`).
- **Tableau à 30 min** (`SwimmingStopLoadTableTest`) : plus grosse prise ≤ 57,5 g et ≤ 250 mL sur toutes les lignes ; `KNOWN_LARGE_INTAKES` supprimé.
- **Corpus v9** régénéré une fois (`e6dc709`, généré sur `2a872d7`) : 3 224 cas, SHA-256 `5a586c9d…736b0` ; **41 cas** changent, tous de natation avec ravitaillement, seulement dans `plan` : `swim-reference-0012`, `swim-random-0033`, `swim-intake-cap` 49 à 60, 79 à 82, 85 à 90, 93, 94, 103, 104, 107, 108, 115, 116, 118 à 120, 127, 128, 131, 132, 140, 144. Les 7 cas qui avaient `LARGE_INTAKE` à l'intervalle du sport (`swim-random-0033`, `swim-intake-cap` 81, 82, 89, 90, 93, 94) ne l'ont plus.
- **Contre-épreuve 8** (contrôle retiré de `caps()`, rejouée puis annulée) : `StopLimitsTest` rouge (« 9864 écarts, dont : 93 min, THRESHOLD, 22.0 °C, … prise de 62.0 g / 250.0 mL » ; 0 arrêt : « expected 0.0 but was 150.0 » ; cas 2 h 10 : « THRESHOLD ==> expected true ») ; `SwimmingStopLoadTableTest` rouge (« CA6 (BUG-209) expected:<[]> », lignes dont `Row(minutes=130, level=THRESHOLD, waterCelsius=22.0, … maxCarbs=80.0` et `RACE … maxCarbs=80.0`) ; `GoldenCorpusV9Test` rouge (« 802 écart(s), famille swim-intake-cap=39, swim-reference=1, swim-random=1 »). Le test « aucun `LARGE_INTAKE` à l'intervalle du sport » lit le corpus attendu : il reste vert sur le nouveau fichier et aurait été rouge sur celui de `e39e97f` (7 cas).

## Revue + QA (09/12/2026)
**Verdict : vert — bug fermé** (CA6 du 119 coché et vérifié).
- **Limite** : décision du PO appliquée (plafond strict 60 g / 300 mL dans `StopLimits`, lu dans `SportRules`, sans formule recopiée) ; 66 / 330 réservé à `LARGE_INTAKE` (`scheduleFor`). Conforme à l'arbitrage : `CompositionTargets.stopLimits` rempli seulement par `compositionTargets()` (étape `INTAKE_STOPS`) et par `SessionTargets.of` (chemin `SAVED`, paramètres lisibles) ; contrôle dans `caps()` (étapes eau, glucides, sodium et essais) ; `evaluate` inchangé ; aucun champ ajouté à `CompositionParameters` / `ScheduleParameters` pour ce bug.
- **Répartition partagée** : `StopLoads.assignUnits` est l'ancien corps de `placeUnits`, déplacé sans changement ; boissons partagées à parts égales comme `spread` ; `isDrink` = eau > 0, donc l'eau des solides est toujours nulle (pas d'écart possible avec `ScheduledIntake.waterMl`). CA6 ter (`StopLimitsTest`) le confirme sur 10 080 plans.
- **Corpus** : régénéré une fois (`e6dc709`) ; script QA `e39e97f` ↔ `e6dc709` : 3 224 cas dans le même ordre, entrées identiques, **41** cas changés, tous de natation en eau libre avec ravitaillement, uniquement sous `plan` — liste identique à celle de la fiche.
- **Contre-épreuve 8** rejouée puis annulée : `StopLimitsTest` rouge (« 9864 écarts », « expected: <0.0> but was: <150.0> », « THRESHOLD ==> expected: <true> »), `SwimmingStopLoadTableTest` rouge (2 h 10 Seuil et Course 22 °C à `maxCarbs=80.0`), `GoldenCorpusV9Test` rouge (« 802 écart(s) », `swim-intake-cap=39, swim-reference=1, swim-random=1`).
- **Captures** `119-horaires-2h10-seuil-*` : 2 prises de 55 g · 250 mL · 200 mg, aucun avertissement. La carte accompagnateur du même plan montre un défaut de mise en page antérieur, ouvert en [BUG-210](BUG-210-carte-accompagnateur-ml-coupe-colonne-etroite.md).

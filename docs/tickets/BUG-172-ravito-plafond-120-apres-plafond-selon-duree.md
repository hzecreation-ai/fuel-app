# BUG-172 — Ravito : le contrôle « plus que le plafond conseillé » reste à 120 g/h alors que la cible vélo est plafonnée selon la durée

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revu, QA verte, à intégrer (constaté en revue + QA du ticket 097, PR #126 ; décisions du porteur du 02/12/2026 sur avis du PO)
- **Gravité** : mineure (aucune donnée fausse : la jauge glucides passe « au-dessus » ; seule l'alerte de plafond manque et son texte devient ambigu)
- **Lié à** : 097 (hypothèse 2 du développeur), 006 (RAV-2), `CompositionParameters.carbsSoftCapGramsPerHour`, `docs/tests.md` §83

## Constat
Depuis le 097 (moteur v7), la cible vélo est plafonnée selon la durée : 60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h dès 2 h 30 (120 g/h si l'intestin est entraîné). La composition du ravito (`PlanComposer`) garde, elle, un plafond unique de 120 g/h (`CompositionParameters.carbsSoftCapGramsPerHour`) :
- avertissement `PLANNED_CARBS_ABOVE_SOFT_CAP` (« Tu prévois plus de glucides que le plafond conseillé. ») seulement au-delà de 120 g/h ;
- borne des ajouts de la proposition automatique (`carbsCap`) à 120 g/h.

Avant le 097, les deux plafonds valaient 120 g/h : ce que la cible ne pouvait pas dépasser, le plan ne le dépassait pas sans alerte. Désormais, un plan peut dépasser nettement le plafond conseillé pour la durée sans que l'alerte apparaisse, alors que le message `CAPPED_AT_SOFT_CAP` parle du « plafond conseillé pour une sortie de cette durée » : l'utilisateur lit deux « plafonds conseillés » différents.

Même écart déjà présent (avant le 097) en course / trail : matrice ≤ 90 g/h, alerte du plan à 120 g/h.

## Étapes (reproduites par un test jetable au moteur)
1. Vélo, FTP 300 W, 1 h à IF 0,95 : cible 60 g/h (62,8 brut, `CAPPED_AT_SOFT_CAP`).
2. Ravito à la main : 4 gels de 25 g (100 g/h).
3. Ou favori unique de 70 g : la proposition automatique met 70 g (plus proche de 60 que 0).

## Attendu
Un plan au-dessus du plafond conseillé pour la durée (60 g/h ici) déclenche l'alerte « plus que le plafond conseillé » ; la proposition automatique ne le dépasse pas (ou l'annonce).

## Obtenu
- Plan à la main 100 g/h : `warnings = [GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT]`, jauge glucides `ABOVE` (ratio 1,67), **pas** de `PLANNED_CARBS_ABOVE_SOFT_CAP`.
- Proposition avec un favori de 70 g : 70 g/h, jauge `ABOVE`, raison `CARB_TARGET_NOT_REACHED`, pas d'alerte de plafond.
- La proposition automatique reste en pratique proche de la cible (un ajout de plus n'est fait que s'il rapproche de la cible) : le dépassement est borné à moins d'une unité ; le cas net est le plan modifié à la main.

## Recommandation (QA)
Faire porter le plafond de la séance par les cibles de composition : par exemple `CompositionTargets.carbsSoftCapGramsPerHour: Double? = null` rempli avec l'étape `SOFT_CAP` du calcul (vélo : `softCapAt(durée, intestin)` ; course : 90 g/h), et utiliser `min(parameters.carbsSoftCapGramsPerHour, ce plafond)` pour l'alerte `PLANNED_CARBS_ABOVE_SOFT_CAP` et pour `carbsCap`. À trancher :
- métier (PO) : l'alerte doit-elle suivre le plafond de la durée (cohérence du message) ou rester une borne absolue de sécurité à 120 g/h (principe « prescrire, pas contrôler ») ;
- reproductibilité : les séances enregistrées recomposent leur plan avec leurs paramètres ; l'ajout d'un champ facultatif aux cibles ne change pas leur résultat si l'absence vaut « pas de plafond de séance ». Changement de comportement du ravito ⇒ `ENGINE_VERSION` à revoir avec l'architecte.

Correction non triviale (moteur de composition, cibles, appelants dans `:app`) : non faite en QA.

## Décision du porteur (02/12/2026, sur avis du PO)
- L'alerte `PLANNED_CARBS_ABOVE_SOFT_CAP` suit le plafond de la séance : glucides prévus > min(120, plafond de la séance) × 1,10. Plafond de la séance : `softCapAt(durée, intestin)` à vélo avec puissance ; 90 g/h en course, trail et vélo sans capteur.
- La proposition automatique n'est pas bridée (comportement inchangé) ; si elle dépasse le seuil, la même alerte s'affiche.
- Une séance enregistrée avant (sans plafond de séance) garde l'alerte à 120 g/h.
- Texte de l'alerte avec les valeurs ; texte « plafonné » en 4 variantes ; courbe « intestin entraîné » corrigée (voir fiche 097, « Suite »).

## Réalisation (développeur, 02/12/2026)

Branche `fix/BUG-172-plafond-seance` (base `integration/vague1`). `ENGINE_VERSION` reste 7 (v7 non publiée).

### Fait
- **Moteur, composition** : `CompositionTargets.sessionCarbsSoftCapGramsPerHour: Double? = null`. Fourni, `PlanComposer.evaluate` lève `PLANNED_CARBS_ABOVE_SOFT_CAP` au-delà de min(`carbsSoftCapGramsPerHour`, plafond) × (1 + `inRangeTolerance`) (10 %) ; `null` : au-delà de 120 g/h comme avant (sans marge). Plafond non fini ou ≤ 0 ⇒ `TARGET_CARBS_OUT_OF_RANGE`. `PlanEvaluation.carbsSoftCapGramsPerHour` (défaut : celui des paramètres) expose le plafond retenu pour le texte. La proposition (`carbsCap`, `CARB_TARGET_ABOVE_SOFT_CAP`) est inchangée.
- **Moteur, vélo** : courbe « intestin entraîné » corrigée (fiche 097, « Suite ») ; KDoc (`EngineParameters`, `CyclingCarbCalculator`, `CyclingInput`, historique `EngineInfo`) et `engine/SOURCES.md`.
- **Appli, cibles** : `SessionTargets.of` remplit le plafond de la séance avec l'étape `SOFT_CAP` du calcul refait (vélo avec puissance : selon la durée et l'intestin ; course, trail, vélo sans capteur : 90 g/h), seulement si les paramètres enregistrés sont lisibles et que `engineVersion ≥ 7` (`SESSION_SOFT_CAP_MIN_ENGINE_VERSION`). Séance v6, paramètres illisibles ou entrée illisible : `null` (seuil 120 g/h).
- **Appli, textes** (`EngineTexts.kt`) : `WarningCode.planWarningText(resources, evaluation, p)` (ravito : liste des avertissements et dialogue de confirmation des dépassements) ; `SessionCalculation.cappedTextVariant()` / `cappedAtSoftCapText()` et `WarningCode.text(resources, calculation)` (écran Résultat). Valeurs lues dans le moteur, arrondies à l'unité, espace insécable avant « g/h ».

### Libellés (tutoiement, `strings_engine.xml`)
- `engine_warning_planned_carbs_above_soft_cap` : « Ton ravito prévoit {X} g/h, au-dessus du plafond conseillé pour cette sortie ({P} g/h). Au-delà, ton intestin risque de ne pas suivre. Si c'est voulu, teste d'abord ces quantités à l'entraînement. »
- `engine_warning_capped_at_soft_cap_short_effort` (A), `engine_warning_capped_at_soft_cap` (B, aussi texte de repli hors séance), `engine_warning_capped_at_soft_cap_trained_gut` (C), `engine_warning_capped_at_soft_cap_running` (D) : textes exacts de la décision, « {P} g/h » = étape « Plafond » du calcul.

### Hypothèses (cas non décrits par la décision)
1. Vélo **sans capteur** : la case n'a pas d'effet ⇒ variante A. Avec la matrice par défaut (≤ 90 g/h) la cible n'est jamais plafonnée : texte en pratique jamais affiché.
2. Vélo avec puissance dont la case ne change rien **et** dont le plafond est déjà le plafond absolu (séance v6 relue, plafond fixe 120 g/h) ⇒ variante C (« même avec un intestin entraîné »), et non A (« effort court », faux pour 5 h). Règle : A si la case ne change rien et plafond de la durée < plafond absolu ; sinon C si case cochée ou case sans effet ; sinon B.
3. La marge de 10 % est `CompositionParameters.inRangeTolerance` (zone « dans la cible » des jauges) : aucun nouveau paramètre, donc pas de nouvelle valeur par défaut versionnée.
4. Conséquence de la formule littérale : avec l'intestin entraîné au-delà de 2 h 30 (plafond 120), l'alerte part à 132 g/h (et non plus 120). Le seuil des séances v6 reste 120 g/h strict. **À confirmer par le PO.**
5. Repli des textes sans séance ni plan (non affiché par l'appli, sert à `EngineStringsTest`) : valeurs du plafond absolu.

### Tests
- Nouveaux : `engine/…/composition/SessionCarbsSoftCapTest.kt` (8 : CA vélo 1 h 100 / 65 g/h, limite stricte à 66, course 5 h 110 g/h, seuil 120 sans plafond, plafond > 120 borné, jauges inchangées, proposition identique avec ou sans plafond sur une grille et alerte si elle dépasse, plafond invalide) ; `app/…/fueling/SessionCarbsSoftCapAppTest.kt` (12 : cibles vélo / course / vélo sans capteur / v6 / paramètres illisibles, texte exact de l'alerte, variantes A à D et hypothèses, autres avertissements inchangés, **200 % sur 360 dp : aucun mot coupé, rien de tronqué ni de débordant** pour les 5 textes dans un `InfoBlock`).
- Modifiés : `ResultScreenTest.warningNode` et `ResultScreenQaTest` (« health warnings keep their engine text ») : le texte « plafonné » dépend désormais de la séance, comparé avec `code.text(resources, calc)`, tests du 097 listés dans sa fiche. Aucun test retiré.

### Comment tester
1. `./gradlew :engine:test --tests "*SessionCarbsSoftCap*" --tests "*SoftCapByDuration*"` et `./gradlew :app:testDebugUnitTest --tests "*SessionCarbsSoftCapAppTest*"`.
2. Appli : profil FTP 300 W. Séance vélo 1 h à IF 0,95 ⇒ 60 g/h, texte A. Composer le ravito à la main avec 4 gels de 25 g ⇒ « Ton ravito prévoit 100 g/h, … (60 g/h) … » dans les avertissements et au dialogue d'enregistrement ; 65 g/h ⇒ pas d'alerte.
3. Vélo 3 h IF 0,76 ⇒ 90 g/h, texte B ; cocher « Intestin entraîné » ; vélo 2 h IF 0,95 ⇒ 96 g/h, texte C. Course 5 h niveau course, ravito à 110 g/h ⇒ alerte avec 90 g/h.
4. Séance enregistrée avant la v7 (si disponible) : alerte du plan seulement au-delà de 120 g/h.

### Hors périmètre signalé
- `docs/decisions/006-moteur-de-calcul-isole.md` (signature de `CompositionTargets`, ligne 60) et `docs/architecture.md` §6.1 (ligne du plafond entraîné, toujours juste mais sans le détail de la courbe) non modifiés : à mettre à jour par l'architecte si souhaité.

## Revue + QA (02/12/2026)

Tête relue : `f0b699a` (PR #128, vers `integration/vague1`). Détail : `docs/tests.md` §85.

**Verdict : favorable.** Aucun bug.
- Courbe entraînée conforme (droite 60 → 120 entre 1 h 15 et 2 h 30, ≥ défaut, monotone), `ENGINE_VERSION` 7, séances v6 inchangées.
- Alerte : seuil min(120, plafond de la séance) × 1,10 ; les 4 cas d'acceptation passent ; proposition automatique identique ; séance v6 → 120 g/h stricts.
- Hypothèses du développeur : 1 (A pour vélo sans capteur) acceptée, texte en pratique jamais affiché ; 2 (C pour une séance v6 relue) juste ; 3 (marge = `inRangeTolerance`) acceptée ; 4 (132 g/h avec intestin entraîné au-delà de 2 h 30) conforme à la règle du PO, gardée, à rappeler à la recette ; 5 acceptée.
- Corrigé en QA (documentation) : ADR 006 (signature de `CompositionTargets`) et `docs/architecture.md` §6.1.
- Tests ajoutés : `app/…/fueling/SessionCarbsSoftCapQaTest.kt` (7 : seuils limites 132 / 79,2 / 73,3 et arrondi « 67 g/h », plafond conservé pour des cibles SAVED, droite minute par minute, écran réel avec alerte sous le plan et dans la confirmation à 200 %, variantes et alerte à 200 % en rendu natif).
- À vérifier sur le téléphone : voir §85.2.

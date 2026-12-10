# Ticket 096 — Énergie d'une séance Intervals.icu : puissance moyenne déduite des blocs

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — décision du porteur (02/12/2026, P1) ; branche `feature/096-puissance-moyenne-blocs`
- **Taille** : S à M
- **Dépendances** : 018 / 022 (séances Intervals.icu), `WorkoutProfile` (lecture du `workout_doc`)

## Contexte
Source : étude métier du PO, `docs/revues/2026-12-02-etude-calcul-glucides.md`, §2.1 et P1.
Sans travail prévu (`joules`) fourni par Intervals.icu, le moteur part de l'IF et de la puissance **normalisée** (VI par défaut 1,0), ce qui gonfle l'énergie des séances fractionnées (+10 % sur la séance « Endurance + Strides 60min » du porteur : 575 kJ au lieu de 522 kJ). L'énergie doit partir de la puissance **moyenne**.

## User story
En tant que cycliste qui importe une séance structurée d'Intervals.icu, je veux que l'énergie soit calculée sur la puissance moyenne réelle des blocs, afin que ma cible ne soit pas gonflée par les fractions intenses.

## Critères d'acceptation
- [x] CA1 : séance dont les blocs ont une cible en % FTP ou en watts, sans `joules` ⇒ travail prévu = FTP × moyenne pondérée des % × durée (± 1 %) ; rampe = moyenne début/fin, plage = milieu. Passé au moteur par `plannedWorkJoules` (aucun changement du moteur ni de ses tables). Le détail du calcul affiche la puissance moyenne déduite (texte au tutoiement, designer) et l'hypothèse `PLANNED_WORK_USED`.
- [x] CA2 : cas de référence du porteur (60 min, FTP 210 W, IF 0,76, blocs donnant 145 W) ⇒ 26 g/h (± 1).
- [x] CA3 : moins de 90 % de la durée en cibles de puissance, bloc libre, écart de durée de plus de 5 % ou VI implicite hors [1,0 ; 1,3] ⇒ calcul actuel, sans message d'erreur.
- [x] CA4 : `joules` fourni par Intervals.icu ⇒ il prime sur la déduction.
- [x] CA5 : l'IF reste celui d'Intervals.icu (pas de NP recalculée depuis les blocs).
- [x] CA6 : tests sur fixtures (rampe, plage, répétitions imbriquées, cible en watts, cible en zone/FC → repli).

## Notes
- Vérifier sur un vrai appel si Intervals.icu remplit `joules` pour une séance planifiée (vide pour la séance du porteur).
- Conditions de validité (90 %, ± 5 %, VI 1,0–1,3) : choix du projet, à confirmer par l'architecte.
- L'IF 0,76 et 1 h donnent désormais 26 g/h (contre 29) : écart assumé avec Bike Fuel (décision du porteur).

## Réalisation (développeur, 02/12/2026)

### Ce qui a été fait
- `:network` — nouveau `WorkoutAveragePower` (pur) : à partir du `workout_doc`, fraction de la FTP
  `Σ(% FTP × durée) / Σ durées des blocs à cible de puissance` (rampe : moyenne début/fin ; plage : milieu ;
  répétitions imbriquées multipliées, sans dépliage ; watts ramenés en % de `icu_ftp`). Renvoie `null` (calcul actuel,
  sans erreur) si : bloc libre, bloc donné en distance, moins de 90 % de la durée en cible `%ftp`/watts (zone de
  puissance, FC, allure ne comptent pas), durée des blocs à plus de 5 % de `moving_time`, ou VI implicite
  (IF Intervals.icu / fraction) hors [1,0 ; 1,3]. `PlannedWorkout.blocksPowerFraction` (vélo seulement) le porte.
- `:app` — `PlannedWorkout.blocksAveragePowerWatts(profile)` = FTP du profil × fraction ; `toPrefill` met
  `plannedWorkJoules = joules ?: Pmoy × durée` (CA4 : `joules` prime) et `blocksAveragePowerWatts`. Le travail passe au
  moteur par `plannedWorkJoules` (hypothèse `PLANNED_WORK_USED`) ; **moteur et tables inchangés**, pas de NP
  recalculée (CA5).
- `blocksAveragePowerWatts` suit `plannedWorkJoules` : `SessionPrefill`, `SessionForm` (effacé avec lui si durée ou
  intensité changent, BUG-024), `SessionRequest` (champ facultatif à la fin, `inputsJson` des séances existantes
  relisible), `SessionEditing` (édition d'une séance enregistrée).
- Détail du calcul : `ResultScreenModel.detailRows` insère la ligne « Puissance moyenne déduite des blocs de ta
  séance — 146 W » juste avant « Travail par heure, d'après le travail prévu de la séance ».

### Comment tester
- `./gradlew :network:testDebugUnitTest --tests '*WorkoutAveragePowerTest*' :app:testDebugUnitTest --tests '*BlocksAveragePowerTest*'`
- Fixture `network/src/test/resources/intervals/events_blocks_power.json` (construite d'après le format
  `workout_doc` décrit par Intervals.icu : `steps`, `reps`, `ramp`, `warmup`/`cooldown`, cibles `%ftp`/`w`/`%lthr`,
  champs annexes `_power`, `zoneTimes` ignorés) : séance de référence, variante avec `joules`, cible en watts,
  cible au cardio.
- Cas de référence (CA2) : « Endurance + Strides 60min » (échauffement en rampe 50→70 %, 20 min à 70–80 %,
  4 × (30 s à 120 % / 1 min à 55 %), 14 min à 70–80 %, retour au calme 65→45 %) ⇒ 69,33 % FTP = 145,6 W à 210 W,
  VI implicite 1,10, 524 kJ/h ⇒ **25,9 g/h** (contre 575 kJ/h et ≈ 28,5 g/h sans les blocs).
- À la main : séance Intervals.icu structurée en % FTP sans `joules` → résultat → « Détail du calcul » : la ligne
  de puissance moyenne déduite apparaît avec l'hypothèse « travail prévu » ; celle du VI par défaut disparaît.
- Build complet vert : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test
  :network:testDebugUnitTest :app:assembleDebug` (2 585 tests, 0 échec).

### Hypothèses
- FTP : la fraction est calculée dans le repère d'Intervals.icu (`%ftp`, watts / `icu_ftp`), puis multipliée par la
  **FTP du profil**, celle de la NP du moteur (NP = IF × FTP) : le VI implicite reste celui vérifié sur les blocs et le
  contrôle de cohérence du moteur ne se déclenche pas si les deux FTP diffèrent.
- Les ≤ 10 % de durée sans cible de puissance sont supposés à la même puissance moyenne que les blocs ciblés.
- Cible en watts sans `icu_ftp` : non comptée comme puissance (repli probable par la règle des 90 %).
- Bornes du VI incluses (marge d'arrondi de 1e-6) : une séance à puissance constante (VI 1,0) est acceptée.
- Conditions de validité (90 %, ± 5 %, VI 1,0–1,3) : valeurs de l'étude, **à confirmer par l'architecte**
  (constantes dans `WorkoutAveragePower`).

### Libellés (au tutoiement, à relire par le designer)
- `detail_blocks_average_power` (`res/values/strings_detail_blocks.xml`) : « Puissance moyenne déduite des blocs de
  ta séance » ; valeur via `engine_unit_watts` existant (« %1$s W », espace simple comme les autres étapes en watts).
- Non modifié : l'hypothèse `PLANNED_WORK_USED` dit « Le travail par heure vient du travail prévu de la séance, pas de
  la puissance moyenne. » ; avec la déduction, la fin peut prêter à confusion (à revoir par le designer si besoin).

### Tests
- Ajoutés : `WorkoutAveragePowerTest` (`:network`, 17 cas : référence, `joules`, watts, FC, rampe, plage, répétitions
  imbriquées, zone, bloc libre, distance, 90 %, ± 5 %, VI, document illisible, sport autre que vélo),
  `BlocksAveragePowerTest` (`:app`, de la réponse Intervals.icu au résultat moteur et aux lignes du détail).
- Aucun test existant modifié ni retiré.

### Hors périmètre / à signaler
- `docs/architecture.md` (§ énergie, l. 181) et l'ADR 004 (table des champs, ligne `joules`) ne mentionnent pas la
  déduction par les blocs : mise à jour à faire par l'architecte.
- Note du ticket non traitée (pas de clé) : vérifier sur un vrai appel si Intervals.icu remplit `joules` pour une
  séance planifiée.

## Revue + QA (02/12/2026)

**Verdict : favorable, sans bug.** Tête relue `a613fe4` ; détail des cas : `docs/tests.md` §82.

### Revue
- Périmètre respecté : `:network` (`WorkoutAveragePower`, champ `blocksPowerFraction`), `:app` (prefill, formulaire, requête, édition, détail). Moteur, tables et `ENGINE_VERSION` inchangés : le travail déduit passe par `plannedWorkJoules` (étude §2.1).
- Calcul conforme : rampe = moyenne, plage = milieu, répétitions imbriquées multipliées (bornes 50 reps, profondeur 4, 5 000 visites comme le mini-graphique), watts / `icu_ftp`. Cas de référence : 25,9 g/h.
- Replis : chaque cas (bloc libre, distance, < 90 %, ± 5 %, VI hors bornes, zone, document illisible ou vide) donne **exactement** le calcul d'avant (vérifié champ par champ).
- Hypothèse FTP (fraction dans le repère Intervals.icu × FTP du profil) : **juste**. L'IF d'Intervals.icu est lui aussi relatif à `icu_ftp` et le moteur fait NP = IF × FTP du profil ; appliquer la même FTP à Pmoy garde le VI implicite des blocs. Des watts absolus donneraient un VI incohérent (ex. `icu_ftp` 250, profil 210 : 173 W de Pmoy pour 160 W de NP, VI < 1). Conséquence assumée : si les deux FTP diffèrent, la puissance affichée ne correspond pas aux watts d'Intervals.icu (comme la NP aujourd'hui).
- Données existantes : champ facultatif en fin de `SessionRequest` ; un `inputsJson` d'avant 096 se relit à l'identique ; `SessionForm` sérialisé (état sauvegardé) suit. `dropStalePlannedWork` efface bien le nouveau champ (durée ou IF modifiés), testé par le ViewModel.
- Seuils 90 % / ± 5 % / VI 1,0–1,3 : avis dans `docs/tests.md` §82.1 (non modifiés ; borne basse sans effet pratique, borne haute prudente).

### Corrigé en QA
- Hypothèse `PLANNED_WORK_USED` : « … pas de la puissance moyenne » devenait faux avec les blocs ⇒ « Le travail par heure vient du travail prévu de ta séance, pas de l'IF et d'un VI par défaut. » (à relire par le designer avec le libellé de la nouvelle ligne).
- `docs/architecture.md` §6.1 et ADR 004 (ligne `joules`) : déduction par les blocs décrite.

### Tests ajoutés
- `BlocksAveragePowerQaTest` (8) : replis identiques, FTP différentes, borne VI 1,3, ViewModel (BUG-024, heure gardée), séance enregistrée et édition, `inputsJson` ancien, `joules` prioritaire.
- `BlocksAveragePowerDetailQaTest` (3) : ligne du détail à 200 % sur 360 dp (clair, sombre) et 100 %, rendu natif.

### Reste à vérifier sur le S25
- Vraie séance du porteur (≈ 26 g/h, ligne du détail) et présence de `joules` sur une séance planifiée réelle.

Build complet vert : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` (2 596 tests, 0 échec).

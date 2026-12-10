# Ticket 098 — Vélo sans capteur : seuils IF → niveau ressenti, cohérence avec la course

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : S (code) + étude PO

## Contexte
Source : étude métier du PO, `docs/revues/2026-12-02-etude-calcul-glucides.md`, §4.
Une séance vélo d'Intervals.icu sans FTP au profil est convertie en niveau ressenti : `PlannedWorkoutMapper.levelOf` classe IF 0,76 en « Facile » (seuil < 0,80). La même séance donne alors 15 g/h au lieu de 28 g/h avec FTP (facteur 2 à 1 h). CAL-2 CA4 demande que cet écart soit documenté ; il ne l'est pas.

## Piste du PO
Seuils proposés : < 0,65 très facile, < 0,75 facile, < 0,85 tempo, < 0,95 seuil (choix du projet, à valider avec D1 course, encore en attente, y compris son point ouvert 1 h 30–2 h).

## Critères d'acceptation (à préciser)
- [ ] Seuils validés par le porteur et documentés (CAL-2 CA4).
- [ ] Écart vélo avec / sans capteur réduit pour une même séance, testé.

## Proposition du PO (03/12/2026)

### 0. Où en est D1 course : elle est déjà tranchée
- `docs/architecture.md` (tableau des décisions, D1) et la fiche 004 (« Validation du porteur (28/11/2026) ») disent :
  matrice course / trail, correspondance niveau → indice (2 / 3 / 5 / 7 / 8) et plafond 90 g/h **validés tels quels
  par le porteur le 28/11/2026**. L'hypothèse 1 de la fiche 004, validée telle quelle, contenait le point
  1 h 30–2 h (Tempo, Seuil, Course à 35–60 g/h, au-dessus de Jeukendrup 2014). Il est donc **fermé par statu quo**.
- Plusieurs documents disent encore « D1 course en attente » : `engine/SOURCES.md` (titre CAL-2 et « Écart entre
  sources »), fiche 004 (ligne CAL-2 CA3, tableau QA), `docs/tests.md` (§ 3 et liste des points non testables),
  KDoc de `PerceivedEffortParameters` / `DEFAULT_MATRIX`, ADR 004 (ligne `icu_training_load`), étude du 02/12 (§ 4).
  C'est un retard de documentation, pas une décision ouverte.
- **Conséquence** : le 098 ne dépend plus de D1 course. Il peut ne traiter que le **vélo**.

### 1. Seuils IF → niveau retenus (vélo seulement)

| IF de la séance (vélo, sans FTP au profil) | Niveau pré-rempli |
|---|---|
| < 0,60 | Très facile |
| 0,60 à < 0,75 | Facile |
| 0,75 à < 0,85 | Tempo |
| 0,85 à < 0,95 | Seuil |
| ≥ 0,95 | Course |

Justification :
- Ce ne sont pas de nouvelles valeurs. Ce sont les **milieux entre les points d'ancrage déjà utilisés par le moteur
  pour l'hydratation** (`HydrationParameters.DEFAULT_INDEX_BY_IF` : IF 0,50 → indice 2, 0,70 → 3, 0,80 → 5,
  0,90 → 7, 1,00 → 8). Une même séance donne alors à peu près le même indice d'intensité avec ou sans FTP, pour
  les glucides **et** pour l'eau. Choix du projet [INCERTAIN].
- Par rapport à ta piste (< 0,65), seul le premier seuil change (0,60). À 0,65, une sortie à IF 0,60 resterait en
  « Très facile » : 5 g/h à 1 h contre 17 g/h avec FTP (écart d'un facteur 3,4). À 0,60, elle passe en « Facile » :
  15 contre 17.
- « Au-delà » : ≥ 0,95 donne « Course ». Une séance d'une heure ou plus à IF ≥ 0,95 est une allure de compétition
  ou de contre-la-montre. La ligne Course de la matrice ne dépasse pas 80 g/h à 3 h, et reste donc sous le plafond.
- Les noms des niveaux suivent l'échelle de RPE (CR10). Ils ne recouvrent pas exactement les catégories d'IF par
  séance d'Allen & Coggan, *Training and Racing with a Power Meter* (ouvrage non relu, [INCERTAIN]), où 0,75–0,85
  correspond à une sortie d'endurance soutenue. Le critère retenu est une cible de glucides cohérente, pas le nom
  du niveau. Le niveau reste modifiable dans le formulaire.

**Effet en g/h**, d'après le code actuel (moteur v7). Avec FTP : FTP 210 W (cas de référence D2), VI 1,0, sans
travail prévu, intestin non entraîné, plafond selon la durée (097). Sans FTP : matrice `DEFAULT_MATRIX`. Chaque
case donne 1 h / 2 h / 3 h.

| IF | Avec FTP 210 W | Sans FTP, aujourd'hui (< 0,65 / 0,80 / 0,90 / 1,00) | Sans FTP, proposé (< 0,60 / 0,75 / 0,85 / 0,95) |
|---|---|---|---|
| 0,60 | 17 / 34 / 43 | Très facile : 5 / 20 / 30 | Facile : **15 / 35 / 45** |
| 0,70 | 24 / 48 / 60 | Facile : 15 / 35 / 45 | Facile : 15 / 35 / 45 (inchangé) |
| 0,76 | 28 / 57 / 71 | Facile : 15 / 35 / 45 | Tempo : **20 / 45 / 55** |
| 0,85 | 36 / 72 / 90 (90,4 plafonné) | Tempo : 20 / 45 / 55 | Seuil : **30 / 50 / 70** |
| 0,95 | 44 / 80 (88 plafonné) / 90 (110 plafonné) | Seuil : 30 / 50 / 70 | Course : **30 / 60 / 80** |

Lecture :
- À 1 h, le rapport sans FTP / avec FTP passe de 0,29–0,68 à 0,63–0,88. Le cas du porteur (IF 0,76) passe de
  15 à 20 g/h, contre 28 g/h avec FTP (26 g/h avec la puissance moyenne des blocs, 096).
- Sans FTP, la cible ne dépasse jamais celle avec FTP de plus de 2 g/h (0,60 à 2 h et 3 h : 35 contre 34, 45
  contre 43) et reste ≤ 80 g/h : **aucun risque digestif nouveau (R5)**.
- Il reste un écart de 15 à 35 % aux intensités moyennes et hautes. Il est **voulu**. Sans FTP, la puissance n'est
  pas connue et la matrice suit le consensus « petites quantités vers 1 h ; 30–60 g/h jusqu'à 2–2,5 h » (Jeukendrup
  2014 ; Thomas, Erdman & Burke 2016 [INCERTAIN]). Le calcul avec FTP part de la dépense mesurée et peut aller
  plus haut (étude du 02/12, § 4). C'est cet écart que CAL-2 CA4 demande de documenter.
- Effet sur l'eau et le sodium (même indice) : à IF 0,76, le facteur d'intensité de sudation passe de 0,75 (Facile)
  à 1,00 (Tempo), contre 0,90 avec FTP (indice 4,2). La cible d'eau monte d'environ un tiers, reste sous les
  plafonds existants (≤ 0,8 × perte) et se rapproche du calcul avec FTP.

### 2. Ce qui dépend de D1 course, et ce qui n'en dépend pas
- **Ne dépend pas de D1 course** (le 098 traite tout ceci) : seuils IF → niveau du **vélo** (`Sport.supportsPower`)
  importé sans FTP au profil, documentation de l'écart (CAL-2 CA4), alignement des mentions « D1 course en
  attente ».
- **Hors du 098** : course et trail importés d'Intervals.icu gardent les seuils actuels (< 0,65 / 0,80 / 0,90 /
  1,00). Leur IF (allure ou fréquence cardiaque, selon le réglage d'Intervals.icu) ne se lit pas comme un IF de
  puissance : une sortie facile à 0,78 de l'allure seuil passerait en Tempo. Le point 1 h 30–2 h de la matrice est
  fermé par la validation du 28/11. Il ne serait rouvert que sur demande du porteur, dans un ticket à part, et
  changerait alors la matrice et `ENGINE_VERSION`.
- Pour mémoire, sans le proposer ici : utiliser la FTP d'Intervals.icu (`icu_ftp`) quand le profil n'en a pas
  supprimerait l'écart. Cela change le périmètre (la FTP du profil fait foi) et relève d'une décision du porteur.

### 3. Critères d'acceptation finaux (remplacent ceux du haut une fois les questions tranchées)
- [x] **CA1** : séance **vélo** importée d'Intervals.icu (IF lu ou déduit de la charge), niveau pré-rempli selon le
  tableau du § 1. Tests aux bornes : 0,59 → Très facile ; 0,60 et 0,74 → Facile ; 0,75 et 0,84 → Tempo ; 0,85 et
  0,94 → Seuil ; 0,95 et 1,05 → Course.
- [x] **CA2** : **course, trail** et autres sports : seuils inchangés (< 0,65 / 0,80 / 0,90 / 1,00). Test de
  non-régression : course à IF 0,76 → Facile ; 0,85 → Tempo.
- [x] **CA3** : cas du porteur, vélo sans FTP au profil, 60 min, IF 0,76 : niveau pré-rempli « Tempo », cible
  **20 g/h** (aujourd'hui 15 g/h). Même séance avec FTP 210 W : inchangée (28 g/h, ou 26 g/h avec les blocs du
  096). Testé de bout en bout (pré-remplissage puis calcul).
- [x] **CA4** (CAL-2 CA4) : `engine/SOURCES.md`, section CAL-2, nouveau paragraphe « Vélo sans capteur importé
  d'Intervals.icu ». Il donne les seuils, leur origine (milieux de `DEFAULT_INDEX_BY_IF`, choix du projet
  [INCERTAIN]), le tableau d'effet du § 1 (IF 0,60 / 0,70 / 0,76 / 0,85 / 0,95 × 1 h / 2 h / 3 h, avec FTP 210 W et
  sans FTP) et la raison de l'écart restant (matrice du consensus contre dépense mesurée ; prudence sans puissance
  connue). Le KDoc de `PlannedWorkoutMapper` et l'ADR 004 (ligne `icu_training_load`, « seuils du mapper ») sont
  mis à jour dans le même sens ; la mention « hypothèse à valider avec D1 » est retirée.
- [x] **CA5** : **`ENGINE_VERSION` inchangé (7)**. Les seuils sont dans `:network`, pas dans `EngineParameters`
  (l'ADR 006 ne versionne que les valeurs par défaut du moteur). Matrice, tables et plafonds sont inchangés. Une
  séance enregistrée garde son niveau (instantané `intensityLevel`) : la rouvrir ne change ni le niveau ni la cible.
  Testé sur une séance enregistrée avant le changement.
- [x] **CA6** : eau et sodium. Vélo sans FTP, IF 0,76, 2 h, 25 °C : l'indice utilisé est 5 (Tempo) et la cible
  d'eau reste sous le plafond (≤ 0,8 × perte estimée). Testé.
- [x] **CA7** (si Q2 = oui) : les mentions « D1 course en attente » du § 0 sont remplacées par « validé tel quel par
  le porteur le 28/11/2026 (point 1 h 30–2 h conservé en l'état) » : `engine/SOURCES.md`, fiche 004, `docs/tests.md`,
  KDoc de `PerceivedEffortParameters`, étude du 02/12 (§ 4 et décision 5). Aucune valeur ne change.
- [ ] **CA8** : recette PO. Le niveau pré-rempli et l'aide « FTP nécessaire » restent compréhensibles. Le détail du
  calcul indique toujours l'estimation (`PERCEIVED_EFFORT_ESTIMATE`).
- Avant publication : relecture des seuils et de la matrice par un diététicien ou un médecin du sport (Q12, R5).
  Rien ne bloque le ticket : les valeurs restent dans le consensus.

### 4. Questions au porteur (fermées)
1. **Premier seuil vélo : 0,60 (recommandé) ou 0,65 (piste d'origine) ?** Avec 0,60, les quatre seuils sont les
   milieux de la table que le moteur utilise déjà pour l'eau, et une sortie à IF 0,60 donne 15 g/h à 1 h au lieu
   de 5 (17 g/h avec FTP). Les autres seuils (0,75 / 0,85 / 0,95) sont identiques dans les deux cas.
2. **Confirmes-tu que la validation du 28/11 (« telles quelles ») ferme D1 course, y compris le point 1 h 30–2 h
   (matrice inchangée), et que le 098 ne touche que le vélo ?** Recommandation : **oui**. La matrice est prudente
   (≤ 60 g/h à 2 h). Rouvrir ce point la ferait baisser sans bénéfice de santé démontré, et la course garde ses
   seuils actuels.

## Décisions du porteur (03/12/2026)
- Seuils vélo sans FTP : **premier seuil à 0,60** (recommandation du PO) : < 0,60 très facile, < 0,75 facile, < 0,85 tempo, < 0,95 seuil, sinon course.
- **D1 course close** (validation du 28/11 « telle quelle », point 1 h 30–2 h compris) : le 098 ne touche que le vélo ; les mentions « D1 course en attente » sont corrigées (CA7).

## Réalisation (03/12/2026)

Branche `feature/098-seuils-velo-sans-ftp`, créée depuis `origin/docs/decisions-vague3` (décisions du porteur).

### Fait
- **Mapper** (`network/.../intervals/PlannedWorkoutMapper.kt`) : `levelOf(intensityFactor, sport)` choisit ses seuils
  par caractéristique du catalogue (`Sport.supportsPower`, ADR 010, aucune comparaison à `Sport.CYCLING`) :
  `POWER_LEVEL_THRESHOLDS` (< 0,60 / 0,75 / 0,85 / 0,95) pour le vélo, `LEVEL_THRESHOLDS` inchangés
  (< 0,65 / 0,80 / 0,90 / 1,00) pour course, trail et sport inconnu. Vaut pour l'IF lu (`icu_intensity`) comme
  pour l'IF déduit de la charge. KDoc : origine des seuils (milieux de `DEFAULT_INDEX_BY_IF`, [INCERTAIN]).
- **`ENGINE_VERSION` reste 7** (CA5) : les seuils sont dans `:network`, aucune valeur de `EngineParameters` ne
  change (matrice, tables, plafonds identiques). Une séance enregistrée garde son niveau (`intensityLevel`, entrée
  figée `inputsJson`).
- **Documentation** (CA4, CA7) : `engine/SOURCES.md` (titre CAL-2, « Écart entre sources », nouveau paragraphe
  « Vélo sans capteur importé d'Intervals.icu » avec seuils, origine, tableau d'effet vérifié sur le code, écart
  restant, eau et sodium) ; ADR 004 (ligne `icu_training_load`) ; fiche 004 (CAL-2 CA3 cochée, titre des tables,
  tableau QA, lecture CAL-2 CA4) ; `docs/tests.md` (§ 3 en-tête et liste hors périmètre, aucune section créée) ;
  KDoc de `PerceivedEffortParameters` (statut et `DEFAULT_MATRIX`) ; étude du 02/12 (§ 4 et décisions 5, avec
  mention de mise à jour datée). Hors liste du PO, même nature : historique v1 du KDoc de `EngineInfo.kt`
  (« tables course en attente de validation » → validées le 28/11/2026). Aucune valeur modifiée.
- Le tableau d'effet en g/h du PO a été recalculé avec le moteur v7 (test jetable, non conservé) : valeurs
  identiques.

### Tests
- `network/.../intervals/PowerLevelThresholdsTest.kt` (nouveau) : bornes vélo (CA1 : 0,59 / 0,60 / 0,74 / 0,75 /
  0,84 / 0,85 / 0,94 / 0,95 / 1,05) ; autres sports et sport inconnu inchangés (CA2 : course 0,76 → Facile,
  0,85 → Tempo…) ; garde-fou « seuils = milieux de `HydrationParameters.DEFAULT_INDEX_BY_IF` » ; événements
  mappés (vélo/course, IF lu ou déduit de la charge).
- `app/.../feature/session/CyclingWithoutFtpLevelTest.kt` (nouveau, de bout en bout : réponse Intervals.icu
  factice → pré-remplissage → calcul) : CA3 (vélo sans FTP, 60 min, IF 0,76 → Tempo, 20 g/h, aide « FTP
  nécessaire » toujours due, hypothèse `PERCEIVED_EFFORT_ESTIMATE` présente ; avec FTP 210 W : 28 g/h) ; CA2
  (course IF 0,76 → Facile, 15 g/h) ; CA6 (2 h, 25 °C : indice 5, facteur de sudation 1,00, eau ≤ 0,8 × perte) ;
  CA5 (séance enregistrée en « Facile » avant le changement : niveau et 15 g/h conservés à la réouverture,
  `ENGINE_VERSION` = 7).
- Test modifié : `IntervalsClientTest` (`intensity is normalized…`) appelle `levelOf(…, Sport.RUNNING)` (nouvelle
  signature, mêmes attentes). Aucun test retiré.

### Comment tester
- `./gradlew :network:testDebugUnitTest --tests "*PowerLevelThresholdsTest" :app:testDebugUnitTest --tests "*CyclingWithoutFtpLevelTest"`.
- À la main : profil sans FTP, Intervals.icu connecté, séance vélo prévue à IF ≈ 0,76 → le formulaire s'ouvre en
  « Tempo », 20 g/h pour 1 h, aide « FTP nécessaire » affichée ; une séance de course au même IF reste en « Facile ».

### Hypothèses
- Sport inconnu (type Intervals.icu non pris en charge) : seuils de la course (le niveau n'y est qu'une proposition).
- Pour le vélo avec FTP au profil, le niveau calculé n'est pas utilisé (mode IF) ; seuls les profils sans FTP voient
  le changement.

### Reste
- CA8 (recette PO) et relecture professionnelle avant publication (Q12, R5).

### Build (03/12/2026)
- `spotlessCheck :app:lintDebug :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` :
  vert.
- `:app:testDebugUnitTest` : 1 997 tests, 1 échec **préexistant, hors 098** : `OfflineJourneyTest` (`full journey works
  offline…`, attente du texte `weather_error_network` dépassée, `OfflineJourneyTest.kt:209`). Il échoue de la même
  façon sur la base `origin/docs/decisions-vague3` sans les changements du 098 (vérifié). Aucun lien avec les seuils
  (profil avec FTP, saisie manuelle de l'IF, Intervals.icu hors ligne).

## Revue + QA (03/12/2026)

Une passe revue + QA sur `331b1f7` (diff contre `origin/docs/decisions-vague3`). Détail : `docs/tests.md` § 89 (Q-098-1 à 12).

**Revue** : périmètre conforme (mapper, tests, documentation) ; seuils choisis par `Sport.supportsPower` (ADR 010), sport inconnu ⇒ seuils de la course ; aucune valeur d'`EngineParameters` modifiée, `ENGINE_VERSION` 7 justifié (seuils dans `:network`, ADR 006), séance enregistrée relue à l'identique (instantané `intensityLevel`) ; corrections « D1 course en attente » en texte seulement (`EngineInfo.kt` compris : KDoc) ; test modifié (`IntervalsClientTest`) : nouvelle signature, mêmes attentes ; garde-fou « milieux de `DEFAULT_INDEX_BY_IF` » pertinent (ajout, retrait ou déplacement d'un point ⇒ échec).

**QA** : CA1 à CA7 vérifiés. Tableau d'effet du PO recalculé de bout en bout (30 cases conformes). Ajout `CyclingWithoutFtpLevelQaTest` (tableau du PO, bornes par les trois lectures de l'IF et tous les types vélo, grille IF 0,50–1,10 × 1–6 h).

**Recette PO (CA8)** : favorable. Le formulaire s'ouvre en « Tempo », modifiable ; le bandeau « FTP nécessaire pour l'IF Intervals — ou choisis un niveau d'intensité. » reste juste ; le détail garde « Sans capteur de puissance, la cible est une estimation… ». Les cibles restent dans le consensus et sous les plafonds.

**Bug** : BUG-177 (mineur, documentation) — `SOURCES.md` affirme que la cible sans FTP « ne dépasse jamais » celle avec FTP de plus de 2 g/h ; vrai de 1 h à 3 h, faux au-delà (IF 0,60–0,62 : jusqu'à 60 contre 53,9 g/h à 6 h, toujours ≤ 60 g/h). Formulation à reprendre par le PO ; ne bloque pas le ticket.

**Remarques** : mentions « D1 … en attente » hors de la liste du PO restantes (`tests.md` § 2 et § 5, KDoc `HydrationParameters`, fiche 018) — ménage de documentation à part.

**Verdict : favorable** (BUG-177 non bloquant). À vérifier sur le téléphone : § 89.2.

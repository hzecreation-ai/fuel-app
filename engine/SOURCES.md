# Sources du moteur de calcul (`:engine`)

Chaque valeur par défaut de `EngineParameters` cite sa source dans son KDoc ; ce fichier les regroupe.
Les formules sont réimplémentées à partir des publications ; aucun texte ni design de Bike Fuel n'est repris (R7).

## Vélo avec puissance (CAL-1, ticket 003, moteur v1)

### Méthode de base
- **Adam Pulford, CTS (Carmichael Training Systems)** — dimensionner l'apport glucidique à partir des kJ du
  capteur de puissance (kJ/h ≈ kcal/h), de la part glucidique selon l'intensité et d'une fraction à remplacer.
  - trainright.com, articles de CTS sur l'alimentation à l'effort (ex. https://trainright.com/is-high-carbohydrate-fueling-unhealthy/).
  - Podcast *The Time-Crunched Cyclist*, ép. 200 « How to Personalize Fueling and Training with Kilojoules »
    (https://buzzsprout.com/813266/episodes/15236385-episode-200-how-to-personalize-fueling-and-training-with-kilojoules) et « A Scalable Carb Fueling Plan Based on Effort »
    (https://trainright.buzzsprout.com/813266/episodes/19476517).
  - **[INCERTAIN]** les pourcentages exacts utilisés par Pulford n'ont pas été vérifiés : les tables du projet
    sont une calibration propre (ci-dessous), pas une reprise.

### kJ mécaniques ≈ kcal (`kcalPerMechanicalKj = 1,0`)
- Ettema G., Lorås H. W. (2009). Efficiency in cycling: a review. *Eur J Appl Physiol* 106:1-14 — rendement brut
  ≈ 20–25 %. Avec ≈ 24 % : 1 kJ mécanique ≈ 4,17 kJ métaboliques ≈ 1,0 kcal.

### 4 kcal par gramme de glucides (`kcalPerGramCarb = 4`)
- FAO (2003). *Food energy — methods of analysis and conversion factors*. Food and Nutrition Paper 77 (coefficients d'Atwater).

### Part glucidique selon l'IF (`DEFAULT_CARB_SHARE_BY_IF`)
- Brooks G. A., Mercier J. (1994). Balance of carbohydrate and lipid utilization during exercise: the
  "crossover" concept. *J Appl Physiol* 76:2253-2261.
- Romijn J. A. et al. (1993). Regulation of endogenous fat and carbohydrate metabolism in relation to exercise
  intensity and duration. *Am J Physiol* 265:E380-E391.
- van Loon L. J. C. et al. (2001). The effects of increasing exercise intensity on muscle fuel utilisation in
  humans. *J Physiol* 536:295-304.
- Paliers : calibration du projet (CAL-1 CA2), **validés par le porteur (D1 vélo, 25/11/2026)**.

### Facteur de remplacement selon la durée (`DEFAULT_REPLACEMENT_FACTOR_BY_DURATION`)
- Jeukendrup A. (2014). A step towards personalized sports nutrition: carbohydrate intake during exercise.
  *Sports Med* 44(Suppl 1):S25-S33.
- Thomas D. T., Erdman K. A., Burke L. M. (2016). ACSM/AND/DC joint position statement: Nutrition and athletic
  performance. *Med Sci Sports Exerc* 48:543-568.
- Ces références servent de **repères de comparaison**, pas de règle appliquée : elles donnent des g/h par
  durée, indépendamment de la puissance. Notre méthode part de la dépense mesurée, donc de la puissance absolue :
  proche des repères à FTP 210 W et intensité modérée, elle peut les dépasser à haute intensité ou haute FTP
  et rester en dessous pour un effort faible. Depuis le moteur v7 (ticket 097), le plafond selon la durée
  (ci-dessous) borne ces dépassements.
- Paliers : calibration du projet (1 h 25 ⇒ 0,44, cas CAL-1 CA2), **validés par le porteur (D1 vélo, 25/11/2026)** ;
  conservés au ticket 097 (option A du porteur, 02/12/2026).

### Plafond doux absolu 120 g/h (`softCapGramsPerHour`)
- Viribay A. et al. (2020). Effects of 120 g/h of carbohydrates intake during a mountain marathon on
  exercise-induced muscle damage in elite runners. *Nutrients* 12(5):1367.
- Podlogar T., Wallis G. A. (2022). New horizons in carbohydrate research and application for endurance
  athletes. *Sports Med* 52(Suppl 1):5-23.
- Depuis le moteur v7, c'est la borne haute de tous les plafonds ; la valeur des athlètes à l'intestin entraîné,
  pas un repère grand public (étude du PO, `docs/revues/2026-12-02-etude-calcul-glucides.md` §1.4).

### Plafond selon la durée (`softCapByDurationHours`, `trainedGutSoftCapByDurationHours`, ticket 097, moteur v7)
Décision du porteur P2 (02/12/2026). Plafond appliqué = min(120 g/h, table selon la durée), interpolation linéaire,
bornée aux extrémités.

| Durée | Intestin non entraîné (défaut) | Intestin entraîné (réglage du profil) |
|---|---|---|
| ≤ 1 h 15 | 60 g/h | 60 g/h |
| 1 h 30 | 66,7 g/h | 72 g/h |
| 2 h | 80 g/h | 96 g/h |
| ≥ 2 h 30 | 90 g/h | 120 g/h |

Intestin entraîné : montée linéaire directe de 60 g/h (1 h 15) à 120 g/h (2 h 30), sans palier intermédiaire
(décision du porteur du 02/12/2026 sur avis du PO, suite du ticket 097 ; corrige la première version qui gardait
80 g/h à 2 h). La courbe entraînée reste au-dessus de la courbe par défaut et non décroissante.

- 60 g/h : limite d'oxydation des glucides ingérés avec un seul transporteur (glucose) ; ≈ 90 g/h avec glucose +
  fructose au-delà de 2 h 30 — Jeukendrup A. (2014), *Sports Med* 44(Suppl 1):S25-S33
  (https://pmc.ncbi.nlm.nih.gov/articles/PMC4008807) ; Thomas, Erdman & Burke (2016), ACSM/AND/DC (ci-dessus).
- 80 g/h à 2 h : optimum ≈ 78 g/h sur 2 h d'effort suivies d'un contre-la-montre — Smith J. W. et al. (2013).
  Curvilinear dose-response relationship of carbohydrate (0-120 g·h⁻¹) and performance. *Med Sci Sports Exerc*
  45:336-341 (PMID 22968309 ; résumé lu via Europe PMC, fourchette publiée).
- Risque digestif au-delà (R5) : Pfeiffer B. et al. (2012). Nutritional intake and gastrointestinal problems during
  competitive endurance events. *Med Sci Sports Exerc* 44:344-351.
- Intestin entraîné : l'entraînement de l'intestin (apports répétés pendant l'effort) augmente l'oxydation des
  glucides ingérés et réduit les troubles digestifs — Cox G. R. et al. (2010). Daily training with high carbohydrate
  availability increases exogenous carbohydrate oxidation during endurance cycling. *J Appl Physiol* 109:126-134 ;
  Costa R. J. S. et al. (2017). Gut-training: the impact of two weeks repetitive gut-challenge during exercise on
  gastrointestinal status, glucose availability, fuel kinetics, and running performance. *Appl Physiol Nutr Metab*
  42:547-557 ; Jeukendrup (2014) (ci-dessus). 120 g/h à partir de 2 h 30 : Podlogar & Wallis (2022) ; Viribay et al.
  (2020) (ci-dessus).
- **[INCERTAIN]** Paliers exacts = choix du projet, dont les paliers intermédiaires de l'intestin entraîné (montée
  linéaire entre 1 h 15 et 2 h 30) ; relecture par un diététicien ou un médecin du sport avant publication (Q12).
- Un bloc `cycling` enregistré avant la v7 ne contient pas ces tables : relu, il garde son plafond fixe (PRO-3 CA2).

### Garde-fous de saisie
- FTP 50–600 W, VI 1–2, durée 0–24 h, IF ≤ 1,5 : bornes de plausibilité fixées par le projet (ticket 003).
- Travail prévu (joules) : rejeté si non fini ou si la Pmoy implicite dépasse 1,5 × FTP ; avertissement si la
  Pmoy implicite dépasse NP de plus de 5 % ou passe sous NP / 2 (moins 5 %). Bornes du projet (BUG-001).

## Course, trail, vélo sans capteur (CAL-2, ticket 004, moteur v1) — estimation, validée telle quelle par le porteur le 28/11/2026 (D1 course)

### Méthode
Matrice paramétrable **durée × indice d'intensité → g/h** (`PerceivedEffortParameters.DEFAULT_MATRIX`), même
matrice pour les trois sports ; interpolation bilinéaire bornée. Aucune dépense n'est mesurée : résultat présenté
comme une **estimation** (R6, Q5 ; hypothèse `PERCEIVED_EFFORT_ESTIMATE`). Formes et paliers : **calibration du
projet** à partir des références ci-dessous, non reprise d'une source unique.

### Forme par durée (repères publiés)
- Jeukendrup A. E. (2014). A step towards personalized sports nutrition: carbohydrate intake during exercise.
  *Sports Med* 44(Suppl 1):S25-S33. doi:10.1007/s40279-014-0148-z —
  https://pubmed.ncbi.nlm.nih.gov/24791914/ (texte intégral : https://pmc.ncbi.nlm.nih.gov/articles/PMC4008807).
  Vérifié : petites quantités / rinçage de bouche vers 1 h, ≈ 60 g/h pour 2–3 h, ≈ 90 g/h (multi-transporteurs)
  pour l'ultra-endurance, recommandations à abaisser à faible intensité absolue, indépendantes du poids.
- Thomas D. T., Erdman K. A., Burke L. M. (2016). ACSM/AND/DC joint position statement: Nutrition and athletic
  performance. *Med Sci Sports Exerc* 48:543-568 (aussi *J Acad Nutr Diet* 116:501-528,
  doi:10.1016/j.jand.2015.12.006). Fourchettes utilisées (30–60 g/h pour 1–2,5 h, jusqu'à 90 g/h au-delà de
  2,5–3 h ; récupération ≈ 1,0–1,2 g/kg/h les 4 premières heures) : **[INCERTAIN]** relues dans des sources
  secondaires, le texte intégral n'a pas pu être lu.

### Modulation par l'intensité
- Romijn 1993 et van Loon 2001 (voir la section vélo) : la part des lipides est plus forte à faible intensité.
- Jeukendrup 2014 (ci-dessus) : recommandations à abaisser à faible intensité absolue.

### Écart entre sources (D1 course : validé tel quel par le porteur le 28/11/2026)
- Entre 1,5 et 2 h, les lignes Tempo, Seuil et Course de la matrice (35–60 g/h) **dépassent le repère de
  Jeukendrup 2014** (≤ ≈ 30 g/h pour 1–2 h) et ne s'appuient que sur la fourchette ACSM 2016 (30–60 g/h pour
  1–2,5 h), elle-même **[INCERTAIN]** (relue via des sources secondaires). Validé tel quel par le porteur le
  28/11/2026 (point 1 h 30–2 h conservé en l'état ; confirmé le 03/12/2026, ticket 098). Le rouvrir changerait la
  matrice et `ENGINE_VERSION`.

### Vélo sans capteur importé d'Intervals.icu (ticket 098, CAL-2 CA4)
Une séance vélo d'Intervals.icu sans FTP au profil est convertie en niveau ressenti par
`PlannedWorkoutMapper.levelOf` (module `:network`, pas `EngineParameters` : `ENGINE_VERSION` inchangé, la séance
enregistrée garde son niveau). Décision du porteur du 03/12/2026.

| IF de la séance (vélo, sans FTP au profil) | Niveau pré-rempli |
|---|---|
| < 0,60 | Très facile |
| 0,60 à < 0,75 | Facile |
| 0,75 à < 0,85 | Tempo |
| 0,85 à < 0,95 | Seuil |
| ≥ 0,95 | Course |

- **Origine** : milieux entre les points d'ancrage de `HydrationParameters.DEFAULT_INDEX_BY_IF` (IF 0,50 → indice 2,
  0,70 → 3, 0,80 → 5, 0,90 → 7, 1,00 → 8). Une même séance reçoit à peu près le même indice d'intensité avec ou
  sans FTP, pour les glucides et pour l'eau. **Choix du projet [INCERTAIN]** ; les noms des niveaux suivent la CR10,
  pas les catégories d'IF d'Allen & Coggan (*Training and Racing with a Power Meter*, non relu, [INCERTAIN]).
  Garde-fou : `PowerLevelThresholdsTest` vérifie que les seuils restent ces milieux.
- **Course, trail et sport inconnu** : seuils inchangés (< 0,65 / 0,80 / 0,90 / 1,00). Leur IF (allure ou
  fréquence cardiaque selon Intervals.icu) ne se lit pas comme un IF de puissance.
- **Effet en g/h** (moteur v7 ; avec FTP : 210 W, VI 1,0, sans travail prévu, intestin non entraîné, plafond selon
  la durée ; sans FTP : `DEFAULT_MATRIX`). Chaque case : 1 h / 2 h / 3 h.

| IF | Avec FTP 210 W | Sans FTP, avant 098 (< 0,65 / 0,80 / 0,90 / 1,00) | Sans FTP, depuis 098 (< 0,60 / 0,75 / 0,85 / 0,95) |
|---|---|---|---|
| 0,60 | 17 / 34 / 43 | Très facile : 5 / 20 / 30 | Facile : 15 / 35 / 45 |
| 0,70 | 24 / 48 / 60 | Facile : 15 / 35 / 45 | Facile : 15 / 35 / 45 |
| 0,76 | 28 / 57 / 71 | Facile : 15 / 35 / 45 | Tempo : 20 / 45 / 55 |
| 0,85 | 36 / 72 / 90 (90,4 plafonné) | Tempo : 20 / 45 / 55 | Seuil : 30 / 50 / 70 |
| 0,95 | 44 / 80 (88 plafonné) / 90 (110 plafonné) | Seuil : 30 / 50 / 70 | Course : 30 / 60 / 80 |

- **Écart restant (voulu)** : à 1 h, le rapport sans FTP / avec FTP passe de 0,29–0,68 à 0,63–0,88 ; il reste 15 à
  35 % d'écart aux intensités moyennes et hautes. Sans FTP, la puissance n'est pas connue : la matrice suit le
  consensus (petites quantités vers 1 h ; 30–60 g/h jusqu'à 2–2,5 h, Jeukendrup 2014 ; Thomas, Erdman & Burke 2016
  [INCERTAIN]), alors que le calcul avec FTP part de la dépense mesurée et peut aller plus haut. Prudence sans
  puissance connue : de 1 h à 3 h, la cible sans FTP ne dépasse jamais celle avec FTP de plus de 2 g/h (IF 0,60 à
  2–3 h) et reste ≤ 80 g/h. Au-delà de 3 h, aux IF très bas (0,50–0,62), elle peut dépasser celle avec FTP (jusqu'à
  60 g/h contre 54 à 6 h, IF 0,60) mais reste ≤ 60 g/h : aucun risque digestif nouveau (R5, BUG-177). Le détail du calcul garde l'hypothèse `PERCEIVED_EFFORT_ESTIMATE`.
- **Eau et sodium** (même indice) : à IF 0,76, le facteur d'intensité de sudation passe de 0,75 (Facile) à 1,00
  (Tempo), contre 0,90 avec FTP (indice 4,2) ; la cible d'eau reste sous le plafond (≤ 0,8 × perte estimée).
- Avant publication : relecture des seuils et de la matrice par un diététicien ou un médecin du sport (Q12, R5).

### Échelle d'intensité (indice commun = équivalent RPE 1–10)
- Borg G. A. (1982). Psychophysical bases of perceived exertion. *Med Sci Sports Exerc* 14(5):377-381 (échelle CR10).
- Foster C. et al. (2001). A new approach to monitoring exercise training. *J Strength Cond Res* 15(1):109-115 —
  https://pubmed.ncbi.nlm.nih.gov/11708692/ (CR10 modifiée : 3 « modéré », 5 « dur », 7 « très dur »,
  10 « maximal »).
- Correspondance niveau → indice (Très facile 2, Facile 3, Tempo 5, Seuil 7, Course 8) : **choix du projet**.

### Plafond doux 90 g/h (course, trail, vélo sans capteur)
- Jeukendrup 2014 (≈ 90 g/h pour l'ultra-endurance).
- Pfeiffer B. et al. (2012). Nutritional intake and gastrointestinal problems during competitive endurance
  events. *Med Sci Sports Exerc* 44(2):344-351. doi:10.1249/MSS.0b013e31822dc809 —
  https://pubmed.ncbi.nlm.nih.gov/21775906/ — étude de terrain **multi-épreuves** (marathon, Ironman, demi-Ironman,
  course cycliste ; apports 6–136 g/h) : en Ironman, apports plus élevés associés à plus de nausées et flatulences,
  mais à des temps plus rapides. Elle n'établit pas de seuil propre à la course à pied : rester sous les 120 g/h du
  vélo est un **choix de prudence du projet**.

### Estimation de durée en trail (CAL-2 CA2)
- ITRA, « kilomètre-effort » = km + D+ (m) / 100 — https://itra.run/About/DiscoverTrailRunning (page refusée au
  robot, 403 ; définition confirmée par des sources secondaires, ex. https://www.campus.coach/blog/kilometre-effort-trail).
  L'ITRA s'en sert pour classer les courses, **pas pour prédire un temps** : l'usage pour estimer une durée est un
  choix du projet.
- Scarf P. (2007). Route choice in mountain navigation, Naismith's rule, and the equivalence of distance and
  climb. *J Sports Sci* 25(7):719-726. doi:10.1080/02640410600874906 — équivalence 1:8 (hommes) à 1:10 (femmes)
  d'après des records de course en montagne (règle de Naismith : 7,92).
- Vitesse par défaut 8 km-effort/h : **hypothèse du projet** (traileur amateur), à valider / personnaliser.

## Récupération (CAL-3, ticket 004) — à valider
- Défaut 24–30 g dans les 15 min : base fonctionnelle de Bike Fuel citée par CAL-3 CA1 (aucun texte repris).
- Repère : Kerksick C. M. et al. (2017). International Society of Sports Nutrition position stand: nutrient
  timing. *J Int Soc Sports Nutr* 14:33 — https://pmc.ncbi.nlm.nih.gov/articles/PMC5596471 (vérifié : récupération
  rapide < 4 h ⇒ ≈ 1,2 g/kg/h ; 0,6–1,0 g/kg dans les 30 premières minutes ; sinon le moment de la prise importe
  nettement moins si l'apport quotidien suffit). Le défaut du projet est donc une première collation.

## Eau et sodium (HYD-1, ticket 005, moteur v1) — estimation prudente, à valider (D1 hydratation/sodium)

### Principe et objectif de déficit (2 %)
- Sawka M. N. et al. (2007). American College of Sports Medicine position stand. Exercise and fluid replacement.
  *Med Sci Sports Exerc* 39(2):377-390 — https://pubmed.ncbi.nlm.nih.gov/17277604/. Vérifié (résumé) : objectif
  d'éviter un déficit > 2 % du poids ; sudation et électrolytes très variables ⇒ plans individualisés ; pesée
  avant/après pour estimer sa sudation. **[INCERTAIN]** fourchettes « 0,4–0,8 L/h » et « 20–30 mEq/L de sodium »
  (texte intégral non lu, 403) : citées seulement comme repères de comparaison.
- Thomas, Erdman & Burke 2016 (voir CAL-2) : reprend l'objectif < 2 % [INCERTAIN, texte intégral non lu].

### Hyponatrémie : jamais plus d'eau que la perte (R5)
- Hew-Butler T. et al. (2015). Statement of the 3rd International Exercise-Associated Hyponatremia Consensus
  Development Conference, Carlsbad, 2015. *Clin J Sport Med* 25(4):303-320, doi:10.1097/JSM.0000000000000221
  (aussi *Br J Sports Med* 49:1432-1446). Vérifié (sources secondaires, page BJSM 403) : la surconsommation de
  boissons hypotoniques est la cause principale ; boire selon la soif est la stratégie individuelle la plus sûre.
- Hoffman M. D., Stuempfle K. J. (2015). Sodium supplementation and exercise-associated hyponatremia during prolonged
  exercise. *Med Sci Sports Exerc* 47(9):1781-1787 — https://pubmed.ncbi.nlm.nih.gov/25551404/ (Western States
  161 km : la surhydratation, non le manque de sodium, caractérise les cas). Auteurs et pages vérifiés (Europe PMC).
- Choix du projet qui en découlent : eau ≤ 80 % de la perte estimée (marge d'erreur de l'estimation) ; le
  plancher de 300 mL/h cède devant cette limite ; contrôle de plan `PLANNED_WATER_ABOVE_SWEAT_LOSS`.

### Taux de sudation (profils) et variabilité
- Barnes K. A. et al. (2019). Normative data for sweating rate, sweat sodium concentration, and sweat sodium loss
  in athletes: an update and analysis by sport. *J Sports Sci* 37:2356-2366 —
  https://www.gssiweb.org/research/article/normative-data-for-sweating-rate-sweat-sodium-concentration-and-sweat-sodium-loss-in-athletes-an-update-and-analysis-by-sport
  (vérifié : endurance 1,28 ± 0,57 L/h ; football US 1,51 ; basket 0,95 ; football 0,94).
- Baker L. B. (2017). Sweating rate and sweat sodium concentration in athletes: a review of methodology and
  intra/interindividual variability. *Sports Med* 47(Suppl 1):111-128 — https://pmc.ncbi.nlm.nih.gov/articles/PMC5371639/
  (vérifié : sudation pilotée surtout par la charge thermique ; intensité et environnement parmi les facteurs ; la
  concentration sodée croît avec le débit de sueur).
- Profils 500 / 800 / 1 200 mL/h aux conditions de référence, facteurs température / humidité / intensité / poids :
  **calibration du projet** (pentes non tirées d'une source unique) [INCERTAIN].

### Concentration sodée de la sueur
- Baker L. B. et al. (2016). Normative data for regional sweat sodium concentration and whole-body sweating rate
  in athletes. *J Sports Sci* 34(4):358-368 (Baker, Barnes, Anderson, Passe, Stofan) — https://pubmed.ncbi.nlm.nih.gov/26070030/ (vérifié sur l'abstract via Europe PMC, revue M10 : [Na+] corps
  entier prédite 35,9 ± 10,4 mmol/L, 18,2–70,8 ; ≈ 825 mg/L avec 23 mg/mmol).
- Défauts 500 / 850 / 1 300 mg/L : choix du projet autour de cette distribution.

### Garde-fous 300–1 200 mL/h et 200–1 500 mg/h
- Hypothèse des besoins (HYD-1 CA2), conservée ; **pas de source unique** les fixant [INCERTAIN]. Le plafond
  d'eau reste sous les débits de sudation élevés mesurés (> 1,5 L/h) et la perte estimée prime toujours.

### Contrôle d'un plan de boisson (ticket 006)
- Seuils « beaucoup d'eau » 600 mL/h, « peu de sodium » 300 mg/L, séance ≥ 2 h : **choix du projet**. Rappel :
  ajouter du sodium ne protège pas d'un excès d'eau (Hew-Butler 2015 ; Hoffman 2015).

### Corrections après revue (ticket 005)
- Plafond de perte sudorale estimée 3 000 mL/h : **choix du projet [INCERTAIN]** (au-delà des débits rapportés chez
  la plupart des athlètes, Barnes 2019 ; borne de plausibilité, avertissement `SWEAT_LOSS_CAPPED`).
- Plancher sodium effectif = min(200 mg/h, eau × concentration sudorale maximale) : ne jamais conseiller une
  concentration plus forte que la sueur la plus salée (choix du projet).
- Facteur poids : plus de borne basse au-dessus de poids minimal / référence (une personne légère ne se voit jamais
  attribuer la sudation d'une personne plus lourde) ; borne haute 1,35 conservée (choix du projet).
- Chaleur humide : avertissement dès 27 °C si humidité ≥ 70 % (choix du projet, à valider par le porteur).
- Durée minimale 1 min (BUG-003).

### Sudation dans l'eau (natation, ticket 084-b, `HydrationParameters.waterSweat`) — [CHOIX PROJET]
Lue seulement pour un sport dont la règle est `sweatSource = WATER` (aucun avant le 084-c). Table retenue par le PO
(fiche 084, « Table de sudation dans l'eau retenue » ; bornes tranchées le 08/12/2026, Q12) :

| Eau (sans combinaison) | Sudation estimée | Statut |
|---|---|---|
| moins de 18 °C | 0,2 L/h | [CHOIX PROJET] |
| de 18 à 24 °C inclus (défaut, aussi sans température saisie) | 0,3 L/h | [CHOIX PROJET] |
| plus de 24 et jusqu'à 28 °C inclus | 0,5 L/h | [CHOIX PROJET] |
| plus de 28 °C | 0,8 L/h | [CHOIX PROJET] |

- **Combinaison** : à partir de 22 °C, la plus haute valeur entre la ligne et 0,5 L/h (0,5 de 22 à 28 °C, 0,8 au-delà) ;
  sous 22 °C, sans effet ; combinaison sans température saisie : 0,3 L/h (on ne déduit pas une eau chaude d'une
  combinaison). Repère du seuil de 22 °C : World Triathlon interdit la combinaison aux groupes d'âge à partir de 22 °C
  jusqu'à 1 500 m et de 24,6 °C au-delà (https://triathlon.org/agegroup/about_ag/faq) — [CHOIX PROJET].
- **Températures acceptées 0 à 40 °C** : garde-fou de saisie [CHOIX PROJET] (Q12), erreur `WATER_TEMPERATURE_OUT_OF_RANGE`.
- **Facteurs exclus** (Q6) : ni air (température, humidité), ni profil de sudation, ni intensité, ni poids. Les mesures
  publiées dans l'eau sont peu nombreuses, sur de petits effectifs, et aucune ne donne de coefficient pour ces facteurs ;
  les écarts individuels sont importants (Cox 2002). Effet borné : l'eau pendant reste limitée à 80 % de la perte
  estimée et, pour la natation, au plafond du sport (400 mL/h, 084-c).
- Mesures publiées qui encadrent la table (section « Sources vérifiées » de la fiche 084) :
  - sudation en piscine : 0,14 L/h à 22 °C et 0,57 L/h à 30 °C ; 0,31 L/h à 27,4 °C sur 105 min ; 0,48 / 0,76 /
    1,25 L/h à 23 / 27 / 32 °C sur 5 km à allure de course — publiée, petits effectifs
    (https://iris.unipa.it/bitstream/10447/60372/5/Macaluso%20SCISPO%202011.pdf ;
    https://www.iat.uni-leipzig.de/datenbanken/iks/ta/Record/4018036 ;
    https://www.iat.uni-leipzig.de/datenbanken/iks/dvmf/Record/4023268) ;
  - nageurs d'élite : 138 mL/km (hommes) et 107 mL/km (femmes), water-polo 287 mL/h ; déshydratation plus faible qu'à
    terre, écarts individuels importants — Cox G. R. et al. (2002), *J Sci Med Sport* 5(3):183-193
    (https://research.bond.edu.au/en/publications/body-mass-changes-and-voluntary-fluid-intakes-of-elite-level-wate/) ;
  - sudation plus faible dans l'eau qu'à terre — https://pubmed.ncbi.nlm.nih.gov/20861525/ ;
  - eau libre en compétition élite : 1,1 à 2 L/h en eau chaude — publiée, hors cible loisir
    (https://pmc.ncbi.nlm.nih.gov/articles/PMC11901785/).
- La ligne > 28 °C (0,8 L/h) corrige une sous-estimation de l'étude initiale (0,5 L/h au-delà de 24 °C, sous les
  mesures en eau chaude). Barnes et al. 2019 n'isole pas la natation : plus cité pour la sudation dans l'eau.
- Prévention de l'hyponatrémie : boire selon la soif, un déficit modéré est préféré à un excès d'eau (Hew-Butler et al.
  2015, *Clin J Sport Med* 25(4):303-320).
- **Relecture par un diététicien du sport recommandée avant publication** (fiche 084, CA20 ; Q12/R5).

### Règles de la natation (ticket 084-c, `SportRules.defaultFor(SWIMMING)`, moteur v8)
Valeurs de la fiche 084 (section « Sources vérifiées », qui prime sur l'étude) et des réponses du PO du 08/12/2026
(Q1 à Q5, Q8, Q9, Q11). Vélo, course et trail gardent les règles communes (aucun chiffre changé, corpus v7 vert).

| Valeur (champ) | Valeur | Statut | Source |
|---|---|---|---|
| Prises pendant seulement avec un ravitaillement déclaré, en eau libre (`duringEffort = WITH_FEED_SUPPORT` ; `WaterVenue.feedSupportPossible`) ; piscine : rien pendant | — | [CHOIX PROJET] (on ne s'alimente pas en nageant) | fiche 084, D2 |
| Rien pendant sous 75 min (piscine) | 0 g/h | Publiée : pas de besoin sous 45 min, petites quantités de 45 à 75 min, irréalistes en nageant | Thomas, Erdman, Burke 2016, *MSSE* 48(3):543-568 — https://pubmed.ncbi.nlm.nih.gov/26891166/ |
| Prises seulement **au-delà** de 90 min (`minDurationForIntakesMinutes`) : 90 pile = aucune prise | 90 min | [CHOIX PROJET] (Q3) | — |
| Plafond des glucides (`carbSoftCapGramsPerHour`) | 60 g/h | [CHOIX PROJET] (prudence digestive : position verticale, eau avalée, prises courtes), cohérent avec 30–60 g/h de 1 h à 2 h 30 et ~60 g/h pour 2–3 h | Thomas 2016 ; Kerksick 2017, *JISSN* 14:33 — https://jissn.biomedcentral.com/articles/10.1186/s12970-017-0189-4 ; Jeukendrup 2014, *Sports Med* 44 Suppl 1:S25-33 — https://pubmed.ncbi.nlm.nih.gov/24791914/ |
| Plafond « intestin entraîné » (`trainedGutCarbSoftCapGramsPerHour`), seulement **au-delà** de 150 min (`trainedGutCarbSoftCapAfterMinutes`) ; à 150 pile, 60 g/h | 90 g/h | Publiée pour la valeur (~90 g/h en multitransporteurs au-delà de 2 h 30, sportifs entraînés) ; seuil [CHOIX PROJET] (Q4) | Jeukendrup 2014 |
| Pas de plancher de 30 g/h : cible = matrice du ressenti, plafonnée | — | [CHOIX PROJET] (Q5) | — |
| Prises en eau libre : base de preuves faible (45 g de glucides dans 550 mL testés sur 10 km) | — | Publiée (faible) | Shaw et al. 2014, *IJSNEM* ; revue 2024 — https://acuresearchbank.acu.edu.au/item/898vz/nutrition-considerations-for-open-water-swimming ; https://www.ncbi.nlm.nih.gov/pmc/articles/PMC11597455/ |
| Intervalle des prises (`intakeIntervalMinutes`), prioritaire sur la préférence du profil (`EngineParameters.intervalFor`) | 30 min | [CHOIX PROJET] (usages des nages longues, 20–30 min ; Q1) | — |
| Intervalle modifiable (`minIntakeIntervalMinutes` / `maxIntakeIntervalMinutes`) | 20 à 45 min | [CHOIX PROJET] (validé par le porteur, Q1) | — |
| Aucune prise de glucides dans les premières minutes (`noCarbFirstMinutes`) : première prise entre 45 et 60 min avec l'intervalle de 30 | 45 min | [CHOIX PROJET] (première prise à 45–60 min) | — |
| Fin de séance (`noCarbLastMinutes = null`) | 15 min (commun) | [CHOIX PROJET] (Q2) | — |
| Pas de boisson en continu (`continuousHydration = false`) : eau plate et sel suivent la fenêtre des glucides (`ScheduleParameters.windowsApplyToAllIntakes`) | — | [CHOIX PROJET] (ajout lié à Q2) | — |
| Plafond d'eau pendant (`maxWaterMlPerHour`) ; eau toujours ≤ 80 % de la perte estimée | 400 mL/h | [CHOIX PROJET] (prudence hyponatrémie ; on avale aussi de l'eau) | Hew-Butler et al. 2015, *Clin J Sport Med* 25(4):303-320 — https://bjsm.bmj.com/content/49/22/1432.long |
| Sodium : règle existante appliquée à ce volume, plancher effectif min(200 mg/h, eau × concentration maximale) | — | [CHOIX PROJET] (inchangé, ticket 005) | — |
| Sudation dans l'eau (`sweatSource = WATER`) | table ci-dessus | [CHOIX PROJET] | section précédente |
| Conseil avant : repas ou collation riche en glucides 2 à 3 h avant (`beforeMealAndWaterFromMinutes = 0` : toutes les séances) | — | Publiée pour la fourchette (1–4 g/kg, 1 à 4 h avant) ; texte simplifié [CHOIX PROJET] | Thomas 2016 |
| Conseil avant : un grand verre d'eau au moins 2 h avant | — | [CHOIX PROJET] prudent (publié : 5–7 mL/kg au moins 4 h avant) | Sawka et al. 2007, *MSSE* 39(2):377-390 — https://pubmed.ncbi.nlm.nih.gov/17277604/ |
| Collation avant (`beforeCarbSnack`) : 30 à 60 g dans l'heure avant, **à partir de 75 min incluses**, piscine et eau libre | 30–60 g, 60 min, dès 75 min | [CHOIX PROJET] (Q8) | — |
| Conseils après (`afterThirstAndMealFromMinutes = 0`) : boire selon la soif, repas habituel ; récupération CAL-3 rendue aussi | — | Consensus pour la soif ; CAL-3 inchangée (Q9) ; recharge 1–1,2 g/kg/h hors de cette version | Hew-Butler 2015 ; Thomas 2016 |
| Message « prévois un accompagnateur » (`escortWithoutFeedSupportAfterMinutes`), **strictement** au-delà, en eau libre sans ravitaillement seulement, jamais en piscine | 120 min | [CHOIX PROJET] (Q3 ; la nutrition ne change rien aux risques de l'eau libre) | — |
| Avertissement « eau chaude » (`WarningCode.WARM_WATER`, `WaterSweatParameters.warmWaterAboveCelsius` / `wetsuitWarmWaterAboveCelsius`), **strictement** au-delà ; classé « estimation de la perte » (gardé sans prise) ; jamais sans température saisie | 28 °C, ou 24 °C avec la combinaison | [CHOIX PROJET] (Q11) ; repères : sudation 0,76 L/h à 27 °C et 1,25 L/h à 32 °C sur 5 km ; World Aquatics 31 °C maximum en eau libre ; World Triathlon : combinaison interdite aux groupes d'âge dès 22 °C (≤ 1 500 m) et 24,6 °C (au-delà) | mesures ci-dessus ; https://triathlon.org/agegroup/about_ag/faq |
| Hypothèse `BODY_MASS_USED_IN_WATER` : dans l'eau, le poids ne sert qu'à la perte d'eau tolérée et à la perte de poids attendue | — | sans objet (texte exact, note de la revue du 084-b) | — |

- **Relecture par un diététicien du sport recommandée avant publication** (fiche 084, CA20), en particulier le
  plafond de 400 mL/h, la table de sudation et les seuils de l'avertissement « eau chaude ».
- **Affichage (ticket 084-i)** : la page « Comment c'est calculé », section « Natation », cite ces valeurs en les
  lisant dans `rulesFor(SWIMMING)`, `scheduleFor(SWIMMING)` et `hydration.waterSweat` (`MethodFacts.Swimming`), présente
  les [CHOIX PROJET] comme « choix de l'appli, à faire relire par un diététicien du sport » et ajoute à la liste des
  sources : Cox et al. 2002 ; Macaluso F. et al. (2011), « Effects of three different water temperatures on
  dehydration in competitive swimmers », *Science & Sports* 26(5):265-271 (5 km à 23, 27 et 32 °C) ; Shaw et al.
  (2014), « Nutrition considerations for open-water swimming », *IJSNEM* ; World Triathlon et World Aquatics (repères
  des seuils « eau chaude »).

### Plafond par prise de la natation (ticket 119, moteur v9, `SportRules.maxCarbsPerIntakeGrams` / `maxWaterPerIntakeMl`)
Recette PO du 084-j (« grosse prise d'un coup »), avis du PO et décision du porteur du 09/12/2026 (fiche 119). En eau
libre, chaque prise s'avale d'un coup, à l'arrêt, en faisant du surplace.

| Valeur (champ) | Valeur | Statut | Source |
|---|---|---|---|
| Glucides au plus par arrêt (`maxCarbsPerIntakeGrams`) | 60 g | [CHOIX PROJET] [INCERTAIN] (prudence digestive, prises d'un coup) | repères publiés exprimés **par heure**, pour un apport réparti : 30–60 g/h de 1 h à 2 h 30, ~90 g/h au-delà en multitransporteurs (Jeukendrup 2014 ; Thomas, Erdman, Burke 2016) |
| Eau au plus par arrêt (`maxWaterPerIntakeMl`) | 300 mL | [CHOIX PROJET] [INCERTAIN] (prudence hyponatrémie, on avale aussi de l'eau) | Hew-Butler et al. 2015 (boire selon la soif, un déficit modéré est préféré à un excès) |
| Cible pendant ramenée à « au plus par arrêt × arrêts ÷ durée » ; arrêts = créneaux de la fenêtre (45 min → fin − 15 min) à l'intervalle **du sport** (30 min) | — | [CHOIX PROJET] (D1 de la fiche 119) | — |
| Seuil d'alerte de l'échéancier (`ScheduleParameters.largeIntakeCarbsGrams` / `largeIntakeWaterMl`, `LARGE_INTAKE`) = plafond × (1 + tolérance des jauges) | 66 g / 330 mL (+ 10 %) | [CHOIX PROJET] (évite les fausses alertes dues aux produits entiers ; PO, Q3) | — |

- Effet assumé : 1 h 31 à 1 h 44, un seul arrêt (60 g et 300 mL au plus, plus la collation avant) ; au-delà de 2 h 30,
  le plafond « intestin entraîné » de 90 g/h est souvent rattrapé par les arrêts (3 h : 4 arrêts, 80 g/h au plus).
- **Relecture par un diététicien du sport avant toute publication** (fiche 084, CA20) : 60 g et 300 mL par arrêt et le
  seuil d'alerte à + 10 % sont des choix du projet ; une version 10 du moteur si ces valeurs changent.

## Triathlon (ticket 085-c, moteur v10, `EngineParameters.multisport`, `multisport.MultisportEngine`)
Valeurs du PO du 09/12/2026 et décisions du porteur du même jour (fiche 085-a, sections « Valeurs du PO » et
« Décisions du porteur » ; numéros entre parenthèses) ; ADR 014 § 2 et 3. Chaque segment sportif est calculé par
`SessionEngine` avec ses règles (natation, vélo, course : sections précédentes, inchangées) et **sa** durée ; seules les
règles d'agrégation ci-dessous sont propres au triathlon. Étiquettes : [F] fondé sur une source publiée ; [P] choix du
projet, à relire par le diététicien avant publication (Q12/R5).

| Valeur (champ) | Valeur | Statut | Source |
|---|---|---|---|
| Natation : eau libre imposée, sans ravitaillement, température de l'eau par défaut, sans combinaison (adaptateur) ; aucune prise | — | décision du porteur (09/12) | ADR 014 § 3 |
| Déficit de la natation = besoin théorique de glucides de la nage, avant mise à zéro (`SessionResult.theoreticalCarbs`) (5a) | — | [P] | aucune preuve publiée qu'il faille « rattraper » un apport manqué |
| Rattrapage réparti uniformément sur **tout** le vélo, cible du vélo ≤ son plafond, surplus abandonné (5b) | — | [P] | prudence digestive après la nage (Pfeiffer B. et al. 2012, *MSSE* 44:344-351) |
| Surplus signalé **au-delà** de (`catchUpSurplusWarningGrams`) (5b) | 10 g | [P] | — |
| Eau et sodium jamais reportés (5c) ; la perte de la natation n'est jamais « rebue » au-delà de la marge partagée (ticket 124, hors périmètre) | — | [F] eau / [P] sodium | Speedy D. B. et al. 1999, *MSSE* 31:809-815 ; Hew-Butler T. et al. 2015, *Clin J Sport Med* 25:303-320 |
| Course : pas de rattrapage, ses propres plafonds ; T1 et T2 : aucune prise (8) | — | [P] | — |
| Course du triathlon : glucides au plus (`runCarbCapGramsPerHour` / `trainedGutRunCarbCapGramsPerHour`), hors format court ; ajustement `RUN_CAP` ; séances de course seule inchangées (11, décision du porteur du 09/12/2026) | 60 g/h, 90 g/h intestin entraîné | [F] ordre de grandeur / [P] application à la course après le vélo | Jeukendrup A. 2014, *Sports Med* 44 Suppl 1:S25-33 (60 g/h : un seul transporteur ; 90 g/h : plusieurs sucres, intestin entraîné) ; Pfeiffer B. et al. 2012, *MSSE* 44:344-351 (troubles digestifs plus fréquents en course à pied, avec les apports élevés) |
| Plafond des glucides totaux = plafond horaire × durée totale (transitions comprises) ; plafond horaire = table de plafond du vélo (`cycling.softCapByDurationHours`, ou celle de l'intestin entraîné) **lue sur la durée totale**, 60 g/h en format court ; eau : plafonds de chaque segment seulement (6) | — | [F] valeurs / [P] application au total | Jeukendrup A. 2014, *Sports Med* 44 Suppl 1:S25-33 ; Podlogar & Wallis 2022 (section « Plafond selon la durée ») |
| Plafond total dépassé : le rattrapage est retiré d'abord, puis vélo et course réduits dans la même proportion | — | [P] ordre d'application choisi au ticket 085-c (inatteignable avec les paramètres livrés) | — |
| Format court : durée totale prévue **≤** (`shortFormatMaxTotalMinutes`), natation et transitions comprises (2) | 150 min | [F] fourchette / [P] seuil exact | Thomas, Erdman, Burke 2016, *MSSE* 48:543-568 ; Jeukendrup 2014 |
| Format court : vélo et course entre (`shortFormatMinCarbsGramsPerHour` / `shortFormatMaxCarbsGramsPerHour`), plancher imposé seulement au-delà de 75 min au total (3a) | 30–60 g/h | [F] fourchette / [P] plancher imposé | Thomas 2016 |
| Format court : durée totale **≤** (`shortFormatNoCarbsMaxTotalMinutes`) : aucun glucide pendant (3b) | 75 min | [F] | Jeukendrup 2014 (petites quantités ou rinçage de bouche) |
| Format court : segment vélo ou course **≤** (`shortFormatNoCarbsMaxSegmentMinutes`) : aucun glucide sur ce segment (3b) | 30 min | [P] | — |
| Vélo : aucun glucide pendant les premières minutes (`bikeNoCarbFirstMinutes`) (1) ; eau dès le départ (piste « boire en continu ») | 15 min | [P] | — |
| Vélo : fenêtre de fin (`bikeNoCarbLastMinutes`) (7) ; course : 10 / 15 min (valeurs communes, `scheduleFor(RUNNING)`) | 0 min | [P] | — |
| Avant / après une seule fois : conseils de la natation lus sur la durée totale ; collation 30–60 g dans l'heure avant si total ≥ 75 min, **au plus tard** (`snackLatestMinutesBefore`) avant le départ (9) ; récupération CAL-3 une fois | 15 min | [F] / [P] (15 min) | Thomas 2016 ; Kerksick et al. 2017, *JISSN* 14:33 ; Sawka M. N. et al. 2007, *MSSE* 39:377-390 |
| Tables dépendant de la durée (facteur de remplacement et plafond du vélo, matrice du ressenti, plafond « intestin entraîné ») lues sur la **durée du segment** ; exceptions : seuil du format court et plafond total (10) | — | [P] | Pfeiffer 2012 (tolérance digestive en course) |
| Perte de poids attendue **cumulée** (ticket 123, moteur v11, `MultisportResult.expectedBodyMassLoss`) = somme des pertes des segments / poids ; segment sportif = (sueur estimée − eau prévue) × durée, natation comprise (aucune boisson) ; `EXPECTED_LOSS_ABOVE_TARGET` émis **une fois** pour le triathlon (`hydrationWarnings`) au-delà du seuil commun, jamais par segment | seuil 2 % du poids (`hydration.allowedBodyMassLossFraction`, strictement au-delà) | [F] seuil / [P] cumul | Sawka M. N. et al. 2007, *MSSE* 39:377-390 ; Thomas, Erdman, Burke 2016, *MSSE* 48:543-568 |
| Transitions T1 et T2 dans la perte cumulée : aucune boisson, sueur au débit du segment **suivant** (T1 : vélo, T2 : course) × durée de la transition (**validée par le PO le 10/12/2026 [P]**) ; XXL à 30 °C, 60 %, 70 kg : + 223 mL (T1 8 min : 107 mL, T2 5 min : 116 mL), soit + 0,32 point (4,57 % → 4,89 %) | — | [P] | — (prudence : la transition se fait en plein effort, souvent au soleil) |
| Marge d'eau **partagée** sur tout le triathlon (ticket 124, moteur v12, `MultisportResult.sharedFluidDeficit` ; décision du porteur du 10/12/2026, revue du PO du ticket 123, § 2) : marge du triathlon = 2 % du poids − perte de la natation − perte des transitions ; le reste, s'il est positif, est réparti entre vélo et course **au prorata de leur sueur estimée** (débit × durée) et devient le déficit toléré de leur calcul d'eau (étape `ALLOWED_FLUID_DEFICIT` du segment) ; reste ≤ 0 : 0 mL, l'eau de chaque segment vise son plafond. Sans garde-fou qui lie, la perte cumulée vaut 2 % pile (comme une séance simple, sans avertissement) | 2 % du poids (`hydration.allowedBodyMassLossFraction`, aucun paramètre nouveau) | [F] objectif < 2 % sur l'effort entier / [P] répartition au prorata de la sueur | Sawka M. N. et al. 2007, *MSSE* 39:377-390 ; Thomas, Erdman, Burke 2016, *MSSE* 48:543-568 |
| Garde-fous de l'eau **inchangés** après le partage, segment par segment : eau ≤ 80 % de la sueur estimée et ≤ 1 200 mL/h (et plafond du sport), la limite liée à la sueur passant avant le plancher de 300 mL/h ; boire moins que la perte reste garanti, aucun risque d'hyponatrémie ajouté. Plafond de la course du triathlon (glucides, `RUN_CAP`) appliqué après le partage | 80 %, 1 200 mL/h, 300 mL/h | [F] | Hew-Butler T. et al. 2015, *Clin J Sport Med* 25:303-320 ; Hoffman M. D., Stuempfle K. J. 2015, *MSSE* 47:1781-1787 |
| Eau de la **course du triathlon** au plus (`multisport.runMaxWaterMlPerHour`, recette PO du ticket 124, décision du porteur du 10/12/2026) ; au-delà, la course reçoit le déficit toléré qui ramène son eau au plafond et l'eau retirée (mL) est **reportée sur le vélo** (sa part de la marge baisse d'autant, jamais sous 0), dans ses garde-fous (≤ 80 % de la sueur, ≤ 1 200 mL/h) ; ce que le vélo ne peut pas boire reste en perte (avertissement du triathlon au-delà de 2 %). Séances de course seule inchangées | 800 mL/h | [F] fourchette / [P] seuil et report | Sawka M. N. et al. 2007, *MSSE* 39:377-390 (ACSM : 0,4 à 0,8 L/h comme point de départ) ; Pfeiffer B. et al. 2012, *MSSE* 44:344-351 et de Oliveira E. P. et al. 2014, *Sports Med* 44 Suppl 1:S79-85 (troubles digestifs plus fréquents en course à pied, surtout en fin de triathlon) |

- **Relecture par un diététicien du sport avant publication** (fiche 085-a, « Points à relire ») : plancher imposé de
  30 g/h et seuil de 30 min par segment ; base et répartition du rattrapage ; durée du segment pour la course d'un
  format long ; ordre d'application du plafond total ; **seuil de perte cumulée et compte des transitions (ticket 123)** ;
  **répartition de la marge et eau de la course (ticket 124)**.
- **Effet du partage et du plafond de la course (ticket 124, 70 kg, sudation par défaut, formats préremplis)** : M
  jusqu'à 20 °C et L jusqu'à 20 °C et 60 % d'humidité à 2 % au plus, sans avertissement (v11 : M jusqu'à 2,4 %, averti
  dès ≈ 15 °C ; L 3,1 à 4,5 %, toujours averti). **Limite** : L à 20 °C et 80 % d'humidité averti (≈ 2,15 %), la course
  dépasse 800 mL/h et le vélo, déjà à 80 % de sa sueur, ne peut pas boire le report. Le XXL reste averti même à 10 °C
  (2,6 à 2,7 %), la part non remplaçable de la sueur (20 %) suffisant à dépasser 2 % sur ≈ 12 h. Eau de la course v11 →
  v12 : L à l'air par défaut 368 → 783 mL/h (perte 4,37 → 2,00 %) ; L à 30 °C 721 → 800 mL/h (4,51 → 3,12 %) ; XXL à
  30 °C 1 098 → 800 mL/h (4,89 → 6,35 %) : **le plafond de la course échange de la perte contre la tolérance digestive
  [P]**, le vélo de ces formats chauds étant déjà à sa limite.

## Composition du ravito (RAV-2, ticket 006) — à valider (D1)

### Transporteurs multiples (glucose > 60 g/h ⇒ fructose)
- Jeukendrup 2014 (voir CAL-1) — vérifié : une seule source de glucides est oxydée à ≈ 60 g/h ; au-delà, mélanges
  à transporteurs multiples (glucose + fructose). Seuil `singleTransporterGlucoseLimitGramsPerHour = 60`.
- Les glucides d'un produit dont le ratio n'est pas connu comptent comme glucose (choix prudent du projet).

### Concentration des boissons (indicateur de l'osmolalité)
- Kerksick et al. 2017 (voir récupération) — vérifié : solution glucides-électrolytes à 6–8 % pendant l'effort
  prolongé ⇒ avertissement au-delà de 80 g/L. L'osmolalité n'est pas calculée (dépend du type de glucides) :
  le g/L est un indicateur simplifié, choix du projet.
- Sodium d'une boisson > 1 500 mg/L (≈ 65 mmol/L) : au-delà de la sueur la plus salée usuelle (Baker 2016,
  18–71 mmol/L) — choix du projet.

### Gels maison (retirés, ticket 029)
- L'outil « gels maison » (recette maltodextrine:fructose 1:0,8, sel, eau ; paramètres `homemadeGel`) a été retiré
  en version 2 du moteur, sur décision du porteur (28/11/2026) : un gel maison se déclare comme un produit ordinaire
  (type Gel). Les paramètres des séances enregistrées en version 1 restent lisibles (bloc ignoré à la lecture).

### Jauges et proposition
- ± 10 % (RAV-2 CA1, hypothèse des besoins) ; proposition gloutonne déterministe (architecture §6.5) ; plafond
  d'eau conseillé du ticket 005 jamais dépassé par une proposition.
- Plafonds de la proposition (revue 006, BUG-006 à 008) : glucides ≤ 120 g/h, sodium ≤ 1 500 mg/h, eau ≤ plafond
  conseillé (ou 1 200 mL/h sans estimation hydratation) ; cible glucides acceptée jusqu'à 150 g/h — choix du projet.
- Jauge sodium « dans la cible » de − 20 % à + 10 % (`sodiumLowerTolerance = 0,20`, version 5) : décision du porteur
  du 30/11/2026 (BUG-042), justifiée par l'incertitude de l'estimation (sueur non mesurée ; concentration en sodium
  de la sueur variable de 1 à plus de 3 fois selon les individus, Baker 2017) — choix du projet [INCERTAIN].
- Proposition (BUG-042) : entre produits comparables (glucides et eau à ± 10 % par pas), le plus proche du sodium
  cible ; jamais moins bien en sodium que l'ordre habituel. Une boisson choisie sur son seul sodium (eau salée à la
  place d'une boisson sucrée) n'est retenue que si le plan garde au plus 2 solides par heure
  (`maxSolidsPerHourForDrinkSwap = 2`, décision du porteur du 30/11/2026 : tolérance digestive des glucides
  solides, Pfeiffer 2012, Jeukendrup 2017 selon la recette PO) — choix du projet [INCERTAIN].

## Échéancier des prises (RAV-4, ticket 007) — à valider (D1)
- Intervalle 20 min, aucune prise de glucides dans les 10 premières ni les 15 dernières minutes : **hypothèses des
  besoins** (RAV-4 CA1–CA2), sans source unique. Repère : de petites prises régulières sont l'usage courant pour
  atteindre un débit horaire (Jeukendrup 2014 raisonne en g/h) — l'intervalle reste réglable (5–120 min).
- Libellés ≤ 40 caractères : contrainte d'affichage des montres et compteurs (RAP-2 CA2), pas une source
  scientifique.

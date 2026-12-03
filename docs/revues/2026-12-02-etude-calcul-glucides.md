# Étude métier du calcul des glucides d'une séance (02/12/2026)

Auteur : product owner, à la demande du porteur. Périmètre : vélo avec puissance (CAL-1, `CyclingCarbCalculator`,
tables `DEFAULT_CARB_SHARE_BY_IF` et `DEFAULT_REPLACEMENT_FACTOR_BY_DURATION`), énergie de départ (VI, travail
prévu, étapes Intervals.icu), cohérence rapide avec la matrice course / trail (CAL-2). Étude en lecture seule :
aucun code ni aucune autre doc n'a été modifié. Les propositions chiffrées sont **à trancher par le porteur**
(décision D1 vélo du 25/11/2026 à rouvrir ou non) et, avant publication, à faire relire par un professionnel de
santé qualifié (Q12, R5).

Légende des niveaux de preuve : **consensus** (prises de position ACSM 2016, Jeukendrup 2014) ; **fourchette
publiée** (étude ou ouvrage isolé) ; **choix du projet [INCERTAIN]** (raisonnement propre, sans source unique).

## Synthèse (5 lignes)

1. Nos deux tables sont **physiologiquement défendables** ; à 1 h, 28,5 g/h (ou 26 g/h avec la vraie puissance moyenne) est **dans** le repère consensuel « petites quantités » des efforts de 45–75 min : nous ne sommes **pas trop bas**.
2. L'écart avec Bike Fuel vient de deux découpages différents (le leur est plat en durée, le nôtre monte fortement) : il ne prouve pas une erreur de notre côté ; on ne recopie pas leur calibration.
3. Nous sommes **trop hauts** dès 1 h 30–2 h pour les gros moteurs ou les IF élevés (60–115 g/h là où le consensus dit 30–60 g/h) et le plafond de 120 g/h s'applique à tout le monde : c'est le vrai risque digestif (R5).
4. L'énergie doit partir du **travail réel (puissance moyenne)**, pas de la NP : pour une séance Intervals.icu, la puissance moyenne se déduit des blocs ; le VI par défaut 1,0 peut rester pour la saisie manuelle.
5. Recommandation : garder le découpage et les deux tables, **ajouter un plafond selon la durée** (60 g/h jusqu'à 1 h 15, 90 g/h au-delà de 2 h 30, 120 g/h seulement si l'intestin est entraîné) et **déduire la puissance moyenne des blocs** ; trois options sont proposées au porteur.

---

## 0. Le cas du porteur, recalculé

Séance « Endurance + Strides 60 min », FTP 210 W, IF 0,76 (Intervals.icu), 70 kg.

| Variante | Énergie (kJ/h) | Part glucidique | Oxydés (g/h) | Facteur 1 h | Cible (g/h) |
|---|---|---|---|---|---|
| Moteur actuel (NP 160 W, VI 1,0) | 575 | 0,66 | 95 | 0,30 | **28,5** |
| Avec la puissance moyenne des blocs (145 W, VI implicite 1,10) | 522 | 0,66 | 86 | 0,30 | **25,8** |
| Pour mémoire : Bike Fuel | 522 | — | — | — | 34 |

Point important pour le porteur : **corriger l'énergie (proposition P1) fait baisser notre valeur**, elle ne la
rapproche pas de Bike Fuel. L'écart restant (26 contre 34 g/h) vient du facteur de durée à 1 h, un choix de
calibration. Le chapitre 1 montre que 26–29 g/h est cohérent avec les repères publiés pour 1 h d'endurance.

Remarque : Bike Fuel affiche « 145/210 = 0,76 ». C'est faux (145/210 = 0,69) ; 0,76 est l'IF calculé par
Intervals.icu sur la puissance normalisée. Notre moteur, lui, calcule bien l'IF sur la NP : ce point est juste.

---

## 1. Justesse des deux tables

### 1.1 Part glucidique selon l'IF (`DEFAULT_CARB_SHARE_BY_IF`)

Paliers actuels : IF 0,50 → 40 % ; 0,70 → 60 % ; 0,85 → 75 % ; 1,00 → 85 % ; 1,05 → 88 %.

- **Consensus** : la part des glucides dans l'énergie croît avec l'intensité (« crossover », Brooks & Mercier,
  *J Appl Physiol* 1994, 76:2253-2261 ; Romijn et al., *Am J Physiol* 1993, 265:E380-E391).
- **Fourchette publiée** : van Loon et al., *J Physiol* 2001, 536:295-304 (cyclistes entraînés, à jeun, 40, 55 et
  75 % de Wmax). Le résumé (vérifié via Europe PMC) donne une oxydation des lipides maximale à 55 % de Wmax
  (≈ 32 kJ/min) puis en baisse à 75 % (≈ 19 kJ/min). La part glucidique qu'on en tire (≈ 45–55 % à 55 % de Wmax,
  ≈ 75 % à 75 % de Wmax) suppose une dépense totale lue dans le texte intégral, non relu : **[INCERTAIN]**.
- Correspondance IF ↔ Wmax : la FTP vaut environ 72–77 % de la puissance maximale aérobie. IF 0,76 ≈ 55–58 % de
  Wmax ; IF 1,0 ≈ 75 % de Wmax.

**Verdict** : la forme est juste. À IF 0,76, nos 66 % sont **en haut** de ce qu'on mesure chez des cyclistes
entraînés à jeun (≈ 50–60 %). L'écart est cohérent avec notre public : des pratiquants moins entraînés et nourris
(un repas récent ou des glucides pendant l'effort augmentent la part glucidique). Deux biais vont dans des sens
opposés et ne sont pas modélisés : (a) sur les sorties longues, la part des lipides augmente au fil des heures
(Romijn 1993), ce qui nous surestime après 2–3 h ; (b) tous les glucides avalés ne sont pas oxydés pendant
l'effort, ce qui nous sous-estime. **Pas de changement proposé** à cette table.

À ne pas confondre : les « 38 % » de Bike Fuel ne sont pas une part glucidique de la dépense (physiologiquement
trop basse à IF 0,76). C'est une cible d'apport qui inclut déjà un remplacement partiel. Les deux découpages ne se
comparent donc qu'au produit final.

### 1.2 Facteur de remplacement selon la durée (`DEFAULT_REPLACEMENT_FACTOR_BY_DURATION`)

Paliers actuels : 0,5 h → 0,15 ; 1 h → 0,30 ; 1,5 h → 0,47 ; 2 h → 0,60 ; 3 h → 0,75 ; 4 h → 0,85 ; 5 h → 0,90 ;
6 h → 0,95.

- **Raisonnement physiologique (choix du projet)** : le glycogène utilisable pour pédaler (jambes ≈ 300–400 g, foie
  ≈ 80–100 g) couvre largement 1 h même à 95 g/h oxydés. Sous 1 h 15, les glucides avalés servent surtout à un
  effet central (rinçage de bouche) ; plus la sortie s'allonge, plus l'apport doit couvrir l'oxydation. Une table
  qui monte avec la durée est donc **plus juste** qu'un facteur plat.
- **Consensus** (repères en g/h, indépendants de la puissance) :
  - Jeukendrup, *Sports Med* 2014, 44(Suppl 1):S25-S33 (texte intégral vérifié, PMC4008807) : 30–75 min,
    petites quantités ou rinçage de bouche ; 1–2 h, jusqu'à 30 g/h ; 2–3 h, jusqu'à 60 g/h ; plus de 2,5 h,
    jusqu'à 90 g/h avec plusieurs transporteurs ; valeurs à abaisser à faible intensité absolue.
  - Thomas, Erdman & Burke (ACSM/AND/DC), *Med Sci Sports Exerc* 2016, 48:543-568 : 45–75 min, petites
    quantités ; 1–2,5 h, 30–60 g/h ; plus de 2,5–3 h, jusqu'à 90 g/h. **[INCERTAIN]** : texte relu via des sources
    secondaires.
- **Fourchettes publiées** :
  - Smith et al., *Med Sci Sports Exerc* 2013, 45(2):336-341 (vérifié via Europe PMC) : 2 h de vélo puis un
    contre-la-montre de 20 km, apports de 0 à 120 g/h. La meilleure performance est à **≈ 78 g/h** et le gain
    plafonne au-delà.
  - Podlogar, Bokal, Cirnski & Wallis, *Eur J Appl Physiol* 2022, 122(11):2393-2401 (vérifié) : sur ≈ 3 h, 120 g/h
    augmentent l'oxydation exogène par rapport à 90 g/h (1,51 contre 1,29 g/min) **sans épargner davantage le
    glycogène**. 120 g/h est donc un apport toléré par des cyclistes entraînés, pas un bénéfice démontré.
  - Viribay et al., *Nutrients* 2020, 12(5):1367 : 120 g/h en trail chez des élites entraînés à ces apports.
  - Pulford (CTS) : selon ses articles, ≈ 90 g/h pour les séances d'endurance modérées à dures de 60–90 min ou
    plus, et 30–60 g/h aux intensités faciles. Ce sont des **pratiques d'entraîneur**, pas une prise de position
    scientifique. Elles sont nettement au-dessus du consensus pour les durées de 1 à 2 h.

### 1.3 Grille chiffrée (moteur actuel, VI 1,0, plafond 120 g/h)

Cible en g/h, arrondie. Facteurs : 45 min 0,225 ; 1 h 0,30 ; 1 h 30 0,47 ; 2 h 0,60 ; 3 h 0,75 ; 5 h 0,90. Parts :
IF 0,60 → 50 % ; 0,76 → 66 % ; 0,90 → 78 %.

**FTP 210 W**

| IF (Pmoy = NP) | 45 min | 1 h | 1 h 30 | 2 h | 3 h | 5 h |
|---|---|---|---|---|---|---|
| 0,60 (126 W, 57 g/h oxydés) | 13 | 17 | 27 | 34 | 43 | 51 |
| 0,76 (160 W, 95 g/h oxydés) | 21 | **28** | 45 | 57 | 71 | 85 |
| 0,90 (189 W, 133 g/h oxydés) | 30 | 40 | 63 ▲ | 80 ▲ | 100 ▲ | 120 ▲ (1) |

**FTP 300 W**

| IF (Pmoy = NP) | 45 min | 1 h | 1 h 30 | 2 h | 3 h | 5 h |
|---|---|---|---|---|---|---|
| 0,60 (180 W, 81 g/h oxydés) | 18 | 24 | 38 | 49 | 61 | 73 |
| 0,76 (228 W, 135 g/h oxydés) | 30 | 41 | 64 ▲ | 81 ▲ | 102 ▲ | 120 ▲ (122 brut, plafonné) |
| 0,90 (270 W, 190 g/h oxydés) | 43 ▲ | 57 ▲ | 90 ▲ | 114 ▲ | 120 ▲ (143 brut) | 120 ▲ (171 brut) (1) |

(1) Tenir 5 h à IF 0,90 est irréaliste hors élite en course : ces cases servent seulement à tester la formule.

**Repères publiés par durée** (consensus sauf mention)

| Durée | 45 min | 1 h | 1 h 30 | 2 h | 3 h | 5 h |
|---|---|---|---|---|---|---|
| Jeukendrup 2014 | petites quantités / rinçage | petites quantités | ≤ 30 | ≤ 30 à 60 (limite 2 h) | ≤ 60 à 90 | ≤ 90 |
| ACSM 2016 [INCERTAIN] | petites quantités | petites quantités | 30–60 | 30–60 | ≤ 90 | ≤ 90 |
| Fourchettes publiées | — | — | — | optimum ≈ 78 (Smith 2013) | 90–120 tolérés si entraîné (Podlogar 2022) | idem |

« Petites quantités » n'est pas chiffré dans ces textes ; nous le lisons comme **0–30 g/h** (choix du projet
[INCERTAIN]). Ces repères visent un effort soutenu et sont à abaisser à faible intensité absolue (Jeukendrup 2014).

### 1.4 Où sommes-nous trop bas ou trop hauts ?

- **Courtes séances (45 min–1 h)** : 13–30 g/h à FTP 210 W, donc **dans les repères**. Le cas du porteur (28,5 g/h)
  est en haut de la plage « petites quantités ». Nous ne sommes **pas trop bas**. Seuls les gros moteurs à IF élevé
  dépassent (41–57 g/h) : c'est sans danger sur 1 h, mais sans bénéfice prouvé au-delà de l'effet central.
- **IF 0,60 (récupération, endurance très facile)** : nous restons sous les repères à toutes les durées (51 g/h sur
  5 h). C'est **voulu et justifié** : intensité absolue faible et forte part des lipides (Jeukendrup 2014 ;
  Romijn 1993). Pas de risque identifié d'hypoglycémie à 126 W.
- **IF 0,76 à FTP 210 W (cas type)** : nous sommes au-dessus de Jeukendrup à 1 h 30 (45 contre ≤ 30 g/h) mais dans
  la plage ACSM. À 2, 3 et 5 h (57, 71, 85 g/h), nous sommes **dans** les repères, en haut de plage à 5 h.
- **Trop haut (▲)** : IF 0,90 dès 1 h 30 et FTP 300 W dès 1 h 30. Nous proposons 60–115 g/h là où le consensus dit
  30–60 g/h, et 100–120 g/h au-delà de 3 h. La méthode par l'énergie le justifie en partie (la dépense est réelle).
  Mais **l'absorption intestinale ne suit pas la puissance**. Elle plafonne vers 60 g/h avec un seul sucre (glucose)
  et vers 90 g/h avec glucose et fructose chez la plupart des pratiquants (Jeukendrup 2014). Au-delà, il faut un
  intestin entraîné (Podlogar & Wallis, *Sports Med* 2022, 52(Suppl 1):5-23). **Risque R5** : nausées et troubles
  digestifs (Pfeiffer et al., *Med Sci Sports Exerc* 2012, 44:344-351), précisément en course, quand on suit la
  cible à la lettre.
- **Plafond 120 g/h pour tous** : c'est la valeur des élites entraînées (Viribay 2020, Podlogar 2022), pas un repère
  grand public. C'est le principal point à corriger.

---

## 2. Énergie de départ : puissance moyenne ou NP ?

**Réponse : la puissance moyenne.** C'est de la physique, pas un choix de calibration. L'énergie dépensée est le
travail mécanique (Pmoy × durée) divisé par le rendement (Ettema & Lorås 2009). La NP est un indicateur de
**contrainte physiologique** : elle sert à juste titre à l'IF, donc à la **part glucidique**, mais elle surestime
l'énergie dans la proportion du VI. Notre moteur fait déjà la bonne séparation (IF sur NP, énergie sur Pmoy = NP /
VI, ou sur le travail prévu). Le problème vient seulement du VI par défaut quand rien d'autre n'est connu.

### 2.1 Séance Intervals.icu : déduire la puissance moyenne des blocs

L'appli lit déjà le `workout_doc` (`WorkoutProfile.segments`, cibles ramenées en % FTP). Proposition métier :

- Pmoy = FTP × Σ(% FTP du bloc × durée du bloc) / Σ durées. Pour une rampe, prendre la moyenne du début et de la
  fin ; pour une plage (« 75–85 % »), son milieu (c'est déjà la règle du mini-graphique).
- En déduire le travail prévu (Pmoy × durée) et le passer au moteur par le chemin existant (`plannedWorkJoules`,
  hypothèse `PLANNED_WORK_USED`). **Aucun changement du moteur ni de ses tables** n'est nécessaire.
- L'IF reste celui d'Intervals.icu (NP calculée par Intervals.icu). Ne pas recalculer une NP à partir des blocs :
  avec des blocs de 30 s, la moyenne glissante de 30 s rend l'approximation fausse.
- **Conditions de validité** (choix du projet [INCERTAIN], à préciser avec l'architecte) :
  - au moins 90 % de la durée en cibles de **puissance** (% FTP ou watts). Les cibles en zone, en fréquence
    cardiaque ou en allure sont trop imprécises ; un bloc « libre » (freeride) rend la déduction impossible ;
  - durée totale des blocs à ± 5 % de la durée de la séance ;
  - VI implicite (NP / Pmoy) entre 1,0 et 1,3. Hors de ces bornes, ou si une condition manque, on revient au calcul
    actuel (VI par défaut), sans erreur.
- Si Intervals.icu fournit `joules` sur l'événement, cette valeur reste prioritaire. Que ce champ soit rempli pour
  une séance planifiée reste **à vérifier** : il ne l'était pas pour la séance du porteur.
- Pour le « Détail du calcul » : afficher une étape du type « Puissance moyenne déduite des blocs de la séance :
  145 W » (texte final au tutoiement, à écrire par le designer).

Effet sur le cas du porteur : 28,5 → **25,8 g/h**. Sur des séances fractionnées (VI 1,10–1,20), l'énergie baisse de
10 à 17 % : c'est plus juste.

### 2.2 VI par défaut 1,0 (saisie manuelle de l'IF seul)

- Repères : un VI ≤ 1,05 correspond à un effort régulier (contre-la-montre, endurance sur le plat), 1,05–1,15 à une
  sortie vallonnée ou fractionnée, plus de 1,2 à un critérium ou au VTT. Source : Allen & Coggan, *Training and
  Racing with a Power Meter* (fourchette publiée, ouvrage non relu : **[INCERTAIN]**).
- Le défaut 1,0 surestime l'énergie de 0 à 10 % sur la plupart des sorties. Cela **donne plus de glucides, pas
  moins**. Le risque santé est faible à 1–2 h (quelques g/h), plus net sur le haut de grille, que le plafond par
  durée (P2) encadre.
- **Avis** : garder 1,0. C'est simple et prudent face au manque d'énergie, et l'hypothèse est déjà signalée
  (`DEFAULT_VARIABILITY_INDEX`). Un défaut à 1,05 serait plus réaliste pour une sortie en extérieur (cas CA2 :
  35 → 33,3 g/h, encore dans la tolérance ± 2 g/h). Option laissée au porteur, sans recommandation forte.

---

## 3. Recommandation et options pour le porteur

Contrainte respectée : aucune valeur n'est reprise de Bike Fuel (ni 38 %, ni 0,70, ni la forme de leur facteur).
Toute modification d'une valeur par défaut impose d'incrémenter `ENGINE_VERSION`, de mettre à jour
`engine/SOURCES.md` et de refaire valider D1 vélo. Les séances déjà enregistrées gardent leurs paramètres (PRO-3
CA2).

### P1 — Puissance moyenne déduite des blocs Intervals.icu (recommandé, quelle que soit l'option retenue)

Il n'y a pas de calibration en jeu : c'est une correction d'entrée.

User story : *En tant que cycliste qui importe une séance structurée d'Intervals.icu, je veux que l'énergie soit
calculée sur la puissance moyenne réelle des blocs, afin que ma cible ne soit pas gonflée par les fractions
intenses.*
- CA1 : séance dont tous les blocs ont une cible en % FTP ou en watts, sans `joules` fourni ⇒ le travail prévu
  utilisé vaut FTP × moyenne pondérée des % × durée (± 1 %). Le détail du calcul affiche la puissance moyenne
  déduite et l'hypothèse `PLANNED_WORK_USED`.
- CA2 : cas de référence du porteur (60 min, FTP 210 W, IF 0,76, blocs donnant 145 W) ⇒ 26 g/h (± 1).
- CA3 : moins de 90 % de la durée en cibles de puissance, bloc libre, écart de durée de plus de 5 % ou VI
  implicite hors [1,0 ; 1,3] ⇒ calcul actuel (VI par défaut), sans message d'erreur.
- CA4 : `joules` fourni par Intervals.icu ⇒ il prime sur la déduction par les blocs.
- CA5 : tests sur fixtures (rampe, plage, répétitions imbriquées, cible en watts).

### P2 — Plafond selon la durée et option « intestin entraîné » (recommandé, R5)

Remplacer le plafond fixe de 120 g/h par un plafond qui dépend de la durée. Le calcul par l'énergie reste
inchangé en dessous.

| Durée | Plafond proposé | Justification |
|---|---|---|
| ≤ 1 h 15 | 60 g/h | Limite d'oxydation d'un seul sucre (Jeukendrup 2014) ; effet surtout central sur ces durées (consensus) |
| 2 h | 80 g/h | Optimum ≈ 78 g/h sur 2 h + contre-la-montre (Smith 2013, fourchette publiée) |
| ≥ 2 h 30 | 90 g/h | Haut du consensus avec plusieurs transporteurs (Jeukendrup 2014 ; ACSM 2016) |
| ≥ 2 h 30, intestin entraîné (réglage du profil) | 120 g/h | Toléré par des athlètes entraînés à ces apports (Podlogar 2022 ; Viribay 2020) |

Interpolation linéaire entre ces paliers. Les paliers exacts sont un **choix du projet [INCERTAIN]**.

Effets : le cas du porteur et toute la ligne FTP 210 W / IF ≤ 0,76 restent **inchangés**. Les cases ▲ de
1 h 30 et plus sont ramenées à 67–90 g/h (par exemple FTP 300 W, IF 0,76 : 2 h 81 → 80 ; 3 h 102 → 90 ; IF 0,90,
1 h 30 : 90 → ≈ 67) ; celles de 45 min et 1 h (43 et 57 g/h) restent sous 60 et ne changent pas.
Le cas CA2 (35 g/h) n'est pas touché ; les tests du plafond à 120 g/h sont à adapter. Le message « plafonné »
existant (CAL-1 CA3) doit expliquer pourquoi, au tutoiement (par exemple : au-delà, ton intestin risque de ne pas
suivre sans entraînement). Le texte est à écrire par le designer.

User story : *En tant que cycliste, je veux que la cible ne dépasse pas ce que mon intestin peut absorber pour la
durée de ma sortie, afin d'éviter les troubles digestifs ; et si j'ai entraîné mon intestin, je veux pouvoir
l'indiquer pour aller plus haut.*
- CA1 : intestin non entraîné (défaut) ⇒ cible ≤ 60 g/h jusqu'à 1 h 15, ≤ 90 g/h à toute durée.
- CA2 : intestin entraîné ⇒ plafond 120 g/h à partir de 2 h 30.
- CA3 : cible plafonnée ⇒ avertissement `CAPPED_AT_SOFT_CAP` avec un texte qui explique la raison.
- CA4 : matrice course / trail inchangée (déjà plafonnée à 90 g/h).

### Options de calibration à trancher

| Option | Contenu | Cas du porteur | Avis du PO |
|---|---|---|---|
| **A. Statu quo des tables + P1 + P2** | Tables D1 conservées | 26 g/h | **Recommandée** : cohérente avec le consensus à toutes les durées, risque digestif encadré |
| **B. A + fin de table adoucie** | Facteur 4 h 0,80, 5 h 0,85, 6 h 0,90 (au lieu de 0,85 / 0,90 / 0,95) pour tenir compte de la hausse de la part des lipides après 2–3 h (Romijn 1993) | 26 g/h ; FTP 210 W, IF 0,76, 5 h : 85 → 81 g/h | Défendable, gain modeste ; à retenir si le porteur juge 85 g/h trop ambitieux pour un amateur sur 5 h |
| **C. A + facteur 1 h relevé à 0,35–0,40** | Principe « nourrir le travail demandé » (Impey et al., *Sports Med* 2018, 48:1031-1048, fourchette publiée [INCERTAIN]) pour la qualité des séances d'entraînement | 30–34 g/h | Possible sans danger (≤ 40 g/h sur 1 h), mais **sans preuve de bénéfice** au-delà du consensus « petites quantités » ; c'est une préférence, pas une correction |

Non recommandé : **changer de découpage** (un seul pourcentage de l'énergie par durée, ou une matrice comme en
course). Le produit « part glucidique × facteur de durée » est lisible dans le « Détail du calcul » : la part reflète
la physiologie, le facteur reflète les réserves. Il a été validé (D1) et reproduit correctement les repères pour
le cas type. Un autre découpage donnerait des chiffres voisins avec moins de transparence.

---

## 4. Cohérence avec la course / trail (CAL-2), vérification rapide

Comparaison avec le vélo à FTP 210 W, VI 1,0, en g/h :

| Durée | 1 h | 2 h | 3 h | 5 h |
|---|---|---|---|---|
| Course « Facile » (3) / vélo IF 0,60 | 15 / 17 | 35 / 34 | 45 / 43 | 55 / 51 |
| Course « Tempo » (5) / vélo IF 0,76 | 20 / 28 | 45 / 57 | 55 / 71 | 70 / 85 |
| Course « Seuil » (7) / vélo IF 0,90 | 30 / 40 | 50 / 80 | 70 / 100 | 80 / 120 |

- Aux faibles intensités, les deux méthodes concordent. Aux intensités moyennes et hautes, le vélo est 25 à 50 %
  au-dessus de la matrice. L'écart est **acceptable sur le principe** : la course à pied tolère moins bien les
  glucides (secousses, Pfeiffer 2012) et la matrice suit le consensus, plafonné à 90. Mais il est en partie
  **artificiel** : un coureur de 70 kg à 10 km/h dépense ≈ 700 kcal/h, plus qu'un cycliste à 160 W (≈ 575 kcal/h).
  Une fois P2 en place, les hauts de grille se rejoignent (≤ 90 g/h des deux côtés).
- **Incohérence à signaler** (vélo sans capteur importé d'Intervals.icu) : `PlannedWorkoutMapper.levelOf` classe
  IF 0,76 en « Facile » (seuil < 0,80). La même séance donne alors 15 g/h sans FTP contre 28 g/h avec FTP, soit un
  facteur 2 à 1 h. CAL-2 CA4 demande que cet écart soit documenté ; il ne l'est pas. Piste : faire tomber IF
  0,75–0,85 dans « Tempo » (seuils proposés : < 0,65 très facile, < 0,75 facile, < 0,85 tempo, < 0,95 seuil),
  choix du projet [INCERTAIN]. *Mise à jour du 03/12/2026 (ticket 098)* : D1 course est validée telle quelle par
  le porteur le 28/11/2026 (point 1 h 30–2 h conservé en l'état) ; seuils retenus pour le vélo seulement, premier
  seuil à 0,60 (< 0,60 / 0,75 / 0,85 / 0,95), écart restant documenté dans `engine/SOURCES.md` (CAL-2).
- Le point 1 h 30–2 h de D1 course (matrice au-dessus de Jeukendrup) est validé tel quel par le porteur le
  28/11/2026 (point conservé en l'état, confirmé le 03/12/2026). P2 ne le modifie pas.

---

## Décisions demandées au porteur

1. **P1** (puissance moyenne déduite des blocs) : oui / non.
2. **P2** (plafond selon la durée, 120 g/h seulement si l'intestin est entraîné) : oui / non ; paliers 60 / 80 / 90
   à valider.
3. **Calibration** : option A (recommandée), B ou C.
4. **VI par défaut** : garder 1,0 (recommandé) ou passer à 1,05.
5. **Seuils IF → niveau** pour le vélo sans capteur : à traiter avec D1 course (*03/12/2026* : D1 course validée
   telle quelle par le porteur le 28/11/2026, point 1 h 30–2 h conservé en l'état ; seuils traités par le 098).

Avant publication : relecture des valeurs retenues par un diététicien ou un médecin du sport (Q12, R5).

## Sources consultées pour cette étude

- Jeukendrup 2014 : https://pmc.ncbi.nlm.nih.gov/articles/PMC4008807
- Podlogar et al. 2022 : https://link.springer.com/article/10.1007/s00421-022-05019-w (PMC9560939)
- Smith et al. 2013 et van Loon et al. 2001 : résumés lus via Europe PMC (PMID 22968309, 11579177)
- Pulford (CTS) : https://trainright.com/is-high-carbohydrate-fueling-unhealthy/ ;
  https://trainright.buzzsprout.com/813266/episodes/19476517-a-scalable-carb-fueling-plan-based-on-effort
- Les autres références sont celles de `engine/SOURCES.md`, avec leur niveau de vérification.

---

## Décisions du porteur (02/12/2026)

1. **P1 : oui.** Puissance moyenne déduite des blocs Intervals.icu → ticket 096.
2. **P2 : oui.** Plafond selon la durée (60 / 80 / 90 g/h) et 120 g/h seulement si l'intestin est entraîné → ticket 097.
3. **Calibration : option A.** Tables D1 vélo conservées.
4. **VI par défaut : 1,0 conservé** (recommandation du PO, non remise en cause).
5. **Seuils IF → niveau (vélo sans capteur) : plus tard** → ticket 098. *03/12/2026* : D1 course validée telle
   quelle par le porteur le 28/11/2026 (point 1 h 30–2 h conservé en l'état) ; seuils vélo < 0,60 / 0,75 / 0,85 /
   0,95 retenus par le porteur (ticket 098).

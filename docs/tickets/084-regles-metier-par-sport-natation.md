# Ticket 084 — Règles métier propres à un sport (natation, ski de fond) — étude PO

- **Statut** : à faire plus tard — à instruire par le PO, le porteur décide d'ajouter un sport ou non
- **Taille** : M (métier) + S (code une fois 083 fait)
- **Dépendances** : 083 (catalogue des sports)

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 « Estimation de l'effort » et recommandation 2.
Le moteur calcule la même chose pour vélo, course et trail : il n'a aucun moyen d'exprimer une règle propre à un sport. Or en natation on ne mange ni ne boit dans l'eau, la sudation en eau froide diffère, le contenant n'est ni un bidon ni une flasque.

## À instruire (PO)
1. Quels sports ajouter en premier (natation, ski de fond, autre) et sont-ils dans la cible de l'appli ?
2. Pour chacun : prise possible pendant l'effort ? sinon, que prescrire avant / après ? hydratation et sodium (sudation, température de l'eau) ; contenant ; méthode de calcul (effort perçu, puissance).
3. Correspondance avec les types de séances Intervals.icu (`Swim`, `NordicSki`…).

## Critères d'acceptation (définitifs, PO 07/12/2026, alignés sur les décisions du porteur)
Natation = un sport du catalogue avec deux variantes : **piscine** et **eau libre**. Pas de ski de fond. Livrée avant le triathlon (085).

**Catalogue et modèle**
- [ ] CA1. Le catalogue (083, ADR 010) accepte un sport **sans contenant** : la natation piscine n'a aucun contenant ; l'eau libre a seulement « gel dans la combinaison » et « ravitaillement accompagnateur ». Ni bidon ni flasque.
- [ ] CA2. La natation apparaît dans l'onboarding, le profil, le formulaire de séance, l'historique et l'import Intervals.icu, avec un libellé et une icône originale (pas de copie de Bike Fuel).

**Piscine**
- [ ] CA3. Séance piscine de 60 min : l'échéancier pendant est **vide** (0 g de glucides, 0 mL d'eau, 0 mg de sodium, aucune prise). Les conseils « avant » (repas ou collation riche en glucides 2 à 3 h avant ; un grand verre d'eau au moins 2 h avant) et « après » (boire selon la soif ; repas habituel) sont affichés.
- [ ] CA4. Séance piscine de 2 h : toujours 0 pendant ; une collation de 30 à 60 g de glucides est prescrite dans l'heure qui précède.
- [ ] CA5. Quelle que soit la durée en piscine, aucune eau et aucun sodium ne sont prescrits pendant la séance.

**Eau libre**
- [ ] CA6. Eau libre **sans ravitaillement déclaré** : 0 pendant, quelle que soit la durée ; au-delà de 2 h, le message « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur » s'affiche.
- [ ] CA7. Eau libre avec ravitaillement, séance ≤ 1 h 30 : 0 pendant (report avant/après comme CA4).
- [ ] CA8. Eau libre avec ravitaillement, 1 h 30 à 2 h 30 : 30 à 60 g/h de glucides, prises **toutes les 30 min**, première prise entre 45 et 60 min.
- [ ] CA9. Eau libre avec ravitaillement, 3 h : glucides **≤ 60 g/h** par défaut ; **≤ 90 g/h seulement** si « intestin entraîné » est coché au profil ; eau **≤ 400 mL/h et ≤ sudation estimée** ; sodium = règle existante appliquée à ce volume (pas de plancher fixe de 200 mg/h si le volume est faible) ; prises toutes les 30 min, première entre 45 et 60 min.
- [ ] CA10. Aucun texte ne laisse entendre que la nutrition protège du froid, de l'hypothermie ou de la désorientation.

**Sudation dans l'eau**
- [ ] CA11. La sudation natation est calculée **uniquement** à partir de la température de l'eau et de la combinaison (table de la section « Sources vérifiées »), jamais avec la table à terre ni la température de l'air.
- [ ] CA12. Par défaut (champ non renseigné) : eau 18–24 °C, sans combinaison. Le formulaire propose un réglage **facultatif** de la température de l'eau et de la combinaison.
- [ ] CA13. Si une pesée avant/après est saisie, elle remplace l'estimation (méthode existante).
- [ ] CA14. Après la séance : boire selon la soif, ou 1,25 à 1,5 L par kg perdu si une pesée est saisie ; aucun message « bois beaucoup » ni volume au-delà.

**Intensité, rappels, Intervals.icu**
- [ ] CA15. Intensité au **ressenti seul** (3 niveaux existants) ; pas d'allure aux 100 m ni de FC dans cette version.
- [ ] CA16. Aucune notification pendant une séance de natation. L'écran de séance affiche le plan de ravitaillement en une carte lisible par l'accompagnateur (heure de chaque prise, quantité).
- [ ] CA17. Import Intervals.icu : `Swim` → natation piscine, `OpenWaterSwim` → natation eau libre (sans ravitaillement par défaut). Type inconnu : comportement actuel inchangé.

**Sources et santé**
- [ ] CA18. Toutes les valeurs ci-dessus sont reportées dans `engine/SOURCES.md` par le développeur, avec le statut indiqué dans « Sources vérifiées » (source publiée ou [CHOIX PROJET]).
- [ ] CA19. Les tests du moteur couvrent CA3 à CA9 et CA11 à CA13 (cas limites : 1 h 30 pile, 2 h 30 pile, eau < 18 °C, eau > 28 °C, combinaison).
- [ ] CA20. Relecture par un diététicien du sport recommandée avant publication (Q12/R5), en particulier la table de sudation et le plafond de 400 mL/h.

## Étude PO (07/12/2026)

Décision du porteur (07/12/2026) : natation ajoutée (et triathlon, fiche 085) ; **pas de ski de fond pour l'instant**.
Légende : **[C]** consensus, **[F]** fourchette publiée, **[P]** choix du projet [INCERTAIN]. Principe inchangé : l'appli **prescrit**, elle ne contrôle pas la consommation.

### 1. Piscine et eau libre : deux modes, un seul sport
Oui, il faut les distinguer, mais comme **deux variantes du sport « Natation »** (pas deux sports au catalogue) :
- **Piscine** : aucune prise dans l'eau prescrite ; une gorgée au bord entre deux séries est possible mais ne se planifie pas (prise libre, hors échéancier).
- **Eau libre** : pas de prise sous 1 h 30 ; au-delà, prises **en arrêt** (ravitaillement bateau/ponton/kayak, ou gel glissé dans la combinaison). Risque propre : froid (hypothermie), désorientation ; la nutrition ne change rien à ces risques et l'appli ne doit pas laisser croire le contraire.

### 2. Glucides
- **Séance < 75 min** (cas de la quasi-totalité des séances piscine) : **0 g/h pendant** [C] (Thomas, Erdman, Burke 2016, position ACSM/AND/DC : pas de besoin < 45 min, petites quantités/rinçage 45–75 min — le rinçage est irréaliste en nageant). Prescrire **avant** : repas glucidique 1–4 g/kg 1 à 4 h avant selon la durée [F] (Thomas 2016) ; l'appli retient un rappel simple « repas ou collation riche en glucides 2–3 h avant » [P], sans chiffre par kg sous 1 h.
- **Séance 75 min – 2 h 30** (eau libre, grosse séance piscine) : 30–60 g/h [F] (Thomas 2016 ; Jeukendrup 2014), **mais seulement si un arrêt est prévu** ; sinon report sur l'avant (collation 30–60 g dans l'heure précédente [P]) et l'après.
- **Eau libre > 2 h 30** (traversées, marathon nage) : jusqu'à 60–90 g/h en multitransporteurs [F] (Jeukendrup 2014), **plafonné à 60 g/h par défaut** [P] : prises courtes en position verticale, eau froide, vagues et eau avalée augmentent les troubles digestifs ; 90 g/h seulement si le sportif a « intestin entraîné » au profil.
- **Après** : si nouvelle séance < 24 h (doublé, triathlon), 1–1,2 g/kg/h les 3–4 premières heures [F] (Thomas 2016 ; Kerksick ISSN 2017) ; sinon repas normal.

### 3. Eau et sodium
- **Sudation dans l'eau** : nettement plus faible qu'à terre. Données : ~0,4–0,5 L/h en moyenne en natation d'entraînement, fortes variations [F] (Barnes et al. 2019, natation = taux les plus bas de l'échantillon ; Cox et al. 2002, nageurs de haut niveau ~0,37 L/h). Fortement dépendante de la température de l'eau et de la combinaison (en combinaison, eau > 24 °C : sudation et risque de chaleur accrus).
- **Table propre à l'eau** [P], à valider par un diététicien (Q12/R5) :
  | Eau | Sudation estimée (sans pesée) |
  |---|---|
  | < 18 °C | 0,2 L/h |
  | 18–24 °C | 0,3 L/h |
  | > 24 °C ou combinaison en eau ≥ 22 °C | 0,5 L/h |
  La température de l'air **n'entre pas** dans le calcul (contrairement à la table à terre). Si la pesée avant/après est saisie, elle prime (méthode inchangée).
- **Pendant** : **eau et sodium = 0** quand aucune prise n'est prévue (piscine, eau libre sans arrêt). Avec arrêts en eau libre > 2 h 30 : boisson au ravitaillement ≤ sudation estimée, **plafond 400 mL/h** [P] (prévention de l'hyponatrémie : Hew-Butler 2015 ; on avale aussi de l'eau en nageant) ; sodium au taux du moteur actuel appliqué à ce volume, sans plancher à 200 mg/h si le volume est faible (règle existante min(200 mg/h, eau × concentration max)).
- **Avant** : 5–7 mL/kg 2–4 h avant [C] (ACSM, Sawka 2007) — l'appli affiche « un grand verre d'eau 2 h avant », pas plus [P].
- **Après** : boire selon la soif, ou 1,25–1,5 L par kg perdu si pesée [F] (Shirreffs 1996 ; ACSM 2007) ; un repas salé suffit pour le sodium. **Jamais** de recommandation « boire beaucoup » au-delà.

### 4. Contenants, rythme, rappels
- Contenants : **aucun** en piscine. En eau libre : « gel dans la combinaison » (manche/poignet) et « ravitaillement bateau » (gourde tendue au bout d'une perche, boisson liquide préférée). Pas de bidon ni flasque.
- Rythme : en eau libre avec ravitaillement, **toutes les 30 min** [P] (usages des nages longues : 20–30 min) ; premier ravitaillement à 45–60 min.
- Rappels : le téléphone n'est pas sur le nageur. **Pas de rappel pendant la séance** (notifications coupées pour la natation). L'écran de séance affiche le **plan de ravitaillement pour l'accompagnateur** (heures de prise, quantités) et les rappels **avant** (repas, verre d'eau) et **après** (récupération). Option simple : afficher le plan en une carte lisible à transmettre au bateau.

### 5. Intensité
Puissance indisponible. Méthodes : **ressenti** (par défaut, 3 niveaux comme aujourd'hui) [P] ; **allure /100 m** rapportée à la CSS (vitesse critique de nage) si connue ; FC déconseillée en première intention (sous-estimée dans l'eau, ~10 bpm plus basse, ceinture peu fiable). L'intensité ne pèse que sur les glucides des séances longues, la sudation dépendant surtout de l'eau.

### 6. Intervals.icu
Types à reconnaître : `Swim` → piscine, `OpenWaterSwim` → eau libre. Séance multisport de triathlon : voir fiche 085. Type inconnu : comportement actuel inchangé.

### 7. Les trois critères existants
- Aucun contenant : **confirmé** (natation piscine = 0 contenant ; eau libre = gel/combinaison et ravitaillement accompagnateur).
- Eau et sodium coupés pendant : **confirmé**, avec l'exception eau libre longue avec arrêts prévus, plafonnée (400 mL/h).
- Table de sudation propre à l'eau : **confirmé**, basée sur la température de l'eau et la combinaison (table §3), marquée [INCERTAIN] et soumise à relecture qualifiée.

### 8. Critères d'acceptation proposés
- [ ] Natation piscine, séance de 60 min : échéancier pendant **vide** (0 g, 0 mL, 0 mg) ; conseils avant (repas 2–3 h avant, verre d'eau) et après affichés.
- [ ] Natation piscine de 2 h : toujours 0 pendant ; collation glucidique 30–60 g prescrite dans l'heure avant.
- [ ] Eau libre 3 h avec ravitaillement : glucides ≤ 60 g/h (≤ 90 g/h seulement si « intestin entraîné »), eau ≤ 400 mL/h et ≤ sudation estimée, prises toutes les 30 min, première à 45–60 min.
- [ ] Eau libre sans ravitaillement déclaré : 0 pendant, quelle que soit la durée, avec un message « au-delà de 2 h sans ravitaillement, prévois un accompagnateur ».
- [ ] La sudation natation utilise la température **de l'eau** et la combinaison, jamais la table à terre ; une pesée saisie la remplace.
- [ ] Aucune notification pendant une séance de natation ; le plan est lisible pour l'accompagnateur.
- [ ] Une séance `Swim` d'Intervals.icu est importée en piscine, `OpenWaterSwim` en eau libre.
- [ ] Les valeurs [P] sont listées dans `engine/SOURCES.md` avec leurs sources ; relecture par un diététicien du sport recommandée avant publication (Q12/R5).

### 9. Questions au porteur
1. Natation : une variante « eau libre » (avec ravitaillement par accompagnateur) dès la première version, ou piscine seule d'abord ?
2. Plafond de glucides en eau libre longue : 60 g/h par défaut (90 seulement si intestin entraîné) — d'accord ?
3. Intensité : ressenti seul en première version, l'allure /100 m plus tard ?
4. Faut-il demander la température de l'eau (et la combinaison) dans le formulaire, ou garder une valeur par défaut (18–24 °C) ?

Sources complémentaires (à reporter dans `engine/SOURCES.md` au codage) : Thomas, Erdman, Burke (2016) MSSE 48(3):543-568 ; Jeukendrup (2014) Sports Med 44 Suppl 1:S25-33 ; Kerksick et al. (2017) JISSN 14:33 ; Sawka et al. ACSM (2007) MSSE 39(2):377-390 ; Barnes et al. (2019) J Sports Sci 37(20):2356-2366 ; Cox et al. (2002) Int J Sport Nutr Exerc Metab 12(4) ; Hew-Butler et al. (2015) Clin J Sport Med 25(4):303-320 ; Shirreffs et al. (1996) MSSE 28(10). Références citées de mémoire, pages à revérifier.

## Décisions du porteur (07/12/2026)
1. Piscine **et** eau libre avec ravitaillement dès la première version.
2. Eau libre longue : 60 g/h par défaut, 90 g/h seulement si intestin entraîné.
3. Intensité : ressenti seul d'abord ; allure aux 100 m plus tard.
4. Température de l'eau et combinaison : valeur par défaut (18–24 °C, sans combinaison), avec un réglage facultatif dans le formulaire.
5. La natation est livrée avant le triathlon (085).
6. Les sources citées de mémoire par le PO sont à vérifier avant le code (valeurs [INCERTAIN]).

## Sources vérifiées (PO, 07/12/2026)
Vérification en ligne des références de l'étude. Elle **prime sur l'étude** ci-dessus en cas d'écart.

### Corrections apportées à l'étude
- **Barnes et al. 2019** (J Sports Sci 37(20):2356-2366) : la référence existe, mais elle **n'isole pas la natation** dans ses résultats. Elle n'est plus citée pour la sudation dans l'eau. https://pubmed.ncbi.nlm.nih.gov/31230518/
- **Cox et al. 2002** : publié dans *J Sci Med Sport* 5(3):183-193, pas dans IJSNEM. Les valeurs sont **par kilomètre** et non « ~0,37 L/h » : nageurs 138 mL/km (hommes) et 107 mL/km (femmes) ; water-polo 287 mL/h. La déshydratation est plus faible que chez les sportifs à terre et les écarts individuels sont importants. https://research.bond.edu.au/en/publications/body-mass-changes-and-voluntary-fluid-intakes-of-elite-level-wate/
- **Hydratation avant (Sawka 2007)** : 5 à 7 mL/kg **au moins 4 h avant**, et non « 2 à 4 h avant ». Le conseil affiché « un grand verre d'eau au moins 2 h avant » reste un [CHOIX PROJET] prudent.
- **Shirreffs 1996** : non retrouvé. La valeur 1,25 à 1,5 L par kg perdu s'appuie sur Sawka 2007 (« environ 1,5 L par kg »).
- **FC plus basse d'environ 10 bpm dans l'eau** : non vérifiée. Sans objet ici puisque l'intensité est au ressenti seul (décision 3).
- **Table de sudation, eau chaude** : 0,5 L/h au-delà de 24 °C **sous-estime** les mesures publiées en eau chaude (0,57 L/h à 30 °C ; 0,76 L/h à 27 °C et 1,25 L/h à 32 °C en course de 5 km). Une ligne > 28 °C est ajoutée (voir table).

### Valeurs et statut
| Valeur | Statut | Source |
|---|---|---|
| 0 g/h pendant si < 75 min (piscine) | Publiée (pas de besoin < 45 min ; petites quantités 45–75 min, irréalistes en nageant) | Thomas, Erdman, Burke 2016, MSSE 48(3):543-568 — https://pubmed.ncbi.nlm.nih.gov/26891166/ |
| 30–60 g/h de 1 h à 2 h 30 | Publiée | Thomas 2016 ; Kerksick 2017 JISSN 14:33 — https://jissn.biomedcentral.com/articles/10.1186/s12970-017-0189-4 |
| ~60 g/h pour 2–3 h ; ~90 g/h en multitransporteurs pour les efforts > 2 h 30, sportifs entraînés | Publiée | Jeukendrup 2014, Sports Med 44 Suppl 1:S25-33 — https://pubmed.ncbi.nlm.nih.gov/24791914/ |
| Plafond 60 g/h par défaut en eau libre, 90 g/h si intestin entraîné | [CHOIX PROJET] (décision 2 du porteur ; prudence digestive en position verticale et eau avalée) | — |
| Prises en eau libre : peu de données propres, recommandations extrapolées de la piscine ou d'autres sports ; 45 g de glucides dans 550 mL testés sur 10 km | Publiée (base de preuves faible) | Shaw et al. 2014, IJSNEM, et revue 2024 — https://acuresearchbank.acu.edu.au/item/898vz/nutrition-considerations-for-open-water-swimming ; https://www.ncbi.nlm.nih.gov/pmc/articles/PMC11597455/ |
| Pas de prise sous 1 h 30 ; seuil 1 h 30 | [CHOIX PROJET] | — |
| Rythme 30 min, première prise à 45–60 min | [CHOIX PROJET] (usages des nages longues) | — |
| Collation 30–60 g dans l'heure avant | [CHOIX PROJET] | — |
| Repas 1–4 g/kg, 1 à 4 h avant | Publiée | Thomas 2016 |
| Récupération 1–1,2 g/kg/h pendant 3–4 h si nouvelle séance < 24 h | Publiée | Thomas 2016 ; Kerksick 2017 |
| Sudation en piscine : 0,14 L/h à 22 °C, 0,57 L/h à 30 °C ; 0,31 L/h à 27,4 °C (105 min) ; 0,48 / 0,76 / 1,25 L/h à 23 / 27 / 32 °C (5 km à allure de course) | Publiée (petits effectifs) | https://iris.unipa.it/bitstream/10447/60372/5/Macaluso%20SCISPO%202011.pdf ; https://www.iat.uni-leipzig.de/datenbanken/iks/ta/Record/4018036 ; https://www.iat.uni-leipzig.de/datenbanken/iks/dvmf/Record/4023268 |
| Sudation plus faible dans l'eau qu'à terre | Publiée | Cox 2002 (ci-dessus) ; https://pubmed.ncbi.nlm.nih.gov/20861525/ |
| Eau libre en compétition élite : 1,1 à 2 L/h (eau chaude) | Publiée, hors cible loisir | https://pmc.ncbi.nlm.nih.gov/articles/PMC11901785/ |
| Hydratation : boire selon la soif ; prévention de l'hyponatrémie | Consensus | Hew-Butler et al. 2015, Clin J Sport Med 25(4):303-320 — https://bjsm.bmj.com/content/49/22/1432.long |
| Plafond 400 mL/h pendant en eau libre | [CHOIX PROJET] (prudence hyponatrémie ; on avale aussi de l'eau) | — |
| Avant : 5–7 mL/kg au moins 4 h avant | Publiée | Sawka et al. 2007, MSSE 39(2):377-390 — https://pubmed.ncbi.nlm.nih.gov/17277604/ |
| Après : ~1,5 L par kg perdu | Publiée | Sawka 2007 |

### Table de sudation dans l'eau retenue (sans pesée) — [CHOIX PROJET], cohérente avec les mesures ci-dessus
| Eau | Sudation estimée |
|---|---|
| < 18 °C | 0,2 L/h |
| 18–24 °C (défaut) | 0,3 L/h |
| > 24–28 °C, ou combinaison en eau ≥ 22 °C | 0,5 L/h |
| > 28 °C | 0,8 L/h |

Avec le plafond de 400 mL/h, la boisson pendant reste ≤ 400 mL/h même en eau chaude : un déficit modéré est préféré au risque d'hyponatrémie (Hew-Butler 2015). La table est à faire relire par un diététicien du sport (Q12/R5).

## Note technique (revue + QA du 111, 08/12/2026) — à trancher par l'architecte avant le 084
`EngineParameters.sportRules` est enregistré avec chaque séance et `DEFAULT` contient une entrée par sport. Dès que `SWIMMING` existera, **toutes** les séances enregistrées (vélo compris) porteront cette clé et deviendront illisibles pour les versions 111 à 083 (rétrogradation, ou import d'un export plus récent) : `SerializationException`, sans plantage (cibles enregistrées utilisées, échéancier `DEFAULT`). Choisir entre une relecture tolérante des clés de sport inconnues et une limite acceptée et documentée. À traiter aussi : affichage d'une séance sans prise pendant (avertissement `CAPPED_AT_SOFT_CAP` alors que `capped = false`, étape `WATER_FLOOR` non nulle, `compositionTargets()` à 0).

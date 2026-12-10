# Ticket 084 — Règles métier propres à un sport (natation, ski de fond) — étude PO

- **Statut** : étude PO validée par le porteur (07/12/2026) ; note technique tranchée et **découpage en tickets 084-a à 084-j proposé par l’architecte et validé par le porteur (08/12/2026)** ; questions au PO **répondues le 08/12/2026** (11 tranchées par le PO ; Q1, Q7 et Q14 tranchées par le porteur le 08/12, voir « Décisions du porteur (08/12/2026) »)
- **Taille** : M (métier) ; réalisation découpée en 10 tickets S/M (voir « Découpage »)
- **Dépendances** : 083 (catalogue des sports), 109 à 112 (ADR 013, fusionnés)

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
- [x] CA2. La natation apparaît dans l'onboarding, le profil, le formulaire de séance, l'historique et l'import Intervals.icu, avec un libellé et une icône originale (pas de copie de Bike Fuel). *(Atteint au 084-j, 09/12/2026 : `SportUi.offered` supprimé, icône `ic_sport_swimming`.)*

**Piscine**
- [ ] CA3. Séance piscine de 60 min : l'échéancier pendant est **vide** (0 g de glucides, 0 mL d'eau, 0 mg de sodium, aucune prise). Les conseils « avant » (repas ou collation riche en glucides 2 à 3 h avant ; un grand verre d'eau au moins 2 h avant) et « après » (boire selon la soif ; repas habituel) sont affichés.
- [ ] CA4. Séance piscine de 2 h : toujours 0 pendant ; une collation de 30 à 60 g de glucides est prescrite dans l'heure qui précède. *(Précision, décision PO 08/12, Q8 : collation à partir de 1 h 15 (75 min inclus), en piscine et en eau libre, avec ou sans ravitaillement ; repas 2–3 h avant et verre d'eau affichés pour toutes les séances de natation ; pas de message « accompagnateur » en piscine.)*
- [ ] CA5. Quelle que soit la durée en piscine, aucune eau et aucun sodium ne sont prescrits pendant la séance.

**Eau libre**
- [ ] CA6. Eau libre **sans ravitaillement déclaré** : 0 pendant, quelle que soit la durée ; au-delà de 2 h, le message « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur » s'affiche. *(Décision PO 08/12, Q3 : « au-delà de 2 h » = strictement plus de 120 min ; eau libre seulement.)*
- [ ] CA7. Eau libre avec ravitaillement, séance ≤ 1 h 30 : 0 pendant (report avant/après comme CA4). *(Décision PO 08/12, Q3 : 1 h 30 pile = aucune prise ; prises au-delà de 1 h 30.)*
- [ ] CA8. Eau libre avec ravitaillement, ~~1 h 30 à 2 h 30 : 30 à 60 g/h de glucides~~ **plus de 1 h 30 jusqu'à 2 h 30 inclus : glucides = matrice du ressenti, plafonnée à 60 g/h, sans plancher (« 30–60 g/h » = fourchette publiée indicative)** *(décision PO 08/12, Q3 et Q5)*, prises **toutes les 30 min**, première prise entre 45 et 60 min. *(Décision PO 08/12, Q1 et Q2 : l'intervalle du sport prime sur la préférence du profil ; eau plate et sel suivent la même fenêtre que les glucides — rien avant 45 min ni dans les 15 dernières minutes. Intervalle modifiable entre 20 et 45 min : **à valider par le porteur**.)*
- [ ] CA9. Eau libre avec ravitaillement, 3 h : glucides **≤ 60 g/h** par défaut ; **≤ 90 g/h seulement** si « intestin entraîné » est coché au profil *(décision PO 08/12, Q4 : et seulement au-delà de 2 h 30 ; à 2 h 30 pile, 60 g/h)* ; eau **≤ 400 mL/h et ≤ sudation estimée** ; sodium = règle existante appliquée à ce volume (pas de plancher fixe de 200 mg/h si le volume est faible) ; prises toutes les 30 min, première entre 45 et 60 min.
- [ ] CA10. Aucun texte ne laisse entendre que la nutrition protège du froid, de l'hypothermie ou de la désorientation.

**Sudation dans l'eau**
- [ ] CA11. La sudation natation est calculée **uniquement** à partir de la température de l'eau et de la combinaison (table de la section « Sources vérifiées »), jamais avec la table à terre ni la température de l'air. *(Décision PO 08/12, Q6 : ni profil de sudation, ni intensité, ni poids ; Q12 : bornes de la table dans « Réponses du PO ».)*
- [ ] CA12. Par défaut (champ non renseigné) : eau 18–24 °C, sans combinaison. Le formulaire propose un réglage **facultatif** de la température de l'eau et de la combinaison. *(Décision PO 08/12, Q12 : températures acceptées 0 à 40 °C ; combinaison sans température = 0,3 L/h.)*
- [ ] ~~CA13. Si une pesée avant/après est saisie, elle remplace l'estimation (méthode existante).~~ *Retiré, décision PO 08/12 (Q7) : la pesée n'existe pas dans l'appli. Fiche « pesée » pour tous les sports : à valider par le porteur.*
- [ ] CA14. Après la séance : boire selon la soif~~, ou 1,25 à 1,5 L par kg perdu si une pesée est saisie~~ ; aucun message « bois beaucoup » ni volume ~~au-delà~~ chiffré. *(Décision PO 08/12, Q7 : branche « pesée » retirée ; Q9 : le conseil CAL-3, 24–30 g de glucides dans les 15 min, s'affiche aussi, puis « repas habituel » ; recharge 1–1,2 g/kg/h hors de cette version.)*

**Intensité, rappels, Intervals.icu**
- [ ] CA15. Intensité au **ressenti seul** (~~3 niveaux existants~~ **les 5 niveaux nommés et le RPE 1–10, comme en course à pied** — décision PO 08/12, Q10) ; pas d'allure aux 100 m ni de FC dans cette version.
- [ ] CA16. Aucune notification pendant une séance de natation. L'écran de séance affiche le plan de ravitaillement en une carte lisible par l'accompagnateur (heure de chaque prise, quantité). *(Q14 : « Démarrer » seulement en eau libre avec ravitaillement, chrono et prochaine prise sans notification — recommandation PO, **à valider par le porteur**.)*
- [ ] CA17. Import Intervals.icu : `Swim` → natation piscine, `OpenWaterSwim` → natation eau libre (sans ravitaillement par défaut). Type inconnu : comportement actuel inchangé.

**Sources et santé**
- [ ] CA18. Toutes les valeurs ci-dessus sont reportées dans `engine/SOURCES.md` par le développeur, avec le statut indiqué dans « Sources vérifiées » (source publiée ou [CHOIX PROJET]).
- [ ] CA19. Les tests du moteur couvrent CA3 à CA9 et CA11 à CA13 (cas limites : 1 h 30 pile, 2 h 30 pile, eau < 18 °C, eau > 28 °C, combinaison).
- [ ] CA20. Relecture par un diététicien du sport recommandée avant publication (Q12/R5), en particulier la table de sudation et le plafond de 400 mL/h. *(Ajout PO 08/12 : et les seuils de l'avertissement « eau chaude » de CA21.)* *(Ajout PO 09/12, relecture du 084-g : et le seuil « 60 g de glucides ou 300 mL par prise » de l'avertissement « grosse prise » s'il est retenu, et les bornes de l'intervalle des arrêts, 20 à 45 min.)* *(Ajout du 119, 09/12 : plafond par arrêt retenu, 60 g de glucides et 300 mL d'eau [P], et seuil d'alerte de l'échéancier à + 10 % (66 g / 330 mL).)*
- [ ] CA21 *(ajout, décision PO 08/12, Q11)*. Avertissement « eau chaude », distinct de celui de l'air, quand l'eau est au-delà de 28 °C, ou quand la combinaison est portée dans une eau au-delà de 24 °C ; son texte ne laisse pas entendre que boire protège de la chaleur.
- [ ] CA22 *(ajout, décision PO 08/12, Q13)*. Pas de règle de composition propre à l'eau libre ; l'écran du plan d'eau libre affiche l'aide « Au ravitaillement, privilégie une boisson glucidique et des gels ; évite ce qui se mâche. »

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

## Décision de l'architecte sur la note technique (08/12/2026)
Vérifiée dans le code de `develop` (109 à 112 fusionnés) : `EngineParameters.kt`, `SportRules.kt`, `session/SessionEngine.kt`, `HydrationCalculator.kt`, `PerceivedEffortCarbCalculator.kt`, `data/.../BackupFormat.kt`, `SessionEntity.kt`, `FuelDatabase.kt` (schéma 8).

### (a) Clé de sport inconnue dans `sportRules` : relecture tolérante **et** limite documentée pour les versions déjà construites
**Décision** :
1. **Relecture tolérante, à partir du 084-b** : le champ `EngineParameters.sportRules` reçoit un sérialiseur dédié (`:engine`) qui **écrit exactement le même JSON** qu'aujourd'hui (clés = noms des sports, dans l'ordre du catalogue) et qui, à la lecture, **ignore une entrée dont la clé n'est pas un sport connu**. Une valeur inconnue **à l'intérieur** d'une entrée d'un sport connu (ex. une future politique `DuringEffortPolicy`) reste une erreur de lecture : l'ignorer ferait calculer ce sport avec de mauvaises règles ; dans ce cas les cibles enregistrées restent utilisées (comportement actuel, sans plantage).
2. **Limite acceptée et documentée** pour les versions construites **avant** le 084-b (111 à 112) : elles ne peuvent pas être corrigées après coup. Effet réel nul ou borné :
   - ces versions ne sont pas publiées (Play Store mis de côté par le porteur) ; elles n'existent que sur le téléphone du porteur, et Android refuse d'installer une version plus ancienne par-dessus une plus récente (sauf désinstallation, qui efface les données) ;
   - **l'import d'un export plus récent** par une version plus ancienne est refusé proprement, en bloc, avec le message « version plus récente » : le 084-d fait passer la base de la version 8 à la **version 9** (colonnes d'eau), et `BackupCodec.decode` refuse un `schemaVersion` supérieur au sien **avant** toute lecture des séances. (Sans ce changement de schéma, le fichier aurait été refusé comme « abîmé », la constante `SWIMMING` étant inconnue de l'ancienne énumération `Sport` : jamais d'import partiel.)

**Pourquoi** :
- Le coût est faible (un sérialiseur d'une trentaine de lignes et deux tests, JSON écrit inchangé, corpus v7 intact) et il protège **tous les ajouts de sport futurs** : dès le 084-b, une version relira sans erreur les paramètres d'une séance de vélo écrits par une version qui connaît un sport de plus (même sans changement de schéma), et la recalculera à l'identique.
- Ignorer une **clé** inconnue est sûr : la séance relue a, elle, un sport connu (sinon la ligne elle-même serait illisible) ; les règles des autres sports ne servent jamais à son calcul ni à son échéancier.
- Une simple limite documentée aurait laissé le même piège à chaque nouveau sport, sans moyen de le corriger pour les versions déjà installées.
- Effet assumé : relus puis réécrits par une version qui ne connaît pas le sport, les paramètres perdent l'entrée de ce sport ; sans effet, puisque cette version ne peut pas calculer ce sport.

### (b) Séance sans prise pendant : le moteur rend un résultat cohérent, l'appli lit seulement `intakesDuring`
**Décision** (réalisée au 084-b, dans `SessionEngine.withoutIntakes`) : quand la décision est `IntakesDuringEffort.None(…)`, le résultat ne contient **plus rien qui décrive une cible pendant l'effort** :
1. **Avertissements** : chaque `WarningCode` est classé par un `when` **exhaustif** (le compilateur force le classement d'un futur code) en « cible pendant » (retiré en cas de `None` : `CAPPED_AT_SOFT_CAP`, `SHORT_SESSION_NO_INTAKE`, `INTENSITY_BELOW_TABLE` / `INTENSITY_ABOVE_TABLE` et `DURATION_ABOVE_TABLE` de la matrice des glucides, `WATER_LIMITED_BY_SWEAT_LOSS`, `WATER_CAPPED_AT_MAX`, `SODIUM_CAPPED_AT_MAX`, `SODIUM_RAISED_TO_MIN`…) ou « estimation de la perte » (gardé : `SWEAT_LOSS_CAPPED`, `TEMPERATURE_OUTSIDE_TABLE`, `BODY_MASS_FACTOR_BOUNDED`, `HEAT_STRESS`…). `EXPECTED_LOSS_ABOVE_TARGET` est **recalculé** sur la perte de poids attendue sans eau bue. La liste exacte est fixée et testée au 084-b.
2. **Étapes** : même classement exhaustif des `StepId` ; les étapes du calcul des cibles (matrice, plafond `SOFT_CAP`, cible et total des glucides ; eau nécessaire, `WATER_FLOOR`, `WATER_CEILING`, cible et total d'eau ; sodium) sont **retirées** au lieu d'être mises à 0 ; restent la durée, l'estimation de la perte sudorale et la perte de poids attendue. Le détail du calcul n'affiche donc ni plancher de 300 mL/h ni plafond de glucides pour une séance où l'on ne prend rien.
3. **Valeurs** : cibles et totaux à 0 (inchangé), `rawTargetGramsPerHour` à 0, `capped = false` ; perte sudorale gardée.
4. **`compositionTargets()`** : cibles à 0 et **plafond de séance `null`** (l'étape `SOFT_CAP` n'existe plus) ; cohérent, mais **l'appli n'ouvre ni la composition ni les horaires** d'une séance sans prise : elle lit `intakesDuring` (calcul de la saisie, ou recalcul par `SessionTargets` pour une séance enregistrée ; si seules les cibles enregistrées sont lisibles, des cibles toutes nulles valent « rien pendant »). Écrans : 084-f (résultat) et 084-g (carte de séance, plan, séance en cours).

**Pourquoi** : le moteur est la seule source des règles (ADR 006, ADR 013) ; si l'appli filtrait elle-même avertissements et étapes, chaque écran (résultat, détail, historique, page méthode) répéterait la règle. Ce changement de formule n'est atteignable qu'avec des règles non communes : aucun chiffre du vélo, de la course ni du trail ne change (corpus v7 vert), donc pas de nouvelle version du moteur au 084-b ; la v8 arrive avec les règles de la natation (084-c).

## Décisions de conception de l'architecte (08/12/2026)
Dans le cadre de l'ADR 013 (acceptée), qui laisse au 084 « la façon de stocker la variante ». Elles ne demandent pas de nouvel ADR ; `docs/architecture.md` (§ 4, § 5.2, § 5.4, § 6) est mis à jour par les tickets qui les réalisent.

- **D1. Un seul sport `SWIMMING`, deux variantes `WaterVenue { POOL, OPEN_WATER }`** (`:engine`, racine). Caractéristique du catalogue `Sport.waterVenues: Set<WaterVenue>` (vide à terre, les deux pour la natation) : lue par le formulaire (choix piscine / eau libre, champs d'eau à la place de la météo), l'import Intervals.icu et l'affichage. Pas de deuxième constante : l'utilisateur choisit « Natation » une fois (profil, onboarding, filtre de l'historique).
- **D2. Entrées du moteur** : `SessionInput.water: WaterConditions?` (`venue`, `temperatureCelsius?`, `wetsuit = false`) et `SessionInput.feedSupport: Boolean = false`. Contrôles (erreurs typées, noms indicatifs) : conditions d'eau pour un sport sans variante d'eau ⇒ erreur ; sport d'eau sans `venue` (ou variante absente de `waterVenues`) ⇒ erreur ; ravitaillement déclaré en piscine ⇒ erreur ; température de l'eau hors bornes ⇒ erreur. `WITH_FEED_SUPPORT` + `feedSupport` + eau libre ⇒ décision selon la durée minimale ; sinon `None(NO_FEED_SUPPORT)`.
- **D3. Sudation dans l'eau** : table par paliers dans le bloc `hydration` (comme prévu par l'ADR 013), lue seulement si `sweatSource = WATER` ; le refus de `WATER` à la construction de `SportRules` est levé. En `WATER`, la perte sudorale = valeur de la table (température de l'eau, combinaison), **sans** les facteurs de l'air (température, humidité) — et, sous réserve de la réponse du PO (Q6), sans les facteurs profil, intensité et poids ; l'avertissement chaleur de l'air n'est pas évalué. Le reste de la chaîne est inchangé (déficit toléré, garde-fous, plafond du sport 400 mL/h, sodium et son plancher effectif).
- **D4. Avant / après et message « accompagnateur »** : calculés **par le moteur** (seuils et quantités dans de nouveaux champs de `SportRules`, `null` = rien, donc règles communes inchangées) et rendus comme des **codes** dans `SessionResult` (conseils avant / après, avertissement « séance longue en eau libre sans ravitaillement ») ; les textes, tutoyés, sont dans l'appli. Aucun texte ne parle de froid, d'hypothermie ni de désorientation (CA10).
- **D5. Catalogue** : `remindersDuringEffort` (vrai à terre, faux en natation ; ADR 013) ; `container` devient **facultatif** (`null` = aucun contenant porté : natation). « Gel dans la combinaison » et « ravitaillement accompagnateur » sont des **mots du plan d'eau libre** (carte accompagnateur), pas des contenants de la piste « boire en continu », qui n'existe pas en natation (`continuousHydration = false`).
- **D6. Masquage pendant la réalisation** : dans `ui/SportUi`, un champ provisoire `offered` (faux pour `SWIMMING`) retire la natation des listes de choix (onboarding, profil, formulaire, filtre de l'historique) et `IntervalsSportTypes.typesOf(SWIMMING)` reste vide jusqu'au 084-h. Chaque ticket est ainsi livrable avec la CI verte sans montrer un sport incomplet. Le 084-j rend la natation visible et **supprime** `offered` (plus aucun lecteur ne distingue les sports).
- **D7. Données** : base Room **8 → 9** (migration automatique) : colonnes facultatives `session.waterVenue`, `waterTempC`, `wetsuit`, `feedSupport` ; `SessionRequest` gagne les mêmes champs avec valeurs par défaut (`FORMAT_VERSION` reste 1, ajout compatible) ; export : champs facultatifs de `BackupSession` (`BACKUP_FORMAT_VERSION` reste 2, comme aux tickets 049 et 097), `schemaVersion` 9. Le triathlon (085-b) prendra la version 10.
- **D8. Échéancier et rappels** : `scheduleFor(SWIMMING)` porte l'intervalle (30 min) et la fenêtre de début (45 min) ; l'arbitrage avec la préférence du profil attend la réponse du PO (Q1). Sans piste « boire en continu », les boissons de l'eau libre sont planifiées **comme des prises** (`IntakeScheduler`). `remindersDuringEffort = false` ⇒ aucune alarme ni notification de prise, aucune demande d'autorisation d'alarme exacte au démarrage.
- **D9. Corpus figé** : `golden/engine-v7/` n'est **pas touché** (fichier ni empreinte) ; son test reçoit **une seule** exception nommée et justifiée : la clé `engineVersion` (attendu 7, obtenu `ENGINE_VERSION` = 8). Tout le reste doit rester identique : c'est la preuve que le vélo, la course et le trail ne changent pas. Un nouveau corpus `golden/engine-v8/` (natation comprise) est produit une fois au 084-c, avec sa propre empreinte.

## Découpage en tickets (architecte, 08/12/2026) — validé par le porteur le 08/12/2026
Ordre de livraison ; chaque ticket est livrable seul, CI verte, sans montrer un sport incomplet (D6).

| Ticket | Objet | Taille | Dépend de | CA du 084 |
|---|---|---|---|---|
| [084-a](084-a-natation-maquettes.md) | Maquettes (designer-ux) : saisie, résultat « rien pendant » + avant / après, carte accompagnateur, séance en cours, icône originale — validées par le porteur, sans code | S | réponses du PO (textes) | CA2 (icône), CA3, CA6, CA10, CA16 (forme) |
| [084-b](084-b-natation-moteur-entrees-eau-seance-sans-prise.md) | Moteur 1 : relecture tolérante de `sportRules`, séance sans prise cohérente (note technique), `WaterVenue`, `SessionInput.water` / `feedSupport`, table de sudation dans l'eau — sans sport nouveau, aucun chiffre changé (v7) | M | 112 | CA11, CA12 (moteur), CA19 (partie) |
| [084-c](084-c-natation-moteur-regles-version-8.md) | Moteur 2 : `Sport.SWIMMING` (masqué), règles de la natation, conseils avant / après, message accompagnateur, champs d'eau de `SessionRequest`, `ENGINE_VERSION = 8`, corpus `engine-v8`, `engine/SOURCES.md` | M | 084-b, Q1–Q9 du PO | CA1, CA3–CA9, CA18, CA19 |
| [084-d](084-d-natation-donnees-room-export.md) | Données : base 8 → 9 (colonnes d'eau), enregistrement, export / import | S | 084-c | CA12 (stockage), CA2 (historique, partie données) |
| [084-e](084-e-natation-saisie.md) | Saisie : piscine / eau libre, ravitaillement, température de l'eau, combinaison, ressenti seul ; modification et replanification | M | 084-a, 084-d | CA12, CA15, CA2 (formulaire) |
| [084-f](084-f-natation-resultat-et-conseils.md) | Résultat et détail du calcul : « rien pendant » et sa raison, conseils avant / après, message accompagnateur, sudation dans l'eau, plafond retenu et son origine | M | 084-e | CA3–CA7, CA10, CA14 |
| [084-g](084-g-natation-plan-et-seance-en-cours.md) | Plan d'eau libre (boissons en prises, intervalle du sport), carte de séance sans ravito, séance en cours sans rappel, carte accompagnateur | M | 084-f, Q1 du PO | CA8, CA9 (plan), CA16 |
| [084-h](084-h-natation-intervals-icu.md) | Intervals.icu : `Swim` → piscine, `OpenWaterSwim` → eau libre sans ravitaillement | S | 084-e (fusion après 084-g, juste avant 084-j) | CA17 |
| [084-i](084-i-natation-page-methode.md) | Page « Comment c'est calculé » : la natation (règles, table, sources) | S | 084-c | CA10, CA18 (affichage) |
| [084-j](084-j-natation-catalogue-visible.md) | Catalogue visible : onboarding, profil, historique, accueil, icône définitive ; retrait de `offered` ; recette PO | S | 084-a à 084-i | CA2, CA20 (rappel) |

Parallélisme possible : 084-a avec 084-b et 084-c ; 084-i dès 084-c ; 084-h développé en parallèle de 084-f / 084-g mais fusionné juste avant 084-j. Les tickets 084-c, 084-e, 084-f et 084-g attendent les réponses du PO indiquées.

**Hors du découpage** (à décider par le PO, Q7) : la **pesée avant / après** citée par CA13 et CA14 n'existe pas dans l'appli (aucune saisie ni calcul de pesée dans le code ni dans `docs/besoins.md`) ; « méthode existante » est donc à remplacer par une décision : retirer ces deux branches des CA, ou ouvrir un ticket propre (pour tous les sports). **Décision PO 08/12 (Q7)** : branches retirées du 084 ; fiche « pesée » pour tous les sports recommandée plus tard, à valider par le porteur.

## Questions au PO (architecte, 08/12/2026) — sans réponse ici
Elles bloquent les tickets indiqués ; les réponses sont à écrire dans cette fiche, puis reportées dans les tickets.

1. **Intervalle des prises en eau libre** (bloque 084-c, 084-g) : la règle du sport (toutes les 30 min, première prise entre 45 et 60 min) et la **préférence d'intervalle du profil** (20 min par défaut, ou un autre choix du sportif) : laquelle l'emporte pour une séance de natation ? Le sportif peut-il modifier l'intervalle d'une séance de natation (compteur 5–120 min de l'écran des horaires), ou l'intervalle est-il fixé par le sport ? Rappel technique : avec un intervalle de 30 min et 45 min sans prise au début, l'échéancier place la première prise à 60 min ; avec 20 min, il la placerait aussi à 60 min, puis toutes les 20 min. (Proposition de l'ADR 013 : la règle du sport gagne quand elle est définie.)
2. **Fin de séance sans prise** (bloque 084-c) : combien de minutes sans prise à la fin d'une séance d'eau libre (`noCarbLastMinutes`, « à fixer par le PO » dans l'ADR 013) ? Aujourd'hui 15 min pour tous les sports.
3. **Bornes exactes** (bloque 084-c, CA19) : à **1 h 30 pile**, prises ou non (CA7 dit « ≤ 1 h 30 : 0 pendant », CA8 « 1 h 30 à 2 h 30 : 30–60 g/h ») ? Même question pour « au-delà de 2 h » (message accompagnateur, CA6) et pour **2 h 30 pile** (CA8 ou CA9).
4. **Plafond « intestin entraîné »** (bloque 084-c) : 90 g/h s'applique-t-il dès que les prises sont permises (≥ 1 h 30), ou **seulement au-delà de 2 h 30** ? Avec la matrice actuelle, un nageur « intestin entraîné » à allure Course dépasse 60 g/h dès environ 2 h 15, ce que CA8 (30–60 g/h jusqu'à 2 h 30) interdit.
5. **Plancher de 30 g/h** (bloque 084-c) : CA8 donne 30–60 g/h de 1 h 30 à 2 h 30, mais la matrice du ressenti donne 15 g/h (Très facile) ou 25 g/h (Facile) à 1 h 30. Faut-il relever ces cas à 30 g/h, ou « 30–60 » est-il une fourchette indicative et la matrice s'applique telle quelle ?
6. **Facteurs de la sudation dans l'eau** (bloque 084-b) : CA11 dit « uniquement » température de l'eau et combinaison. Confirmer que le **profil de sudation** (léger / moyen / fort), l'**intensité** et le **poids** n'entrent pas dans le calcul en natation (un « gros transpirant » aurait la même estimation qu'un autre).
7. **Pesée avant / après** (CA13, CA14) : la fonction n'existe pas (voir « Hors du découpage »). Retirer ces branches des CA de la natation, ou ouvrir une fiche « pesée » pour tous les sports ?
8. **Collation et conseils avant** (bloque 084-c, 084-f) : à partir de quelle durée la collation de 30–60 g « dans l'heure avant » est-elle prescrite (CA4 la cite à 2 h ; l'étude parle de 75 min) ? Est-elle prescrite aussi en eau libre **avec** ravitaillement ? Le repas 2–3 h avant et le verre d'eau s'affichent-ils pour **toutes** les séances de natation, y compris courtes ? Pas de message « accompagnateur » pour une longue séance en **piscine** : confirmer.
9. **Récupération** (bloque 084-c, 084-f) : le conseil de récupération actuel (24–30 g de glucides dans les 15 min, CAL-3) s'affiche-t-il aussi après la natation, **en plus** de « bois selon ta soif ; repas habituel » (CA3, CA14), ou est-il remplacé ? La recharge 1–1,2 g/kg/h « si nouvelle séance < 24 h » de l'étude est-elle bien hors de cette version ?
10. **Niveaux d'intensité** (bloque 084-e) : CA15 parle de « 3 niveaux existants », mais le formulaire propose aujourd'hui 5 niveaux nommés (Très facile à Course) et le RPE 1–10. Proposer la même chose qu'en course à pied ?
11. **Chaleur dans l'eau** (bloque 084-c, 084-f) : faut-il un avertissement pour une eau > 28 °C, ou pour la combinaison en eau ≥ 22–24 °C (l'étude cite un risque de chaleur accru) ? L'avertissement chaleur actuel, fondé sur l'air, ne s'applique plus en natation.
12. **Table de sudation aux bornes** (bloque 084-b) : quelle ligne s'applique à 18 °C, 24 °C et 28 °C pile ? En combinaison, de 18 à 22 °C : 0,3 L/h ? En combinaison au-delà de 28 °C : 0,8 L/h ? Quelles températures d'eau accepter à la saisie (proposition technique : 0 à 40 °C) ?
13. **Composition du plan d'eau libre** (bloque 084-g) : la proposition automatique doit-elle préférer les **boissons** (l'étude : « boisson liquide préférée » au ravitaillement bateau) et limiter le nombre de gels « dans la combinaison » ?
14. **Démarrage d'une séance de natation** (bloque 084-g) : le téléphone reste au bord ou sur le bateau. Faut-il proposer « Démarrer la séance » (chrono et carte accompagnateur à l'heure réelle), ou seulement afficher le plan aux heures prévues à partir de l'heure de départ saisie ?

## Réponses du PO (08/12/2026)
Légende : **[PO]** tranché par le PO, cohérent avec les décisions du porteur du 07/12 ; **[PORTEUR]** vrai choix produit, à valider par le porteur (recommandation du PO indiquée). Statuts des valeurs : source publiée, ou **[CHOIX PROJET]**. Convention retenue pour tous les seuils de durée de la natation : « au-delà de X » = **strictement plus de X** ; « à partir de X » = X inclus.

**Q1. Intervalle des prises en eau libre** — [PO] pour la règle, **[PORTEUR]** pour la liberté de le modifier.
- [PO] La **règle du sport gagne** sur la préférence du profil (proposition de l'ADR 013) : la préférence de 20 min a été pensée pour le vélo et la course (prise en roulant, bidon à la main) ; en eau libre, chaque prise est un **arrêt** (nageur à la verticale, gourde tendue par l'accompagnateur), et les usages des nages longues sont de 20 à 30 min [CHOIX PROJET, étude §4]. Défaut 30 min, première prise à 60 min (fenêtre de début de 45 min).
- [PORTEUR] Modifiable ou non : recommandation du PO = **modifiable, mais borné à 20–45 min** pour la natation [CHOIX PROJET] (au lieu de 5–120 min). Sous 20 min, les arrêts se multiplient (temps perdu, froid) ; au-delà de 45 min, chaque prise devient un gros volume d'un coup (glucides et eau), mal toléré à la verticale. Le nageur adapte ainsi le plan au rythme réel des ravitaillements (bateau, ponton à chaque tour).

**Q2. Fin de séance sans prise** — [PO] : **15 min, règle commune inchangée** (`noCarbLastMinutes = null`). Aucune donnée propre à l'eau libre ne justifie une autre valeur ; avec des créneaux toutes les 30 min, passer à 20 min ne changerait presque aucun plan. [CHOIX PROJET], déjà en vigueur pour les autres sports (RAV-4 CA2).
- **Ajout lié (084-c / 084-g)** : en natation (sport sans piste « boire en continu »), l'**eau plate et le sel** suivent la **même fenêtre que les glucides** (aucune prise avant 45 min ni dans les 15 dernières minutes). Sinon l'échéancier placerait un arrêt « eau » à 30 min, contraire à CA8 (« première prise entre 45 et 60 min »). Vélo, course, trail inchangés.

**Q3. Bornes exactes** — [PO], fidèle au texte validé des CA :
- **1 h 30 pile : aucune prise** (CA7 « ≤ 1 h 30 : 0 pendant ») ; prises **au-delà de 1 h 30** (91 min et plus). Pour les règles communes (seuil 0), la comparaison stricte ne change rien.
- Message « accompagnateur » : **au-delà de 2 h** (2 h pile : pas de message ; 2 h 01 : message).
- **2 h 30 pile** : relève de CA8 (plafond **60 g/h**, même avec intestin entraîné) ; 90 g/h possible seulement **au-delà de 2 h 30**.

**Q4. Plafond « intestin entraîné »** — [PO] : **90 g/h seulement au-delà de 2 h 30** ; de 1 h 30 à 2 h 30, 60 g/h pour tous. C'est le sens de la décision 2 du porteur (« eau libre **longue** ») et de la source : ~60 g/h pour 2–3 h, ~90 g/h en multitransporteurs pour les efforts > 2 h 30 (Jeukendrup 2014, Sports Med 44 Suppl 1:S25-33). Nouveau champ de `SportRules` (durée minimale du plafond « intestin entraîné », commun `null`).

**Q5. Plancher de 30 g/h** — [PO] : **pas de plancher** ; « 30–60 g/h » de CA8 est la **fourchette publiée** (Thomas 2016 ; Kerksick 2017), la cible est celle de la **matrice du ressenti telle quelle**, plafonnée à 60 g/h. Comme à terre, la matrice abaisse la cible à faible intensité (Jeukendrup 2014 : recommandations abaissables à faible intensité absolue). Effet utile en eau libre : une sortie très facile de 1 h 45, qui n'a qu'un arrêt (à 60 min), reçoit environ 30 g à cet arrêt au lieu de plus de 50 g avec un plancher de 30 g/h.

**Q6. Facteurs de la sudation dans l'eau** — [PO] : **confirmé, uniquement la température de l'eau et la combinaison** (CA11, validé). Ni profil de sudation, ni intensité, ni poids : les mesures publiées dans l'eau sont peu nombreuses, sur de petits effectifs, et aucune ne donne de coefficient par profil (Cox 2002 : écarts individuels importants, sans modèle) ; multiplier une table déjà [CHOIX PROJET] par des facteurs établis **à terre** donnerait une précision illusoire. Effet borné : l'eau pendant est limitée à 400 mL/h et à 80 % de la perte estimée, et ne concerne que l'eau libre avec ravitaillement au-delà de 1 h 30. Le détail du calcul l'indique (« estimation moyenne d'après l'eau »).

**Q7. Pesée avant / après** — [PO] pour la natation, **[PORTEUR]** pour une fiche nouvelle.
- [PO] La pesée **n'existe pas** dans l'appli : les branches « pesée » de CA13 et CA14 sont **retirées du 084** (barrées ci-dessus, trace gardée). Après la séance : « bois selon ta soif », sans volume chiffré.
- [PORTEUR] Recommandation du PO : **ouvrir plus tard une fiche « pesée avant / après » pour tous les sports**, priorité basse. C'est la méthode de référence pour connaître sa propre sudation (Sawka et al. 2007, ACSM, MSSE 39(2):377-390) et elle personnaliserait l'eau de tous les sports ; mais elle demande une saisie, un calcul et des garde-fous propres (R5 : ne jamais pousser à boire plus que la perte).

**Q8. Collation et conseils avant** — [PO] :
- **Collation de 30–60 g dans l'heure avant : à partir de 1 h 15 (75 min inclus)**, en piscine **et** en eau libre, **avec ou sans ravitaillement**. Seuil de 75 min : au-delà, la position de consensus recommande des glucides pendant l'effort (Thomas, Erdman, Burke 2016) ; comme la première prise en eau libre n'arrive qu'à 60 min, le début de séance repose sur ce qui a été mangé avant. [CHOIX PROJET] pour la quantité (étude §2).
- **Repas ou collation riche en glucides 2–3 h avant** et **grand verre d'eau au moins 2 h avant** : affichés pour **toutes** les séances de natation, courtes comprises (conseils simples, sans quantité, sans risque ; CA3).
- **Pas de message « accompagnateur » en piscine** : confirmé (on peut sortir de l'eau à tout moment).

**Q9. Récupération** — [PO] :
- Le conseil CAL-3 (24–30 g de glucides dans les 15 min) s'affiche **aussi** après la natation, **en plus** de « bois selon ta soif ; puis ton repas habituel » : même règle que les autres sports, aucune contradiction (une collation, puis le repas).
- La recharge 1–1,2 g/kg/h « si nouvelle séance < 24 h » est **hors de cette version** (confirmé) : l'appli ne sait pas si une séance suit. À reprendre avec le triathlon ou les doublés (085).

**Q10. Niveaux d'intensité** — [PO] : **la même chose qu'en course à pied** : les 5 niveaux nommés (Très facile à Course) et le RPE 1–10. « 3 niveaux existants » dans CA15 était une erreur de l'étude PO (corrigée ci-dessus). « Ressenti seul » signifie : ni puissance, ni FC, ni allure aux 100 m.

**Q11. Chaleur dans l'eau** — [PO] : **oui, un avertissement « eau chaude »**, distinct de celui de l'air, quand :
- l'eau est **au-delà de 28 °C** (mesures publiées : sudation 0,76 L/h à 27 °C et 1,25 L/h à 32 °C en 5 km à allure de course ; World Aquatics fixe 31 °C comme maximum en compétition d'eau libre — règlement à revérifier) ;
- ou la **combinaison** est portée dans une eau **au-delà de 24 °C** (World Triathlon interdit la combinaison aux groupes d'âge à partir de 22 °C jusqu'à 1 500 m et de 24,6 °C au-delà — https://triathlon.org/agegroup/about_ag/faq).
Seuils [CHOIX PROJET] appuyés sur ces repères. Texte proposé (tutoyé) : « Eau chaude : ton corps évacue mal la chaleur, même en nageant. Ralentis et écoute les signes de surchauffe ; boire davantage ne t'en protège pas. » Aucun texte sur le froid (CA10). Relecture qualifiée (CA20).

**Q12. Table de sudation aux bornes** — [PO] :
| Eau (sans combinaison) | Sudation estimée |
|---|---|
| moins de 18 °C | 0,2 L/h |
| de 18 à 24 °C inclus (défaut) | 0,3 L/h |
| plus de 24 et jusqu'à 28 °C inclus | 0,5 L/h |
| plus de 28 °C | 0,8 L/h |
- **Combinaison** : à partir de 22 °C, la valeur retenue est **la plus haute** entre la ligne de la température et 0,5 L/h (donc 0,5 L/h de 22 à 28 °C, 0,8 L/h au-delà de 28 °C) ; sous 22 °C, la combinaison ne change rien (0,2 ou 0,3 L/h).
- **Sans température saisie** : ligne 18–24 °C ; si la combinaison est cochée sans température, **toujours 0,3 L/h** (on ne déduit pas une eau chaude d'une combinaison ; hypothèse signalée).
- **Températures acceptées à la saisie : 0 à 40 °C** (proposition technique acceptée ; garde-fou de saisie [CHOIX PROJET]).

**Q13. Composition du plan d'eau libre** — [PO] : **pas de nouvelle règle du moteur** dans cette version. La proposition part des produits que le sportif sélectionne (c'est lui qui prépare ce que l'accompagnateur tendra) ; le moteur propose déjà boissons et gels selon les cibles. Un **texte d'aide** sur l'écran du plan d'eau libre suffit : « Au ravitaillement, privilégie une boisson glucidique et des gels ; évite ce qui se mâche. » La carte accompagnateur nomme « boisson tendue par l'accompagnateur » ou « gel dans la combinaison » selon le produit. Point de vigilance de recette : sur 3 h, aucune prise unique ne doit dépasser environ 60 g de glucides ni 300 mL ; sinon, fiche de suivi.

**Q14. Démarrage d'une séance de natation** — **[PORTEUR]**. Recommandation du PO : **proposer « Démarrer » seulement en eau libre avec ravitaillement**, pour l'accompagnateur qui tient le téléphone : chrono, heure réelle de la prochaine prise et carte de toutes les prises, **sans aucune notification ni son** ; rien à cocher (l'appli prescrit, elle ne contrôle pas). En piscine ou sans ravitaillement, pas de bouton « Démarrer » (il n'y a rien à suivre) : la fiche affiche les conseils avant / après. Alternative plus simple : jamais de « Démarrer », la carte affiche les heures prévues à partir de l'heure de départ saisie.

### Questions à soumettre au porteur (3)
1. **Intervalle des ravitaillements en eau libre** (Q1) : le nageur peut-il le changer ? Recommandation : oui, entre 20 et 45 min (30 min par défaut).
2. **Pesée avant / après** (Q7) : une fonction « pèse-toi avant et après » pour tous les sports, plus tard ? Recommandation : oui, fiche séparée, priorité basse ; la natation part sans.
3. **« Démarrer » une séance de natation** (Q14) : recommandation : seulement en eau libre avec ravitaillement, pour l'accompagnateur (chrono et prochaine prise, sans notification).

## Ce qui doit être validé par le porteur
- La décision sur la note technique (ci-dessus, (a) et (b)) et les décisions de conception D1 à D9.
- Le découpage 084-a à 084-j et son ordre ; le masquage provisoire de la natation pendant la réalisation (D6).
- Le sort de la pesée (Q7), si le PO propose une fiche nouvelle. *(PO 08/12 : proposée, priorité basse.)*
- Les deux autres points ouverts par les réponses du PO : intervalle des ravitaillements modifiable entre 20 et 45 min (Q1) ; « Démarrer » en eau libre avec ravitaillement seulement (Q14).

## Décisions du porteur (08/12/2026)
Le porteur suit les trois recommandations du PO :
1. **Q1 — Intervalle en eau libre modifiable** : oui, entre 20 et 45 min, 30 min par défaut (084-c CA3 ter, 084-g CA2).
2. **Q7 — Pesée avant / après** : oui, plus tard, pour tous les sports, dans une fiche séparée en priorité basse ([ticket 115](115-pesee-avant-apres-tous-sports.md)). La natation part sans elle.
3. **Q14 — « Démarrer »** : proposé seulement en eau libre avec ravitaillement (chrono et prochaine prise à l'heure réelle pour l'accompagnateur, sans notification ni rien à cocher) ; pas en piscine ni sans ravitaillement (084-g CA5 bis).

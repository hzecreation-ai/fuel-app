# BUG-042 — Ravito : la proposition de plan ne fait pas le meilleur choix de produits

- **Statut** : en revue (2ᵉ passage, branche `fix/BUG-042-choix-des-produits`, developpeur, 30/11/2026 : retours de la revue, de la QA et de la recette PO traités, BUG-067 à BUG-070 corrigés) — remarque du porteur (30/11/2026) ; cas n° 1 corrigé, cas n° 2 et 3 du porteur encore à relever ; revue et QA, seconde passe (30/11/2026) : validé, BUG-071 (mineur) ouvert
- **Gravité** : majeure (cœur de l'appli)
- **Dépendances** : 006 (moteur de composition), BUG-030 (proposition de plan revue), 028, 029

## Constat (porteur)
« Le calcul du ravito n'est pas top : il ne fait pas le meilleur choix dans les produits. »

## À faire
1. **Reproduire avec le porteur** : relever 2 ou 3 séances réelles (sport, durée, conditions), les produits disponibles et ce que l'appli propose, puis noter ce que le porteur attendait.
2. **Analyse PO** : définir les critères de « meilleur choix » et leur ordre de priorité. Par exemple :
   - atteindre la cible de glucides et le ratio glucose/fructose ;
   - limiter le nombre de produits différents ;
   - privilégier les favoris ;
   - utiliser des quantités réalistes (sachets entiers, bidons) ;
   - couvrir le sodium par la boisson ;
   - varier les textures sur les longues durées.
3. **Analyse développeur** : expliquer, à partir des cas relevés, pourquoi `:engine` choisit autrement aujourd'hui.
4. **Corriger** ensuite, avec des tests sur les cas réels du porteur.

## Cas réel n° 1 (porteur, S25, 30/11/2026)
- **Cible sur 3 h 00** : 167 g de glucides, 900 mL d'eau, 765 mg de sodium.
- **Favoris** :

  | Produit | Type | Glucides | Eau | Sodium |
  |---|---|---|---|---|
  | Gaume | Autre | 15 g | — | — |
  | ISO ta | Boisson | 30 g | 750 mL | 0 mg |
  | ISO ta sodium | Boisson | 30 g | 750 mL | 200 mg |
  | Protein bar | Barre | 20 g | — | — |
  | Protein bar X | Barre | 20 g | — | 200 mg |

- **Proposé par l'appli** : ISO ta 1 000 mL (40 g) + Protein bar ×6 (120 g). Résultat : 160 g de glucides, 1 000 mL d'eau, **0 mg de sodium**.
- **Message affiché** : « Sodium sous la cible : aucun favori ne permet de le compléter » — **faux**, puisque deux favoris contiennent du sodium.
- **Attendu par le porteur** : **ISO ta sodium plutôt qu'ISO ta**. Mêmes glucides et même eau, environ 267 mg de sodium sur 1 000 mL. Le reste du sodium peut venir d'une barre salée (Protein bar X).
- **Constats** :
  1. Entre deux produits équivalents en glucides et en eau, le moteur ne préfère pas celui qui rapproche le sodium de la cible.
  2. Le message de diagnostic sur le sodium est faux.
  3. Eau à 1 000 mL pour une cible de 900 mL, à cause du pas de 250 mL du ticket 028. C'est acceptable, mais le message pourrait l'expliquer plus simplement.

## Analyse développeur (30/11/2026)
Le test `ProposalProductChoiceTest` (`:engine`) reproduit le cas n° 1 avec ses valeurs exactes :
- séance de 3 h, 20 °C, 50 % d'humidité, profil et salinité moyens ;
- cibles : eau 300 mL/h et sodium 255 mg/h, soit 900 mL et 765 mg ; glucides 167 g.

Avant correction, le moteur rendait exactement le plan relevé par le porteur : ISO ta 1 000 mL + Protein bar × 6, 0 mg de sodium.

Causes dans `PlanComposer.proposePlan` :
1. **Le choix de la boisson ignore le sodium.** À l'étape eau, les boissons sont classées par volume du bidon, puis par identifiant. Elles sont ajoutées par 250 mL : chaque pas apporte la même eau, quelle que soit la boisson, donc c'est toujours la première de la liste qui est retenue. ISO ta et ISO ta sodium ont le même bidon (750 mL) : l'identifiant le plus petit l'emporte, ici ISO ta, créée en premier. Le sodium sert seulement à vérifier les plafonds, jamais à choisir.
2. **Le choix de la barre ignore le sodium.** À l'étape glucides, même logique : la plus grosse unité d'abord, puis l'identifiant. Protein bar et Protein bar X apportent toutes deux 20 g : Protein bar, qui a l'identifiant le plus petit, est prise 6 fois. Le sodium des aliments solides est bien compté dans les totaux, mais il ne joue pas dans le choix.
3. **L'étape sodium ne regarde que les pastilles**, c'est-à-dire les produits salés sans glucides ni eau. Le cas n° 1 n'en a pas : rien n'est ajouté.
4. **Le diagnostic est faux.**
   - `SODIUM_TARGET_NOT_REACHED` (« aucun favori ne permet de le compléter ») était émis dès que le sodium restait sous la cible, que des favoris salés existent ou non.
   - `WATER_TARGET_NOT_REACHED` (« Eau hors de la cible : bidons trop gros… ») servait aussi bien pour trop peu d'eau que pour trop d'eau.
   - Ces raisons étaient calculées juste après chaque étape, et non sur le plan final.

## Correction (developpeur, 30/11/2026)
Dans `PlanComposer.proposePlan` (`:engine`) :
1. **Entre produits comparables, le moteur prend celui qui rapproche le sodium de la cible.**
   - À chaque ajout (étapes eau et glucides), le moteur garde son choix habituel : la plus grosse unité qui tient sous les plafonds.
   - Parmi les produits *comparables* à ce choix, il retient celui qui rapproche le plus le sodium du plan de sa cible. « Comparable » : glucides et eau à ± 10 % par pas (250 mL pour une boisson, 1 unité sinon). À égalité, l'ordre habituel est gardé.
   - Une barre salée est donc prise tant qu'elle rapproche le sodium de la cible ; ensuite, la barre nature prend le relais.
   - Sans estimation hydratation, il n'y a pas de cible de sodium : rien ne change.
2. **Second essai pour la boisson, choisie sur le sodium seul.** C'est le cas d'une eau salée sans glucides face à une boisson sucrée. Ce plan n'est gardé que s'il remplit trois conditions :
   - il rapproche le sodium de la cible ;
   - il n'éloigne pas l'eau de sa cible ;
   - il garde les glucides dans la cible, ou au moins aussi près qu'avant (les solides compensent les glucides de la boisson).
3. **Plafonds et règles inchangés.**
   - Plafonds de BUG-006 et BUG-007 : 120 g/h de glucides ; sodium à cible + 10 % aux étapes eau et pastilles ; 1 500 mg/h. Le plafond d'eau conseillé est aussi appliqué à chaque ajout, comme avant.
   - Règles de BUG-030 gardées : boisson par 250 mL, dernier ajout permis s'il rapproche l'eau de la cible, chaque solide essayé en premier.
4. **Diagnostic vrai, établi sur le plan final.**
   - `WATER_TARGET_NOT_REACHED` est réservé à l'eau **sous** la cible : « Eau sous la cible : 250 mL de boisson en plus t'éloigneraient de la cible ou dépasseraient un plafond (eau, glucides, sodium). »
   - Nouveau `WATER_ABOVE_TARGET` : « Eau un peu au-dessus de la cible : les boissons se comptent par 250 mL, c'est la quantité la plus proche. » La valeur 250 vient de `drinkStepMl`.
   - `SODIUM_TARGET_NOT_REACHED` n'est émis que si un favori contient du sodium : « Sodium sous la cible : avec tes favoris, plus de sel t'éloignerait de la cible ou dépasserait un plafond. »
   - Nouveau `NO_SODIUM_FAVORITE` : « Aucun de tes favoris ne contient de sodium : mets une pastille de sel ou une boisson salée en favori. »

`ENGINE_VERSION` ne change pas : tables et paramètres sont identiques, seul le choix entre produits évolue.

## Résultat sur le cas n° 1
| | Avant | Après |
|---|---|---|
| Plan | ISO ta 1 000 mL + Protein bar × 6 | **ISO ta sodium 1 000 mL** + Protein bar X × 2 + Protein bar × 4 |
| Glucides / eau / sodium | 160 g / 1 000 mL / **0 mg** | 160 g / 1 000 mL / **667 mg** (cible 765) |
| Raisons affichées | « Eau hors de la cible… bidons trop gros… » ; « aucun favori ne permet de compléter le sodium » (faux) | « Eau un peu au-dessus de la cible : les boissons se comptent par 250 mL… » ; « Sodium sous la cible : avec tes favoris, plus de sel t'éloignerait de la cible… » |

Le sodium s'arrête à 667 mg, soit 87 % de la cible : c'est juste sous la zone de ± 10 %. Avec une 3ᵉ barre salée, il passerait à 867 mg (113 %), plus loin de la cible.

On atteindrait 800 mg en prenant 750 mL d'ISO ta sodium, 250 mL d'ISO ta et 3 barres salées, mais cela ajoute un produit au plan. Ce mélange n'est pas recherché (voir D3).

## Décisions métier à valider (PO / porteur)
- **D1 — « Comparable » : glucides et eau à ± 10 % par pas** (même tolérance que les jauges). Deux boissons de 10 g par 250 mL sont comparables, deux barres de 20 g aussi. Une barre de 15 g et une de 20 g ne le sont pas : l'ordre habituel joue alors (la plus grosse d'abord, chaque solide essayé en premier).
- **D2 — Une eau salée sans glucides peut remplacer la boisson sucrée**, à condition que les solides gardent les glucides dans la cible.
  - Exemple, avec ISO ta, une eau salée (300 mg pour 500 mL) et une barre de 20 g : le moteur propose 1 000 mL d'eau salée + 8 barres (600 mg de sodium), au lieu de 1 000 mL d'ISO ta + 6 barres (0 mg).
  - Sans aliment solide, la boisson sucrée reste.
- **D3 — Pas de recherche du « meilleur mélange ».** Le moteur reste glouton et déterministe. Il ne mélange pas deux boissons presque identiques pour gagner quelques dizaines de mg de sodium, ce qui limite le nombre de produits différents.
- **D4 — Sodium un peu sous la cible plutôt qu'au-dessus**, quand les deux options sont presque aussi proches de la cible (cas n° 1 : 667 mg plutôt que 867 mg). C'est la règle « plus proche de la cible » déjà en place.
- **D5 — Textes des raisons** (voir Correction, point 4) : à relire par le PO.

## Tests
- `engine/.../composition/ProposalProductChoiceTest.kt` (nouveau, 8 tests) :
  - cas n° 1 exact, avant/après, quel que soit l'ordre des favoris ;
  - boisson sans ou avec sodium, sans barre salée ⇒ ISO ta sodium ;
  - aucune source de sodium ⇒ `NO_SODIUM_FAVORITE` ;
  - sodium apporté par une barre seulement ⇒ 4 barres salées + 2 nature, 800 mg, dans la cible ;
  - forte chaleur (32 °C, 60 %, gros transpireur, sueur salée, 3 h à 80 g/h) ⇒ ISO ta sodium 3 250 mL, 5 barres salées, 9 pastilles ; les trois jauges dans la cible, aucun plafond dépassé ;
  - eau salée sans glucides, avec ou sans aliments solides (D2).
- `PlanComposerQaTest` :
  - Q-L01 attend désormais `NO_SODIUM_FAVORITE` (aucun favori) ;
  - Q-P05 est renforcé : la raison donnée pour l'eau suit le sens de l'écart, et `NO_SODIUM_FAVORITE` n'apparaît que sans favori salé.
- `docs/tests.md` : lignes Q-L01 et Q-P05 mises à jour.
- `FuelingViewModelTest` : les textes des nouvelles raisons sont distincts, et le pas de 250 mL est lu dans les paramètres.
- Aucun autre test modifié : `PlanComposerTest`, `ProposalRealisticCasesTest` (les 5 cas de BUG-030) et `HydrationRhythmTest` restent verts sans changement.
- `spotlessCheck lint test assembleDebug` vert. Couverture des instructions de `:engine` : 98,4 % (seuil 90 %).

## Comment tester
1. Sur le S25, crée les 5 favoris du cas n° 1 et une séance de 3 h (cibles 167 g, 900 mL, 765 mg), puis « Proposer un plan ». Attendu :
   - ISO ta sodium 1 000 mL, Protein bar X × 2, Protein bar × 4 ;
   - message eau : « Eau un peu au-dessus de la cible : les boissons se comptent par 250 mL… » ;
   - message sodium : « Sodium sous la cible : avec tes favoris, plus de sel… ».
2. Retire ISO ta sodium et Protein bar X des favoris, puis relance la proposition. Attendu : « Aucun de tes favoris ne contient de sodium… ».
3. Remets Protein bar X en favori, sans ISO ta sodium. Attendu : 4 barres salées et 2 nature, sodium dans la cible.

## Recette PO (30/11/2026)
**Verdict : validé pour le cas n° 1**, avec deux réserves non bloquantes (D2, texte « sous la cible ») et deux sujets à trancher par le porteur. Le ticket reste ouvert pour les cas n° 2 et 3.

### Qualité du plan proposé (cas n° 1)
- Calculs vérifiés : ISO ta sodium 1 000 mL = 40 g et 267 mg (200 mg / 750 mL) ; 2 barres X = 400 mg ; 4 barres nature = 80 g. Total : 160 g (96 % de la cible), 1 000 mL (111 %), 667 mg (87 %). Conforme à l'attente du porteur.
- Physiologiquement, le plan est **bon** : 53 g/h de glucides, 333 mL/h, 222 mg/h de sodium, soit environ 220 mg/L de liquide bu. C'est cohérent pour 3 h à 20 °C. Pour comparaison, les repères publiés pour les efforts de plus de 2 h vont d'environ 300 à 600 mg/h (ACSM 2007 ; Thomas, Erdman, Burke 2016), avec une large variabilité individuelle (fourchette publiée).
- Remarque hors périmètre : 6 barres « protéinées » en 3 h, c'est 120 g de glucides en solide. Les protéines et les graisses ralentissent la vidange gastrique et augmentent le risque de troubles digestifs à intensité élevée (Pfeiffer 2012 ; Jeukendrup 2017). Le moteur respecte les favoris du porteur, donc ce n'est pas un défaut de BUG-042. À reprendre dans le critère « varier les textures / part liquide-solide » de l'analyse PO (cas n° 2 et 3).

### Décisions
- **D1 — « Comparable » = glucides et eau à ± 10 % par pas : validé.** C'est simple, déterministe et aligné sur les jauges. Choix du projet [INCERTAIN] sur la valeur exacte, sans enjeu de santé.
- **D2 — Eau salée sans glucides à la place de la boisson sucrée : validé sous réserve.** Dans l'exemple, on passe de 6 à 8 barres en 3 h (2,7/h), tous les glucides venant alors du solide. Sur 3 h à 20 °C, quelques centaines de mg de sodium pèsent moins sur la performance et le confort que la tolérance digestive des glucides. Le consensus est que les glucides sont mieux tolérés en partie sous forme liquide, et que le sodium ne prévient pas l'hyponatrémie, dont la cause principale est l'excès d'eau (Hew-Butler 2015). **Proposition** : ne pas bloquer BUG-042, mais ouvrir un ticket de suivi pour ajouter un garde-fou à cet échange. Par exemple, il ne serait accepté que si le nombre d'unités solides par heure n'augmente pas, ou s'il reste au plus à 2 par heure. Valeur à fixer : choix du projet [INCERTAIN], **décision du porteur**.
- **D3 — Pas de recherche du « meilleur mélange » : validé.** Gagner 133 mg en 3 h (667 → 800 mg) est physiologiquement négligeable face à la variabilité de la sudation et de la concentration en sodium de la sueur (Baker 2017 : de 1 à plus de 3 fois selon les individus). Moins de produits différents, c'est plus simple à préparer et à suivre pendant l'effort.
- **D4 — Sodium un peu sous la cible plutôt qu'au-dessus : validé.**
  - Les deux options sont à égale distance : 98 mg sous la cible contre 102 mg au-dessus. Aucune n'est risquée : 867 mg en 3 h (289 mg/h) resterait sous les repères usuels.
  - En cas d'égalité, rester un peu en dessous est le bon réflexe. La cible de sodium est une estimation très incertaine (sueur non mesurée), et l'excès de sel n'apporte pas de bénéfice démontré, mais ajoute de la soif et une charge digestive (pastilles, barres salées).
  - **Tolérance proposée** : garder la règle « plus proche de la cible ». À distance quasi égale (écart de moins de 5 % de la cible entre les deux options), retenir l'option sous la cible. C'est le comportement actuel : le documenter comme règle, sans changer le code.
  - **À trancher par le porteur (suivi possible)** : élargir la zone « dans la cible » de la jauge **sodium seulement**, par exemple à − 20 % / + 10 %, au lieu de ± 10 %. La justification est l'incertitude de l'estimation. Avec cette zone, 667 mg (87 %) serait affiché « dans la cible » au lieu de « sous la cible », ce qui évite une alerte inutile. Choix du projet [INCERTAIN].
- **D5 — Textes : validés avec retouches mineures.** Le tutoiement est respecté et le ton prescrit sans contrôler.
  - `WATER_ABOVE_TARGET` : OK. Proposition : « Eau un peu au-dessus de la cible : les boissons se comptent par 250 mL, c'est la quantité la plus proche de ta cible. »
  - `WATER_TARGET_NOT_REACHED` : OK.
  - `SODIUM_TARGET_NOT_REACHED` : correct, mais il peut inquiéter pour un écart de 13 %. Proposition : « Sodium un peu sous la cible : avec tes favoris, plus de sel t'éloignerait de la cible ou dépasserait un plafond. » À utiliser quand le sodium est à 80 % de la cible ou plus ; sinon garder « Sodium sous la cible ».
  - `NO_SODIUM_FAVORITE` : OK sur le fond. Formulation plus fluide : « Aucun de tes favoris ne contient de sodium : ajoute en favori une pastille de sel ou une boisson salée. » **Condition** : ne l'afficher que si le sodium du plan est sous la cible, pour ne pas pousser au sel sur une séance courte ou fraîche. À vérifier par la QA.

### Points pour le porteur
1. Garde-fou de D2 (nombre maximal de solides par heure quand l'eau salée remplace la boisson sucrée) : ticket de suivi ou non.
2. Zone « dans la cible » plus large vers le bas pour le sodium (− 20 % / + 10 %) : oui ou non.
3. Rappel R5/Q12 : les seuils sodium et la logique D2 relèvent du conseil santé. Ils sont à faire relire par un professionnel qualifié (diététicien du sport ou médecin) avant publication.

## Revue et QA (30/11/2026)
**Verdict : à reprendre (changements demandés).** Le cas n° 1 du porteur est corrigé, et les plafonds, le pas de 250 mL et le déterminisme tiennent sur 3 000 tirages aléatoires. Mais la préférence sodium, gloutonne, peut donner un sodium **plus loin de la cible qu'avant**, à glucides et eau égaux (BUG-067, BUG-068, majeurs). Le diagnostic sodium reste faux dans un cas (BUG-070, mineur).

### Revue de code (`PlanComposer.proposePlan`)
- **Terminaison : OK.**
  - Chaque tour de `fill` ajoute un pas ou s'arrête (`PlanComposer.kt:313-332`), dans la limite de 200 unités.
  - `compose` est appelé au plus deux fois, et la boucle des « solides en premier » (BUG-030) est bornée par le nombre de favoris.
- **Plafonds : OK.**
  - Tout choix, préféré ou non, est pris dans `allowed = usable.filter(withinCaps)` (`:319`).
  - Les plafonds par étape sont inchangés (`:99-110`).
  - Vérifié par les propriétés `P-042-1` et `Q-P01`, `Q-P08`, `Q-P09`, `Q-P10`.
- **Déterminisme : OK.** Les favoris sont triés par identifiant (`:66`), et `minByOrNull` garde le premier à égalité (`:311`). Vérifié par `P-042-4`, avec des favoris mélangés au hasard et les raisons comparées dans l'ordre.
- **Pas de 250 mL et BUG-030 : OK.** `stepOf` est inchangé, et le dernier ajout reste sous les plafonds. `ProposalRealisticCasesTest` (5 cas de BUG-030), `PlanComposerTest` et `HydrationRhythmTest` sont verts sans modification.
- **Raisons établies sur le plan final : OK** (`:220-246`). Le sens de l'écart d'eau est juste, et « la quantité la plus proche » se vérifie (`P-042-3`). `NO_SODIUM_FAVORITE` n'est émis que si le sodium est sous la cible, comme le demande la recette PO.
- **Défauts :**
  1. **BUG-067 (majeur)** — `:115-121` et `:206-218`.
     - La préférence sodium est locale : l'étape eau remplit le sodium sans compter celui des solides, qui viendront de toute façon.
     - Le premier essai n'est jamais comparé au plan obtenu dans l'ordre habituel.
     - Résultat : le sodium dépasse la cible (144 %, 201 % sur un tirage), plus loin qu'avant.
  2. **BUG-068 (majeur)** — même cause.
     - Une boisson un peu salée retenue à l'étape eau fait refuser la pastille, à cause du plafond cible + 10 % de l'étape pastilles.
     - Résultat : 75 mg au lieu de 250 mg.
  3. **BUG-069 (mineur)** — `:281-282` et `:310-312`. Le choix « comparable à ± 10 % » (D1) peut faire sortir les glucides de la cible, alors qu'ils sont le premier critère.
  4. **BUG-070 (mineur)** — `:239-244`. « Plus de sel t'éloignerait de la cible ou dépasserait un plafond » s'affiche quand le seul favori salé ne peut pas être proposé : boisson sur une sortie de moins de 60 min, ou solide salé avec une cible de glucides à 0.
- **Remarques (non bloquantes) :**
  - `CompositionModel.kt:126` et `:132` : la KDoc écrit « 250 mL » en dur, alors que le texte affiché lit `drinkStepMl`. C'est sans effet, mais à harmoniser.
  - `sodiumGap` recalcule `state.totals()` pour chaque candidat de chaque pas. C'est acceptable avec 200 unités au plus.
- **Textes (D5) : OK.** Tutoiement, phrases claires, `%1$s` alimenté par `drinkStepMl` pour les deux raisons d'eau (`ProposalIssueTexts.kt:31-33`). Les retouches proposées par le PO restent à décider.
- **Règle de rédaction du projet respectée** dans le diff et les messages de commit (aucune mention d'outil, aucune ligne d'attribution).

### QA — commande complète
`./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **vert**, avant comme après l'ajout des tests QA.
- `:engine` : 335 tests, dont 1 ignoré (`P-042-5`, BUG-067/068), 0 échec. Couverture des instructions : 98 % (seuil 90 %).
- `:app` : 790 tests, dont 45 ignorés (44 déjà présents + `hot run 1 h 30 - sodium in range`, BUG-067), 0 échec.

### Tests ajoutés (QA)
- `engine/.../composition/ProposalSodiumPropertiesTest.kt` : 3 000 tirages aléatoires, graine fixe. Favoris variés : boissons avec ou sans glucides ni sodium, eau salée, gels et barres salés ou non, pastilles. Séances de 30 min à 10 h, de 0 à 40 °C, avec ou sans estimation hydratation.
  - `P-042-1` : aucun plafond dépassé (120 g/h ; plafond d'eau conseillé ou 1 200 mL/h ; sodium maximal). **Passe.**
  - `P-042-2` : boissons par 250 mL, unités entières, 200 unités au plus. **Passe.**
  - `P-042-3` : raisons vraies. Jamais `NO_SODIUM_FAVORITE` s'il existe un favori salé, jamais `SODIUM_TARGET_NOT_REACHED` sans favori salé. Sens de l'écart d'eau juste, « quantité la plus proche » vraie. Raison sodium si et seulement si la jauge est « sous la cible ». **Passe.**
  - `P-042-4` : même plan et mêmes raisons, quel que soit l'ordre des favoris. **Passe.**
  - `P-042-5` : sodium jamais plus loin de la cible qu'avant, à glucides et eau égaux. Référence : copie figée de l'ancien moteur, `LegacyPlanComposerBug042.kt`, en test seulement. **Échoue** sur 10 tirages des 2 445 comparables, d'où `@Disabled` (BUG-067, BUG-068).
  - `P-042-6` (bilan) : le sodium est plus près de la cible dans 259 tirages et plus loin dans 34. Il entre dans la cible 98 fois. Sorties de cible : sodium 7, glucides 6, eau 2. **Passe** (seuils : plus près ≥ 5 × plus loin ; sorties ≤ 1 %).
  - Comportements observés `BUG-067` à `BUG-070`, à inverser une fois corrigés.
- `app/.../fueling/ProposalSodiumRealisticCasesTest.kt` : 2 cas réalistes, avec les cibles du calculateur.
  - **Course de 1 h 30 à 31 °C**, gros transpireur : 60 g, 1 559 mL, 1 325 mg.
    - La flasque électrolytes remplace l'eau plate, sans pastille ; glucides et eau dans la cible, plafonds respectés. **Passe.**
    - Sodium à 1 500 mg (113 %) au lieu de 1 350 mg possibles (102 %) : **BUG-067** (test `@Ignore` et comportement observé).
  - **Trail de 6 h à 18 °C** : 450 g, 3 297 mL, 2 802 mg. Gel × 9, Iso sodium 3 000 mL (pas d'Iso nature), pastille × 2 ; les trois jauges dans la cible, aucune raison, plafonds respectés. **Passe.**

### Critères (cas n° 1 et constats)
| Constat ou exigence | Résultat |
|---|---|
| Constat 1 : entre deux produits équivalents, le plus proche du sodium cible l'emporte | **OK pour le cas n° 1** (ISO ta sodium, barres X). Régressions sur d'autres jeux : BUG-067, BUG-068 |
| Constat 2 : message sodium vrai | **OK** pour le cas n° 1 et sans favori salé. Encore faux si le favori salé ne peut pas être proposé : BUG-070 |
| Constat 3 : eau à 1 000 mL expliquée | **OK** (`WATER_ABOVE_TARGET`, 250 mL lu dans les paramètres) |
| Plafonds glucides, sodium et eau jamais dépassés | **OK** (`P-042-1`, `Q-P01`/`Q-P08`/`Q-P09`/`Q-P10`) |
| Pas de 250 mL, BUG-030 non régressé | **OK** |
| Déterminisme (ordre des favoris) | **OK** (`P-042-4`) |

### Non vérifié
- Aucun essai sur appareil (S25) : les 3 étapes de « Comment tester » restent à faire par le porteur.
- Affichage des nouveaux textes à l'écran (longueur, retour à la ligne) : non relu en capture.

## Reprise après revue, QA et recette (developpeur, 30/11/2026)
Cette section remplace « Correction », « Résultat sur le cas n° 1 » et « Comment tester » plus haut quand ils divergent.

### Choix des produits (BUG-067, BUG-068, BUG-069)
1. **Le plan de l’ordre habituel sert de référence.** Le moteur calcule d’abord le plan sans préférence sodium : c’est exactement celui d’avant BUG-042.
2. **Cinq essais avec préférence sodium** sont ensuite comparés à cette référence :
   - boisson parmi les boissons comparables, solides départagés par le sodium ;
   - même boisson, solides dans l’ordre habituel ;
   - boisson choisie sur son seul sodium (eau salée par exemple), solides départagés par le sodium ;
   - même boisson, solides dans l’ordre habituel ;
   - boisson habituelle, solides départagés par le sodium.

   Les deux essais « boisson sur son seul sodium » n’ont lieu que s’il y a au moins deux boissons et une étape eau.
3. **Un essai remplace la référence seulement s’il remplit toutes ces conditions :**
   - les glucides restent dans la cible si la référence y était, sinon ils ne s’éloignent pas ;
   - l’eau ne s’éloigne pas de sa cible ;
   - la limite d’unités n’est pas atteinte, sauf si elle l’était déjà ;
   - pour une boisson choisie sur son seul sodium : **2 solides par heure au plus** (décision du porteur, paramètre `maxSolidsPerHourForDrinkSwap`) ;
   - **son sodium est meilleur.** Dans la zone de la jauge, la note vaut 0 ; hors de la zone, c’est l’écart à la cible. À note égale, le plan avec le moins d’unités l’emporte, puis le premier essai.
4. **Le sodium n’est donc jamais pire qu’avant**, à glucides et eau égaux. Il est seulement « pire » s’il sort de la zone, ou s’il s’éloigne de la cible en restant hors de la zone. `P-042-5` est réactivé et passe ; sur 2 700 tirages, le sodium est meilleur 125 fois, pire 0 fois, sans aucune sortie de cible.
5. **BUG-069.** Dans `fill`, un produit comparable ne remplace le choix habituel que s’il laisse le total dans la même zone que lui (sous la cible, dans la cible ou au-dessus).

### Diagnostic (BUG-070)
Un favori salé ne compte que s’il peut être proposé :
- une pastille, toujours ;
- une boisson, si l’étape eau a lieu ;
- un produit sucré et salé, si la cible de glucides n’est pas nulle.

Sinon, le nouveau motif `SODIUM_FAVORITE_NOT_USABLE` s’affiche.

### Décisions du porteur appliquées (30/11/2026)
- **(a) Garde-fou des solides** : voir le point 3 ci-dessus. Par exemple, avec ISO ta, une eau salée et une barre de 20 g, il faudrait 8 barres en 3 h (2,7 par heure) : l’échange est refusé et ISO ta reste. Avec une barre de 40 g, il en faut 4 (1,3 par heure) : l’échange est accepté.
- **(b) Jauge sodium « dans la cible » de − 20 % à + 10 %**, pour le sodium seulement (paramètre `sodiumLowerTolerance`).
  - À l’écran, la jauge affiche « Dans la cible (− 20 % / + 10 %) », avec les valeurs lues dans les paramètres.
  - Les raisons sodium (`SODIUM_TARGET_NOT_REACHED`, `NO_SODIUM_FAVORITE`, `SODIUM_FAVORITE_NOT_USABLE`) ne s’affichent que sous 80 %, c’est-à-dire quand la jauge est « sous la cible ».
  - Le remplissage par pastilles vise toujours la cible − 10 % : la zone élargie ne fait pas proposer moins de sel.
  - Fiche du ticket 013 et `engine/SOURCES.md` mis à jour. `docs/architecture.md` ne décrit pas la zone des jauges. En revanche, `docs/besoins.md` (RAV-2 CA1, « ± 10 % [HYPOTHÈSE] ») reste à mettre à jour par l’analyste.
- **Cohérence avec D4** (« un peu sous la cible plutôt qu’au-dessus ») : dans le cas n° 1, 667 mg (87 %) est désormais « dans la cible », alors que 867 mg (113 %) serait « au-dessus ». La zone élargie confirme donc ce choix.
- `ENGINE_VERSION` passe à 5 : deux nouveaux paramètres sérialisés, et un changement de résultat de la jauge sodium et de la proposition (ADR 006).

### Textes (D5, retouches du PO)
- `WATER_ABOVE_TARGET` : « … c’est la quantité la plus proche de ta cible. »
- `NO_SODIUM_FAVORITE` : « Aucun de tes favoris ne contient de sodium : ajoute en favori une pastille de sel ou une boisson salée. »
- **« Sodium un peu sous la cible » (à partir de 80 %) : non appliqué, car ce cas ne peut plus se produire.** Avec la zone − 20 % (décision b), la jauge est « dans la cible » dès 80 % et aucune raison sodium ne s’affiche. Le message n’apparaît donc que sous 80 %, où le texte actuel « Sodium sous la cible : … » convient. À confirmer par le PO.
- Nouveau `SODIUM_FAVORITE_NOT_USABLE` (texte à relire par le PO) : « Sodium sous la cible : tes favoris salés ne sont pas proposés pour cette séance (boisson sur une sortie courte, ou aliment salé sans cible de glucides). Ajoute en favori une pastille de sel si besoin. »
- La KDoc de `ProposalIssue` ne contient plus de « 250 mL » en dur : elle renvoie à `drinkStepMl`.

### Résultat sur le cas n° 1 (après reprise)
| | Avant BUG-042 | Après |
|---|---|---|
| Plan | ISO ta 1 000 mL + Protein bar × 6 | **ISO ta sodium 1 000 mL** + Protein bar X × 2 + Protein bar × 4 |
| Glucides / eau / sodium | 160 g / 1 000 mL / 0 mg | 160 g / 1 000 mL / 667 mg (87 %) |
| Jauges | glucides dans la cible, eau au-dessus, sodium sous la cible | glucides dans la cible, eau au-dessus, **sodium dans la cible** |
| Raisons | eau, sodium « aucun favori… » (faux) | seulement « Eau un peu au-dessus de la cible : les boissons se comptent par 250 mL, c’est la quantité la plus proche de ta cible. » |

ISO ta avec 4 barres salées donnerait 800 mg, plus près de la cible. Mais les deux plans sont dans la zone et ont autant d’unités : l’essai « boisson salée » passe en premier et l’emporte, conformément à l’attente du porteur.

### Autres cas réglés par cette reprise
- Forte chaleur (test moteur) : ISO ta sodium, barres salées et 9 pastilles, contre 17 pastilles dans l’ordre habituel. Les deux plans sont dans la zone ; le moteur retient celui qui a le moins d’unités.
- Course de 1 h 30 à 31 °C (QA) : flasque électrolytes et 3 gels nature, 1 350 mg (102 %).
- Course de 2 h de BUG-030 : 430 mg pour 510 mg (84 %), désormais dans la cible. La raison sodium disparaît ; le test est mis à jour.

### Comment tester (mis à jour)
1. Cas n° 1 sur le S25. Attendu :
   - ISO ta sodium 1 000 mL, Protein bar X × 2, Protein bar × 4 ;
   - jauge sodium « Dans la cible (− 20 % / + 10 %) » ;
   - une seule raison, celle sur l’eau.
2. Sans ISO ta sodium ni Protein bar X. Attendu : « Aucun de tes favoris ne contient de sodium : ajoute en favori… ».
3. Sortie de 45 min avec un gel et une boisson électrolytes sans glucides comme seul favori salé. Attendu : « Sodium sous la cible : tes favoris salés ne sont pas proposés pour cette séance… ».

## Revue et QA, seconde passe (30/11/2026)
**Verdict : validé, avec une réserve non bloquante.** BUG-067 à BUG-070 sont corrigés : les cas des fiches ont été rejoués. Les décisions du porteur sont appliquées :
- au plus 2 solides par heure quand l'eau salée remplace la boisson ;
- jauge sodium « dans la cible » de − 20 % à + 10 %.

Plafonds et déterminisme tiennent sur 6 000 tirages. Un défaut mineur est ouvert : **BUG-071**. La raison sodium ne dit rien du garde-fou des solides.

### Revue de code (`PlanComposer.proposePlan`, après reprise)
- **Référence et essais : OK.**
  - Le plan de l'ordre habituel (`PlanComposer.kt:212`) est identique à celui d'avant BUG-042 quand il n'y a pas d'estimation hydratation ou pas de favori salé (`Q-042-1`, `Q-042-2`).
  - Les essais ne le remplacent que si quatre conditions tiennent : glucides, eau, limite d'unités et garde-fou des solides (`:225-243`).
- **Terminaison : OK.** Six compositions au plus, chacune bornée comme avant : 200 unités, boucle des « solides en premier ».
- **Plafonds : OK.** Tout ajout passe par `withinCaps`, et les plafonds par étape sont inchangés. Vérifié par `P-042-1` et `Q-042-3`, chaleur extrême comprise.
- **Déterminisme : OK.**
  - À note et nombre d'unités égaux, l'ordre fixe des essais départage, et `minByOrNull` garde le premier candidat.
  - Vérifié par `P-042-4` : favoris mélangés, raisons comprises.
- **P-042-5, « pire » redéfini : acceptable.**
  - « Dans la zone, tous les plans se valent » découle de la décision (b) du porteur : la jauge dit « dans la cible » de 80 à 110 %.
  - Le sodium ne sort jamais de la zone quand la référence y était. Vérifié sur tous les tirages, pas seulement à glucides et eau égaux : `Q-042-3` (environ 2 600 tirages) et `P-042-5` (2 518).
  - Hors de la zone, le sodium n'est jamais plus loin de la cible qu'avant.
  - **Remarque pour le PO (non bloquante).** Dans la zone, le moteur départage au plus petit nombre d'unités, pas à la distance à la cible. Mesure sur 6 000 tirages, pour 2 642 plans dans la zone avant et après :
    - le sodium s'éloigne de la cible dans 92 cas (3,5 %) ;
    - il s'en éloigne de plus de 10 points dans 4 cas seulement ;
    - exemple : 600 mg (100 %) devient 500 mg (83 %), avec une pastille de moins.

    C'est conforme à D4 (« un peu sous la cible plutôt qu'au-dessus ») et à la simplicité (moins de produits).
- **Garde-fou des 2 solides par heure : OK.**
  - Il compte les gels et barres par heure (`solidUnits`, sans pastilles ni boissons), pour l'essai `ON_SODIUM` seulement (`:233-234`). La limite vient de `maxSolidsPerHourForDrinkSwap`.
  - Barre de 20 g : échange refusé. Barre de 40 g : échange accepté (tests du développeur).
  - `Q-042-4` : quand une eau sans glucides remplace la boisson sucrée, le plan garde au plus 2 solides par heure (échanges observés dans les tirages).
- **BUG-069 : OK.**
  - `preferred` garde la zone du choix habituel, et un essai qui fait sortir les glucides de la cible est refusé.
  - Les deux cas de la fiche sont rejoués : 34 g, puis 120 g/h (`Q-042-6`).
- **BUG-070 et `SODIUM_FAVORITE_NOT_USABLE` : OK.**
  - Un favori salé est « utilisable » s'il s'agit d'une pastille, d'une boisson quand l'étape eau a lieu, ou d'un produit sucré quand il y a une cible de glucides (`:272-278`).
  - Avec une cible de sodium, l'étape eau n'est sautée que pour une sortie courte. Le texte (« boisson sur une sortie courte, ou aliment salé sans cible de glucides ») couvre donc exactement les deux cas possibles.
  - Le motif ne s'affiche que sous 80 % (`P-042-3`).
- **Défaut BUG-071 (mineur).** L'eau salée peut être écartée par le garde-fou des solides : le plan reste alors à 0 mg de sodium. La raison affichée (« plus de sel t'éloignerait de la cible ou dépasserait un plafond ») ne dit pas pourquoi l'eau salée n'est pas proposée (`PlanComposer.kt:233`, `:280-283`).
- **Remarques non bloquantes :**
  - **ADR 006 et `ENGINE_VERSION` 5.**
    - Des paramètres de version 4, sans les deux nouveaux champs, se relisent sans erreur. Ils prennent les valeurs par défaut de la version 5 (`Q-042-5`).
    - Les cibles enregistrées ne changent pas : aucun paramètre d'hydratation ni de glucides n'est modifié.
    - À la réouverture d'une ancienne séance, deux choses changent : la zone de la jauge sodium (− 20 %) et toute nouvelle proposition. Les lignes déjà enregistrées ne bougent pas.
    - C'est la convention déjà retenue pour la version 3 : un champ absent prend la valeur par défaut. Une reproductibilité stricte demanderait qu'un champ absent vaille 0,10. Décision de l'architecte, si besoin.
  - `docs/besoins.md`, RAV-2 CA1 (« ± 10 % ») : la zone sodium − 20 % / + 10 % reste à reporter (analyste).
  - Le libellé de la jauge sodium arrondit les pourcentages à l'entier (`FuelingScreens.kt:470-472`). C'est sans effet avec les valeurs par défaut, 20 et 10.

### Écran (jauge sodium)
- Libellé « Dans la cible (− 20 % / + 10 %) », avec des valeurs lues dans les paramètres (`FuelingScreens.kt:468-476`). Vérifié par `FuelingViewModelTest`.
- Couleurs inchangées selon l'état : sous la cible en `tertiary`, dans la cible en `primary`, au-dessus en `error`. L'état reste aussi écrit en toutes lettres.
- Les décimales affichées tiennent compte de la borne basse du sodium (`gaugeDecimals`) : 79,6 mg sur 100 s'affiche avec une décimale, « sous la cible ».
- Les raisons sodium n'apparaissent que sous 80 %. Elles utilisent la même borne et la même marge d'arrondi (`EPSILON`) que la jauge (`PlanComposer.kt:267-268`). Vérifié par `P-042-3` : raison sodium si et seulement si la jauge est « sous la cible ».

### BUG-030 (test modifié) : modification légitime
Dans `ProposalRealisticCasesTest`, cas « running 2 h » :
- les quantités du plan sont toujours vérifiées, et inchangées ;
- seul le diagnostic change : 430 mg pour 510 mg (84 %) entre désormais dans la zone sodium élargie (décision b), donc la raison sodium disparaît ;
- le test vérifie maintenant que la jauge est « dans la cible ».

Les 4 autres cas de BUG-030 ne sont pas modifiés.

### QA — commande complète
`./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **vert**.
- `:engine` : 343 tests, 0 ignoré, 0 échec. Couverture des instructions : 98,4 % (15 185 sur 15 428 ; seuil 90 %).
- `:app` : 842 tests, dont 46 ignorés (captures d'écran seulement), 0 échec. `hot run 1 h 30 - sodium in range` est réactivé et passe.

### Tests ajoutés (seconde passe)
`engine/src/test/kotlin/app/fuel/engine/composition/ProposalSodiumQaPropertiesTest.kt` : 3 000 nouveaux tirages (graine 2026), axés sur les cas limites :
- 35 à 45 °C et 80 à 98 % d'humidité, gros transpireurs, sueur très salée ;
- séances de 20 min à 10 h, jusqu'à 150 g/h ;
- eau salée et boissons très salées.

| ID | Vérification | Résultat |
|---|---|---|
| Q-042-1 | Sans estimation hydratation : plan identique à celui d'avant BUG-042 | passe |
| Q-042-2 | Sans favori salé : plan identique à celui d'avant BUG-042 | passe |
| Q-042-3 | Sur tous les tirages : glucides jamais sortis de la cible ni plus loin d'elle ; eau jamais plus loin ; sodium jamais pire (zone, puis distance) ; limite d'unités jamais atteinte si elle ne l'était pas avant | passe |
| Q-042-4 | Eau sans glucides à la place de la boisson sucrée : au plus 2 solides par heure (échanges observés) | passe |
| Q-042-5 | Paramètres de version 4, sans les deux nouveaux champs : relus et égaux aux valeurs par défaut | passe |
| Q-042-6 | BUG-069, second cas (1 h, 130 g/h plafonné à 120 g/h) : 120 g, aucune raison glucides | passe |

### Cas des fiches rejoués
| Fiche | Cas | Résultat |
|---|---|---|
| BUG-067 | Eau plate, eau salée, barre salée ; 3 h | OK : eau plate gardée, 600 mg (comme avant) |
| BUG-067 | Course de 1 h 30 à 31 °C | OK : flasque électrolytes et 3 gels nature, 1 350 mg (102 %) |
| BUG-067 | Tirage à 201 % | OK : couvert par `P-042-5` et `Q-042-3` |
| BUG-068 | Boisson légère et pastille ; 1 h | OK : eau plate, pastille et gel, 250 mg (98 %) |
| BUG-069 | Gels de 34 g et 32 g ; 30 min | OK : 34 g, dans la cible |
| BUG-069 | Gels de 60 g et 54 g ; 1 h, 130 g/h | OK : 120 g (`Q-042-6`) |
| BUG-070 | Boisson salée seule sur 45 min ; barre salée sans cible de glucides | OK : `SODIUM_FAVORITE_NOT_USABLE`. Avec une pastille, la raison reste `SODIUM_TARGET_NOT_REACHED` |

### Non vérifié
- Aucun essai sur appareil (S25) : les 3 étapes de « Comment tester (mis à jour) » restent à faire par le porteur.
- Pas de capture d'écran : retour à la ligne du texte de `SODIUM_FAVORITE_NOT_USABLE` (environ 200 caractères) et du libellé de la jauge sodium.
- Relecture par le PO encore attendue : texte de `SODIUM_FAVORITE_NOT_USABLE`, abandon de « Sodium un peu sous la cible ».

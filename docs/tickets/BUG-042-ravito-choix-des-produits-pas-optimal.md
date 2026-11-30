# BUG-042 — Ravito : la proposition de plan ne fait pas le meilleur choix de produits

- **Statut** : en revue (branche `fix/BUG-042-choix-des-produits`, developpeur, 30/11/2026) — remarque du porteur (30/11/2026) ; cas n° 1 corrigé, cas n° 2 et 3 du porteur encore à relever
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

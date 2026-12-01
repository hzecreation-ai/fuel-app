# Ticket 050 — « Proposer un plan » tient compte du stock disponible

- **Statut** : en revue — développé le 30/11/2026, BUG-080 et BUG-081 corrigés le 01/12/2026 (branche `feature/050-proposition-limitee-au-stock`)
- **Taille** : M
- **Dépendances** : 049 (stock des produits), BUG-042 (proposition de plan), 006 (moteur de composition)

## Besoin (porteur)
Aujourd'hui, « Proposer un plan » ignore le stock : le moteur ne le connaît pas. Le porteur veut que la proposition **n'utilise pas plus d'unités qu'il n'y en a en stock**, et donc qu'elle **tienne compte de la quantité disponible** de chaque produit.

## Décision du porteur (30/11/2026)
- La proposition est **limitée au stock** : un produit épuisé (stock 0) est écarté, et un produit en stock limité n'est pas proposé au-delà de son stock.
- Un produit dont le stock n'est **pas suivi** (stock vide) et les **boissons** (pas de stock, ticket 049) sont **sans limite**.

## Critères d'acceptation
- [x] CA1 : le moteur reçoit, pour chaque favori, un nombre maximal d'unités (null = sans limite) et ne le dépasse jamais. Un produit à 0 n'est jamais proposé.
- [x] CA2 : quand le stock d'un produit est atteint, le moteur complète avec les autres favoris, selon les mêmes règles que BUG-042 : préférence sodium, plafonds, au plus 2 solides par heure.
- [x] CA3 : si la cible ne peut pas être atteinte à cause du stock, un motif dédié et tutoyé est affiché, par exemple « Stock insuffisant : il te manque des gels pour atteindre ta cible ». Il ne doit pas être confondu avec les autres raisons.
- [x] CA4 : le stock pris en compte est celui au moment de la proposition. Aucune réservation : le stock ne baisse qu'avec les prises « Pris » (049).
- [x] CA5 : sans aucun stock suivi, le plan est identique à celui d'aujourd'hui (non-régression BUG-042 et BUG-030, tests de propriétés). `ENGINE_VERSION` est incrémentée si l'ADR 006 l'exige.
- [x] CA6 : tests (épuisé écarté, limite atteinte puis complément, cible inatteignable avec motif, non suivi sans limite, boisson sans limite) ; couverture du moteur ≥ 90 %.

## Réalisation (developpeur, 30/11/2026)

### Moteur (`:engine`, reste pur)
- `PlanComposer.proposePlan(favorites, targets, unitLimits = emptyMap())` : nouveau paramètre facultatif, la table des unités disponibles par identifiant de favori.
  - Un favori absent de la table est **sans limite** (équivalent du `null` de CA1) ; une limite négative ou NaN vaut 0 ; une clé inconnue est ignorée.
  - Contenants pour une boisson (le moteur reste général), même si l'appli n'en limite jamais.
- **Limite appliquée à chaque ajout** (`ProposalState.inStock`, dans `fill`) : un pas de plus n'est candidat que s'il reste dans le stock. Toutes les étapes (eau, glucides, pastilles), tous les essais BUG-042 et la boucle « chaque solide en premier » (BUG-030) passent par là. Un favori à 0 n'est donc jamais proposé, et les autres favoris complètent avec exactement les mêmes règles : préférence sodium, plafonds, zones (BUG-069), garde-fou des 2 solides par heure. Un stock fractionnaire (2,5) donne des unités entières (2).
- **Non-régression** : sans limite, aucun second calcul n'est fait et le chemin est identique à celui d'avant (`plan()` est l'ancien corps de `proposePlan`, déplacé sans changement).
- **Diagnostic du stock (CA3)** : avec des limites, le moteur calcule aussi le plan sans limite et compare, nutriment par nutriment (glucides ; eau si l'étape eau a lieu ; sodium avec sa borne − 20 %).
  - Un nutriment **sous sa zone** dans le plan limité, et **plus proche de sa cible** sans limite, est manqué à cause du stock : nouveau motif `STOCK_INSUFFICIENT`, placé en tête des raisons.
  - Si le plan sans limite n'est pas sous la zone, le manque vient du stock seul : la raison habituelle de ce nutriment (`CARB_TARGET_NOT_REACHED`, `WATER_TARGET_NOT_REACHED`, `SODIUM_TARGET_NOT_REACHED`, `SODIUM_FAVORITE_NOT_USABLE`) est retirée, car elle serait fausse (« plus de sel t'éloignerait… »). Sinon elle est gardée à côté du motif stock (ex. cible au-dessus de 120 g/h **et** stock court).
  - `PlanProposal.stockShortItemIds` : produits en cause, dans l'ordre des favoris. Ce sont ceux dont le plan sans limite prend plus que le stock, ou dont le stock est entièrement utilisé et qui apportent un nutriment manqué. À défaut (effet indirect du stock sur un essai BUG-042), tous ceux dont le stock est entièrement utilisé.
- `ENGINE_VERSION` **reste à 5** : aucun paramètre ni valeur par défaut ne change (ADR 006), les cibles et les jauges sont identiques, et sans stock la proposition est la même. Le stock est une entrée de la proposition, pas un paramètre versionné ; il n'est pas enregistré dans la séance.

### Appli
- `FuelingPlanOps.stockLimits(products)` : limite = stock des favoris **suivis** (`Stock.tracks`, jamais une boisson) et renseignés ; stock vide = pas de clé = sans limite. Le stock lu est celui de la bibliothèque au moment du clic : aucune réservation (CA4), le décompte reste celui des prises « Pris » (049).
- `FuelingViewModel.propose()` passe ces limites au moteur ; les noms des produits en cause vont dans `FuelingUiState.stockShortNames` (effacés par une nouvelle proposition, « Réinitialiser » ou un ajout à la main, comme les raisons).
- Textes (`strings_fueling.xml`, tutoyés, à relire par le PO) :
  - avec des produits : « Stock insuffisant pour atteindre ta cible (produits en cause : Gel compté). La proposition n'utilise que ce que tu as en stock. » (BUG-081 : sans élision) (noms joints par « , » et « et ») ;
  - sans nom (cas de repli) : « Stock insuffisant : tes produits en stock ne suffisent pas pour atteindre ta cible. La proposition n'utilise que ce que tu as en stock. »

### Exemples (avant → après)
| Cas | Avant (stock ignoré) | Après |
|---|---|---|
| Cas n° 1 de BUG-042, Protein bar X épuisée (0) | ISO ta sodium 1 000 mL + bar X × 2 + bar × 4 (667 mg) | ISO ta sodium 1 000 mL + bar × 6 ; 160 g, 267 mg. Raisons : « Stock insuffisant… (produits en cause : Protein bar X) » (plus de « Sodium sous la cible : … plus de sel t'éloignerait », qui serait faux) et l'eau un peu au-dessus |
| Cas n° 1, Protein bar X en stock 1 | idem | ISO ta sodium 1 000 mL + bar X × 1 + bar × 5 ; 467 mg ; motif stock + eau au-dessus |
| Gel 40 g (stock 2) et barre 20 g (non suivie), 2 h à 80 g/h | gel × 4 | gel × 2 + barre × 4, 160 g, aucune raison |
| Gel 40 g (stock 1) et barre 20 g (stock 1), 2 h à 80 g/h | gel × 4 | gel × 1 + barre × 1, 60 g ; seul motif : stock (Gel et Barre cités) |
| Gel 40 g (stock 2), 1 h à 150 g/h | gel × 3 (plafond 120 g/h) | gel × 2 ; stock **et** plafond (les deux raisons) |

## Tests
- `engine/.../composition/ProposalStockTest.kt` (nouveau, 13 tests) :
  - sans stock = plan de BUG-042 ; une limite large ou sur un produit inconnu ne change rien ;
  - produit épuisé écarté, sodium manqué ⇒ motif stock seul ; limite atteinte puis complément ; barre salée en stock 1 ;
  - stock fractionnaire ; stock négatif ou NaN = 0 ; cible inatteignable à cause du stock ⇒ motif stock seul ; stock et plafond ⇒ les deux raisons ; limite sans effet ⇒ aucune raison ; boisson sans limite inchangée, boisson limitée respectée ;
  - propriétés sur 1 500 tirages (graine 50) : `P-050-1` stock jamais dépassé et plafonds tenus ; `P-050-2` des limites au moins égales au plan sans limite ne changent rien ; `P-050-3` motif vrai (produits cités suivis par un stock, une jauge sous la cible), jamais de motif si le plan est inchangé, déterminisme quel que soit l'ordre des favoris.
- Non-régression : `ProposalSodiumPropertiesTest`, `ProposalSodiumQaPropertiesTest`, `ProposalProductChoiceTest`, `PlanComposerTest`, `PlanComposerQaTest`, `ProposalRealisticCasesTest` verts **sans modification**.
- `FuelingPlanTest` : limites issues du seul stock suivi (boisson et stock vide exclus) ; noms joints en français.
- `FuelingViewModelTest` : proposition dans le stock, produit non suivi qui complète, produit épuisé écarté, motif et texte cités, effacés par « Réinitialiser » ; « chaque raison a un texte distinct » couvre le nouveau motif.
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **vert**. `:engine` : 356 tests, 0 ignoré, 0 échec ; couverture des instructions 98,5 % (15 771 sur 16 014 ; seuil 90 %). `:app` : 945 tests, dont 51 ignorés (déjà présents, captures d’écran), 0 échec.

## Comment tester
1. Sur le S25, cas n° 1 de BUG-042 (5 favoris, séance de 3 h). Mets le stock de Protein bar X à 0, puis « Proposer un plan ». Attendu : aucune Protein bar X ; ISO ta sodium 1 000 mL et Protein bar × 6 ; raison « Stock insuffisant pour atteindre ta cible (produits en cause : Protein bar X)… ».
2. Mets ce stock à 1 : une seule Protein bar X proposée, les barres nature complètent.
3. Vide le champ stock (non suivi) : plan identique à celui de BUG-042, sans motif stock.
4. Vérifie qu'une boisson favorite est toujours proposée normalement, et qu'une proposition ne fait pas baisser le stock (seules les prises « Pris » le font).

## Revue et QA (qa, 01/12/2026)

**Verdict : à reprendre (mineur)** — le stock n'est jamais dépassé et la non-régression est tenue ; un cas de motif faux (BUG-080, moyenne) et une faute d'élision (BUG-081, mineure) à corriger ou à arbitrer avant clôture.

### Revue de code
- **Limite jamais dépassée** : le seul point d'ajout du moteur est `ProposalState.fill` (`PlanComposer.kt:506`), filtré par `inStock` (`:496`). Eau, glucides, pastilles, les 5 essais BUG-042 et la boucle « chaque solide en premier » passent tous par là : OK. `restore()` ne réinitialise que les compteurs, la limite est relue à chaque pas : OK.
- **Stock fractionnaire** : `(n + 1) × pas ≤ limite` ⇒ 2,5 donne 2, 1,9 donne 1 (pastille) : OK. Négatif / NaN ⇒ 0 : OK.
- **Boissons et non suivis** : `FuelingPlanOps.stockLimits` ne garde que `Stock.tracks` (jamais une boisson) et un stock renseigné : OK. La boisson n'est jamais citée (Q-050-2, Q-050-8).
- **Motif `STOCK_INSUFFICIENT`** : en tête, les raisons habituelles retirées seulement si le plan sans limite atteint la zone : cohérent dans les cas testés (dont les 1 200 tirages de Q-050-6 : tout nutriment sous la cible garde une raison). **Défaut** : `PlanComposer.kt:336` exige que le plan sans limite soit « plus proche » de la cible ; s'il la dépasse largement (barres salées), le manque n'est pas attribué au stock et « plus de sel t'éloignerait de la cible » s'affiche à tort ⇒ **BUG-080**.
- **Produits cités** : ordre des favoris, c'est-à-dire de la bibliothèque (alphabétique), pas l'ordre de création : à savoir pour la recette.
- **Non-régression** : sans limite, un seul calcul, chemin identique (`plan()` = ancien corps) ; tests BUG-042 / BUG-030 / propriétés verts sans modification : OK.
- **Performance** : double calcul seulement si au moins un favori proposé a un stock suivi ; coût négligeable (suite moteur de 363 tests en quelques secondes, dont 2 × 1 200 et 3 × 1 500 tirages).
- **`ENGINE_VERSION`** (avis) : rester à 5 est conforme à l'ADR 006 (incrément au changement d'une valeur par défaut ; aucun paramètre ni formule d'évaluation changé, le stock n'est pas enregistré dans la séance). Nuance : la version 4 (BUG-033) avait été incrémentée pour une entrée facultative ajoutée ; suggestion non bloquante : ajouter une ligne à l'historique d'`EngineInfo.kt` disant que le ticket 050 n'incrémente pas, et pourquoi.
- **Textes** : tutoyés ; « pas assez de » sans élision devant une voyelle (« de Isostar ») ⇒ **BUG-081**.
- Aucune mention d'IA dans le code, les textes ni les messages de commit.

### QA
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **vert** (avant et après ajout des tests QA). `:engine` : 363 tests, 1 ignoré (BUG-080), 0 échec ; couverture des instructions 98,5 % (15 771 / 16 014). `:app` : 949 tests, 52 ignorés (captures sans `FUEL_CAPTURES_DIR`, `@Ignore` antérieurs), 0 échec.
- Tests ajoutés : `engine/.../composition/ProposalStockQaTest.kt` (Q-050-1 à 6), `app/.../fueling/FuelingStockProposalQaTest.kt` (Q-050-7 à 9), `app/.../fueling/FuelingStockCaptureTest.kt` (captures). Détail dans `docs/tests.md`, section 40.
- Captures `docs/captures/050-qa-motif-stock-{100,200}-{clair,sombre}.png` (dossier ignoré par git) : motif citant 3 produits aux noms longs, retour à la ligne correct à 100 % et 200 %, rien de coupé.

| CA | Résultat |
|---|---|
| CA1 limite jamais dépassée, 0 jamais proposé | OK (P-050-1, Q-050-5 avec boissons et pastilles limitées) |
| CA2 complément par les autres favoris | OK (tests du développeur, Q-050-2, Q-050-4, Q-050-8) |
| CA3 motif dédié, tutoyé, vrai | **Partiel** : OK dans les cas courants ; faux / absent si le plan sans limite dépasse la cible sodium (BUG-080) ; élision (BUG-081) |
| CA4 stock du moment, aucune réservation | OK (stock relu après proposition, Q-050-7 et 8) |
| CA5 non-régression, `ENGINE_VERSION` | OK ; version 5 gardée, conforme à l'ADR 006 |
| CA6 tests, couverture ≥ 90 % | OK (98,5 %) |

### Non vérifié
- Aucun essai sur le S25 (étapes « Comment tester ») : vérifié en Robolectric seulement.

## Reprise après revue et QA (developpeur, 01/12/2026)
- **BUG-080 corrigé** (`PlanComposer.withStockDiagnosis`) : un nutriment sous sa zone est manqué à cause du stock si le plan sans limite n'est **pas sous la zone** (même au-dessus de la cible) **ou** s'il est plus proche de la cible. Dans le premier cas, la raison habituelle du nutriment est retirée. Exemple de la fiche : motif stock en tête, plus de « plus de sel t'éloignerait… », pastille épuisée citée. `Q-050-1b` réactivé.
- **BUG-081 corrigé** : formulation sans élision, « Stock insuffisant pour atteindre ta cible (produits en cause : X et Y). La proposition n'utilise que ce que tu as en stock. » Texte à relire par le PO.
- **`EngineInfo.kt`** : une ligne d'historique explique pourquoi le ticket 050 garde `ENGINE_VERSION` à 5.
- `./gradlew spotlessCheck lint test assembleDebug :engine:jacocoTestCoverageVerification` : **vert**. `:engine` : 363 tests, 0 ignoré, 0 échec ; couverture des instructions 98,5 % (15 785 sur 16 028). `:app` : 949 tests, 52 ignorés (captures et `@Ignore` antérieurs), 0 échec.

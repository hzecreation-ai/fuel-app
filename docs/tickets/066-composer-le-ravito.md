# Ticket 066 — Composer le ravito (J)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (02/12/2026)
- **Taille** : M/L
- **Dépendances** : 058, 059, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.7 ; planche 1 écran 3 ; tickets 013, 027, 029, 046, 049, 050, 055 ; RAV-2
- **Parallélisme** : en même temps que 063, 065, 067, 069, 070… (seul fichier : `feature/fueling/FuelingScreens.kt`).

## Objectif
Trois formes qui se remplissent en tête (la forme pleine = la cible ; elle déborde au-delà), le plan en liste segmentée avec un compteur « − × n + » par produit, « Proposer un plan » en pied de liste et « Enregistrer le plan » en bouton géant.

## Périmètre
- `FuelingScreens.kt` : trois `ShapeGauge` en tête, **qui restent visibles** pendant le défilement du plan ; plan en `SegmentedGroup` avec `ProductIconBadge` (forme du nutriment principal) et `QuantityStepper` ; « Proposer un plan » en pied d'action tonal ; bibliothèque et modèles en listes segmentées ; avertissements du moteur en `InfoBlock` ; premier produit à créer (029) en `EmptyState` ; « Enregistrer le plan » en `FloatingBottomAction` (chargement puis retour).
- **Phrase d'état** de chaque jauge (« Dans la cible », « Manque 500 mL », « 150 mg de trop ») : fonction pure testée en JVM, à partir des états déjà calculés par le moteur (aucune nouvelle tolérance : celle du moteur s'applique).
- Textes nouveaux dans `res/values/strings_fueling_j.xml`.

## Critères d'acceptation
- [ ] CA1 : chaque jauge affiche valeur, cible, icône d'état et phrase.
- [ ] CA2 : « + » ou « − » met à jour les jauges en moins de 300 ms (ENF-9 : recalcul ≤ 100 ms inchangé).
- [ ] CA3 : au-dessus de la cible, la forme déborde et la flèche pointe vers le haut.
- [ ] CA4 : « − » et « + » font 48 dp et sont séparés par le compteur ; descriptions actuelles des boutons conservées.
- [ ] CA5 : à 200 %, jauges en lignes, aucune valeur tronquée.
- [ ] CA6 : plan vide → jauges vides et `EmptyState` (« Ajoute un produit ou laisse-toi proposer un plan ») ; proposition, réinitialisation (046), limite du stock (050), modèles et création d'un premier produit (029) : comportements et tests existants inchangés.
- [ ] CA7 : modifications non enregistrées toujours protégées au retour.

## Tests existants impactés
`FuelingQaTest`, `FuelingDuringSessionTest`, `ProductIconDisplayTest` et les tests de proposition, de stock et de modèles : textes et descriptions conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : plan vide, plan sous la cible, dans la cible, au-dessus, avec avertissement → `docs/captures/066-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Remarque reçue de la revue + QA du ticket 056 (01/12/2026)
Constat sur le thème J (PR #69), écran Ravito actuel, à traiter dans ce ticket (hors périmètre du 056, non corrigé) : la jauge « Sous la cible » s'écrit en `colorScheme.tertiary`, donc en **ambre**, alors que J réserve l'ambre au ravito et donne `below` (jaune `#FFE066` / `#6B5A00`, `palette.belowTarget`) à cet état. De même, « Dans la cible » utilise `colorScheme.primary` (citron en sombre, charbon en clair) au lieu de `inTarget`. Source : `FuelingScreens.kt`, fonction `Gauge` (`GaugeStatus.BELOW` / `IN_RANGE`). Les contrastes restent conformes ; seul le sens des couleurs est faux. À reprendre avec `ShapeGauge` (`InTarget`, `Below`, `Above`).

## Réalisation (développeur, 02/12/2026)
### Fait
- **Jauges** : trois `ShapeGauge` en tête, **épinglées hors du défilement** (titre « Où en est le plan », rappel « Forme pleine = cible atteinte »). Phrase d'état par `FuelingGaugeModel` (nouveau modèle pur, testé en JVM) : « Dans la cible », « Manque 500 mL », « 150 mg de trop », « Bois selon ta soif » ; état du kit tiré du `GaugeStatus` du moteur (aucune tolérance nouvelle). Plan vide → jauges `Empty`. L'écart se calcule entre les valeurs **affichées** (prévu avec les décimales de `gaugeDecimals`, cible arrondie) : « 1 000 / 1 500 mL » donne toujours « Manque 500 mL ».
- **Remarque QA 056 corrigée** : « Sous la cible » est maintenant jaune (`belowTarget`), « Dans la cible » vert (`inTarget`), « Au-dessus » corail (couleurs du kit `ShapeGauge`, plus d'ambre ni de citron).
- Chaque jauge est lue d'un seul tenant : « Glucides, 0 g sur 90 g, Sous la cible, Manque 90 g » (mot d'état d'avant J conservé, tolérance du sodium comprise).
- **Plan** : liste segmentée, pastille à la forme du nutriment principal, nom, valeurs par unité (027), total de glucides, avertissement « produit modèle » (029), `QuantityStepper(countText, canDecrement, …)` (« × 1,5 », « 500 mL ») avec les descriptions « Retirer … » / « Ajouter … » conservées ; « Proposer un plan » / « Réinitialiser » (046) en pied d'action tonal, aide dessous ; plan vide → `EmptyState`.
- **Avertissements** : proposition incomplète en `InfoBlock` `Warning` au-dessus des lignes ; erreurs du moteur (`Safety`) ou avertissements (`Warning`) en `InfoBlock` **sous** le plan (il ne déplace pas les lignes sous le doigt) ; rappel d'une ligne (icône + « 2 points à vérifier : le détail est sous le plan. ») au-dessus du bouton. Produits modifiés (BUG-031) en `InfoBlock` avec lien « Mettre à jour le plan… ».
- **Modèles** en liste segmentée (deux lignes cliquables à chevron), **bibliothèque** en liste segmentée (bouton tonal « Ajouter », description « Ajouter Gel 25 g au plan » conservée), **premier produit** (029) en `EmptyState` avec « Créer mon premier produit ».
- **Bouton géant** « Enregistrer le plan » dans `FloatingBottomAction` (chargement pendant l'enregistrement), « Horaires des prises » une fois enregistré (014 inchangé). Confirmations (dépassements, horaires, quitter sans enregistrer : CA7) inchangées.
- **Kit (petites modifications, hors du seul fichier de la fiche, signalées)** :
  - `ui/components/SubScreen.kt` : la branche **fusionne `feature/065-resultat-et-detail-du-calcul`** (PR #81, possibilité ouverte par le chef de projet) pour reprendre son `SubScreen(floatingAction = …)` ; le 066 n'y ajoute que le paramètre facultatif `header` (bloc posé sous la barre du haut, hors du défilement). Sans lui, comportement identique. **À merger après la PR #81.**
  - `ui/components/SegmentedGroup.kt` (ajout à la suite de celui du 065, sans conflit) : `SegmentedContentItem`, variante de `SegmentedItem` dont le texte est composé par l'écran (une ligne du plan a 3 ou 4 lignes de texte, que les tests cherchent séparément).
- Nouveaux textes : `res/values/strings_fueling_j.xml`.

### Libellés renommés
- `fueling_plan_empty` (« Le plan est vide : propose un plan ou ajoute des produits. ») **supprimé**, remplacé par `fueling_j_plan_empty` (« Ajoute un produit ou laisse-toi proposer un plan ») ; `FuelingScreenTest` mis à jour (2 recherches). Aucun autre libellé cherché par les tests n'a changé ; aucun test retiré.

### Hypothèses
1. **Jauges à 200 %** : épinglées tant qu'elles sont trois de front ; dès qu'elles passent en lignes (police ≥ 115 %, règle BUG-104 du kit), elles **défilent avec le plan** : épinglées, elles prendraient plus de la moitié de l'écran (≈ 450 dp) et ne laisseraient presque plus de place au plan.
2. « Enregistrement → bouton en chargement puis retour » lu comme « le bouton revient » (puis devient « Horaires des prises », parcours du 014) et non comme une sortie automatique de l'écran (§4 : parcours inchangés).
3. Plan vide : la phrase reste « Manque 90 g » (jauge `Empty`, texte en gris), pas un « Rien de prévu ».
4. Le type du produit (« Gel ») n'est plus écrit au-dessus du nom dans une ligne du plan (la pastille et le nom suffisent, comme sur le rendu) ; il reste dans la bibliothèque.
5. À 100 %, le compteur passe sous le nom du produit quand la ligne manque de place (règle du kit : 96 dp minimum au texte), ce qui arrive avec « 4 500 mL ».

### Comment tester
- JVM : `FuelingGaugeModelTest` (10 : phrases, écart en valeurs affichées, décimales M5, plan vide, soif, écart trop petit, épinglage selon la police) ; `FuelingJScreenTest` (5 : état vide et phrase, boutons 48 dp + mise à jour des jauges, jauges et bouton visibles après défilement, 200 % en lignes, bloc d'avertissements + rappel) ; tests existants du ravito inchangés.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>` puis `:app:testDebugUnitTest --tests "*FuelingJCaptureTest"` (`FUEL_CAPTURES_TAG=avant` sur l'ancien code) → `docs/captures/066-{avant,apres}-{vide,sous,propose,dessus}-{clair,sombre}-{100,200}.png` et `066-apres-defile-sombre-100.png` (plan défilé, jauges épinglées).
- Sur le S25 : composer un ravito, + / − sur un produit (jauges en 300 ms), dépasser l'eau (forme qui déborde, flèche vers le haut, « … de trop »), police 200 %.

### Points de vigilance
- Captures : pas d'état « tout dans la cible » (la proposition à partir de deux favoris sans sodium reste sous la cible) ; l'état vert est couvert par `FuelingGaugeModelTest` et sera à voir sur le S25.
- `NavigationShellQaTest` (filtre de l'Historique, hors périmètre) a échoué 2 fois sur 3 dans la suite complète, jamais seul, puis la suite est passée en entier : test instable à surveiller par la QA.

## Revue + QA (02/12/2026)
Une seule passe (revue de code et QA), tête `bccf9cd` de `feature/066-composer-le-ravito`, relue contre `origin/feature/065-resultat-et-detail-du-calcul` (seul le 066). Détail des cas : `docs/tests.md` §58.

### Verdict
**Conforme sous réserve de BUG-119** (majeure, à corriger avant le merge : « + » du compteur écrasé à 16 dp à 200 % pour une boisson) ; BUG-120 (mineure, mot coupé dans la bibliothèque à 200 %, défaut du kit) peut suivre à part. Le reste des critères est vérifié (CA2 en temps réel et la vérification visuelle restent pour le S25).

### Revue
- **Périmètre** : `FuelingScreens.kt`, nouveau `FuelingGaugeModel.kt` (modèle pur demandé par la fiche), `strings_fueling_j.xml`, une chaîne retirée de `strings_fueling.xml` ; kit : `SubScreen(header)` et la ligne à contenu libre. Aucun ViewModel, moteur ni donnée touché. Aucune valeur visuelle en dur dans `feature/fueling` (garde-fou 061 vert).
- **`FuelingGaugeModel`** : l'état vient du `GaugeStatus` du moteur, aucune tolérance nouvelle ; l'écart est calculé entre les valeurs affichées (décimales de `gaugeDecimals`, cible arrondie) ; « Bois selon ta soif » pour `BY_THIRST` (BUG-082) en état neutre ; cible 0 (moteur : prévu > 0 ⇒ `ABOVE`) ⇒ écart nul ⇒ « Au-dessus de la cible » sans chiffre. Les phrases parlent du **plan** face à la cible, jamais de ce que le sportif a consommé : conforme à « prescrire, pas contrôler ».
- **Remarque de la QA du 056 (couleurs des états)** : **corrigée** — plus de `colorScheme.tertiary` / `primary` dans l'écran ; « Sous la cible » en `belowTarget` (jaune), « Dans la cible » en `inTarget`, « Au-dessus » en `error`, via `ShapeGauge` (vérifié dans `NutrientKitModel` et sur les captures).
- **Comportements conservés** : confirmations (dépassements, horaires, quitter sans enregistrer), « Horaires des prises » après enregistrement, BUG-031 (lien « Mettre à jour le plan… » masqué si l'enregistrement est impossible, au lieu d'un bouton grisé : équivalent), 029, 046, 050, modèles. Un seul libellé renommé (`fueling_plan_empty`), tests mis à jour ; aucun test retiré.
- **Doublon du kit avec le 073 (PR #80)** : le 066 ajoutait `SegmentedContentItem`, le 073 ajoute une surcharge `SegmentedItem(position, …, selected, enabled, content: ColumnScope.() -> Unit)` qui fait la même chose avec en plus `selected`. **Unifié en QA** : le 066 reprend **à l'identique** (code et commentaire) la surcharge du 073 et supprime `SegmentedContentItem` ; la ligne du plan l'appelle. À la fusion des deux PR, garder cette surcharge (une seule copie) ; contrôlé par une fusion d'essai (voir §58).
- **Hypothèses** : (1) jauges qui défilent dès 115 % — acceptée : à 110 % sur un 360 × 640 dp il reste 219 dp au plan sous les jauges épinglées (250 dp à 100 %), mesuré par QA-066-04 ; (2) « chargement puis retour » = le bouton revient — acceptée (§4, parcours inchangés) ; (3) plan vide « Manque 90 g » en gris — acceptée (la jauge `Empty` dit que rien n'est prévu, la phrase dit quoi viser) ; (4) type retiré de la ligne du plan — acceptée (forme de la pastille + nom + valeurs ; le type reste dans la bibliothèque) ; (5) compteur sous le nom quand la place manque — acceptée, mais voir BUG-119 à 200 %.
- **Remarque (non bloquante)** : les jauges épinglées n'ont pas de séparation avec le contenu qui défile dessous (bord net, même fond) ; à juger sur le S25.

### QA — critères
| CA | Résultat |
|---|---|
| CA1 valeur, cible, icône, phrase | OK (`FuelingGaugeModelTest`, `FuelingJScreenTest`, QA-066-03, captures) |
| CA2 jauges à jour < 300 ms | OK fonctionnellement (`FuelingJScreenTest`), recalcul ≤ 100 ms (`FuelingRecalculationPerformanceTest`) ; **délai réel à mesurer sur le S25** |
| CA3 débordement + flèche vers le haut | OK (kit `ShapeGauge`, captures « dessus », QA-066-03 : mot d'état + « … de trop ») |
| CA4 « − » / « + » 48 dp, descriptions conservées | OK à 100 % (QA-066-02) ; **KO à 200 % : BUG-119** |
| CA5 200 % : jauges en lignes, aucune valeur tronquée | Jauges en lignes OK ; **KO : BUG-119** (compteur) et **BUG-120** (nom coupé dans la bibliothèque) ; 100, 110, 130 % OK (QA-066-01) |
| CA6 plan vide, proposition, 046, 050, modèles, 029 | OK (tests existants verts, `FuelingScreenTest` mis à jour) |
| CA7 retour protégé | OK (flèche : `FuelingResetQaTest` ; retour système : QA-066-05) |

### Corrigé en QA
- Doublon `SegmentedContentItem` / surcharge du 073 (voir ci-dessus).
- Test instable `NavigationShellQaTest` QA-NS04 (062) : **le test était fautif**. Après l'appui sur « 1 an », la puce n'apparaît sélectionnée qu'à la réponse de la requête Room (`HistoryViewModel` : `filters` → `flatMapLatest` → `history(…)` → `HistoryUi.filters`), sur un fil d'arrière-plan que `waitForIdle` n'attend pas ; machine chargée (suite complète) ⇒ la vérification immédiate échoue. Reproduit à coup sûr en ralentissant la requête de 400 ms (échec à la ligne 161), puis corrigé : le test **attend** la sélection (10 s max) ; les vérifications au retour sur l'onglet restent immédiates (état gardé par le ViewModel). Passe avec la requête ralentie. Côté appli, la puce suit la requête et non le toucher (latence de quelques ms sur un téléphone) : pas fiché.

### Reste à vérifier sur le S25
CA2 (300 ms au doigt, appui long sur « + »), débordement et flèche en vrai, état vert « Dans la cible », jauges épinglées pendant le défilement et clavier (nom d'un modèle), police 200 % après BUG-119, accord du porteur.

### Correctifs après revue + QA (02/12/2026)
- BUG-119 (« + » écrasé à 200 %) : corrigé dans `QuantityStepper` (boutons mesurés d'abord, compteur sur deux lignes puis réduit) ; test du kit `QuantityStepperNarrowTest`.
- BUG-120 (mots coupés à 200 %) : correction de `SegmentRow` du 065 récupérée par fusion de `origin/feature/065-resultat-et-detail-du-calcul`.
- `FuelingJQaTest` QA-066-01b et QA-066-02b réactivés ; captures `066-apres-compteur-sombre-200.png` et `066-apres-bibliotheque-sombre-200.png` ajoutées.

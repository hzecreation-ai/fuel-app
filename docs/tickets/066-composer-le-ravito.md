# Ticket 066 — Composer le ravito (J)

- **Statut** : en revue (02/12/2026)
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
